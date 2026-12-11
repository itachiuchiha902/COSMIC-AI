package com.example.services

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.OfflineAssistantEngine
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.AnimationPreset
import com.example.data.model.VoiceListeningMode
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object OverlayStateBridge {
  private val _isRunning = MutableStateFlow(false)
  val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

  private val _lastError = MutableStateFlow<String?>(null)
  val lastError: StateFlow<String?> = _lastError.asStateFlow()

  private val _appearanceTick = MutableStateFlow(0L)
  val appearanceTick: StateFlow<Long> = _appearanceTick.asStateFlow()

  @Volatile private var _primaryColor: Int = Color.parseColor("#FF1E38")
  @Volatile private var _secondaryColor: Int = Color.parseColor("#FF4D6D")
  @Volatile private var _tertiaryColor: Int = Color.parseColor("#FF6B57")
  @Volatile private var _surfaceColor: Int = Color.parseColor("#0E090B")
  @Volatile private var _textColor: Int = Color.parseColor("#FAFAFA")

  @Volatile private var _preset: AnimationPreset = AnimationPreset.LEGEND
  @Volatile private var _speed: Float = 1.0f
  @Volatile private var _intensity: Float = 0.95f
  @Volatile private var _customMediaUri: String = ""
  @Volatile private var _aiBusy: Boolean = false

  var onVoiceRequested: (() -> Unit)? = null
  var onVoiceModeRequested: ((VoiceListeningMode) -> Unit)? = null
  var onOpenFloatingAppsPicker: (() -> Unit)? = null
  var onAutomationPassthrough: ((Boolean) -> Unit)? = null
  var onRoutineTriggered: ((com.example.data.model.AutomationRoutine) -> Unit)? = null
  var onFilesUpdated: (() -> Unit)? = null

  fun setRunning(running: Boolean) { _isRunning.value = running }
  fun setError(err: String?) { _lastError.value = err }
  fun setAutomationPassthrough(passthrough: Boolean) { onAutomationPassthrough?.invoke(passthrough) }

  fun syncThemeColors(primary: Int, secondary: Int, tertiary: Int, surface: Int, text: Int) {
    _primaryColor = primary
    _secondaryColor = secondary
    _tertiaryColor = tertiary
    _surfaceColor = surface
    _textColor = text
    _appearanceTick.value = System.nanoTime()
  }

  fun syncAnimation(preset: AnimationPreset, speed: Float, intensity: Float, customMediaUri: String) {
    _preset = preset
    _speed = speed
    _intensity = intensity
    _customMediaUri = customMediaUri
    _appearanceTick.value = System.nanoTime()
  }

  fun setAiBusy(busy: Boolean) {
    _aiBusy = busy
    _appearanceTick.value = System.nanoTime()
  }

  fun primaryColor(): Int = _primaryColor
  fun secondaryColor(): Int = _secondaryColor
  fun tertiaryColor(): Int = _tertiaryColor
  fun surfaceColor(): Int = _surfaceColor
  fun textColor(): Int = _textColor
  fun animationPreset(): AnimationPreset = _preset
  fun animationSpeed(): Float = _speed
  fun animationIntensity(): Float = _intensity
  fun customMediaUri(): String = _customMediaUri
  fun isAiBusy(): Boolean = _aiBusy
}

@SuppressLint("ClickableViewAccessibility")
class CosmicOverlayService : Service() {
  private lateinit var windowManager: WindowManager
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private var orbView: FloatingOrbView? = null
  private var orbParams: WindowManager.LayoutParams? = null
  private var menuView: View? = null
  private var voiceBadgeView: TextView? = null
  private var confirmOverlayView: View? = null
  private var floatingWindowManager: FloatingWindowManager? = null
  private var screenMonitorJob: Job? = null
  private var routineMonitorJob: Job? = null
  private var lastFgPackage: String = ""

  override fun onCreate() {
    super.onCreate()
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    CosmicAppRuntime.restoreOverlayStateFromPrefs(this)
    com.example.ai.OfflineBrainEngine.warmUp(this)
    ensureNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }

    val fgResult = runCatching {
      val notif = buildForegroundNotification()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val type = if (hasMic) {
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
        startForeground(NOTIF_ID, notif, type)
      } else {
        startForeground(NOTIF_ID, notif)
      }
    }
    if (fgResult.isFailure) {
      OverlayStateBridge.setError("Could not start floating service notification: ${fgResult.exceptionOrNull()?.message}")
      OverlayStateBridge.setRunning(false)
      stopSelf()
      return START_NOT_STICKY
    }

    if (!Settings.canDrawOverlays(this)) {
      OverlayStateBridge.setError("Display Over Other Apps permission is not granted.")
      OverlayStateBridge.setRunning(false)
      stopSelf()
      return START_NOT_STICKY
    }

    if (floatingWindowManager == null) {
      floatingWindowManager = FloatingWindowManager(
        context = this,
        windowManager = windowManager,
        scope = serviceScope,
        onOpenAppWindowPicker = {
          val cb = OverlayStateBridge.onOpenFloatingAppsPicker
          if (cb != null) {
            cb.invoke()
          } else {
            val launch = Intent(this, MainActivity::class.java).apply {
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
              putExtra(EXTRA_OPEN_WINDOW_PICKER, true)
            }
            startActivity(launch)
          }
        },
      )
      OverlayStateBridge.onAutomationPassthrough = { passthrough ->
        floatingWindowManager?.setAutomationPassthrough(passthrough)
      }
    }

    if (orbView == null) {
      attachFloatingOrb()
    } else {
      syncOrbAppearance()
    }
    startBackgroundScreenMonitor()
    startRoutineMonitor()
    observeSensitiveConfirmOverlay()
    OverlayStateBridge.setError(null)
    OverlayStateBridge.setRunning(true)
    return START_STICKY
  }

  private fun startBackgroundScreenMonitor() {
    if (screenMonitorJob?.isActive == true) return
    screenMonitorJob = serviceScope.launch(Dispatchers.Default) {
      while (isActive) {
        if (AccessibilityBridge.connected.value) {
          runCatching { AccessibilityBridge.refreshSnapshotNow() }
        }
        delay(1000L)
      }
    }
  }

  private fun startRoutineMonitor() {
    if (routineMonitorJob?.isActive == true) return
    routineMonitorJob = serviceScope.launch(Dispatchers.Default) {
      while (isActive) {
        runCatching {
          val repo = LocalCosmicRepository(applicationContext)
          val nowMs = System.currentTimeMillis()
          val battery = RoutineEvaluator.readBatteryPercent(applicationContext)
          val fgPkg = AccessibilityBridge.latestExternalSnapshot.value?.packageName.orEmpty()
          repo.routines.value.forEach { r ->
            if (RoutineEvaluator.shouldTriggerNow(r, nowMs, battery, fgPkg, lastFgPackage)) {
              repo.markRoutineRan(r.id, nowMs)
              val cb = OverlayStateBridge.onRoutineTriggered
              if (cb != null) {
                cb.invoke(r)
              } else {
                val agent = CosmicAppRuntime.getRuntimeAgent(this@CosmicOverlayService)
                val prov = CosmicAppRuntime.getRuntimeProvider(this@CosmicOverlayService)
                val aiClient = CosmicAppRuntime.getAiClient(this@CosmicOverlayService)
                val reply = if (OfflineAssistantEngine.isOnlineActive(this@CosmicOverlayService) && aiClient.hasSavedKey(prov.id)) {
                  aiClient.completeOnce(prov, "Execute brief routine: ${r.name}", r.taskPrompt)
                    .getOrElse { OfflineAssistantEngine.answerOfflineChat(r.taskPrompt, agent, context = this@CosmicOverlayService) }
                } else {
                  OfflineAssistantEngine.answerOfflineChat(r.taskPrompt, agent, context = this@CosmicOverlayService)
                }
                CosmicAppRuntime.getVoiceEngine(this@CosmicOverlayService).speakForAgent(
                  "${r.name}: $reply",
                  agent,
                  prov,
                )
              }
            }
          }
          if (fgPkg.isNotBlank()) lastFgPackage = fgPkg
        }
        delay(8000L)
      }
    }
  }

  private var confirmCollectStarted = false

  private fun observeSensitiveConfirmOverlay() {
    if (confirmCollectStarted) return
    confirmCollectStarted = true
    serviceScope.launch {
      SensitiveActionGuard.pendingRequest.collect { req ->
        dismissConfirmOverlay()
        if (req != null && Settings.canDrawOverlays(this@CosmicOverlayService)) {
          showSensitiveConfirmCard(req)
        }
      }
    }
  }

  private fun showSensitiveConfirmCard(req: SensitiveConfirmRequest) {
    val primary = OverlayStateBridge.primaryColor()
    val surface = OverlayStateBridge.surfaceColor()
    val textColor = OverlayStateBridge.textColor()

    val card = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
      background = GradientDrawable().apply {
        cornerRadius = dp(18f).toFloat()
        setColor(Color.argb(248, Color.red(surface), Color.green(surface), Color.blue(surface)))
        setStroke(dp(2f), OverlayStateBridge.tertiaryColor())
      }
      elevation = dp(18f).toFloat()
    }

    val titleView = TextView(this).apply {
      text = "⚠ ${req.category.title}"
      setTextColor(OverlayStateBridge.tertiaryColor())
      textSize = 15f
      typeface = Typeface.DEFAULT_BOLD
    }
    val bodyView = TextView(this).apply {
      text = req.summary
      setTextColor(textColor)
      textSize = 13.5f
      setPadding(0, dp(6f), 0, dp(12f))
    }

    val btnRow = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.END
    }

    val cancelBtn = TextView(this).apply {
      text = "Cancel"
      setTextColor(textColor)
      textSize = 13.5f
      typeface = Typeface.DEFAULT_BOLD
      setPadding(dp(14f), dp(9f), dp(14f), dp(9f))
      background = GradientDrawable().apply {
        cornerRadius = dp(10f).toFloat()
        setStroke(dp(1f), Color.GRAY)
      }
      setOnClickListener { SensitiveActionGuard.resolve(req.id, false) }
    }

    val confirmBtn = TextView(this).apply {
      text = "Tap Confirm"
      setTextColor(Color.BLACK)
      textSize = 13.5f
      typeface = Typeface.DEFAULT_BOLD
      setPadding(dp(16f), dp(9f), dp(16f), dp(9f))
      background = GradientDrawable().apply {
        cornerRadius = dp(10f).toFloat()
        setColor(primary)
      }
      val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
      lp.leftMargin = dp(10f)
      layoutParams = lp
      setOnClickListener { SensitiveActionGuard.resolve(req.id, true) }
    }

    btnRow.addView(cancelBtn)
    btnRow.addView(confirmBtn)
    card.addView(titleView)
    card.addView(bodyView)
    card.addView(btnRow)

    val dm = resources.displayMetrics
    val lp = WindowManager.LayoutParams(
      (dm.widthPixels * 0.86f).toInt().coerceAtLeast(dp(260f)),
      WindowManager.LayoutParams.WRAP_CONTENT,
      overlayType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.CENTER
    }
    runCatching {
      windowManager.addView(card, lp)
      confirmOverlayView = card
    }
  }

  private fun dismissConfirmOverlay() {
    val v = confirmOverlayView ?: return
    confirmOverlayView = null
    runCatching { windowManager.removeView(v) }
  }

  private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

  private fun overlayType(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

  private fun attachFloatingOrb() {
    val dm = resources.displayMetrics
    val orbSizePx = dp(64f)
    val orb = FloatingOrbView(this).apply {
      contentDescription = "LEGEND Floating Ball"
      updateAppearance(
        preset = OverlayStateBridge.animationPreset(),
        speed = OverlayStateBridge.animationSpeed(),
        intensity = OverlayStateBridge.animationIntensity(),
        customMediaUri = OverlayStateBridge.customMediaUri(),
        primary = OverlayStateBridge.primaryColor(),
        secondary = OverlayStateBridge.secondaryColor(),
        tertiary = OverlayStateBridge.tertiaryColor(),
        surface = OverlayStateBridge.surfaceColor(),
      )
    }

    val params = WindowManager.LayoutParams(
      orbSizePx,
      orbSizePx,
      overlayType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = (dm.widthPixels - orbSizePx - dp(14f)).coerceAtLeast(0)
      y = (dm.heightPixels * 0.36f).toInt()
    }

    var startRawX = 0f
    var startRawY = 0f
    var prevRawX = 0f
    var prevRawY = 0f
    var startOrbX = 0
    var startOrbY = 0
    var moved = false

    orb.setOnTouchListener { _, event ->
      val curDm = resources.displayMetrics
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          startRawX = event.rawX
          startRawY = event.rawY
          prevRawX = event.rawX
          prevRawY = event.rawY
          startOrbX = params.x
          startOrbY = params.y
          moved = false
          orb.notifyPressDown()
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - startRawX).toInt()
          val dy = (event.rawY - startRawY).toInt()
          val stepDx = event.rawX - prevRawX
          val stepDy = event.rawY - prevRawY
          prevRawX = event.rawX
          prevRawY = event.rawY
          if (abs(dx) > dp(6f) || abs(dy) > dp(6f)) {
            moved = true
            dismissMenu()
          }
          params.x = (startOrbX + dx).coerceIn(0, (curDm.widthPixels - orbSizePx).coerceAtLeast(0))
          params.y = (startOrbY + dy).coerceIn(dp(24f), (curDm.heightPixels - orbSizePx - dp(24f)).coerceAtLeast(dp(24f)))
          runCatching { windowManager.updateViewLayout(orb, params) }
          orb.notifyDragMovement(stepDx, stepDy)
          repositionVoiceBadge()
          true
        }
        MotionEvent.ACTION_UP -> {
          orb.notifySnapOrTap()
          if (!moved) {
            toggleMenuBesideOrb()
          } else {
            val targetX = if (params.x + orbSizePx / 2 < curDm.widthPixels / 2) {
              dp(10f)
            } else {
              (curDm.widthPixels - orbSizePx - dp(10f)).coerceAtLeast(0)
            }
            val startX = params.x
            ValueAnimator.ofInt(startX, targetX).apply {
              duration = 200L
              interpolator = DecelerateInterpolator()
              addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { windowManager.updateViewLayout(orb, params) }
                repositionVoiceBadge()
              }
              start()
            }
          }
          true
        }
        else -> false
      }
    }

    runCatching {
      windowManager.addView(orb, params)
      orbView = orb
      orbParams = params
    }.onFailure { err ->
      OverlayStateBridge.setError("Overlay addView failed: ${err.message}")
      OverlayStateBridge.setRunning(false)
      stopSelf()
      return
    }

    val voiceEngine = CosmicAppRuntime.getVoiceEngine(this)
    serviceScope.launch {
      OverlayStateBridge.appearanceTick.collect {
        syncOrbAppearance()
      }
    }
    serviceScope.launch {
      voiceEngine.state.collect { vs ->
        orbView?.updateStatus(
          voiceActive = vs.active,
          listening = vs.listening,
          speaking = vs.speaking,
          busy = OverlayStateBridge.isAiBusy() || vs.taskRunning,
        )
        updateVoiceBadge(vs.active, vs.listening, vs.speaking, vs.partialTranscript)
      }
    }
  }

  private fun syncOrbAppearance() {
    orbView?.updateAppearance(
      preset = OverlayStateBridge.animationPreset(),
      speed = OverlayStateBridge.animationSpeed(),
      intensity = OverlayStateBridge.animationIntensity(),
      customMediaUri = OverlayStateBridge.customMediaUri(),
      primary = OverlayStateBridge.primaryColor(),
      secondary = OverlayStateBridge.secondaryColor(),
      tertiary = OverlayStateBridge.tertiaryColor(),
      surface = OverlayStateBridge.surfaceColor(),
    )
    val vs = CosmicAppRuntime.getVoiceEngine(this).state.value
    orbView?.updateStatus(
      voiceActive = vs.active,
      listening = vs.listening,
      speaking = vs.speaking,
      busy = OverlayStateBridge.isAiBusy() || vs.taskRunning,
    )
  }

  private fun toggleMenuBesideOrb() {
    if (menuView != null) {
      dismissMenu()
      return
    }
    val params = orbParams ?: return
    val dm = resources.displayMetrics
    val orbSizePx = dp(64f)

    val primary = OverlayStateBridge.primaryColor()
    val surface = OverlayStateBridge.surfaceColor()
    val textColor = OverlayStateBridge.textColor()
    val voiceActive = CosmicAppRuntime.getVoiceEngine(this).state.value.active

    val container = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
      background = GradientDrawable().apply {
        cornerRadius = dp(18f).toFloat()
        setColor(Color.argb(242, Color.red(surface), Color.green(surface), Color.blue(surface)))
        setStroke(dp(1.5f), Color.argb(210, Color.red(primary), Color.green(primary), Color.blue(primary)))
      }
      elevation = dp(12f).toFloat()
    }

    fun buildMenuChip(label: String, accent: Int, onTap: () -> Unit): TextView {
      return TextView(this).apply {
        text = label
        setTextColor(textColor)
        textSize = 13.5f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        background = GradientDrawable().apply {
          cornerRadius = dp(12f).toFloat()
          setColor(Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)))
          setStroke(dp(1f), Color.argb(135, Color.red(accent), Color.green(accent), Color.blue(accent)))
        }
        val lp = LinearLayout.LayoutParams(dp(144f), LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(6f)
        layoutParams = lp
        setOnClickListener {
          onTap()
        }
      }
    }

    fun showMainMenu() {
      container.removeAllViews()
      val chatOption = buildMenuChip("✦ Chat", primary) {
        dismissMenu()
        floatingWindowManager?.openChatWindow()
      }
      val voiceOption = buildMenuChip(
        label = if (voiceActive) "🎙 Voice ON" else "🎙 Voice",
        accent = if (voiceActive) Color.parseColor("#22C55E") else OverlayStateBridge.secondaryColor(),
      ) {
        // Clicking Voice reveals the 2 crisp 1-word choices: Single & Always
        container.removeAllViews()
        val singleOpt = buildMenuChip("Single", primary) {
          dismissMenu()
          startVoiceModeFromOverlay(VoiceListeningMode.SINGLE)
        }
        val alwaysOpt = buildMenuChip("Always", Color.parseColor("#22C55E")) {
          dismissMenu()
          startVoiceModeFromOverlay(VoiceListeningMode.ALWAYS)
        }
        container.addView(singleOpt)
        container.addView(alwaysOpt)
        if (voiceActive) {
          val stopOpt = buildMenuChip("Stop", Color.parseColor("#F43F5E")) {
            dismissMenu()
            CosmicAppRuntime.getVoiceEngine(this@CosmicOverlayService).stopVoiceSession()
            runCatching { stopService(Intent(this@CosmicOverlayService, CosmicVoiceForegroundService::class.java)) }
          }.apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = 0 }
          container.addView(stopOpt)
        } else {
          (alwaysOpt.layoutParams as LinearLayout.LayoutParams).bottomMargin = 0
        }
      }
      val windowsOption = buildMenuChip("❐ Windows", OverlayStateBridge.tertiaryColor()) {
        dismissMenu()
        floatingWindowManager?.openWindowsLauncher()
      }.apply {
        (layoutParams as LinearLayout.LayoutParams).bottomMargin = 0
      }

      container.addView(chatOption)
      container.addView(voiceOption)
      container.addView(windowsOption)
    }

    showMainMenu()

    val menuWidth = dp(164f)
    val menuHeight = dp(164f)
    val orbOnRightHalf = (params.x + orbSizePx / 2) > (dm.widthPixels / 2)
    val menuX = if (orbOnRightHalf) {
      (params.x - menuWidth - dp(10f)).coerceAtLeast(dp(8f))
    } else {
      (params.x + orbSizePx + dp(10f)).coerceAtMost((dm.widthPixels - menuWidth - dp(8f)).coerceAtLeast(dp(8f)))
    }
    val menuY = (params.y - dp(44f)).coerceIn(dp(28f), (dm.heightPixels - menuHeight - dp(28f)).coerceAtLeast(dp(28f)))

    val menuParams = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      overlayType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = menuX
      y = menuY
    }

    container.setOnTouchListener { _, ev ->
      if (ev.action == MotionEvent.ACTION_OUTSIDE) {
        dismissMenu()
        true
      } else false
    }

    runCatching {
      windowManager.addView(container, menuParams)
      menuView = container
    }
  }

  private fun dismissMenu() {
    val view = menuView ?: return
    menuView = null
    runCatching { windowManager.removeView(view) }
  }

  private fun startVoiceModeFromOverlay(mode: VoiceListeningMode) {
    val voiceEngine = CosmicAppRuntime.getVoiceEngine(this)
    val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      val hostCb = OverlayStateBridge.onVoiceModeRequested ?: OverlayStateBridge.onVoiceRequested
      if (hostCb != null) {
        if (OverlayStateBridge.onVoiceModeRequested != null) {
          OverlayStateBridge.onVoiceModeRequested?.invoke(mode)
        } else {
          OverlayStateBridge.onVoiceRequested?.invoke()
        }
      } else {
        startActivity(
          Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_START_VOICE, true)
          },
        )
      }
      return
    }

    if (mode == VoiceListeningMode.ALWAYS) {
      runCatching {
        val vIntent = Intent(this, CosmicVoiceForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(vIntent)
        else startService(vIntent)
      }
    }

    val modeCb = OverlayStateBridge.onVoiceModeRequested
    if (modeCb != null) {
      modeCb.invoke(mode)
      return
    }

    // Standalone continuous / single voice outside app using CosmicAppRuntime + OfflineAssistantEngine
    val taskExecutor = DeviceTaskExecutor(this)
    val aiClient = CosmicAppRuntime.getAiClient(this)
    val runtimeAgent = CosmicAppRuntime.getRuntimeAgent(this)
    var activeJob: kotlinx.coroutines.Job? = null
    voiceEngine.startVoiceSession(
      agents = listOf(runtimeAgent),
      activeAgent = runtimeAgent,
      mode = mode,
      continuous = (mode == VoiceListeningMode.ALWAYS),
      requireWakeWord = (mode == VoiceListeningMode.ALWAYS),
      onInterruptRequested = {
        activeJob?.cancel()
        AccessibilityBridge.emergencyStop()
        voiceEngine.setTaskRunning(false)
      },
    ) { spoken, _ ->
      val taskResult = taskExecutor.tryExecute(spoken)
      if (taskResult.handled) {
        voiceEngine.speakForAgent(
          taskResult.summary,
          CosmicAppRuntime.getRuntimeAgent(this),
          CosmicAppRuntime.getRuntimeProvider(this),
        )
        return@startVoiceSession
      }
      val provider = CosmicAppRuntime.getRuntimeProvider(this)
      val agent = CosmicAppRuntime.getRuntimeAgent(this)
      val hasKey = com.example.data.security.SecureKeyVault(this).hasSecret(provider.id)
      voiceEngine.setTaskRunning(true)
      OverlayStateBridge.setAiBusy(true)
      activeJob?.cancel()
      activeJob = serviceScope.launch {
        val docEngine = com.example.files.DocumentEngine(this@CosmicOverlayService)
        val reply = when {
          taskResult.isVideoGenRequest -> {
            val spec = com.example.files.CommandMediaRouter.detectVideoGenerationCommand(spoken)
              ?: com.example.files.VideoGenerationSpec(topic = spoken)
            val outcome = com.example.files.VideoGenerationEngine(this@CosmicOverlayService, docEngine)
              .generateVideoForAgent(agent, provider, aiClient, spec, hasKey)
            OverlayStateBridge.onFilesUpdated?.invoke()
            outcome.fold(
              onSuccess = { "${agent.name} generated video ${it.record.fileName} and saved it to Files and Movies." },
              onFailure = { "Could not generate video: ${it.message ?: "encoder unavailable"}" },
            )
          }
          taskResult.isFileCreateRequest -> {
            val spec = com.example.files.CommandMediaRouter.detectFileCreationCommand(spoken)
            if (spec != null) {
              val rec = docEngine.generateAndSaveAgentFile(agent, provider, aiClient, spec, hasKey)
              OverlayStateBridge.onFilesUpdated?.invoke()
              "${agent.name} created ${rec.fileName} in your Files Vault and Downloads."
            } else {
              "Could not determine file details."
            }
          }
          taskResult.isScreenReadRequest -> AutonomousDeviceAgent(this@CosmicOverlayService, aiClient).readCurrentScreen(
            provider = provider,
            agentName = agent.name,
            userQuestion = spoken,
          )
          taskResult.requiresAutonomousLoop -> AutonomousDeviceAgent(this@CosmicOverlayService, aiClient).runGoalLoop(
            goal = spoken,
            provider = provider,
            maxSteps = if (taskResult.isSingleStepControl) 5 else 22,
            isSingleStepCommand = taskResult.isSingleStepControl,
            agentName = agent.name,
            onProgress = {},
          )
          !OfflineAssistantEngine.isOnlineActive(this@CosmicOverlayService) -> {
            OfflineAssistantEngine.answerOfflineChat(spoken, agent, context = this@CosmicOverlayService)
          }
          !hasKey -> {
            com.example.ai.OnlineWebKnowledgeClient.searchWebAnswer(spoken, agent)
              ?: OfflineAssistantEngine.answerOfflineChat(spoken, agent, context = this@CosmicOverlayService)
          }
          else -> {
            val liveSnap = if (AccessibilityBridge.connected.value) {
              AccessibilityBridge.getBestScreenSnapshot(preferExternal = true)
            } else null
            val sysPrompt = buildString {
              append("You are ${agent.name} inside LEGEND in live continuous voice mode. Answer concisely in 1 to 3 clear sentences in the same language as the user.")
              if (liveSnap != null && liveSnap.promptSummary.isNotBlank()) {
                append("\n\nLive Phone Screen Context (${liveSnap.packageName.ifBlank { "foreground" }}):\n")
                append(liveSnap.promptSummary.take(2200))
              }
            }
            aiClient.completeOnce(
              provider = provider,
              systemPrompt = sysPrompt,
              userPrompt = spoken,
            ).getOrElse {
              com.example.ai.OnlineWebKnowledgeClient.searchWebAnswer(spoken, agent)
                ?: OfflineAssistantEngine.answerOfflineChat(spoken, agent, context = this@CosmicOverlayService)
            }
          }
        }
        voiceEngine.speakForAgent(reply, agent, provider)
        OverlayStateBridge.setAiBusy(false)
        voiceEngine.setTaskRunning(false)
      }
    }
  }

  private fun updateVoiceBadge(
    active: Boolean,
    listening: Boolean,
    speaking: Boolean,
    partial: String,
  ) {
    if (!active) {
      voiceBadgeView?.let { runCatching { windowManager.removeView(it) } }
      voiceBadgeView = null
      return
    }

    val label = when {
      partial.isNotBlank() -> "🎙 ${partial.take(26)}"
      speaking -> "🔊 Speaking (speak to interrupt)"
      listening -> "🎙 Listening..."
      else -> "🎙 Voice ON"
    }

    val existing = voiceBadgeView
    if (existing == null) {
      val badge = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 11.5f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
        background = GradientDrawable().apply {
          cornerRadius = dp(12f).toFloat()
          setColor(Color.argb(225, 15, 23, 42))
          setStroke(dp(1.2f), Color.parseColor("#22C55E"))
        }
        setOnClickListener {
          val ve = CosmicAppRuntime.getVoiceEngine(this@CosmicOverlayService)
          if (ve.state.value.speaking || ve.state.value.taskRunning) {
            ve.triggerBargeInInterrupt()
          } else {
            ve.stopVoiceSession()
          }
        }
      }
      val params = computeVoiceBadgeParams()
      if (params != null) {
        runCatching {
          windowManager.addView(badge, params)
          voiceBadgeView = badge
        }
      }
    } else {
      existing.text = label
      repositionVoiceBadge()
    }
  }

  private fun computeVoiceBadgeParams(): WindowManager.LayoutParams? {
    val op = orbParams ?: return null
    val dm = resources.displayMetrics
    val orbSizePx = dp(64f)
    val badgeX = if (op.x + orbSizePx / 2 > dm.widthPixels / 2) {
      (op.x - dp(164f)).coerceAtLeast(dp(8f))
    } else {
      (op.x + orbSizePx + dp(8f)).coerceAtMost((dm.widthPixels - dp(164f)).coerceAtLeast(dp(8f)))
    }
    return WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      overlayType(),
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = badgeX
      y = (op.y + dp(14f)).coerceIn(dp(24f), (dm.heightPixels - dp(48f)).coerceAtLeast(dp(24f)))
    }
  }

  private fun repositionVoiceBadge() {
    val badge = voiceBadgeView ?: return
    val p = computeVoiceBadgeParams() ?: return
    runCatching { windowManager.updateViewLayout(badge, p) }
  }

  private fun buildForegroundNotification(): Notification {
    val openIntent = PendingIntent.getActivity(
      this,
      101,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val stopIntent = PendingIntent.getService(
      this,
      102,
      Intent(this, CosmicOverlayService::class.java).setAction(ACTION_STOP),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_cosmic_orb_notif)
      .setContentTitle("LEGEND Floating Ball Active")
      .setContentText("Tap Floating Ball for Chat, Continuous Voice, or Floating Windows.")
      .setOngoing(true)
      .setContentIntent(openIntent)
      .addAction(0, "Hide Ball", stopIntent)
      .build()
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(NotificationManager::class.java) ?: return
      if (nm.getNotificationChannel(CHANNEL_ID) == null) {
        nm.createNotificationChannel(
          NotificationChannel(
            CHANNEL_ID,
            "LEGEND Floating Ball",
            NotificationManager.IMPORTANCE_LOW,
          ),
        )
      }
    }
  }

  override fun onDestroy() {
    OverlayStateBridge.onAutomationPassthrough = null
    screenMonitorJob?.cancel()
    screenMonitorJob = null
    routineMonitorJob?.cancel()
    routineMonitorJob = null
    dismissConfirmOverlay()
    OverlayStateBridge.setRunning(false)
    dismissMenu()
    floatingWindowManager?.closeAll()
    voiceBadgeView?.let { runCatching { windowManager.removeView(it) } }
    orbView?.let { runCatching { windowManager.removeView(it) } }
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  companion object {
    const val ACTION_STOP = "com.example.action.STOP_OVERLAY"
    const val EXTRA_START_VOICE = "extra_start_voice"
    const val EXTRA_OPEN_WINDOW_PICKER = "extra_open_window_picker"
    private const val CHANNEL_ID = "cosmic_overlay_channel"
    private const val NOTIF_ID = 4101

    fun start(context: Context) {
      val intent = Intent(context, CosmicOverlayService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, CosmicOverlayService::class.java))
    }
  }
}
