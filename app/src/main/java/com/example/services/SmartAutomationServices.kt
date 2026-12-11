package com.example.services

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.data.model.AutomationRoutine
import com.example.data.model.ProviderConfig
import com.example.data.model.RoutineTriggerType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

enum class SensitiveActionCategory(val title: String) {
  PAYMENT("Payment Confirmation"),
  DEVICE_SETTINGS_CHANGE("Device Settings Change"),
  DOWNLOAD_OR_DELETE("Download or Delete Action"),
}

data class SensitiveConfirmRequest(
  val id: String = UUID.randomUUID().toString().take(8),
  val category: SensitiveActionCategory,
  val summary: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

/**
 * Strict 3-category safety confirmation gate.
 * Triggers ONLY for:
 *  1. Payment / financial transaction
 *  2. Changing device settings
 *  3. Downloading / installing or deleting / removing items
 * All other phone tasks execute immediately with zero popup.
 */
object SensitiveActionGuard {
  private val _pendingRequest = MutableStateFlow<SensitiveConfirmRequest?>(null)
  val pendingRequest: StateFlow<SensitiveConfirmRequest?> = _pendingRequest.asStateFlow()

  private var pendingDeferred: CompletableDeferred<Boolean>? = null

  fun classify(commandOrAction: String, targetPackage: String = ""): SensitiveActionCategory? {
    val lower = commandOrAction.trim().lowercase(Locale.ROOT)
    if (lower.isBlank()) return null

    // 1. Payment / Money transfer / Checkout
    val paymentTriggers = listOf(
      "payment", "pay now", "pay ₹", "pay rs", "pay $", "send money", "transfer money",
      "upi ", " upi", "gpay", "google pay", "phonepe", "paytm", "bhim", "checkout",
      "place order", "complete purchase", "buy now", "confirm payment", "recharge",
      "paise bhejo", "paise transfer", "bhugtan", "पैसे भेज", "पेमेंट", "भुगतान",
    )
    if (paymentTriggers.any { lower.contains(it) }) {
      return SensitiveActionCategory.PAYMENT
    }

    // 2. Download / Install / Delete / Uninstall
    val downloadDeleteTriggers = listOf(
      "download", "install ", "uninstall", "update app", "delete", "erase",
      "remove file", "remove app", "clear data", "clear all", "wipe ", "factory reset",
      "hatao", "mitao", "डाउनलोड", "इंस्टॉल", "डिलीट", "हटाओ", "मिटाओ",
    )
    if (downloadDeleteTriggers.any { lower.contains(it) }) {
      return SensitiveActionCategory.DOWNLOAD_OR_DELETE
    }

    // 3. Changing Device Settings (explicit toggle/modify commands OR acting on toggles inside com.android.settings)
    val isModifyingSettingCommand = listOf(
      "wifi on", "wifi off", "wi-fi on", "wi-fi off",
      "turn on wifi", "turn off wifi", "turn on wi-fi", "turn off wi-fi",
      "bluetooth on", "bluetooth off", "turn on bluetooth", "turn off bluetooth",
      "airplane mode", "flight mode", "mobile data on", "mobile data off",
      "hotspot on", "hotspot off", "dnd on", "dnd off", "do not disturb",
      "change brightness", "set brightness", "change volume", "set volume",
      "setting change", "settings change", "change setting", "change device setting",
      "settings me change", "device setting change", "toggle setting", "enable dark mode",
      "disable dark mode", "seeting badlo", "setting badlo",
    ).any { lower.contains(it) }

    val isToggleInsideSystemSettings = targetPackage == "com.android.settings" &&
      listOf("toggle", "switch", "turn on", "turn off", "enable", "disable", "allow", "revoke", "reset", "clear", "ok", "save", "off", "on")
        .any { lower.contains(it) } &&
      !lower.startsWith("open ") &&
      !lower.contains("scroll") &&
      !lower.startsWith("back")

    if (isModifyingSettingCommand || isToggleInsideSystemSettings) {
      return SensitiveActionCategory.DEVICE_SETTINGS_CHANGE
    }

    return null
  }

  suspend fun requestConfirmation(
    category: SensitiveActionCategory,
    summary: String,
    timeoutMs: Long = 45_000L,
  ): Boolean {
    pendingDeferred?.cancel()
    val def = CompletableDeferred<Boolean>()
    pendingDeferred = def
    val req = SensitiveConfirmRequest(category = category, summary = summary)
    _pendingRequest.value = req

    val result = withTimeoutOrNull(timeoutMs) { def.await() } ?: false
    if (_pendingRequest.value?.id == req.id) {
      _pendingRequest.value = null
      pendingDeferred = null
    }
    return result
  }

  fun resolve(requestId: String, confirmed: Boolean) {
    val cur = _pendingRequest.value
    if (cur != null && cur.id == requestId) {
      _pendingRequest.value = null
      pendingDeferred?.complete(confirmed)
      pendingDeferred = null
    }
  }

  fun dismissAll() {
    _pendingRequest.value = null
    pendingDeferred?.complete(false)
    pendingDeferred = null
  }
}

data class CapturedNotification(
  val key: String,
  val packageName: String,
  val appName: String,
  val sender: String,
  val message: String,
  val postedAtMs: Long,
  val canDirectReply: Boolean,
)

object NotificationReaderBridge {
  private val _connected = MutableStateFlow(false)
  val connected: StateFlow<Boolean> = _connected.asStateFlow()

  private val _notifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
  val notifications: StateFlow<List<CapturedNotification>> = _notifications.asStateFlow()

  private data class StoredReplyHandle(
    val action: Notification.Action,
    val remoteInput: RemoteInput,
  )

  private val replyHandles = ConcurrentHashMap<String, StoredReplyHandle>()

  fun setConnected(isConnected: Boolean) {
    _connected.value = isConnected
  }

  fun isListenerEnabledInSystem(context: Context): Boolean {
    if (_connected.value) return true
    val enabled = runCatching {
      Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
    }.getOrNull().orEmpty()
    val cn = ComponentName(context, CosmicNotificationListenerService::class.java)
    return enabled.split(':').any {
      it.equals(cn.flattenToString(), ignoreCase = true) ||
        it.equals(cn.flattenToShortString(), ignoreCase = true) ||
        it.endsWith("/${CosmicNotificationListenerService::class.java.name}", ignoreCase = true)
    }
  }

  fun onNotificationPosted(
    context: Context,
    sbn: StatusBarNotification,
  ) {
    val pkg = sbn.packageName ?: return
    if (pkg == context.packageName || pkg == "android" || pkg == "com.android.systemui") return
    val notif = sbn.notification ?: return
    if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

    val extras = notif.extras ?: Bundle.EMPTY
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
    val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
      ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
    if (title.isBlank() && text.isBlank()) return

    val replyPair = notif.actions.orEmpty().firstNotNullOfOrNull { act ->
      val ri = act.remoteInputs?.firstOrNull()
      if (ri != null) StoredReplyHandle(act, ri) else null
    }
    if (replyPair != null) {
      replyHandles[sbn.key] = replyPair
    } else {
      replyHandles.remove(sbn.key)
    }

    val appLabel = runCatching {
      val pm = context.packageManager
      pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg.substringAfterLast('.'))

    val item = CapturedNotification(
      key = sbn.key,
      packageName = pkg,
      appName = appLabel,
      sender = title.ifBlank { appLabel },
      message = text,
      postedAtMs = sbn.postTime,
      canDirectReply = replyPair != null,
    )
    _notifications.value = (listOf(item) + _notifications.value.filterNot { it.key == sbn.key }).take(25)
  }

  fun onNotificationRemoved(key: String) {
    replyHandles.remove(key)
    _notifications.value = _notifications.value.filterNot { it.key == key }
  }

  fun sendQuickReply(context: Context, key: String, replyText: String): Result<String> {
    val handle = replyHandles[key]
      ?: return Result.failure(IllegalStateException("This notification does not expose direct quick-reply."))
    val clean = replyText.trim()
    if (clean.isBlank()) return Result.failure(IllegalArgumentException("Reply cannot be empty."))

    return runCatching {
      val replyIntent = Intent()
      val bundle = Bundle().apply {
        putCharSequence(handle.remoteInput.resultKey, clean)
      }
      RemoteInput.addResultsToIntent(arrayOf(handle.remoteInput), replyIntent, bundle)
      handle.action.actionIntent.send(context, 0, replyIntent)
      "Replied: \"$clean\""
    }
  }

  fun suggestOfflineReplies(item: CapturedNotification): List<String> {
    val lower = item.message.lowercase(Locale.ROOT)
    return when {
      lower.contains("kahan") || lower.contains("where") -> listOf("Bas 10 min me aa raha hoon", "On my way!", "Abhi call karta hoon")
      lower.contains("call") -> listOf("Thodi der me call karta hoon", "Calling you shortly", "Busy right now, text me")
      lower.contains("ok") || lower.contains("theek") || lower.contains("done") -> listOf("Okay 👍", "Perfect, thanks!", "Badiya!")
      lower.contains("?") || lower.contains("kya") || lower.contains("how") -> listOf("Haan bilkul", "Abhi check karke batata hoon", "Sure, will let you know!")
      else -> listOf("Okay, got it 👍", "Thik hai, baat karte hain", "Thank you!")
    }
  }

  suspend fun generateAiSmartReplies(
    item: CapturedNotification,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    context: Context,
  ): List<String> {
    if (!OfflineAssistantEngine.isOnlineActive(context) || !aiClient.hasSavedKey(provider.id)) {
      return suggestOfflineReplies(item)
    }
    val res = aiClient.completeOnce(
      provider = provider,
      systemPrompt = "Suggest 3 ultra-short natural chat replies separated ONLY by `|` matching the incoming message language (Hindi/Hinglish/English).",
      userPrompt = "From ${item.sender} on ${item.appName}: \"${item.message}\"",
    )
    return res.getOrNull()
      ?.split("|")
      ?.map { it.trim() }
      ?.filter { it.isNotBlank() }
      ?.take(3)
      ?.takeIf { it.isNotEmpty() }
      ?: suggestOfflineReplies(item)
  }

  fun formatSummaryForSpeech(): String {
    val list = _notifications.value
    if (list.isEmpty()) return "No unread app notifications captured right now."
    return list.take(5).joinToString(". ") { n ->
      "${n.appName} from ${n.sender}: ${n.message.take(90)}"
    }
  }
}

class CosmicNotificationListenerService : NotificationListenerService() {
  override fun onListenerConnected() {
    super.onListenerConnected()
    NotificationReaderBridge.setConnected(true)
    runCatching {
      activeNotifications?.forEach { NotificationReaderBridge.onNotificationPosted(this, it) }
    }
  }

  override fun onListenerDisconnected() {
    NotificationReaderBridge.setConnected(false)
    super.onListenerDisconnected()
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (sbn != null) {
      NotificationReaderBridge.onNotificationPosted(this, sbn)
    }
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification?) {
    if (sbn != null) {
      NotificationReaderBridge.onNotificationRemoved(sbn.key)
    }
  }
}

object RoutineEvaluator {
  fun readBatteryPercent(context: Context): Int {
    val bi = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    val lvl = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    return if (lvl >= 0 && scale > 0) ((lvl * 100f) / scale).toInt() else 100
  }

  fun shouldTriggerNow(
    routine: AutomationRoutine,
    nowMs: Long,
    currentBatteryPct: Int,
    foregroundPackage: String,
    lastForegroundPkg: String,
  ): Boolean {
    if (!routine.enabled) return false
    return when (routine.resolvedTriggerType()) {
      RoutineTriggerType.TIME_DAILY -> {
        val currentHHmm = SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMs))
        val cooldownPassed = (nowMs - routine.lastRunMs) > 90_000L
        routine.triggerValue.trim() == currentHHmm && cooldownPassed
      }
      RoutineTriggerType.BATTERY_LOW -> {
        val threshold = routine.triggerValue.trim().toIntOrNull() ?: 20
        val cooldownPassed = (nowMs - routine.lastRunMs) > 30 * 60_000L
        currentBatteryPct in 1..threshold && cooldownPassed
      }
      RoutineTriggerType.APP_OPENED -> {
        val target = routine.triggerValue.trim().lowercase(Locale.ROOT)
        val cooldownPassed = (nowMs - routine.lastRunMs) > 5 * 60_000L
        target.isNotBlank() &&
          foregroundPackage != lastForegroundPkg &&
          foregroundPackage.lowercase(Locale.ROOT).contains(target) &&
          cooldownPassed
      }
    }
  }
}
