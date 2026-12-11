package com.example.services

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.ai.AiProviderClient
import com.example.data.model.AgentProfile
import com.example.data.model.ProviderConfig
import com.example.voice.CosmicVoiceEngine
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CallAssistantState(
  val callActive: Boolean = false,
  val talkOnCallEnabled: Boolean = false,
  val contactLabel: String = "",
  val callInstruction: String = "",
  val statusMessage: String = "",
)

data class ResolvedContact(
  val displayName: String,
  val phoneNumber: String,
)

object CallAssistantManager {
  private val _state = MutableStateFlow(CallAssistantState())
  val state: StateFlow<CallAssistantState> = _state.asStateFlow()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var activeReplyJob: Job? = null
  private var registeredTelephony = false
  private var savedAudioMode: Int? = null
  private var savedSpeakerOn: Boolean? = null

  fun placeCall(
    context: Context,
    targetNameOrNumber: String,
    talkOnCall: Boolean = true,
    callInstruction: String = "",
  ): String {
    val cleanQuery = targetNameOrNumber.trim()
    val resolved = resolvePhoneNumber(context, cleanQuery)
      ?: return if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED &&
        !cleanQuery.any { it.isDigit() }
      ) {
        "Could not find \"$cleanQuery\". Grant Contacts permission in Settings -> Permissions or give a phone number."
      } else {
        "Could not find a valid phone number for \"$cleanQuery\"."
      }

    ensureTelephonyObserver(context)
    _state.value = _state.value.copy(
      contactLabel = resolved.displayName,
      talkOnCallEnabled = talkOnCall,
      callInstruction = callInstruction.ifBlank { "Greet politely and assist on the call." },
      statusMessage = "Calling ${resolved.displayName} (${resolved.phoneNumber})...",
    )

    val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    val callIntent = Intent(if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL).apply {
      data = Uri.parse("tel:${Uri.encode(resolved.phoneNumber)}")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(callIntent) }.onFailure { err ->
      return "Failed to launch call: ${err.message}"
    }

    if (talkOnCall) {
      activateCallVoiceBridge(context, resolved.displayName, _state.value.callInstruction)
    }

    return if (hasCallPerm) {
      "Calling ${resolved.displayName} (${resolved.phoneNumber}).${if (talkOnCall) " AI Call Voice Bridge ON (speakerphone mode so caller hears AI replies)." else ""}"
    } else {
      "Opened dialer for ${resolved.displayName} (${resolved.phoneNumber}). Grant Phone permission in Settings for direct auto-calling."
    }
  }

  fun activateCallVoiceBridge(
    context: Context,
    contactLabel: String = _state.value.contactLabel.ifBlank { "Caller" },
    instruction: String = _state.value.callInstruction.ifBlank { "Talk naturally and helpfully with the caller." },
  ): String {
    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      return "Microphone permission is required for AI to listen and talk on the call."
    }

    ensureTelephonyObserver(context)
    enableCallSpeakerBridge(context, enable = true)

    _state.value = _state.value.copy(
      talkOnCallEnabled = true,
      contactLabel = contactLabel,
      callInstruction = instruction,
      statusMessage = "AI Call Talk Active with $contactLabel (Speakerphone bridge ON)",
    )

    val voiceEngine = CosmicAppRuntime.getVoiceEngine(context)
    val aiClient = CosmicAppRuntime.getAiClient(context)
    val agent = CosmicAppRuntime.getRuntimeAgent(context)
    val provider = CosmicAppRuntime.getRuntimeProvider(context)

    startCallConversationLoop(
      context = context,
      voiceEngine = voiceEngine,
      aiClient = aiClient,
      agent = agent,
      provider = provider,
      contactLabel = contactLabel,
      instruction = instruction,
    )

    return "AI Call Voice Assistant is ON. Speakerphone is enabled so $contactLabel hears AI responses clearly."
  }

  fun stopCallVoiceBridge(context: Context) {
    activeReplyJob?.cancel()
    enableCallSpeakerBridge(context, enable = false)
    val voiceEngine = CosmicAppRuntime.getVoiceEngine(context)
    voiceEngine.stopVoiceSession()
    _state.value = _state.value.copy(
      talkOnCallEnabled = false,
      statusMessage = "AI Call Voice Assistant stopped.",
    )
  }

  fun answerIncomingCallIfPermitted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED
    ) {
      val tm = context.getSystemService(TelecomManager::class.java)
      @Suppress("DEPRECATION")
      return runCatching { tm?.acceptRingingCall(); true }.getOrDefault(false)
    }
    return false
  }

  private fun startCallConversationLoop(
    context: Context,
    voiceEngine: CosmicVoiceEngine,
    aiClient: AiProviderClient,
    agent: AgentProfile,
    provider: ProviderConfig,
    contactLabel: String,
    instruction: String,
  ) {
    voiceEngine.startVoiceSession(
      agents = listOf(agent),
      continuous = true,
      onInterruptRequested = {
        activeReplyJob?.cancel()
        voiceEngine.setTaskRunning(false)
      },
    ) { spokenOnCall, _ ->
      val trimmed = spokenOnCall.trim()
      if (trimmed.isBlank()) return@startVoiceSession
      if (trimmed.equals("hang up", ignoreCase = true) || trimmed.equals("call band karo", ignoreCase = true)) {
        stopCallVoiceBridge(context)
        return@startVoiceSession
      }

      voiceEngine.setTaskRunning(true)
      activeReplyJob?.cancel()
      activeReplyJob = scope.launch {
        val sysPrompt = buildString {
          append("You are ${agent.name}, speaking LIVE on a phone call with '$contactLabel' on behalf of the user.\n")
          append("User's call instruction: $instruction\n")
          append("Speak naturally, warmly, and concisely in 1-2 short sentences (in the same language/Hinglish or English the caller uses) so TTS speaks clearly over speakerphone.")
        }
        val reply = if (!com.example.ai.OfflineAssistantEngine.isOnlineActive(context) || !aiClient.hasSavedKey(provider.id)) {
          com.example.ai.OfflineAssistantEngine.answerOfflineChat(trimmed, agent, context = context)
        } else {
          val res = aiClient.completeOnce(
            provider = provider,
            systemPrompt = sysPrompt,
            userPrompt = "$contactLabel said on call: \"$trimmed\"",
          )
          res.getOrElse { com.example.ai.OfflineAssistantEngine.answerOfflineChat(trimmed, agent, context = context) }
        }
        voiceEngine.setTaskRunning(false)
        _state.value = _state.value.copy(statusMessage = "AI replied to $contactLabel: ${reply.take(55)}")
        voiceEngine.speakForAgent(reply, agent)
      }
    }
  }

  private fun enableCallSpeakerBridge(context: Context, enable: Boolean) {
    val am = context.getSystemService(AudioManager::class.java) ?: return
    runCatching {
      if (enable) {
        if (savedAudioMode == null) savedAudioMode = am.mode
        if (savedSpeakerOn == null) {
          @Suppress("DEPRECATION")
          savedSpeakerOn = am.isSpeakerphoneOn
        }
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val speaker = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
          if (speaker != null) am.setCommunicationDevice(speaker)
        } else {
          @Suppress("DEPRECATION")
          am.isSpeakerphoneOn = true
        }
        val maxMusic = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, (maxMusic * 0.85f).toInt().coerceAtLeast(1), 0)
      } else {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          am.clearCommunicationDevice()
        } else {
          @Suppress("DEPRECATION")
          am.isSpeakerphoneOn = savedSpeakerOn ?: false
        }
        am.mode = savedAudioMode ?: AudioManager.MODE_NORMAL
        savedAudioMode = null
        savedSpeakerOn = null
      }
    }
  }

  private fun ensureTelephonyObserver(context: Context) {
    if (registeredTelephony) return
    val hasPhoneState = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    if (!hasPhoneState) return
    val tm = context.getSystemService(TelephonyManager::class.java) ?: return

    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val executor: Executor = ContextCompat.getMainExecutor(context)
        tm.registerTelephonyCallback(
          executor,
          object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
              handlePhoneState(context.applicationContext, state)
            }
          },
        )
      } else {
        @Suppress("DEPRECATION")
        tm.listen(
          object : PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
              handlePhoneState(context.applicationContext, state)
            }
          },
          PhoneStateListener.LISTEN_CALL_STATE,
        )
      }
      registeredTelephony = true
    }
  }

  private fun handlePhoneState(context: Context, callState: Int) {
    when (callState) {
      TelephonyManager.CALL_STATE_OFFHOOK -> {
        _state.value = _state.value.copy(callActive = true)
        if (_state.value.talkOnCallEnabled) {
          enableCallSpeakerBridge(context, enable = true)
        }
      }
      TelephonyManager.CALL_STATE_RINGING -> {
        _state.value = _state.value.copy(callActive = true, statusMessage = "Incoming call ringing...")
      }
      TelephonyManager.CALL_STATE_IDLE -> {
        val wasActive = _state.value.callActive
        _state.value = _state.value.copy(callActive = false)
        if (wasActive && _state.value.talkOnCallEnabled) {
          stopCallVoiceBridge(context)
        }
      }
    }
  }

  fun resolvePhoneNumber(context: Context, query: String): ResolvedContact? {
    val digits = query.filter { it.isDigit() || it == '+' }
    if (digits.count { it.isDigit() } >= 6) {
      return ResolvedContact(displayName = query, phoneNumber = digits)
    }

    val hasContacts = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    if (!hasContacts || query.isBlank()) return null

    return runCatching {
      val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
      val projection = arrayOf(
        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
        ContactsContract.CommonDataKinds.Phone.NUMBER,
      )
      var exact: ResolvedContact? = null
      var partial: ResolvedContact? = null
      context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        while (cursor.moveToNext()) {
          val name = cursor.getString(0)?.trim().orEmpty()
          val num = cursor.getString(1)?.trim().orEmpty()
          if (num.isBlank()) continue
          if (name.equals(query, ignoreCase = true)) {
            exact = ResolvedContact(name, num)
            break
          }
          if (partial == null && name.contains(query, ignoreCase = true)) {
            partial = ResolvedContact(name, num)
          }
        }
      }
      exact ?: partial
    }.getOrNull()
  }
}
