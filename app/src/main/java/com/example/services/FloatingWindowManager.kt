package com.example.services

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.ai.OfflineAssistantEngine
import com.example.ai.StreamChunk
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.security.SecureKeyVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
class FloatingWindowManager(
  private val context: Context,
  private val windowManager: WindowManager,
  private val scope: CoroutineScope,
  private val onOpenAppWindowPicker: () -> Unit,
) {
  private val activeWindows = linkedMapOf<String, ManagedWindow>()

  private data class ManagedWindow(
    val id: String,
    val rootView: View,
    val layoutParams: WindowManager.LayoutParams,
    val bodyContainer: FrameLayout,
    val resizeHandle: View,
    var minimized: Boolean = false,
    var savedWidth: Int = 0,
    var savedHeight: Int = 0,
    var maximized: Boolean = false,
    var preMaxRect: Rect? = null,
    val onDestroy: (() -> Unit)? = null,
  )

  private fun dp(value: Float): Int = (value * context.resources.displayMetrics.density).toInt()

  private fun displayBounds(): Pair<Int, Int> {
    val dm = context.resources.displayMetrics
    return dm.widthPixels to dm.heightPixels
  }

  private fun overlayWindowType(): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

  fun setAutomationPassthrough(passthrough: Boolean) {
    activeWindows.values.forEach { win ->
      val lp = win.layoutParams
      val hasFlag = (lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0
      if (passthrough && !hasFlag) {
        lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        runCatching { windowManager.updateViewLayout(win.rootView, lp) }
      } else if (!passthrough && hasFlag) {
        lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        runCatching { windowManager.updateViewLayout(win.rootView, lp) }
      }
    }
  }

  fun closeAll() {
    activeWindows.keys.toList().forEach { closeWindow(it) }
  }

  fun closeWindow(id: String) {
    val win = activeWindows.remove(id) ?: return
    runCatching { win.onDestroy?.invoke() }
    runCatching { windowManager.removeView(win.rootView) }
  }

  fun openChatWindow() {
    val id = "win_cosmic_chat"
    if (bringToFront(id)) return

    var activeJob: Job? = null
    val taskExecutor = DeviceTaskExecutor(context)

    createFloatingWindow(
      id = id,
      title = "COSMIC Chat",
      initialWidthDp = 310f,
      initialHeightDp = 390f,
      offsetIndex = 0,
      allowKeyboardFocus = true,
      onDestroy = { activeJob?.cancel() },
    ) { container, _ ->
      val textColor = OverlayStateBridge.textColor()
      val primary = OverlayStateBridge.primaryColor()
      val surface = OverlayStateBridge.surfaceColor()

      val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

      val transcriptScroll = ScrollView(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
      }
      val transcriptBox = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
      }
      transcriptScroll.addView(transcriptBox)

      fun addBubble(sender: String, body: String, accent: Int): TextView {
        val card = TextView(context).apply {
          text = "$sender: $body"
          setTextColor(textColor)
          textSize = 13f
          setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
          background = GradientDrawable().apply {
            cornerRadius = dp(10f).toFloat()
            setColor(Color.argb(180, Color.red(surface), Color.green(surface), Color.blue(surface)))
            setStroke(dp(1f), Color.argb(110, Color.red(accent), Color.green(accent), Color.blue(accent)))
          }
          val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
          lp.bottomMargin = dp(6f)
          layoutParams = lp
        }
        transcriptBox.addView(card)
        transcriptScroll.post { transcriptScroll.fullScroll(View.FOCUS_DOWN) }
        return card
      }

      addBubble("COSMIC", "Chat ready! Ask anything or write a phone task (e.g. 'Open YouTube').", primary)

      val inputBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
        setBackgroundColor(Color.argb(90, 0, 0, 0))
      }
      val inputField = EditText(context).apply {
        hint = "Type prompt or task..."
        setHintTextColor(Color.GRAY)
        setTextColor(textColor)
        textSize = 13f
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_SEND
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      }
      val sendBtn = TextView(context).apply {
        text = "Send"
        setTextColor(Color.WHITE)
        textSize = 12.5f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        background = GradientDrawable().apply {
          cornerRadius = dp(10f).toFloat()
          setColor(primary)
        }
      }

      fun runQuickScreenRead(question: String) {
        val provider = CosmicAppRuntime.getRuntimeProvider(context)
        val agent = CosmicAppRuntime.getRuntimeAgent(context)
        val aiClient = CosmicAppRuntime.getAiClient(context)
        addBubble("You", question, OverlayStateBridge.tertiaryColor())
        val replyView = addBubble("${agent.name} Screen", "Reading current screen...", primary)
        OverlayStateBridge.setAiBusy(true)
        activeJob?.cancel()
        activeJob = scope.launch {
          val out = AutonomousDeviceAgent(context, aiClient).readCurrentScreen(
            provider = provider,
            agentName = agent.name,
            userQuestion = question,
          )
          withContext(Dispatchers.Main) {
            replyView.text = "${agent.name} Screen: $out"
            OverlayStateBridge.setAiBusy(false)
          }
        }
      }

      fun submitPrompt() {
        val prompt = inputField.text.toString().trim()
        if (prompt.isBlank()) return
        inputField.setText("")

        val provider = CosmicAppRuntime.getRuntimeProvider(context)
        val agent = CosmicAppRuntime.getRuntimeAgent(context)
        val taskRes = taskExecutor.tryExecute(prompt)
        if (taskRes.isScreenReadRequest) {
          runQuickScreenRead(prompt)
          return
        }

        addBubble("You", prompt, OverlayStateBridge.tertiaryColor())
        if (taskRes.handled) {
          addBubble("COSMIC Task", taskRes.summary, OverlayStateBridge.secondaryColor())
          return
        }

        val aiClient = CosmicAppRuntime.getAiClient(context)
        if (taskRes.requiresAutonomousLoop) {
          val replyView = addBubble("${agent.name} Control", "Reading screen & acting...", OverlayStateBridge.secondaryColor())
          OverlayStateBridge.setAiBusy(true)
          activeJob?.cancel()
          activeJob = scope.launch {
            val summary = AutonomousDeviceAgent(context, aiClient).runGoalLoop(
              goal = prompt,
              provider = provider,
              maxSteps = if (taskRes.isSingleStepControl) 5 else 22,
              isSingleStepCommand = taskRes.isSingleStepControl,
              agentName = agent.name,
              onProgress = { stepMsg ->
                withContext(Dispatchers.Main) {
                  replyView.text = "${agent.name} Control: $stepMsg"
                  transcriptScroll.post { transcriptScroll.fullScroll(View.FOCUS_DOWN) }
                }
              },
            )
            withContext(Dispatchers.Main) {
              replyView.text = "${agent.name} Control: $summary"
              OverlayStateBridge.setAiBusy(false)
            }
          }
          return
        }

        val isOfflineOrNoKey = !OfflineAssistantEngine.isNetworkAvailable(context) ||
          !SecureKeyVault(context).hasSecret(provider.id)
        if (isOfflineOrNoKey) {
          val offlineAns = OfflineAssistantEngine.answerOfflineChat(prompt, agent)
          addBubble("${agent.name} (Offline)", offlineAns, primary)
          return
        }

        val replyView = addBubble(agent.name, "Thinking...", primary)
        OverlayStateBridge.setAiBusy(true)
        val liveSnap = if (AccessibilityBridge.connected.value) {
          AccessibilityBridge.getBestScreenSnapshot(preferExternal = true)
        } else null
        val sysPrompt = buildString {
          append(agent.personality.ifBlank { "You are ${agent.name} inside COSMIC AI. Answer clearly in the user's language." })
          if (liveSnap != null && liveSnap.promptSummary.isNotBlank()) {
            append("\n\nLive Phone Screen Context (${liveSnap.packageName.ifBlank { "foreground" }}):\n")
            append(liveSnap.promptSummary.take(2400))
          }
        }

        activeJob?.cancel()
        activeJob = scope.launch {
          aiClient.streamChat(
            provider = provider,
            systemPrompt = sysPrompt,
            history = emptyList<ChatMessage>(),
            userPrompt = prompt,
            attachments = emptyList(),
          ).collect { chunk ->
            withContext(Dispatchers.Main) {
              when (chunk) {
                is StreamChunk.Delta -> {
                  replyView.text = "${agent.name}: ${chunk.text}"
                  transcriptScroll.post { transcriptScroll.fullScroll(View.FOCUS_DOWN) }
                }
                is StreamChunk.Completed -> {
                  replyView.text = "${agent.name}: ${chunk.fullText}"
                  OverlayStateBridge.setAiBusy(false)
                }
                is StreamChunk.Failed -> {
                  val fallback = OfflineAssistantEngine.answerOfflineChat(prompt, agent)
                  replyView.text = "${agent.name} (Offline): $fallback"
                  OverlayStateBridge.setAiBusy(false)
                }
              }
            }
          }
        }
      }

      sendBtn.setOnClickListener { submitPrompt() }
      inputField.setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_SEND) {
          submitPrompt()
          true
        } else false
      }

      inputBar.addView(inputField)
      inputBar.addView(sendBtn)
      root.addView(transcriptScroll)
      root.addView(inputBar)
      container.addView(root)
    }
  }

  fun openWindowsLauncher() {
    val id = "win_floating_launcher"
    closeWindow(id)

    createFloatingWindow(
      id = id,
      title = "Floating Windows",
      initialWidthDp = 315f,
      initialHeightDp = 410f,
      offsetIndex = 1,
      allowKeyboardFocus = true,
    ) { container, _ ->
      val textColor = OverlayStateBridge.textColor()
      val primary = OverlayStateBridge.primaryColor()
      val secondary = OverlayStateBridge.secondaryColor()
      val tertiary = OverlayStateBridge.tertiaryColor()
      val surface = OverlayStateBridge.surfaceColor()

      var selectedTab = 0 // 0 = Installed Apps (no URL), 1 = URL & Tool Windows
      var appSearchQuery = ""
      val allInstalledApps = CosmicAppRuntime.loadInstalledLauncherApps(context)

      val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

      val tabBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(8f), dp(8f), dp(8f), dp(4f))
      }

      val tabAppsBtn = TextView(context).apply {
        text = "📱 Installed Apps"
        gravity = Gravity.CENTER
        textSize = 12.5f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
          marginEnd = dp(4f)
        }
      }
      val tabUrlBtn = TextView(context).apply {
        text = "🌐 URL Windows"
        gravity = Gravity.CENTER
        textSize = 12.5f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
          marginStart = dp(4f)
        }
      }
      tabBar.addView(tabAppsBtn)
      tabBar.addView(tabUrlBtn)

      val scroll = ScrollView(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
      }
      val listCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10f), dp(6f), dp(10f), dp(10f))
      }
      scroll.addView(listCol)

      fun makeActionRow(label: String, subtitle: String, accent: Int, onClick: () -> Unit): LinearLayout {
        return LinearLayout(context).apply {
          orientation = LinearLayout.VERTICAL
          setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
          background = GradientDrawable().apply {
            cornerRadius = dp(12f).toFloat()
            setColor(Color.argb(185, Color.red(surface), Color.green(surface), Color.blue(surface)))
            setStroke(dp(1f), Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent)))
          }
          val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
          lp.bottomMargin = dp(7f)
          layoutParams = lp
          addView(TextView(context).apply {
            text = label
            setTextColor(textColor)
            textSize = 13.5f
            typeface = Typeface.DEFAULT_BOLD
          })
          if (subtitle.isNotBlank()) {
            addView(TextView(context).apply {
              text = subtitle
              setTextColor(accent)
              textSize = 11.5f
            })
          }
          setOnClickListener { onClick() }
        }
      }

      fun renderTabContent() {
        tabAppsBtn.setTextColor(if (selectedTab == 0) Color.WHITE else textColor)
        tabAppsBtn.background = GradientDrawable().apply {
          cornerRadius = dp(10f).toFloat()
          setColor(if (selectedTab == 0) tertiary else Color.argb(60, 255, 255, 255))
        }
        tabUrlBtn.setTextColor(if (selectedTab == 1) Color.WHITE else textColor)
        tabUrlBtn.background = GradientDrawable().apply {
          cornerRadius = dp(10f).toFloat()
          setColor(if (selectedTab == 1) primary else Color.argb(60, 255, 255, 255))
        }

        listCol.removeAllViews()
        val pins = CosmicAppRuntime.getPinnedFloatingWindows(context)
        val flappsPkg = CosmicAppRuntime.findInstalledFloatingAppsPackage(context)
        val flappsConnected = CosmicAppRuntime.isFloatingAppsConnected(context)

        if (selectedTab == 0) {
          // 1. Installed Apps (No URL required!)
          val installedPins = pins.filter { it.kind == FloatingWindowKind.INSTALLED_APP }
          if (flappsPkg != null || flappsConnected) {
            listCol.addView(
              makeActionRow(
                label = if (flappsPkg != null) "Open Play Store Floating Apps" else "Connect Floating Apps (Play Store)",
                subtitle = "Freeform multi-window helper",
                accent = secondary,
              ) { CosmicAppRuntime.openFloatingAppsOrPlayStore(context) },
            )
          }

          if (installedPins.isNotEmpty()) {
            listCol.addView(TextView(context).apply {
              text = "Pinned Phone Apps (Tap to Launch Floating)"
              setTextColor(tertiary)
              textSize = 11.5f
              setPadding(dp(2f), dp(2f), dp(2f), dp(6f))
            })
            installedPins.forEachIndexed { idx, pin ->
              listCol.addView(
                makeActionRow(
                  label = "▶ ${pin.title}",
                  subtitle = "Launch in Floating Window • Long-press to remove",
                  accent = tertiary,
                ) {
                  closeWindow(id)
                  openPin(pin, offsetIndex = idx + 1)
                }.apply {
                  setOnLongClickListener {
                    CosmicAppRuntime.removePinnedWindow(context, pin.id)
                    renderTabContent()
                    true
                  }
                },
              )
            }
          }

          listCol.addView(TextView(context).apply {
            text = "All Installed Apps (Tap to Add & Launch)"
            setTextColor(primary)
            textSize = 11.5f
            setPadding(dp(2f), dp(6f), dp(2f), dp(4f))
          })

          val searchInput = EditText(context).apply {
            hint = "Search installed app (e.g. Free Fire)..."
            setText(appSearchQuery)
            setTextColor(textColor)
            setHintTextColor(Color.GRAY)
            textSize = 12.5f
            isSingleLine = true
            setSelection(text.length)
            addTextChangedListener(object : TextWatcher {
              override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
              override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
              override fun afterTextChanged(s: Editable?) {
                appSearchQuery = s?.toString().orEmpty()
                // Update list rows below search box safely
                val startIdx = listCol.indexOfChild(this@apply) + 1
                if (listCol.childCount > startIdx) {
                  listCol.removeViews(startIdx, listCol.childCount - startIdx)
                }
                val filtered = allInstalledApps.filter {
                  appSearchQuery.isBlank() || it.label.contains(appSearchQuery, ignoreCase = true)
                }.take(25)
                filtered.forEach { app ->
                  listCol.addView(
                    makeActionRow(
                      label = "+ ${app.label}",
                      subtitle = app.packageName,
                      accent = primary,
                    ) {
                      val pin = FloatingWindowPin(
                        id = "pin_app_${app.packageName}",
                        title = app.label,
                        kind = FloatingWindowKind.INSTALLED_APP,
                        packageName = app.packageName,
                      )
                      CosmicAppRuntime.addPinnedWindow(context, pin)
                      closeWindow(id)
                      openPin(pin, offsetIndex = 1)
                    },
                  )
                }
              }
            })
          }
          listCol.addView(searchInput)

          allInstalledApps.filter {
            appSearchQuery.isBlank() || it.label.contains(appSearchQuery, ignoreCase = true)
          }.take(25).forEach { app ->
            listCol.addView(
              makeActionRow(
                label = "+ ${app.label}",
                subtitle = app.packageName,
                accent = primary,
              ) {
                val pin = FloatingWindowPin(
                  id = "pin_app_${app.packageName}",
                  title = app.label,
                  kind = FloatingWindowKind.INSTALLED_APP,
                  packageName = app.packageName,
                )
                CosmicAppRuntime.addPinnedWindow(context, pin)
                closeWindow(id)
                openPin(pin, offsetIndex = 1)
              },
            )
          }
        } else {
          // 2. URL & Tool Windows
          val urlPins = pins.filter { it.kind != FloatingWindowKind.INSTALLED_APP }
          urlPins.forEachIndexed { idx, pin ->
            val sub = when (pin.kind) {
              FloatingWindowKind.BUILTIN_BROWSER, FloatingWindowKind.WEB_APP -> pin.url
              FloatingWindowKind.BUILTIN_CALCULATOR -> "Resizable Calculator"
              FloatingWindowKind.BUILTIN_NOTES -> "Resizable Notes"
              else -> ""
            }
            listCol.addView(
              makeActionRow(
                label = "❐ ${pin.title}",
                subtitle = sub,
                accent = primary,
              ) {
                closeWindow(id)
                openPin(pin, offsetIndex = idx + 1)
              },
            )
          }
          listCol.addView(
            makeActionRow(
              label = "🔔 Notifications & Quick Reply (${NotificationReaderBridge.notifications.value.size})",
              subtitle = "Read unread notifications & send smart replies",
              accent = tertiary,
            ) {
              closeWindow(id)
              openNotificationsWindow(offsetIndex = 2)
            },
          )
          listCol.addView(
            makeActionRow(
              label = "🔔 Notifications & Quick Reply (${NotificationReaderBridge.notifications.value.size})",
              subtitle = "Read unread notifications & send smart replies",
              accent = tertiary,
            ) {
              closeWindow(id)
              openNotificationsWindow(offsetIndex = 2)
            },
          )
          listCol.addView(
            makeActionRow(
              label = "+ Add Custom URL Window in Settings",
              subtitle = "Open Settings -> Windows URL Picker",
              accent = secondary,
            ) {
              closeWindow(id)
              onOpenAppWindowPicker()
            },
          )
        }
      }

      tabAppsBtn.setOnClickListener {
        selectedTab = 0
        renderTabContent()
      }
      tabUrlBtn.setOnClickListener {
        selectedTab = 1
        renderTabContent()
      }

      renderTabContent()
      root.addView(tabBar)
      root.addView(scroll)
      container.addView(root)
    }
  }

  fun openPin(pin: FloatingWindowPin, offsetIndex: Int = 1) {
    when (pin.kind) {
      FloatingWindowKind.BUILTIN_BROWSER,
      FloatingWindowKind.WEB_APP -> openBrowserWindow(
        id = "win_${pin.id}",
        title = pin.title,
        initialUrl = pin.url.ifBlank { "https://www.google.com" },
        offsetIndex = offsetIndex,
      )
      FloatingWindowKind.BUILTIN_CALCULATOR -> openCalculatorWindow(offsetIndex)
      FloatingWindowKind.BUILTIN_NOTES -> openNotesWindow(offsetIndex)
      FloatingWindowKind.INSTALLED_APP -> {
        val (w, h) = displayBounds()
        val rect = Rect(dp(24f), dp(90f), (w * 0.86f).toInt(), (h * 0.68f).toInt())
        CosmicAppRuntime.launchAppInFloatingBounds(context, pin.packageName, rect)
      }
    }
  }

  private fun openNotificationsWindow(offsetIndex: Int = 2) {
    val id = "win_cosmic_notifications"
    closeWindow(id)

    createFloatingWindow(
      id = id,
      title = "Notifications & Reply",
      initialWidthDp = 315f,
      initialHeightDp = 410f,
      offsetIndex = offsetIndex,
      allowKeyboardFocus = true,
    ) { container, _ ->
      val textColor = OverlayStateBridge.textColor()
      val primary = OverlayStateBridge.primaryColor()
      val tertiary = OverlayStateBridge.tertiaryColor()
      val surface = OverlayStateBridge.surfaceColor()

      val scroll = ScrollView(context)
      val listCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10f), dp(8f), dp(10f), dp(10f))
      }
      scroll.addView(listCol)

      val items = NotificationReaderBridge.notifications.value
      if (items.isEmpty()) {
        listCol.addView(TextView(context).apply {
          text = if (NotificationReaderBridge.isListenerEnabledInSystem(context)) {
            "No unread app notifications right now."
          } else {
            "Enable 'COSMIC Notification Reader' in Settings -> Permissions to view & quick-reply to notifications."
          }
          setTextColor(textColor)
          textSize = 13f
          setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
        })
      } else {
        items.take(12).forEach { item ->
          val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(9f), dp(10f), dp(9f))
            background = GradientDrawable().apply {
              cornerRadius = dp(12f).toFloat()
              setColor(Color.argb(185, Color.red(surface), Color.green(surface), Color.blue(surface)))
              setStroke(dp(1f), Color.argb(120, Color.red(primary), Color.green(primary), Color.blue(primary)))
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(8f)
            layoutParams = lp
          }
          card.addView(TextView(context).apply {
            text = "${item.appName} • ${item.sender}"
            setTextColor(primary)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
          })
          card.addView(TextView(context).apply {
            text = item.message
            setTextColor(textColor)
            textSize = 12.5f
          })
          if (item.canDirectReply) {
            val statusLbl = TextView(context).apply {
              text = ""
              setTextColor(tertiary)
              textSize = 11f
            }
            val chipsRow = LinearLayout(context).apply {
              orientation = LinearLayout.HORIZONTAL
              setPadding(0, dp(6f), 0, dp(4f))
            }
            NotificationReaderBridge.suggestOfflineReplies(item).forEach { suggestion ->
              chipsRow.addView(TextView(context).apply {
                text = suggestion
                setTextColor(Color.WHITE)
                textSize = 11f
                setPadding(dp(8f), dp(5f), dp(8f), dp(5f))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = dp(5f)
                layoutParams = lp
                background = GradientDrawable().apply {
                  cornerRadius = dp(8f).toFloat()
                  setColor(Color.argb(165, Color.red(primary), Color.green(primary), Color.blue(primary)))
                }
                setOnClickListener {
                  val res = NotificationReaderBridge.sendQuickReply(context, item.key, suggestion)
                  statusLbl.text = res.getOrElse { it.message ?: "Reply failed" }
                }
              })
            }
            card.addView(chipsRow)
            card.addView(statusLbl)
          }
          listCol.addView(card)
        }
      }
      container.addView(scroll)
    }
  }

  private fun openNotificationsWindow(offsetIndex: Int = 2) {
    val id = "win_cosmic_notifications"
    closeWindow(id)

    createFloatingWindow(
      id = id,
      title = "Notifications & Reply",
      initialWidthDp = 315f,
      initialHeightDp = 410f,
      offsetIndex = offsetIndex,
      allowKeyboardFocus = true,
    ) { container, _ ->
      val textColor = OverlayStateBridge.textColor()
      val primary = OverlayStateBridge.primaryColor()
      val tertiary = OverlayStateBridge.tertiaryColor()
      val surface = OverlayStateBridge.surfaceColor()

      val scroll = ScrollView(context)
      val listCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10f), dp(8f), dp(10f), dp(10f))
      }
      scroll.addView(listCol)

      val items = NotificationReaderBridge.notifications.value
      if (items.isEmpty()) {
        listCol.addView(TextView(context).apply {
          text = if (NotificationReaderBridge.isListenerEnabledInSystem(context)) {
            "No unread app notifications right now."
          } else {
            "Enable 'COSMIC Notification Reader' in Settings -> Permissions to view & quick-reply to notifications."
          }
          setTextColor(textColor)
          textSize = 13f
          setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
        })
      } else {
        items.take(12).forEach { item ->
          val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(9f), dp(10f), dp(9f))
            background = GradientDrawable().apply {
              cornerRadius = dp(12f).toFloat()
              setColor(Color.argb(185, Color.red(surface), Color.green(surface), Color.blue(surface)))
              setStroke(dp(1f), Color.argb(120, Color.red(primary), Color.green(primary), Color.blue(primary)))
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(8f)
            layoutParams = lp
          }
          card.addView(TextView(context).apply {
            text = "${item.appName} • ${item.sender}"
            setTextColor(primary)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
          })
          card.addView(TextView(context).apply {
            text = item.message
            setTextColor(textColor)
            textSize = 12.5f
          })
          if (item.canDirectReply) {
            val statusLbl = TextView(context).apply {
              text = ""
              setTextColor(tertiary)
              textSize = 11f
            }
            val chipsRow = LinearLayout(context).apply {
              orientation = LinearLayout.HORIZONTAL
              setPadding(0, dp(6f), 0, dp(4f))
            }
            NotificationReaderBridge.suggestOfflineReplies(item).forEach { suggestion ->
              chipsRow.addView(TextView(context).apply {
                text = suggestion
                setTextColor(Color.WHITE)
                textSize = 11f
                setPadding(dp(8f), dp(5f), dp(8f), dp(5f))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = dp(5f)
                layoutParams = lp
                background = GradientDrawable().apply {
                  cornerRadius = dp(8f).toFloat()
                  setColor(Color.argb(165, Color.red(primary), Color.green(primary), Color.blue(primary)))
                }
                setOnClickListener {
                  val res = NotificationReaderBridge.sendQuickReply(context, item.key, suggestion)
                  statusLbl.text = res.getOrElse { it.message ?: "Reply failed" }
                }
              })
            }
            card.addView(chipsRow)
            card.addView(statusLbl)
          }
          listCol.addView(card)
        }
      }
      container.addView(scroll)
    }
  }

  private fun openBrowserWindow(
    id: String,
    title: String,
    initialUrl: String,
    offsetIndex: Int,
  ) {
    if (bringToFront(id)) return

    createFloatingWindow(
      id = id,
      title = title,
      initialWidthDp = 320f,
      initialHeightDp = 410f,
      offsetIndex = offsetIndex,
      allowKeyboardFocus = true,
    ) { container, headerTitle ->
      val textColor = OverlayStateBridge.textColor()
      val primary = OverlayStateBridge.primaryColor()
      val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
      }
      val navBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
      }
      val urlField = EditText(context).apply {
        setText(initialUrl)
        setTextColor(textColor)
        setHintTextColor(Color.GRAY)
        textSize = 12f
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_GO
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
      }
      lateinit var webView: WebView
      val backBtn = TextView(context).apply {
        text = "◀"
        textSize = 14f
        setTextColor(primary)
        setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        setOnClickListener { if (webView.canGoBack()) webView.goBack() }
      }
      val goBtn = TextView(context).apply {
        text = "Go"
        textSize = 12.5f
        setTextColor(primary)
        setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        setOnClickListener {
          val u = urlField.text.toString().trim()
          val resolved = if (u.startsWith("http://") || u.startsWith("https://")) u else "https://$u"
          webView.loadUrl(resolved)
        }
      }

      webView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        webViewClient = object : WebViewClient() {
          override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (!url.isNullOrBlank()) urlField.setText(url)
            val pageTitle = view?.title?.trim()
            if (!pageTitle.isNullOrBlank()) headerTitle.text = pageTitle.take(22)
          }
        }
        loadUrl(initialUrl)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
      }

      urlField.setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_GO) {
          goBtn.performClick()
          true
        } else false
      }

      navBar.addView(backBtn)
      navBar.addView(urlField)
      navBar.addView(goBtn)
      root.addView(navBar)
      root.addView(webView)
      container.addView(root)
    }
  }

  private fun openNotesWindow(offsetIndex: Int) {
    val id = "win_cosmic_notes"
    if (bringToFront(id)) return

    createFloatingWindow(
      id = id,
      title = "Quick Notes",
      initialWidthDp = 285f,
      initialHeightDp = 300f,
      offsetIndex = offsetIndex,
      allowKeyboardFocus = true,
    ) { container, _ ->
      val textColor = OverlayStateBridge.textColor()
      val edit = EditText(context).apply {
        hint = "Write quick floating notes (auto-saved)..."
        setHintTextColor(Color.GRAY)
        setTextColor(textColor)
        textSize = 13.5f
        gravity = Gravity.TOP or Gravity.START
        setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        setBackgroundColor(Color.TRANSPARENT)
        setText(CosmicAppRuntime.getNotesDraft(context))
        addTextChangedListener(object : TextWatcher {
          override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
          override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
          override fun afterTextChanged(s: Editable?) {
            CosmicAppRuntime.saveNotesDraft(context, s?.toString().orEmpty())
          }
        })
      }
      container.addView(edit)
    }
  }

  private fun openCalculatorWindow(offsetIndex: Int) {
    val id = "win_cosmic_calc"
    if (bringToFront(id)) return

    createFloatingWindow(
      id = id,
      title = "Calculator",
      initialWidthDp = 260f,
      initialHeightDp = 330f,
      offsetIndex = offsetIndex,
      allowKeyboardFocus = false,
    ) { container, _ ->
      val textColor = OverlayStateBridge.textColor()
      val primary = OverlayStateBridge.primaryColor()
      var expr = ""

      val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(10f), dp(8f), dp(10f), dp(10f))
      }
      val display = TextView(context).apply {
        text = "0"
        setTextColor(textColor)
        textSize = 22f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setPadding(dp(10f), dp(12f), dp(10f), dp(12f))
        setBackgroundColor(Color.argb(90, 0, 0, 0))
      }
      root.addView(display)

      val rows = listOf(
        listOf("C", "(", ")", "/"),
        listOf("7", "8", "9", "*"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "⌫", "="),
      )

      rows.forEach { row ->
        val rowView = LinearLayout(context).apply {
          orientation = LinearLayout.HORIZONTAL
          layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        row.forEach { key ->
          val btn = TextView(context).apply {
            text = key
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(if (key in listOf("=", "+", "-", "*", "/")) primary else textColor)
            typeface = Typeface.DEFAULT_BOLD
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            lp.setMargins(dp(3f), dp(3f), dp(3f), dp(3f))
            layoutParams = lp
            background = GradientDrawable().apply {
              cornerRadius = dp(8f).toFloat()
              setColor(Color.argb(120, 255, 255, 255).let {
                if (key == "=") Color.argb(65, Color.red(primary), Color.green(primary), Color.blue(primary))
                else Color.argb(35, 255, 255, 255)
              })
            }
            setOnClickListener {
              when (key) {
                "C" -> {
                  expr = ""
                  display.text = "0"
                }
                "⌫" -> {
                  expr = expr.dropLast(1)
                  display.text = expr.ifBlank { "0" }
                }
                "=" -> {
                  val res = evaluateSimpleMath(expr)
                  expr = res
                  display.text = res
                }
                else -> {
                  expr += key
                  display.text = expr
                }
              }
            }
          }
          rowView.addView(btn)
        }
        root.addView(rowView)
      }
      container.addView(root)
    }
  }

  private fun evaluateSimpleMath(raw: String): String = runCatching {
    val clean = raw.replace(" ", "")
    if (clean.isBlank()) return "0"
    val parser = object {
      var idx = 0
      fun parseExpr(): Double {
        var v = parseTerm()
        while (idx < clean.length) {
          when (clean[idx]) {
            '+' -> { idx++; v += parseTerm() }
            '-' -> { idx++; v -= parseTerm() }
            else -> break
          }
        }
        return v
      }
      fun parseTerm(): Double {
        var v = parseFactor()
        while (idx < clean.length) {
          when (clean[idx]) {
            '*' -> { idx++; v *= parseFactor() }
            '/' -> { idx++; v /= parseFactor() }
            else -> break
          }
        }
        return v
      }
      fun parseFactor(): Double {
        if (idx < clean.length && clean[idx] == '(') {
          idx++
          val v = parseExpr()
          if (idx < clean.length && clean[idx] == ')') idx++
          return v
        }
        val start = idx
        if (idx < clean.length && (clean[idx] == '-' || clean[idx] == '+')) idx++
        while (idx < clean.length && (clean[idx].isDigit() || clean[idx] == '.')) idx++
        return clean.substring(start, idx).toDouble()
      }
    }
    val value = parser.parseExpr()
    if (value % 1.0 == 0.0) value.toLong().toString() else String.format(java.util.Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
  }.getOrDefault("Error")

  private fun bringToFront(id: String): Boolean {
    val existing = activeWindows[id] ?: return false
    if (existing.minimized) {
      existing.minimized = false
      existing.bodyContainer.visibility = View.VISIBLE
      existing.resizeHandle.visibility = View.VISIBLE
      existing.layoutParams.width = existing.savedWidth
      existing.layoutParams.height = existing.savedHeight
      runCatching { windowManager.updateViewLayout(existing.rootView, existing.layoutParams) }
    }
    return true
  }

  private fun createFloatingWindow(
    id: String,
    title: String,
    initialWidthDp: Float,
    initialHeightDp: Float,
    offsetIndex: Int,
    allowKeyboardFocus: Boolean,
    onDestroy: (() -> Unit)? = null,
    buildContent: (FrameLayout, TextView) -> Unit,
  ) {
    val (screenW, screenH) = displayBounds()
    val initW = dp(initialWidthDp).coerceIn(dp(220f), (screenW * 0.94f).toInt())
    val initH = dp(initialHeightDp).coerceIn(dp(200f), (screenH * 0.84f).toInt())

    val flags = if (allowKeyboardFocus) {
      WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    } else {
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
    }

    val params = WindowManager.LayoutParams(
      initW,
      initH,
      overlayWindowType(),
      flags,
      PixelFormat.TRANSLUCENT,
    ).apply {
      gravity = Gravity.TOP or Gravity.START
      x = ((screenW - initW) / 2 + offsetIndex * dp(12f)).coerceIn(dp(8f), (screenW - initW - dp(8f)).coerceAtLeast(dp(8f)))
      y = (dp(76f) + offsetIndex * dp(18f)).coerceIn(dp(28f), (screenH - initH - dp(28f)).coerceAtLeast(dp(28f)))
    }

    val primary = OverlayStateBridge.primaryColor()
    val surface = OverlayStateBridge.surfaceColor()
    val textColor = OverlayStateBridge.textColor()

    val rootFrame = FrameLayout(context).apply {
      background = GradientDrawable().apply {
        cornerRadius = dp(16f).toFloat()
        setColor(Color.argb(242, Color.red(surface), Color.green(surface), Color.blue(surface)))
        setStroke(dp(1.5f), Color.argb(210, Color.red(primary), Color.green(primary), Color.blue(primary)))
      }
      elevation = dp(14f).toFloat()
    }

    val mainCol = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
      )
    }

    val titleBar = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12f), dp(8f), dp(8f), dp(8f))
      setBackgroundColor(Color.argb(65, Color.red(primary), Color.green(primary), Color.blue(primary)))
    }

    val titleText = TextView(context).apply {
      text = title
      setTextColor(textColor)
      textSize = 13.5f
      typeface = Typeface.DEFAULT_BOLD
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    val sizePill = TextView(context).apply {
      visibility = View.GONE
      setTextColor(Color.WHITE)
      textSize = 10.5f
      setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
      background = GradientDrawable().apply {
        cornerRadius = dp(6f).toFloat()
        setColor(Color.argb(190, 0, 0, 0))
      }
    }

    fun makeWinBtn(symbol: String, color: Int, onTap: () -> Unit): TextView = TextView(context).apply {
      text = symbol
      setTextColor(color)
      textSize = 14f
      typeface = Typeface.DEFAULT_BOLD
      gravity = Gravity.CENTER
      setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
      setOnClickListener { onTap() }
    }

    val bodyContainer = FrameLayout(context).apply {
      layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
    }

    val resizeHandle = TextView(context).apply {
      text = "◢"
      textSize = 15f
      setTextColor(primary)
      gravity = Gravity.CENTER
      setPadding(dp(10f), dp(6f), dp(8f), dp(6f))
      layoutParams = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.WRAP_CONTENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        Gravity.BOTTOM or Gravity.END,
      )
    }

    val managed = ManagedWindow(
      id = id,
      rootView = rootFrame,
      layoutParams = params,
      bodyContainer = bodyContainer,
      resizeHandle = resizeHandle,
      savedWidth = initW,
      savedHeight = initH,
      onDestroy = onDestroy,
    )

    val minBtn = makeWinBtn("—", textColor) {
      managed.minimized = !managed.minimized
      if (managed.minimized) {
        managed.savedWidth = params.width
        managed.savedHeight = params.height
        bodyContainer.visibility = View.GONE
        resizeHandle.visibility = View.GONE
        params.width = dp(185f)
        params.height = dp(44f)
      } else {
        bodyContainer.visibility = View.VISIBLE
        resizeHandle.visibility = View.VISIBLE
        params.width = managed.savedWidth
        params.height = managed.savedHeight
      }
      runCatching { windowManager.updateViewLayout(rootFrame, params) }
    }

    val maxBtn = makeWinBtn("⛶", textColor) {
      val (curW, curH) = displayBounds()
      if (managed.minimized) minBtn.performClick()
      if (!managed.maximized) {
        managed.preMaxRect = Rect(params.x, params.y, params.x + params.width, params.y + params.height)
        params.x = dp(8f)
        params.y = dp(44f)
        params.width = curW - dp(16f)
        params.height = (curH * 0.80f).toInt()
        managed.maximized = true
      } else {
        val prev = managed.preMaxRect
        if (prev != null) {
          params.x = prev.left
          params.y = prev.top
          params.width = prev.width()
          params.height = prev.height()
        }
        managed.maximized = false
      }
      managed.savedWidth = params.width
      managed.savedHeight = params.height
      runCatching { windowManager.updateViewLayout(rootFrame, params) }
    }

    val closeBtn = makeWinBtn("✕", Color.parseColor("#FB7185")) {
      closeWindow(id)
    }

    // Accurate drag handler on header
    var dragStartRawX = 0f
    var dragStartRawY = 0f
    var dragStartWinX = 0
    var dragStartWinY = 0
    titleBar.setOnTouchListener { _, ev ->
      when (ev.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          dragStartRawX = ev.rawX
          dragStartRawY = ev.rawY
          dragStartWinX = params.x
          dragStartWinY = params.y
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val (curW, curH) = displayBounds()
          val nx = (dragStartWinX + (ev.rawX - dragStartRawX).toInt())
            .coerceIn(0, (curW - params.width).coerceAtLeast(0))
          val ny = (dragStartWinY + (ev.rawY - dragStartRawY).toInt())
            .coerceIn(dp(20f), (curH - params.height).coerceAtLeast(dp(20f)))
          params.x = nx
          params.y = ny
          runCatching { windowManager.updateViewLayout(rootFrame, params) }
          true
        }
        else -> false
      }
    }

    // Accurate bottom-right corner resize handler with live dimension pill
    var resStartRawX = 0f
    var resStartRawY = 0f
    var resStartW = 0
    var resStartH = 0
    resizeHandle.setOnTouchListener { _, ev ->
      when (ev.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          resStartRawX = ev.rawX
          resStartRawY = ev.rawY
          resStartW = params.width
          resStartH = params.height
          sizePill.visibility = View.VISIBLE
          sizePill.text = "${params.width}×${params.height}"
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val (curW, curH) = displayBounds()
          val minW = dp(210f)
          val minH = dp(180f)
          val maxW = (curW - params.x - dp(6f)).coerceAtLeast(minW)
          val maxH = (curH - params.y - dp(12f)).coerceAtLeast(minH)
          params.width = (resStartW + (ev.rawX - resStartRawX).toInt()).coerceIn(minW, maxW)
          params.height = (resStartH + (ev.rawY - resStartRawY).toInt()).coerceIn(minH, maxH)
          managed.savedWidth = params.width
          managed.savedHeight = params.height
          managed.maximized = false
          sizePill.text = "${params.width}×${params.height}"
          runCatching { windowManager.updateViewLayout(rootFrame, params) }
          true
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
          sizePill.visibility = View.GONE
          true
        }
        else -> false
      }
    }

    titleBar.addView(titleText)
    titleBar.addView(sizePill)
    titleBar.addView(minBtn)
    titleBar.addView(maxBtn)
    titleBar.addView(closeBtn)
    mainCol.addView(titleBar)
    mainCol.addView(bodyContainer)
    rootFrame.addView(mainCol)
    rootFrame.addView(resizeHandle)

    buildContent(bodyContainer, titleText)

    activeWindows[id] = managed
    runCatching { windowManager.addView(rootFrame, params) }
  }
}
