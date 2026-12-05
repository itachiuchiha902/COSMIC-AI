package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.model.AgentProfile
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ProviderType
import com.example.data.model.VoiceOption
import com.example.data.security.SecureKeyVault
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class VoiceSessionState(
  val active: Boolean = false,
  val listening: Boolean = false,
  val speaking: Boolean = false,
  val continuousMode: Boolean = true,
  val partialTranscript: String = "",
  val detectedWakeWord: String? = null,
  val lastError: String? = null,
)

class CosmicVoiceEngine(
  private val context: Context,
  private val keyVault: SecureKeyVault,
) {
  private val appContext = context.applicationContext
  private val scope = CoroutineScope(Dispatchers.Main)
  private val httpClient = OkHttpClient()

  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private var recognizer: SpeechRecognizer? = null
  private var mediaPlayer: MediaPlayer? = null

  private val _state = MutableStateFlow(VoiceSessionState())
  val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

  private val _systemVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
  val systemVoices: StateFlow<List<VoiceOption>> = _systemVoices.asStateFlow()

  private var onTranscriptCallback: ((String, String?) -> Unit)? = null
  private var knownAgents: List<AgentProfile> = emptyList()

  init {
    tts = TextToSpeech(appContext) { status ->
      if (status == TextToSpeech.SUCCESS) {
        ttsReady = true
        refreshAvailableSystemVoices()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
          override fun onStart(utteranceId: String?) {
            _state.value = _state.value.copy(speaking = true)
          }

          override fun onDone(utteranceId: String?) {
            _state.value = _state.value.copy(speaking = false)
            if (_state.value.active && _state.value.continuousMode) {
              scope.launch { startListeningInternal() }
            }
          }

          @Deprecated("Deprecated in Java")
          override fun onError(utteranceId: String?) {
            _state.value = _state.value.copy(speaking = false)
          }
        })
      }
    }
  }

  fun refreshAvailableSystemVoices() {
    val voices = tts?.voices.orEmpty().map { v ->
      VoiceOption(
        id = v.name,
        displayName = "${v.locale.displayLanguage} (${v.name.take(24)})",
        locale = v.locale.toLanguageTag(),
        source = "Android System TTS",
        supportsStyle = false,
      )
    }.sortedBy { it.displayName }
    _systemVoices.value = voices
  }

  fun voicesForProvider(providerType: ProviderType): List<VoiceOption> {
    return when (providerType) {
      ProviderType.OPENAI -> BuiltInCatalog.providerOpenAiVoices() + _systemVoices.value
      else -> _systemVoices.value.ifEmpty {
        listOf(VoiceOption("default", "Device Default Voice", "en-US", "Android TTS"))
      }
    }
  }

  fun startVoiceSession(
    agents: List<AgentProfile>,
    continuous: Boolean,
    onTranscriptReady: (transcript: String, matchedAgentId: String?) -> Unit,
  ) {
    knownAgents = agents
    onTranscriptCallback = onTranscriptReady
    _state.value = _state.value.copy(
      active = true,
      continuousMode = continuous,
      lastError = null,
    )
    interruptSpeech()
    startListeningInternal()
  }

  fun stopVoiceSession() {
    _state.value = VoiceSessionState(active = false, listening = false, speaking = false)
    runCatching { recognizer?.cancel() }
    runCatching { recognizer?.destroy() }
    recognizer = null
    interruptSpeech()
  }

  fun interruptSpeech() {
    runCatching { tts?.stop() }
    runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
    mediaPlayer = null
    _state.value = _state.value.copy(speaking = false)
  }

  private fun startListeningInternal() {
    if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
      _state.value = _state.value.copy(
        listening = false,
        lastError = "Speech recognition service is not available on this device.",
      )
      return
    }
    runCatching { recognizer?.destroy() }
    recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
      setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
          _state.value = _state.value.copy(listening = true, lastError = null)
        }

        override fun onBeginningOfSpeech() {
          if (_state.value.speaking) interruptSpeech()
        }

        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
          _state.value = _state.value.copy(listening = false)
        }

        override fun onError(error: Int) {
          _state.value = _state.value.copy(listening = false)
          if (_state.value.active && _state.value.continuousMode && error == SpeechRecognizer.ERROR_NO_MATCH) {
            scope.launch { startListeningInternal() }
          } else if (error != SpeechRecognizer.ERROR_CLIENT) {
            _state.value = _state.value.copy(lastError = "Speech recognizer error ($error)")
          }
        }

        override fun onResults(results: Bundle?) {
          val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          val text = matches?.firstOrNull().orEmpty().trim()
          _state.value = _state.value.copy(listening = false, partialTranscript = "")
          if (text.isNotBlank()) {
            val matchedAgent = knownAgents.firstOrNull { agent ->
              val wake = agent.wakeWord.ifBlank { agent.name }
              wake.isNotBlank() && text.contains(wake, ignoreCase = true)
            }
            _state.value = _state.value.copy(detectedWakeWord = matchedAgent?.name)
            onTranscriptCallback?.invoke(text, matchedAgent?.id)
          } else if (_state.value.active && _state.value.continuousMode) {
            startListeningInternal()
          }
        }

        override fun onPartialResults(partialResults: Bundle?) {
          val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
          _state.value = _state.value.copy(partialTranscript = partial)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
      })
    }

    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
    }
    recognizer?.startListening(intent)
  }

  fun speakForAgent(text: String, agent: AgentProfile) {
    val clean = text.replace(Regex("```[\\s\\S]*?```"), "Code block ready in workspace.")
      .replace(Regex("[*#`]"), "")
      .take(1800)
    if (clean.isBlank()) return

    val openAiVoiceNames = BuiltInCatalog.providerOpenAiVoices().map { it.id }.toSet()
    val apiKey = keyVault.getSecret(agent.providerConfigId)
    if (agent.providerType == ProviderType.OPENAI.name && agent.voiceName in openAiVoiceNames && apiKey.isNotBlank()) {
      speakWithOpenAiTts(clean, agent, apiKey)
      return
    }

    if (!ttsReady) return
    val engine = tts ?: return
    val locale = runCatching { Locale.forLanguageTag(agent.voiceLanguage) }.getOrDefault(Locale.US)
    engine.language = locale
    engine.setSpeechRate(agent.voiceSpeed.toFloat().coerceIn(0.5f, 2.5f))
    engine.setPitch(agent.voicePitch.toFloat().coerceIn(0.5f, 2.0f))
    val matchedVoice = engine.voices?.firstOrNull { it.name == agent.voiceName }
    if (matchedVoice != null) engine.voice = matchedVoice
    engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
  }

  private fun speakWithOpenAiTts(text: String, agent: AgentProfile, apiKey: String) {
    _state.value = _state.value.copy(speaking = true)
    scope.launch(Dispatchers.IO) {
      try {
        val body = JSONObject().apply {
          put("model", "gpt-4o-mini-tts")
          put("input", text)
          put("voice", agent.voiceName)
          put("speed", agent.voiceSpeed.coerceIn(0.25, 4.0))
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
          .url("https://api.openai.com/v1/audio/speech")
          .header("Authorization", "Bearer $apiKey")
          .post(body)
          .build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) throw IllegalStateException("OpenAI TTS HTTP ${resp.code}")
          val tmp = File(appContext.cacheDir, "tts_${System.currentTimeMillis()}.mp3")
          tmp.writeBytes(resp.body!!.bytes())
          scope.launch(Dispatchers.Main) {
            runCatching { mediaPlayer?.release() }
            mediaPlayer = MediaPlayer().apply {
              setDataSource(tmp.absolutePath)
              setOnCompletionListener {
                _state.value = _state.value.copy(speaking = false)
                if (_state.value.active && _state.value.continuousMode) {
                  startListeningInternal()
                }
              }
              prepare()
              start()
            }
          }
        }
      } catch (e: Exception) {
        Log.e("CosmicVoice", "OpenAI TTS fallback to system TTS", e)
        scope.launch(Dispatchers.Main) {
          _state.value = _state.value.copy(speaking = false)
          if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
          }
        }
      }
    }
  }

  fun shutdown() {
    stopVoiceSession()
    runCatching { tts?.shutdown() }
  }
}
