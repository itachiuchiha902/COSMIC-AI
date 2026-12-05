package com.example.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.AiProviderClient
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.security.SecureKeyVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object OverlayStateBridge {
  private val _isRunning = MutableStateFlow(false)
  val isRunning = _isRunning.asStateFlow()

  private val _primaryColorInt = MutableStateFlow(Color.parseColor("#38BDF8"))
  private val _surfaceColorInt = MutableStateFlow(Color.parseColor("#10152D"))
  private val _textColorInt = MutableStateFlow(Color.parseColor("#F1F5F9"))

  var onVoiceRequested: (() -> Unit)? = null

  fun setRunning(running: Boolean) {
    _isRunning.value = running
  }

  fun syncThemeColors(primary: Int, surface: Int, text: Int) {
    _primaryColorInt.value = primary
    _surfaceColorInt.value = surface
    _textColorInt.value = text
  }

  fun primaryColor(): Int = _primaryColorInt.value
  fun surfaceColor(): Int = _surfaceColorInt.value
  fun textColor(): Int = _textColorInt.value
}

class CosmicOverlayService : Service() {
  private lateinit var windowManager: WindowManager
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var ballView: View? = null
  private var menuView: View? = null
  private var chatPanelView: View? = null
  private var ballParams: WindowManager.LayoutParams? = null
  private lateinit var aiClient: AiProviderClient

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    aiClient = AiProviderClient(SecureKeyVault(this))
    createNotificationChannel()
    startForeground(NOTIF_ID, buildNotification())
    OverlayStateBridge.setRunning(true)

    if (Settings.canDrawOverlays(this)) {
      attachFloatingBall()
    } else {
      stopSelf()
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  private fun overlayType(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

  private fun attachFloatingBall() {
    val sizePx = (56 * resources.displayMetrics.density).toInt()
    val orb = FrameLayout(this).apply {
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(OverlayStateBridge.surfaceColor())
        setStroke((3 * resources.displayMetrics.density).toInt(), OverlayStateBridge.primaryColor())
      }
      elevation = 14f
    }
    val glyph = TextView(this).apply {
      text = "✦"
      textSize = 22f
      setTextColor(OverlayStateBridge.primaryColor())
      gravity = Gravity.CENTER
    }
    orb.addView(glyph, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

    val params = WindowManager.LayoutParams(
      sizePx,
      sizePx,
      overlayType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = 24
      y = 320
    }
    ballParams = params

    var initialX = 0
    var initialY = 0
    var initialTouchX = 0f
    var initialTouchY = 0f
    var moved = false

    orb.setOnTouchListener { _, event ->
      when (event.action) {
        MotionEvent.ACTION_DOWN -> {
          initialX = params.x
          initialY = params.y
          initialTouchX = event.rawX
          initialTouchY = event.rawY
          moved = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - initialTouchX).toInt()
          val dy = (event.rawY - initialTouchY).toInt()
          if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
          params.x = initialX + dx
          params.y = initialY + dy
          windowManager.updateViewLayout(orb, params)
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!moved) {
            toggleTwoOptionMenu()
          } else {
            val screenWidth = resources.displayMetrics.widthPixels
            params.x = if (params.x + sizePx / 2 < screenWidth / 2) 16 else screenWidth - sizePx - 16
            windowManager.updateViewLayout(orb, params)
          }
          true
        }
        else -> false
      }
    }

    ballView = orb
    windowManager.addView(orb, params)
  }

  private fun toggleTwoOptionMenu() {
    if (menuView != null) {
      removeMenu()
      return
    }
    val container = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(24, 16, 24, 16)
      background = GradientDrawable().apply {
        cornerRadius = 48f
        setColor(OverlayStateBridge.surfaceColor())
        setStroke(3, OverlayStateBridge.primaryColor())
      }
    }

    // Exactly two primary options when floating ball is clicked: Chat & Voice
    val chatBtn = Button(this).apply {
      text = "Chat"
      setTextColor(OverlayStateBridge.textColor())
      setBackgroundColor(Color.TRANSPARENT)
      setOnClickListener {
        removeMenu()
        openCompactChatOverlay()
      }
    }
    val voiceBtn = Button(this).apply {
      text = "Voice"
      setTextColor(OverlayStateBridge.primaryColor())
      setBackgroundColor(Color.TRANSPARENT)
      setOnClickListener {
        removeMenu()
        val cb = OverlayStateBridge.onVoiceRequested
        if (cb != null) cb()
        else {
          val launch = Intent(this@CosmicOverlayService, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_START_VOICE, true)
          }
          startActivity(launch)
        }
      }
    }
    container.addView(chatBtn)
    container.addView(voiceBtn)

    val bp = ballParams
    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      overlayType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = (bp?.x ?: 24) + 12
      y = ((bp?.y ?: 320) + 140).coerceAtLeast(80)
    }
    menuView = container
    windowManager.addView(container, params)
  }

  private fun openCompactChatOverlay() {
    if (chatPanelView != null) return
    val widthPx = (resources.displayMetrics.widthPixels * 0.88).toInt()
    val panel = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(28, 24, 28, 24)
      background = GradientDrawable().apply {
        cornerRadius = 36f
        setColor(OverlayStateBridge.surfaceColor())
        setStroke(3, OverlayStateBridge.primaryColor())
      }
    }

    val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val title = TextView(this).apply {
      text = "Cosmic Floating Chat"
      textSize = 15f
      setTextColor(OverlayStateBridge.primaryColor())
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    val closeBtn = TextView(this).apply {
      text = "✕"
      textSize = 16f
      setPadding(16, 4, 8, 4)
      setTextColor(OverlayStateBridge.textColor())
      setOnClickListener { removeChatPanel() }
    }
    header.addView(title)
    header.addView(closeBtn)

    val responseText = TextView(this).apply {
      text = "Ask Cosmic AI or give a device control instruction (e.g. 'tap Settings' or 'scroll down')."
      textSize = 13f
      setTextColor(OverlayStateBridge.textColor())
      setPadding(0, 12, 0, 12)
    }
    val scroll = ScrollView(this).apply {
      addView(responseText)
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        (160 * resources.displayMetrics.density).toInt(),
      )
    }

    val input = EditText(this).apply {
      hint = "Message Cosmic AI..."
      setHintTextColor(Color.GRAY)
      setTextColor(OverlayStateBridge.textColor())
    }
    val sendBtn = Button(this).apply {
      text = "Send"
      setOnClickListener {
        val prompt = input.text.toString().trim()
        if (prompt.isEmpty()) return@setOnClickListener
        input.setText("")
        val lower = prompt.lowercase()
        // Context-sensitive behavior: phone control minimizes chat while executing action
        if (lower.startsWith("tap ") || lower.contains("scroll") || lower.startsWith("type ")) {
          removeChatPanel()
          AccessibilityBridge.resetStopFlag()
          AccessibilityBridge.refreshScreenTree()
          when {
            lower.startsWith("tap ") -> AccessibilityBridge.tapNodeMatching(prompt.substringAfter("tap ").trim())
            lower.contains("scroll down") -> AccessibilityBridge.scrollScreen(true)
            lower.contains("scroll up") -> AccessibilityBridge.scrollScreen(false)
            lower.startsWith("type ") -> AccessibilityBridge.typeIntoFocusedOrFirstField(prompt.substringAfter("type ").trim())
          }
          return@setOnClickListener
        }

        responseText.text = "Thinking..."
        serviceScope.launch {
          val prov = ProviderConfig(
            id = "prov_cosmic_cloud",
            providerType = ProviderType.COSMIC_CLOUD.name,
            displayName = "Cosmic Cloud",
            selectedModel = "gemini-4-hydrogen",
          )
          val result = runCatching {
            aiClient.streamChatCompletion(
              provider = prov,
              modelOverride = "gemini-4-hydrogen",
              systemPrompt = "You are Cosmic AI floating compact assistant. Keep answers concise.",
              history = emptyList(),
              userPrompt = prompt,
              attachments = emptyList(),
              thinkHarder = false,
              onDelta = { partial -> responseText.text = partial },
            )
          }
          result.onFailure { err -> responseText.text = "Error: ${err.message}" }
        }
      }
    }

    panel.addView(header)
    panel.addView(scroll)
    panel.addView(input)
    panel.addView(sendBtn)

    val params = WindowManager.LayoutParams(
      widthPx,
      WindowManager.LayoutParams.WRAP_CONTENT,
      overlayType(),
      WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.CENTER
    }
    chatPanelView = panel
    windowManager.addView(panel, params)
  }

  private fun removeMenu() {
    menuView?.let { runCatching { windowManager.removeView(it) } }
    menuView = null
  }

  private fun removeChatPanel() {
    chatPanelView?.let { runCatching { windowManager.removeView(it) } }
    chatPanelView = null
  }

  override fun onDestroy() {
    OverlayStateBridge.setRunning(false)
    removeMenu()
    removeChatPanel()
    ballView?.let { runCatching { windowManager.removeView(it) } }
    ballView = null
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mgr = getSystemService(NotificationManager::class.java)
      mgr.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Cosmic Floating Assistant", NotificationManager.IMPORTANCE_LOW),
      )
    }
  }

  private fun buildNotification(): Notification {
    val openIntent = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE,
    )
    val stopIntent = PendingIntent.getService(
      this,
      1,
      Intent(this, CosmicOverlayService::class.java).setAction(ACTION_STOP),
      PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Cosmic AI Floating Ball")
      .setContentText("Tap orb for Chat or Voice")
      .setContentIntent(openIntent)
      .addAction(0, "Hide", stopIntent)
      .setOngoing(true)
      .build()
  }

  companion object {
    const val CHANNEL_ID = "cosmic_overlay_channel"
    const val NOTIF_ID = 4101
    const val ACTION_STOP = "com.example.ACTION_STOP_OVERLAY"
    const val EXTRA_START_VOICE = "extra_start_voice"
  }
}
