package com.example.services

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.Settings
import java.net.URLEncoder
import java.util.Locale

data class TaskExecutionResult(
  val handled: Boolean,
  val summary: String,
  val requiresAutonomousLoop: Boolean = false,
  val isScreenReadRequest: Boolean = false,
  val isSingleStepControl: Boolean = false,
)

class DeviceTaskExecutor(private val context: Context) {

  fun looksLikeScreenRead(prompt: String): Boolean {
    val lower = prompt.trim().lowercase(Locale.ROOT)
    if (lower.isBlank()) return false
    // If prompt asks to type or reply based on message, route to autonomous phone control rather than read-only summary
    val hasControlIntent = listOf(
      "reply", "send", "type", "open ", "tap ", "click ", "bhejo", "likho", "kholo", "जवाब", "भेज", "लिख",
    ).any { lower.contains(it) }
    if (hasControlIntent && !lower.startsWith("read the screen") && !lower.startsWith("read screen")) {
      return false
    }

    val phrases = listOf(
      // English
      "read the screen", "read screen", "read my screen", "read this screen", "screen read",
      "what is on the screen", "what is on screen", "what is on my screen", "what's on screen",
      "what's on the screen", "what's on my screen", "whats on screen", "whats on the screen",
      "analyze screen", "analyze the screen", "inspect screen", "describe screen", "describe the screen",
      "scan screen", "scan the screen", "check the screen",
      // Hinglish / Hindi (Roman & Devanagari) / Marathi / Nepali / Punjabi
      "screen padho", "screen padh", "screen parho", "screen pe kya", "screen par kya",
      "screen me kya", "screen mein kya", "screen dekh", "dekh ke batao", "dekho screen",
      "screen batao", "screen kya hai", "स्क्रीन पढ़", "स्क्रीन पढ", "स्क्रीन देख", "स्क्रीन पर क्या",
      "स्क्रीन में क्या", "स्क्रीन बताओ", "स्क्रीन वाचा", "स्क्रीन वाच", "ਸਕ੍ਰੀਨ ਪੜ੍ਹੋ", "ਸਕ੍ਰੀਨ ਵੇਖੋ",
      // Bengali / Gujarati / Tamil / Telugu / Kannada / Malayalam
      "স্ক্রিন পড়", "স্ক্রিন পড়", "স্ক্রিনে কী", "સ્ક્રીન વાંચો", "સ્ક્રીન જુઓ",
      "திரையைப் படி", "திரையை படி", "திரையில் என்ன", "స్క్రీన్ చదువు", "ಸ್ಕ್ರೀನ್ ಓದು", "സ്ക്രീൻ വായിക്ക",
      // Urdu / Arabic / Persian
      "اسکرین پڑھو", "اسکرین دیکھو", "اقرأ الشاشة", "اقرا الشاشة", "ماذا على الشاشة", "صفحه را بخوان",
      // European & Asian languages
      "lee la pantalla", "leer la pantalla", "qué hay en la pantalla", "que hay en la pantalla",
      "leia a tela", "ler a tela", "o que está na tela",
      "lis l'écran", "lire l'écran", "lis l'ecran", "lire l'ecran", "qu'y a-t-il à l'écran",
      "leggi lo schermo", "cosa c'è sullo schermo",
      "lies den bildschirm", "bildschirm lesen", "was ist auf dem bildschirm",
      "ekranı oku", "ekrani oku", "ekranda ne var",
      "baca layar", "apa yang ada di layar",
      "прочитай экран", "прочитать экран", "что на экране",
      "读取屏幕", "读屏幕", "屏幕上有什么", "畫面",
      "画面を読んで", "画面読", "画面に何",
      "화면 읽어", "화면을 읽어", "화면에 뭐",
      "đọc màn hình", "doc man hinh", "อ่านหน้าจอ",
    )
    if (phrases.any { lower.contains(it) }) return true

    val wordCount = lower.split(Regex("\\s+")).filter { it.isNotBlank() }.size
    if (wordCount <= 8) {
      val screenWords = listOf(
        "screen", "ekran", "layar", "pantalla", "écran", "ecran", "tela", "schermo",
        "bildschirm", "skreen", "स्क्रीन", "اسکرین", "الشاشة", "экран", "画面", "화면", "屏幕",
        "স্ক্রিন", "સ્ક્રીન", "திரை", "స్క్రీన్", "ಸ್ಕ್ರೀನ್", "സ്ക്രീൻ", "ਸਕ੍ਰੀਨ", "màn hình", "หน้าจอ",
      )
      val readVerbs = listOf(
        "read", "scan", "inspect", "describe", "analyze", "tell", "check", "look",
        "padh", "parh", "dekh", "bata", "lee", "leer", "leia", "ler", "lis", "lire",
        "leggi", "lies", "lesen", "oku", "baca", "чита", "پڑھ", "دیکھ", "اقر", "पढ़", "पढ",
        "देख", "बता", "वाच", "પઢ", "વાંચ", "পড়", "পড়", "படி", "చదువు", "ಓದು", "वായിക്ക", "ਪੜ੍ਹ",
        "読", "읽", "读", "đọc", "อ่าน",
      )
      if (screenWords.any { lower.contains(it) } && readVerbs.any { lower.contains(it) }) return true
    }
    return false
  }

  fun looksLikeCallTalkCommand(prompt: String): Boolean {
    val lower = prompt.trim().lowercase(Locale.ROOT)
    return lower.contains("call pe baat") ||
      lower.contains("call par baat") ||
      lower.contains("talk on call") ||
      lower.contains("answer call") ||
      lower.contains("call uthao") ||
      lower.startsWith("call ") ||
      lower.contains(" ko call")
  }

  fun looksLikeComplexMultiStepTask(prompt: String): Boolean {
    val lower = prompt.trim().lowercase(Locale.ROOT)
    val sequenceConnectors = listOf(
      " and ", " then ", " after ", " aur ", " fir ", " phir ", " uske baad ",
      ",", " और ", " फिर ", " उसके बाद ",
    )
    val actionVerbGroups = listOf(
      listOf("open ", "kholo", "launch ", "खोलो"),
      listOf("go to ", "go on ", "switch to ", "jao", "जाओ"),
      listOf("search ", "find ", "dhundho"),
      listOf("type ", "likho", "लिखो"),
      listOf("send ", "reply", "bhejo", "जवाब", "भेज"),
      listOf("share ", "forward "),
      listOf("call ", "baat"),
      listOf("scroll", "swipe"),
      listOf("tap ", "click ", "dabao"),
    )
    val matchedGroups = actionVerbGroups.count { group -> group.any { lower.contains(it) } }
    val hasConnector = sequenceConnectors.any { lower.contains(it) }
    return (hasConnector && matchedGroups >= 1) || matchedGroups >= 2
  }

  fun looksLikeSingleStepPhoneControl(prompt: String): Boolean {
    val lower = prompt.trim().lowercase(Locale.ROOT)
    if (lower.isBlank()) return false

    // Do not hijack creative writing, coding, math, or general knowledge Q&A
    val isPureQuestionOrEssay = listOf(
      "write a poem", "write poem", "write a story", "write story", "write an essay",
      "write code", "write a python", "write kotlin", "write java", "write a song",
      "explain ", "what is ", "who is ", "why is ", "how to make ", "define ", "translate ",
    ).any { lower.startsWith(it) }
    if (isPureQuestionOrEssay) return false

    val singleStepTriggers = listOf(
      // Multilingual UI Navigation / Tab / Section / DM commands
      "open ", "go to ", "go on ", "switch to ", "enter ", "navigate to ",
      "kholo", "jao", "par jao", "pe jao", "me jao", "mein jao",
      "खोलो", "जाओ", "abre ", "abrir ", "ir a ", "ouvrir ", "افتح ", "اذهب ",
      // Tap / Click / Press / Interact
      "tap ", "tap on ", "click ", "click on ", "press ", "select ", "choose ",
      "like ", "unlike ", "follow ", "subscribe", "share ", "forward ", "delete ",
      "dabao", "click karo", "tap karo", "chuno", "दबाओ", "क्लिक", "चुनो",
      "toca ", "pulsa ", "clique ", "اضغط ",
      // Type / Reply / Send message / DM
      "type ", "type message", "send message", "send dm", "reply ", "reply to ",
      "reply according", "according to their", "according to his", "according to her",
      "message bhejo", "reply karo", "reply do", "type karo", "likho", "bhejo",
      "uska message", "uske hisab se", "hisab se", "padh ke reply", "padhkar reply",
      "जवाब दो", "रिप्लाई", "लिखो", "भेजो", "aank", "responder", "enviar mensaje", "أرسل", "اكتب ", "رد ",
      // Gestures & System UI
      "swipe left", "swipe right", "swipe up", "swipe down",
      "open notifications", "show notifications", "recent apps", "recents",
      "check my ", "next video", "next reel", "pause", "play ",
    )

    if (singleStepTriggers.any { lower.contains(it) }) {
      // Extra guard so "send me a recipe" or "tell me" doesn't hijack general chat unless paired with UI terms
      if (lower.startsWith("write ") &&
        listOf("message", "msg", "dm", "chat", "reply", "comment", "mail", "text", "karo", "there", "box", "screen").none { lower.contains(it) }
      ) {
        return false
      }
      return true
    }
    return false
  }

  fun looksLikeDeviceTask(prompt: String): Boolean {
    val lower = prompt.trim().lowercase(Locale.ROOT)
    if (lower.isBlank()) return false
    if (looksLikeScreenRead(prompt) ||
      looksLikeCallTalkCommand(prompt) ||
      looksLikeComplexMultiStepTask(prompt) ||
      looksLikeSingleStepPhoneControl(prompt)
    ) {
      return true
    }
    val triggers = listOf(
      "open ", "kholo", "chalu karo", "launch ", "start ",
      "search youtube", "youtube par", "youtube pe",
      "google search", "search google",
      "wifi settings", "wi-fi settings", "bluetooth settings", "device settings", "open settings",
      "scroll down", "scroll up", "neeche scroll", "upar scroll",
      "go back", "back jao", "go home", "home screen",
      "stop task", "ruko", "band karo",
    )
    return triggers.any { lower.contains(it) }
  }

  fun tryExecute(prompt: String): TaskExecutionResult {
    val trimmed = prompt.trim()
    val lower = trimmed.lowercase(Locale.ROOT)

    if (lower.contains("read notification") || lower.contains("read my notification") ||
      lower.contains("notifications padh") || lower.contains("notification padh") ||
      lower.contains("check notification")
    ) {
      return TaskExecutionResult(true, NotificationReaderBridge.formatSummaryForSpeech())
    }

    if (lower.contains("torch on") || lower.contains("flashlight on") || lower.contains("light jalao") || lower.contains("flash on")) {
      val ok = setTorchEnabled(true)
      return TaskExecutionResult(true, if (ok) "Flashlight turned ON." else "Flashlight unavailable on this device.")
    }

    if (lower.contains("torch off") || lower.contains("flashlight off") || lower.contains("light bujhao") || lower.contains("flash off")) {
      val ok = setTorchEnabled(false)
      return TaskExecutionResult(true, if (ok) "Flashlight turned OFF." else "Flashlight unavailable on this device.")
    }

    if (looksLikeScreenRead(trimmed)) {
      return TaskExecutionResult(handled = false, summary = "", isScreenReadRequest = true)
    }

    if (lower == "stop task" || lower == "stop control" || lower == "ruko" || lower == "band karo") {
      AccessibilityBridge.emergencyStop()
      return TaskExecutionResult(true, "Stopped active phone control task.")
    }

    if (looksLikeComplexMultiStepTask(trimmed)) {
      return TaskExecutionResult(
        handled = false,
        summary = "",
        requiresAutonomousLoop = true,
        isSingleStepControl = false,
      )
    }

    if (lower.contains("call pe baat") || lower.contains("call par baat") || lower.contains("talk on call")) {
      if (lower.contains("stop") || lower.contains("band")) {
        CallAssistantManager.stopCallVoiceBridge(context)
        return TaskExecutionResult(true, "Stopped AI Call Voice Assistant.")
      }
      val msg = CallAssistantManager.activateCallVoiceBridge(
        context = context,
        instruction = trimmed,
      )
      return TaskExecutionResult(true, msg)
    }

    if (lower.startsWith("call ") || lower.contains(" ko call")) {
      val contact = if (lower.startsWith("call ")) {
        trimmed.substring(5).substringBefore(" and ").substringAfter("call ").substringBefore(" aur ").trim()
      } else {
        trimmed.substringBefore(" ko call").trim()
      }
      val talkMode = lower.contains("talk") || lower.contains("baat") || lower.contains("bolo")
      val msg = CallAssistantManager.placeCall(context, contact, talkOnCall = talkMode, callInstruction = trimmed)
      return TaskExecutionResult(true, msg)
    }

    AccessibilityBridge.resetStopFlag()

    // Direct 0-latency system actions when prompt is purely that single navigation gesture
    if (lower == "scroll down" || lower == "neeche scroll" || lower == "niche scroll") {
      val ok = AccessibilityBridge.scrollDown()
      if (ok) AutonomousDeviceAgent.recordExternalAction("Scrolled down")
      return TaskExecutionResult(
        true,
        if (ok) "Scrolled down on screen." else "Enable Accessibility permission in Settings -> Permissions to scroll screen.",
      )
    }

    if (lower == "scroll up" || lower == "upar scroll") {
      val ok = AccessibilityBridge.scrollUp()
      if (ok) AutonomousDeviceAgent.recordExternalAction("Scrolled up")
      return TaskExecutionResult(
        true,
        if (ok) "Scrolled up on screen." else "Enable Accessibility permission in Settings -> Permissions to scroll screen.",
      )
    }

    if (lower == "swipe left" || lower == "left swipe") {
      val ok = AccessibilityBridge.swipeHorizontal(leftToRight = false)
      if (ok) AutonomousDeviceAgent.recordExternalAction("Swiped left")
      return TaskExecutionResult(
        true,
        if (ok) "Swiped left." else "Enable Accessibility permission to swipe.",
      )
    }

    if (lower == "swipe right" || lower == "right swipe") {
      val ok = AccessibilityBridge.swipeHorizontal(leftToRight = true)
      if (ok) AutonomousDeviceAgent.recordExternalAction("Swiped right")
      return TaskExecutionResult(
        true,
        if (ok) "Swiped right." else "Enable Accessibility permission to swipe.",
      )
    }

    if (lower == "go back" || lower == "back jao" || lower == "piche jao") {
      val ok = AccessibilityBridge.performBack()
      if (ok) AutonomousDeviceAgent.recordExternalAction("Pressed Back")
      return TaskExecutionResult(
        true,
        if (ok) "Navigated back." else "Enable Accessibility permission in Settings -> Permissions for Back navigation.",
      )
    }

    if (lower == "go home" || lower == "home screen" || lower == "home jao") {
      val ok = AccessibilityBridge.performHome()
      if (ok) {
        AutonomousDeviceAgent.recordExternalAction("Returned to Home screen")
        return TaskExecutionResult(true, "Returned to Home screen.")
      }
      val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(homeIntent)
      return TaskExecutionResult(true, "Opened Home screen.")
    }

    if (lower == "open notifications" || lower == "notifications kholo") {
      val ok = AccessibilityBridge.openNotifications()
      return TaskExecutionResult(
        true,
        if (ok) "Opened Notification panel." else "Enable Accessibility permission to open notifications.",
      )
    }

    if (lower.contains("wifi settings") || lower.contains("wi-fi settings")) {
      context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      return TaskExecutionResult(true, "Opened Wi-Fi Settings.")
    }

    if (lower.contains("bluetooth settings")) {
      context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      return TaskExecutionResult(true, "Opened Bluetooth Settings.")
    }

    if (lower == "open settings" || lower == "settings kholo" || lower == "device settings") {
      context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      AutonomousDeviceAgent.recordExternalAction("Opened Android Settings")
      return TaskExecutionResult(true, "Opened Android System Settings.")
    }

    // Check if user said "open <installed app>" (or alias like "open insta")
    val requestedApp = extractAppQuery(trimmed)
    if (requestedApp.isNotBlank()) {
      val matched = findLauncherApp(AutonomousDeviceAgent.resolveAppAlias(requestedApp))
      if (matched != null) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(matched.packageName)
        if (launchIntent != null) {
          launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          context.startActivity(launchIntent)
          AutonomousDeviceAgent.recordExternalAction("Opened app ${matched.label}")
          return TaskExecutionResult(true, "Opened ${matched.label}.")
        }
      }
      // NOT an installed app (e.g. "open chat section", "open Rahul DM", "open comments") -> let AI tap it via Screen Reader!
      return TaskExecutionResult(
        handled = false,
        summary = "",
        requiresAutonomousLoop = true,
        isSingleStepControl = true,
      )
    }

    if (lower.contains("youtube") && (lower.contains("search") || lower.contains("par") || lower.contains("pe"))) {
      val query = lower
        .replace("search youtube for", "")
        .replace("search youtube", "")
        .replace("youtube par", "")
        .replace("youtube pe", "")
        .replace("search", "")
        .trim()
      val encoded = URLEncoder.encode(query.ifBlank { "trending" }, "UTF-8")
      val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(ytIntent)
      AutonomousDeviceAgent.recordExternalAction("Searched YouTube for $query")
      return TaskExecutionResult(true, "Searching YouTube for \"${query.ifBlank { "trending" }}\".")
    }

    if (lower.contains("google search") || lower.contains("search google")) {
      val query = lower.replace("google search", "").replace("search google", "").replace("for", "").trim()
      val encoded = URLEncoder.encode(query, "UTF-8")
      context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
      )
      AutonomousDeviceAgent.recordExternalAction("Searched Google for $query")
      return TaskExecutionResult(true, "Searching Google for \"$query\".")
    }

    // Direct 1-by-1 single-step phone UI commands (e.g. "go to chat section", "tap Rahul", "type message hi", "reply according to his message")
    if (looksLikeSingleStepPhoneControl(trimmed)) {
      return TaskExecutionResult(
        handled = false,
        summary = "",
        requiresAutonomousLoop = true,
        isSingleStepControl = true,
      )
    }

    return TaskExecutionResult(handled = false, summary = "")
  }

  private fun extractAppQuery(prompt: String): String {
    val lower = prompt.lowercase(Locale.ROOT).trim()
    return when {
      lower.startsWith("open ") -> lower.removePrefix("open ").trim()
      lower.startsWith("launch ") -> lower.removePrefix("launch ").trim()
      lower.startsWith("start ") -> lower.removePrefix("start ").trim()
      lower.endsWith(" kholo") -> lower.removeSuffix(" kholo").trim()
      lower.endsWith(" chalu karo") -> lower.removeSuffix(" chalu karo").trim()
      else -> ""
    }
  }

  private fun findLauncherApp(query: String): InstalledLauncherApp? {
    val apps = CosmicAppRuntime.loadInstalledLauncherApps(context)
    return apps.firstOrNull { it.label.equals(query, ignoreCase = true) }
      ?: apps.firstOrNull { it.label.contains(query, ignoreCase = true) }
  }

  private fun setTorchEnabled(enabled: Boolean): Boolean {
    return runCatching {
      val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
      val cameraId = cm.cameraIdList.firstOrNull { id ->
        cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
      } ?: return false
      cm.setTorchMode(cameraId, enabled)
      true
    }.getOrDefault(false)
  }
}
