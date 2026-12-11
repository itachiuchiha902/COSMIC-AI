package com.example.services

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.data.model.ProviderConfig
import kotlinx.coroutines.delay
import org.json.JSONObject

class AutonomousDeviceAgent(
  private val context: Context,
  private val aiClient: AiProviderClient,
) {
  suspend fun captureScreenContext(includeScreenshot: Boolean = true): Pair<ScreenSnapshot?, String?> {
    val snap = AccessibilityBridge.getBestScreenSnapshot(preferExternal = true)
    val shot = if (includeScreenshot && AccessibilityBridge.connected.value) {
      AccessibilityBridge.takeScreenCaptureBase64()
    } else null
    return snap to shot
  }

  suspend fun readCurrentScreen(
    provider: ProviderConfig,
    agentName: String = "Legend",
    userQuestion: String = "",
  ): String {
    if (!AccessibilityBridge.connected.value) {
      val sysEnabled = AccessibilityBridge.isAccessibilityEnabledInSystem(context)
      return if (sysEnabled) {
        "LEGEND Accessibility is enabled in system settings, but Android has not bound the service yet. Toggle LEGEND OFF and back ON in Android Accessibility Settings to reconnect."
      } else {
        "Enable Accessibility permission in Settings -> Permissions (Full Phone Control & Screen Reader -> LEGEND) so all agents and providers can read everything on your screen."
      }
    }

    val (snap, screenshotBase64) = captureScreenContext(includeScreenshot = true)
    if (snap == null && screenshotBase64 == null) {
      return "Could not capture the current window yet. Switch to any app screen and try again."
    }

    val sysPrompt = buildString {
      appendLine("You are $agentName inside LEGEND acting as a high-level Android Screen Reader.")
      appendLine("You have the complete structured Accessibility UI tree (and live screenshot when available).")
      appendLine("Clearly explain EVERYTHING visible on the user's phone screen right now:")
      appendLine("1. Current App & Screen Purpose")
      appendLine("2. Key Content / Messages / Media / Controls visible")
      appendLine("3. Actionable Buttons / Inputs / Switches the user can tap or interact with")
      append("Always reply in the SAME language and script as the user's request (support English, Hinglish, Hindi, Urdu, Arabic, Spanish, French, Chinese, Japanese, Bengali, Tamil, or any language the user used).")
    }

    val promptBody = buildString {
      if (userQuestion.isNotBlank()) {
        appendLine("User question about screen: $userQuestion")
        appendLine()
      }
      if (snap != null) {
        appendLine(snap.promptSummary)
      } else {
        appendLine("UI tree unavailable; analyze attached live screen screenshot.")
      }
    }

    if (!OfflineAssistantEngine.isOnlineActive(context) || !aiClient.hasSavedKey(provider.id)) {
      return buildLocalScreenBreakdown(snap, userQuestion)
    }

    val res = aiClient.completeWithVision(
      provider = provider,
      systemPrompt = sysPrompt,
      userPrompt = promptBody,
      imageBase64 = screenshotBase64,
    )

    return res.getOrElse {
      buildLocalScreenBreakdown(snap, userQuestion)
    }
  }

  private fun buildLocalScreenBreakdown(snap: ScreenSnapshot?, userQuestion: String = ""): String {
    if (snap == null) return "Accessibility connected, but current screen returned no elements."
    val qTokens = userQuestion.lowercase()
      .split(Regex("\\s+"))
      .filter { it.length >= 3 && it !in setOf("read", "screen", "what", "kya", "hai", "batao", "show", "the") }
    val matchingNodes = if (qTokens.isNotEmpty()) {
      snap.nodes.filter { n ->
        val txt = "${n.text} ${n.contentDesc} ${n.hintText}".lowercase()
        qTokens.any { tok -> txt.contains(tok) }
      }
    } else emptyList()

    return buildString {
      appendLine("Screen Reader Summary (${snap.packageName.ifBlank { "unknown" }})")
      appendLine("Windows scanned: ${snap.windowCount} • Elements: ${snap.nodes.size}")
      if (matchingNodes.isNotEmpty()) {
        appendLine()
        appendLine("Matching Your Query:")
        matchingNodes.take(8).forEach { n ->
          val label = n.text.ifBlank { n.contentDesc }.ifBlank { n.hintText }
          if (label.isNotBlank()) appendLine("• [${n.index}] $label")
        }
      }
      val texts = snap.nodes.mapNotNull { n ->
        val label = n.text.ifBlank { n.contentDesc }.ifBlank { n.hintText }.ifBlank { n.viewId }
        if (label.isBlank()) null else Triple(n, label, buildList {
          if (n.clickable) add("Tap")
          if (n.editable) add("Input")
          if (n.scrollable) add("Scroll")
          if (n.checked != null) add(if (n.checked) "ON" else "OFF")
        }.joinToString("/"))
      }
      appendLine()
      texts.take(28).forEach { (n, label, tag) ->
        appendLine("• [${n.index}] $label ${if (tag.isNotBlank()) "($tag)" else ""}")
      }
    }.trim()
  }

  suspend fun runGoalLoop(
    goal: String,
    provider: ProviderConfig,
    maxSteps: Int = 22,
    isSingleStepCommand: Boolean = false,
    agentName: String = "Legend",
    onProgress: suspend (String) -> Unit = {},
  ): String {
    AccessibilityBridge.resetStopFlag()
    val history = mutableListOf<String>()

    // Strict Safety Confirm ONLY for Payment, Device Settings Change, or Download/Delete
    val goalSensitiveCategory = SensitiveActionGuard.classify(goal)
    if (goalSensitiveCategory != null) {
      onProgress("Waiting confirmation: ${goalSensitiveCategory.title}")
      val approved = SensitiveActionGuard.requestConfirmation(
        category = goalSensitiveCategory,
        summary = "Task: $goal",
      )
      if (!approved) {
        return "Cancelled by user (${goalSensitiveCategory.title})."
      }
    }

    if (!AccessibilityBridge.connected.value) {
      val lower = goal.lowercase()
      if (lower.contains("call ")) {
        val afterCall = goal.substringAfter("call ", "").substringAfter("ko ", "").trim()
        return CallAssistantManager.placeCall(context, afterCall, talkOnCall = lower.contains("talk") || lower.contains("baat"))
      }
      val sysEnabled = AccessibilityBridge.isAccessibilityEnabledInSystem(context)
      return if (sysEnabled) {
        "LEGEND Accessibility is enabled in Settings, but Android paused service binding. Toggle LEGEND off and on in Accessibility Settings to resume full phone control."
      } else {
        "Full phone control requires Accessibility permission. Enable LEGEND in Settings -> Permissions, then try again!"
      }
    }

    onProgress("Reading screen for: $goal")

    var lastSignature = ""
    var repeatCount = 0

    for (step in 1..maxSteps) {
      if (AccessibilityBridge.isStopRequested()) {
        return "Task stopped by user after ${step - 1} step(s)."
      }

      // Capture BOTH Accessibility UI Tree + live Screen Screenshot (with external app preference)
      val (snap, screenshotBase64) = captureScreenContext(includeScreenshot = true)
      val screenText = snap?.promptSummary ?: "(Unable to read window; transitioning or system home)"
      val recentGlobalSteps = recentStepMemory(maxAgeMs = 240_000L)

      val systemPrompt = """
        You are $agentName inside LEGEND — an autonomous, high-level Android Phone Controller.
        You can SEE the current phone screen via BOTH the structured Accessibility UI nodes AND the attached screenshot.
        ${if (isSingleStepCommand) "MODE: SINGLE-STEP DIRECT COMMAND. Fulfill the user's immediate request cleanly in 1-3 actions on the current screen, verify it happened, and return DONE." else "MODE: MULTI-STEP AUTONOMOUS GOAL. Execute every step needed across apps until the full goal is completed."}

        Respond with ONLY ONE valid JSON object (no markdown fences) choosing one action:
        {"action":"OPEN_APP","app":"Instagram","reason":"Open Instagram app"}
        {"action":"TAP_NODE","index":12,"reason":"Tap Messages / DM button"}
        {"action":"TAP_TEXT","text":"Messages","reason":"Tap button matching text or contentDesc"}
        {"action":"TAP_COORDS","xPercent":91.5,"yPercent":8.0,"reason":"Tap visual icon at 91.5% width, 8% height when node text is missing"}
        {"action":"TYPE","index":15,"query":"Message","text":"Hey bro, kaise ho?","sendAfter":true,"reason":"Type reply and send"}
        {"action":"SCROLL_DOWN","reason":"Scroll down to see more chats/posts"}
        {"action":"SCROLL_UP","reason":"Scroll up"}
        {"action":"SWIPE_LEFT","reason":"Swipe left (e.g. open Instagram camera/switch tab)"}
        {"action":"SWIPE_RIGHT","reason":"Swipe right (e.g. open chat list / next page)"}
        {"action":"BACK","reason":"Navigate back"}
        {"action":"HOME","reason":"Go to Home screen"}
        {"action":"NOTIFICATIONS","reason":"Open notification shade"}
        {"action":"WAIT","ms":1200,"reason":"Wait for loading"}
        {"action":"CALL_PHONE","target":"Rahul","talkOnCall":true,"instruction":"Tell Rahul meeting is at 6pm","reason":"Call friend"}
        {"action":"DONE","summary":"Short clear confirmation in the SAME language as the user's request."}
        {"action":"FAIL","summary":"Explain clearly why the step could not proceed, in the SAME language as the user."}

        RULES:
        - Check `UI Elements` first: use exact `[index]` in TAP_NODE or exact label/desc in TAP_TEXT.
        - If an icon (like Instagram DM paper-plane top-right, heart, or send arrow) is visible on the screenshot without clear text, use TAP_COORDS with `xPercent` (0-100) and `yPercent` (0-100).
        - If user says "reply according to their message" / "read reply and answer" (in any language): read the friend's incoming messages visible on screen, craft a natural matching reply in that same language/style inside `"text"` of TYPE, and set `"sendAfter":true` if user asked to send (or `false` if user only said type).
        - If the previous step just succeeded and achieved a single-step goal, return DONE right away.
        - NEVER repeat the exact same failing action more than twice; scroll or try TAP_COORDS / TAP_TEXT instead.
      """.trimIndent()

      val userPrompt = buildString {
        appendLine("User Request ($agentName): $goal")
        appendLine("Step: $step / $maxSteps | Active Package: ${snap?.packageName?.ifBlank { "unknown" } ?: "unknown"}")
        if (recentGlobalSteps.isNotEmpty() && step == 1) {
          appendLine("Recent actions just performed by user:")
          recentGlobalSteps.forEach { appendLine("- $it") }
        }
        if (history.isNotEmpty()) {
          appendLine("Current loop actions:")
          history.takeLast(8).forEach { appendLine("- $it") }
        }
        appendLine()
        appendLine("Live Phone Screen Context:")
        appendLine(screenText)
      }

      val canUseCloudVision = OfflineAssistantEngine.isOnlineActive(context) && aiClient.hasSavedKey(provider.id)
      val raw = if (!canUseCloudVision) {
        null
      } else {
        aiClient.completeWithVision(
          provider = provider,
          systemPrompt = systemPrompt,
          userPrompt = userPrompt,
          imageBase64 = screenshotBase64,
        ).getOrNull()
      }

      if (raw == null) {
        return runLocalMultiStepLoop(
          goal = goal,
          goalAlreadyApprovedCategory = goalSensitiveCategory,
          priorHistory = history,
          onProgress = onProgress,
        )
      }

      val cmd = parseActionJson(raw)
        ?: return if (history.isEmpty()) raw else "Completed $step step(s): $raw"

      val action = cmd.optString("action").uppercase()
      val reason = cmd.optString("reason").ifBlank { action }
      val sig = "$action:${cmd.optInt("index")}:${cmd.optString("text")}:${cmd.optString("app")}"
      repeatCount = if (sig == lastSignature) repeatCount + 1 else 1
      lastSignature = sig

      history.add("Step $step [$action]: $reason")
      recordExternalAction("$action: $reason")
      onProgress("Step $step: $reason")

      if (repeatCount >= 3 && action != "WAIT" && action != "SCROLL_DOWN") {
        history.add("Warning: '$sig' repeated 3 times with no progress. Pick a different node, TAP_COORDS, or SCROLL_DOWN.")
      }

      when (action) {
        "OPEN_APP" -> {
          val appName = cmd.optString("app")
          val launched = launchAppByName(appName)
          if (!launched) history.add("App '$appName' not found directly")
          delay(1450L)
        }
        "TAP_NODE" -> {
          val idx = cmd.optInt("index", -1)
          val targetNode = snap?.nodes?.firstOrNull { it.index == idx }
          val nodeSummary = targetNode?.let { "${it.text} ${it.contentDesc} $reason" } ?: reason
          val cat = SensitiveActionGuard.classify(nodeSummary, snap?.packageName.orEmpty())
          if (cat != null && goalSensitiveCategory == null) {
            onProgress("Confirm ${cat.title}...")
            val approved = SensitiveActionGuard.requestConfirmation(cat, "Tap: ${targetNode?.text?.ifBlank { reason } ?: reason}")
            if (!approved) return "Cancelled sensitive action (${cat.title})."
          }
          val ok = when {
            targetNode != null -> AccessibilityBridge.tapNodeInfo(targetNode)
            idx > 0 -> AccessibilityBridge.tapNodeByIndex(idx)
            else -> false
          }
          if (!ok) history.add("Tap node [$idx] failed")
          delay(950L)
        }
        "TAP_TEXT" -> {
          val txt = cmd.optString("text")
          val cat = SensitiveActionGuard.classify("$txt $reason", snap?.packageName.orEmpty())
          if (cat != null && goalSensitiveCategory == null) {
            onProgress("Confirm ${cat.title}...")
            val approved = SensitiveActionGuard.requestConfirmation(cat, "Tap \"$txt\"")
            if (!approved) return "Cancelled sensitive action (${cat.title})."
          }
          val ok = AccessibilityBridge.tapNodeContaining(txt)
          if (!ok) history.add("Tap '$txt' failed — try TAP_COORDS or SCROLL_DOWN")
          delay(950L)
        }
        "TAP_COORDS" -> {
          val xp = cmd.optDouble("xPercent", -1.0).toFloat()
          val yp = cmd.optDouble("yPercent", -1.0).toFloat()
          val cat = SensitiveActionGuard.classify(reason, snap?.packageName.orEmpty())
          if (cat != null && goalSensitiveCategory == null) {
            onProgress("Confirm ${cat.title}...")
            val approved = SensitiveActionGuard.requestConfirmation(cat, reason)
            if (!approved) return "Cancelled sensitive action (${cat.title})."
          }
          val ok = if (xp in 0f..100f && yp in 0f..100f) {
            AccessibilityBridge.tapPercentCoordinates(xp, yp, reason)
          } else false
          if (!ok) history.add("Coordinate tap ($xp%, $yp%) failed")
          delay(950L)
        }
        "TYPE" -> {
          val idx = cmd.optInt("index", -1).takeIf { it > 0 }
          val targetNode = idx?.let { id -> snap?.nodes?.firstOrNull { it.index == id } }
          val query = cmd.optString("query")
          val text = cmd.optString("text")
          val sendAfter = cmd.optBoolean("sendAfter", false)
          val ok = AccessibilityBridge.typeTextIntoTarget(
            nodeInfo = targetNode,
            query = query,
            textToType = text,
            sendAfter = sendAfter,
          )
          if (!ok) history.add("Type into '$query' failed — tap the text box first then TYPE")
          delay(900L)
        }
        "SCROLL_DOWN" -> {
          AccessibilityBridge.scrollDown()
          delay(850L)
        }
        "SCROLL_UP" -> {
          AccessibilityBridge.scrollUp()
          delay(850L)
        }
        "SWIPE_LEFT" -> {
          AccessibilityBridge.swipeHorizontal(leftToRight = false)
          delay(800L)
        }
        "SWIPE_RIGHT" -> {
          AccessibilityBridge.swipeHorizontal(leftToRight = true)
          delay(800L)
        }
        "BACK" -> {
          AccessibilityBridge.performBack()
          delay(800L)
        }
        "HOME" -> {
          AccessibilityBridge.performHome()
          delay(900L)
        }
        "NOTIFICATIONS" -> {
          AccessibilityBridge.openNotifications()
          delay(900L)
        }
        "WAIT" -> {
          val ms = cmd.optLong("ms", 1000L).coerceIn(300L, 4000L)
          delay(ms)
        }
        "CALL_PHONE" -> {
          val target = cmd.optString("target")
          val talk = cmd.optBoolean("talkOnCall", true)
          val instr = cmd.optString("instruction")
          val callMsg = CallAssistantManager.placeCall(context, target, talk, instr)
          history.add(callMsg)
          delay(1500L)
        }
        "DONE" -> {
          return cmd.optString("summary").ifBlank { "Task completed in $step step(s)." }
        }
        "FAIL" -> {
          return cmd.optString("summary").ifBlank { "Could not complete task." }
        }
        else -> {
          delay(650L)
        }
      }
    }

    return "Executed $maxSteps step(s). Last action: ${history.lastOrNull().orEmpty()}"
  }

  private suspend fun runLocalMultiStepLoop(
    goal: String,
    goalAlreadyApprovedCategory: SensitiveActionCategory?,
    priorHistory: MutableList<String>,
    onProgress: suspend (String) -> Unit,
  ): String {
    val subSteps = splitCompoundGoalSteps(goal)
    if (subSteps.isEmpty()) {
      return "Offline Phone Control: No actionable step found in \"$goal\"."
    }
    val executedLogs = mutableListOf<String>()
    val localUtilityExecutor = DeviceTaskExecutor(context)

    for ((idx, stepText) in subSteps.withIndex()) {
      if (AccessibilityBridge.isStopRequested()) {
        return "Stopped by user after $idx local step(s)."
      }
      var (snap, _) = captureScreenContext(includeScreenshot = false)
      val lower = stepText.trim().lowercase()
      onProgress("Step ${idx + 1}/${subSteps.size}: $stepText")

      val stepCategory = if (goalAlreadyApprovedCategory == null) {
        SensitiveActionGuard.classify(stepText, snap?.packageName.orEmpty())
      } else null
      if (stepCategory != null) {
        val approved = SensitiveActionGuard.requestConfirmation(stepCategory, "Confirm step: $stepText")
        if (!approved) return "Cancelled (${stepCategory.title}) at step: $stepText"
      }

      val utilRes = localUtilityExecutor.tryExecuteOfflineSystemUtility(stepText, lower)
      when {
        utilRes != null && utilRes.handled -> {
          executedLogs.add(utilRes.summary)
          delay(700L)
        }
        lower in listOf("back", "go back", "piche jao", "wapas jao") -> {
          AccessibilityBridge.performBack()
          executedLogs.add("Navigated Back")
          delay(750L)
        }
        lower in listOf("home", "go home", "home screen") -> {
          AccessibilityBridge.performHome()
          executedLogs.add("Went to Home")
          delay(850L)
        }
        lower.contains("notification") -> {
          AccessibilityBridge.openNotifications()
          executedLogs.add("Opened Notifications")
          delay(850L)
        }
        lower.contains("scroll down") || lower.contains("niche scroll") -> {
          AccessibilityBridge.scrollDown()
          executedLogs.add("Scrolled Down")
          delay(800L)
        }
        lower.contains("scroll up") || lower.contains("upar scroll") -> {
          AccessibilityBridge.scrollUp()
          executedLogs.add("Scrolled Up")
          delay(800L)
        }
        lower.contains("swipe left") -> {
          AccessibilityBridge.swipeHorizontal(leftToRight = false)
          executedLogs.add("Swiped Left")
          delay(750L)
        }
        lower.contains("swipe right") -> {
          AccessibilityBridge.swipeHorizontal(leftToRight = true)
          executedLogs.add("Swiped Right")
          delay(750L)
        }
        lower.contains("share") -> {
          val shareLog = executeLocalShareStep(lower, snap)
          executedLogs.add(shareLog)
        }
        lower.startsWith("search ") || lower.contains(" search karo") || lower.contains(" dhundho") -> {
          val query = stepText
            .replace(Regex("(?i)^(search for|search|find|dhundho)\\s+"), "")
            .replace(Regex("(?i)\\s+(search karo|karo|dhundho|on youtube|on instagram|on whatsapp)$"), "")
            .trim()
          executedLogs.add(executeLocalInAppSearch(query, snap))
        }
        lower.contains("latest video") || lower.contains("first video") || lower.contains("play video") || lower.contains("pehla video") -> {
          executedLogs.add(executeLocalPlayContent(snap))
        }
        lower.contains("profile") && (lower.contains("check") || lower.contains("open") || lower.contains("my ") || lower.contains("go")) -> {
          val profNode = findNodeWithScrollFallback(listOf("profile", "you", "account", "me"), maxScrolls = 1)
          if (profNode != null && AccessibilityBridge.tapNodeInfo(profNode)) {
            executedLogs.add("Opened Profile tab")
          } else {
            AccessibilityBridge.tapPercentCoordinates(90f, 95f, "Profile tab")
            executedLogs.add("Tapped Profile tab")
          }
          delay(1000L)
        }
        lower.contains("like") && !lower.contains("likely") -> {
          val n = findNodeWithScrollFallback(listOf("like"), maxScrolls = 1)
          if (n != null && AccessibilityBridge.tapNodeInfo(n)) executedLogs.add("Liked content")
          else executedLogs.add("Like button not visible")
          delay(700L)
        }
        lower.contains("subscribe") -> {
          val n = findNodeWithScrollFallback(listOf("subscribe"), maxScrolls = 1)
          if (n != null && AccessibilityBridge.tapNodeInfo(n)) executedLogs.add("Subscribed")
          else executedLogs.add("Subscribe button not visible")
          delay(700L)
        }
        lower.contains("follow") -> {
          val n = findNodeWithScrollFallback(listOf("follow"), maxScrolls = 1)
          if (n != null && AccessibilityBridge.tapNodeInfo(n)) executedLogs.add("Followed")
          else executedLogs.add("Follow button not visible")
          delay(700L)
        }
        lower.startsWith("call ") || lower.contains(" call ") -> {
          val target = lower.substringAfter("call ").substringBefore(" and ").trim()
          val res = CallAssistantManager.placeCall(context, target, talkOnCall = true)
          executedLogs.add(res)
          delay(1200L)
        }
        lower.contains("reply according") || lower == "reply" || lower == "jawab do" -> {
          val replyText = craftLocalContextualReply(snap)
          val typed = AccessibilityBridge.typeTextIntoTarget(null, "message", replyText, sendAfter = true)
          if (typed) {
            executedLogs.add("Replied \"$replyText\"")
          } else {
            executedLogs.add("Scanned ${snap?.packageName ?: "screen"}: no active message input box found")
          }
          delay(900L)
        }
        lower.startsWith("type ") || lower.startsWith("likho ") || lower.startsWith("send message") || lower.contains(" ko message ") -> {
          val sendAfter = lower.contains("send") || lower.contains("bhejo")
          val targetPersonMatch = Regex("(?i)(?:to|par)\\s+([a-zA-Z0-9_ ]{2,20})\\s+(?:saying|message|type|likho|:)\\s+(.+)").find(stepText)
          if (targetPersonMatch != null) {
            val person = targetPersonMatch.groupValues[1].trim()
            val msg = targetPersonMatch.groupValues[2].trim()
            val personNode = findNodeWithScrollFallback(listOf(person), maxScrolls = 2)
            if (personNode != null) {
              AccessibilityBridge.tapNodeInfo(personNode)
              delay(900L)
            }
            val ok = AccessibilityBridge.typeTextIntoTarget(null, "", msg, sendAfter = true)
            executedLogs.add(if (ok) "Messaged $person: \"$msg\"" else "Opened chat but input box not found for \"$msg\"")
            delay(900L)
          } else {
            val rawMsg = stepText
              .replace(Regex("(?i)^(type message on [^ ]+|type message|type|likho|send message)\\s+"), "")
              .replace(Regex("(?i)\\s*(and send|aur bhejo|send it)$"), "")
              .trim()
            val ok = AccessibilityBridge.typeTextIntoTarget(null, "", rawMsg, sendAfter = sendAfter)
            if (ok) {
              executedLogs.add("${if (sendAfter) "Typed & sent" else "Typed"} \"$rawMsg\"")
            } else {
              executedLogs.add("Could not find text box for \"$rawMsg\"")
            }
            delay(850L)
          }
        }
        lower.startsWith("open ") || lower.startsWith("launch ") || lower.startsWith("start ") -> {
          val target = lower
            .removePrefix("open ").removePrefix("launch ").removePrefix("start ")
            .removeSuffix(" app").trim()
          val prevPkg = snap?.packageName.orEmpty()
          if (launchAppByName(target)) {
            waitForWindowChange(prevPkg)
            executedLogs.add("Opened $target")
          } else {
            val matched = findNodeWithScrollFallback(expandQueryAliases(target), maxScrolls = 2)
            if (matched != null && AccessibilityBridge.tapNodeInfo(matched)) {
              val lbl = matched.text.ifBlank { matched.contentDesc }.ifBlank { target }
              executedLogs.add("Opened \"$lbl\" on screen")
              delay(950L)
            } else if ((target.contains("dm") || target.contains("chat")) && prevPkg.contains("instagram", true)) {
              AccessibilityBridge.tapPercentCoordinates(91f, 7.5f, "Instagram DM")
              executedLogs.add("Tapped Instagram DM corner")
              delay(1000L)
            } else {
              executedLogs.add("Could not find app or button \"$target\"")
            }
          }
        }
        else -> {
          val query = lower
            .removePrefix("tap on ").removePrefix("tap ")
            .removePrefix("click on ").removePrefix("click ")
            .removePrefix("go to ").removePrefix("go on ")
            .removeSuffix(" dabao").removeSuffix(" kholo").trim()
          val matchedNode = findNodeWithScrollFallback(expandQueryAliases(query), maxScrolls = 2)
          if (matchedNode != null && AccessibilityBridge.tapNodeInfo(matchedNode)) {
            val lbl = matchedNode.text.ifBlank { matchedNode.contentDesc }.ifBlank { query }
            executedLogs.add("Tapped \"$lbl\"")
            delay(900L)
          } else if ((query.contains("dm") || query.contains("chat")) && snap?.packageName.orEmpty().contains("instagram", true)) {
            AccessibilityBridge.tapPercentCoordinates(91f, 7.5f, "Instagram DM")
            executedLogs.add("Tapped DM corner icon")
            delay(1000L)
          } else {
            executedLogs.add("Checked screen for \"$query\" (${snap?.packageName ?: "foreground"})")
          }
        }
      }
      priorHistory.add("Step ${idx + 1}: ${executedLogs.lastOrNull().orEmpty()}")
    }
    return if (executedLogs.isNotEmpty()) {
      executedLogs.joinToString(" -> ")
    } else {
      "Local mode checked current screen and executed available steps."
    }
  }

  private suspend fun waitForWindowChange(previousPkg: String, maxWaitMs: Long = 2400L) {
    val start = System.currentTimeMillis()
    delay(650L)
    while (System.currentTimeMillis() - start < maxWaitMs) {
      val (cur, _) = captureScreenContext(includeScreenshot = false)
      if (cur != null && cur.packageName.isNotBlank() && cur.packageName != previousPkg && cur.nodes.isNotEmpty()) {
        delay(450L)
        return
      }
      delay(300L)
    }
  }

  private suspend fun findNodeWithScrollFallback(queries: List<String>, maxScrolls: Int = 2): ScreenNodeInfo? {
    for (attempt in 0..maxScrolls) {
      val (snap, _) = captureScreenContext(includeScreenshot = false)
      for (q in queries) {
        OfflineAssistantEngine.findOfflineNodeMatch(snap, q)?.let { return it }
      }
      if (attempt < maxScrolls) {
        AccessibilityBridge.scrollDown()
        delay(650L)
      }
    }
    return null
  }

  private suspend fun executeLocalInAppSearch(query: String, initialSnap: ScreenSnapshot?): String {
    if (query.isBlank()) return "Skipped empty search"
    var snap = initialSnap
    val existingEditable = snap?.nodes?.firstOrNull { it.editable }
    if (existingEditable != null) {
      AccessibilityBridge.typeTextIntoTarget(existingEditable, "", query, sendAfter = true)
      delay(1300L)
      return "Searched \"$query\""
    }
    val searchBtn = findNodeWithScrollFallback(listOf("search", "explore", "find", "khoj"), maxScrolls = 0)
    if (searchBtn != null && AccessibilityBridge.tapNodeInfo(searchBtn)) {
      delay(700L)
      val (afterTapSnap, _) = captureScreenContext(includeScreenshot = false)
      snap = afterTapSnap
    } else if (snap?.packageName.orEmpty().contains("youtube", true)) {
      AccessibilityBridge.tapPercentCoordinates(84f, 7f, "YouTube search")
      delay(700L)
    }
    val ok = AccessibilityBridge.typeTextIntoTarget(null, "search", query, sendAfter = true)
    delay(1350L)
    return if (ok) "Searched \"$query\"" else "Tapped Search for \"$query\""
  }

  private suspend fun executeLocalPlayContent(initialSnap: ScreenSnapshot?): String {
    val snap = initialSnap ?: captureScreenContext(includeScreenshot = false).first
    val videosTab = OfflineAssistantEngine.findOfflineNodeMatch(snap, "videos")
    if (videosTab != null) {
      AccessibilityBridge.tapNodeInfo(videosTab)
      delay(900L)
    }
    val (freshSnap, _) = captureScreenContext(includeScreenshot = false)
    val videoCard = freshSnap?.nodes?.firstOrNull { n ->
      n.clickable &&
        n.bounds.top > 180 &&
        n.bounds.height() > 90 &&
        !n.text.equals("Subscribe", true) &&
        !n.text.equals("Share", true) &&
        (n.contentDesc.length > 10 || n.text.length > 10)
    }
    if (videoCard != null && AccessibilityBridge.tapNodeInfo(videoCard)) {
      delay(1400L)
      val title = videoCard.text.ifBlank { videoCard.contentDesc }.take(40)
      return "Opened video \"$title\""
    }
    AccessibilityBridge.tapPercentCoordinates(50f, 38f, "First video card")
    delay(1200L)
    return "Selected top video item"
  }

  private suspend fun executeLocalShareStep(lower: String, initialSnap: ScreenSnapshot?): String {
    val shareNode = findNodeWithScrollFallback(listOf("share"), maxScrolls = 1)
    if (shareNode != null && AccessibilityBridge.tapNodeInfo(shareNode)) {
      delay(1000L)
    } else {
      return "Share option not found on ${initialSnap?.packageName ?: "screen"}"
    }
    val targetApp = listOf("whatsapp", "telegram", "instagram", "gmail", "messages")
      .firstOrNull { lower.contains(it) }
    if (targetApp != null) {
      val appChoice = findNodeWithScrollFallback(listOf(targetApp), maxScrolls = 1)
      if (appChoice != null) {
        AccessibilityBridge.tapNodeInfo(appChoice)
        delay(1200L)
      }
    }
    val contactMatch = Regex("share(?:\\s+it)?\\s+to\\s+([a-zA-Z0-9_ ]+?)(?:\\s+on\\s+|$)").find(lower)
    val contact = contactMatch?.groupValues?.getOrNull(1)?.replace("my friend", "")?.trim().orEmpty()
    if (contact.isNotBlank()) {
      val personNode = findNodeWithScrollFallback(listOf(contact), maxScrolls = 2)
      if (personNode != null && AccessibilityBridge.tapNodeInfo(personNode)) {
        delay(800L)
        OfflineAssistantEngine.findOfflineNodeMatch(captureScreenContext(false).first, "send")?.let {
          AccessibilityBridge.tapNodeInfo(it)
          delay(700L)
        }
        return "Shared to $contact"
      }
    }
    return "Opened Share menu"
  }

  private fun expandQueryAliases(rawQuery: String): List<String> = when {
    rawQuery.contains("dm") || rawQuery.contains("chat") || rawQuery.contains("inbox") ->
      listOf(rawQuery, "messages", "direct", "chat", "messenger", "inbox")
    rawQuery.contains("profile") || rawQuery.contains("account") ->
      listOf(rawQuery, "profile", "account", "you", "me")
    rawQuery.contains("search") -> listOf(rawQuery, "search", "explore", "find")
    rawQuery.contains("home") -> listOf(rawQuery, "home", "feed")
    else -> listOf(rawQuery)
  }

  private fun craftLocalContextualReply(snap: ScreenSnapshot?): String {
    val snippets = snap?.nodes.orEmpty()
      .mapNotNull { n ->
        val t = n.text.trim()
        if (t.length in 3..140 && !n.editable && !t.equals("send", true) && !t.equals("type a message", true)) t else null
      }
    val lastMsg = snippets.lastOrNull()?.lowercase().orEmpty()
    return when {
      lastMsg.contains("kaise ho") || lastMsg.contains("how are you") -> "Main badhiya hoon, aap batao kaise ho?"
      lastMsg.contains("kahan") || lastMsg.contains("where") -> "Abhi thoda busy hoon, thodi der me batata hoon!"
      lastMsg.contains("?") -> "Haan bilkul, abhi check karke batata hoon."
      lastMsg.contains("hi") || lastMsg.contains("hello") || lastMsg.contains("hey") -> "Hey! Haan bolo kya haal hai?"
      else -> "Ok got it, thank you!"
    }
  }

  private fun launchAppByName(name: String): Boolean {
    val resolved = resolveAppAlias(name)
    if (resolved == "settings") {
      context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      return true
    }
    val apps = CosmicAppRuntime.loadInstalledLauncherApps(context)
    val match = apps.firstOrNull { it.label.equals(resolved, ignoreCase = true) }
      ?: apps.firstOrNull { it.label.contains(resolved, ignoreCase = true) }
      ?: apps.firstOrNull { it.packageName.contains(resolved, ignoreCase = true) }
      ?: return false
    val intent = context.packageManager.getLaunchIntentForPackage(match.packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    return true
  }

  private fun parseActionJson(raw: String): JSONObject? {
    val cleaned = raw.trim()
      .removePrefix("```json")
      .removePrefix("```")
      .removeSuffix("```")
      .trim()
    val start = cleaned.indexOf('{')
    val end = cleaned.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull()
  }

  companion object {
    private val recentStepLog = ArrayDeque<Pair<Long, String>>()

    @Synchronized
    fun recordExternalAction(entry: String) {
      if (entry.isBlank()) return
      recentStepLog.addLast(System.currentTimeMillis() to entry)
      while (recentStepLog.size > 10) {
        recentStepLog.removeFirst()
      }
    }

    @Synchronized
    fun recentStepMemory(maxAgeMs: Long = 240_000L): List<String> {
      val cutoff = System.currentTimeMillis() - maxAgeMs
      return recentStepLog.filter { it.first >= cutoff }.map { it.second }
    }

    fun resolveAppAlias(raw: String): String {
      val clean = raw.trim().lowercase()
      return when (clean) {
        "insta", "ig", "इंस्टाग्राम", "इंस्टा" -> "instagram"
        "wa", "whats app", "व्हाट्सएप", "वाट्सएप" -> "whatsapp"
        "yt", "यूट्यूब" -> "youtube"
        "fb", "फेसबुक" -> "facebook"
        "tg", "टेलीग्राम" -> "telegram"
        "setting", "सेटिंग", "सेटिंग्स" -> "settings"
        "dialer", "phone app", "फ़ोन" -> "phone"
        "gallery", "गैलरी" -> "photos"
        "play store", "playstore", "प्ले स्टोर" -> "google play store"
        else -> clean
      }
    }

    fun splitCompoundGoalSteps(goal: String): List<String> {
      return goal.trim()
        .split(Regex("(?i)\\s*(?:,|;|\\band then\\b|\\bthen\\b|\\buske baad\\b|\\bafter that\\b|\\band\\b|\\baur\\b|\\bfir\\b|\\bphir\\b)\\s*"))
        .map { it.trim() }
        .filter { it.isNotBlank() }
    }
  }
}
