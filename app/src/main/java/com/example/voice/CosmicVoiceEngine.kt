package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.ContextCompat
import com.example.ai.OfflineAssistantEngine
import com.example.data.model.AgentProfile
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.model.VoiceListeningMode
import com.example.data.security.SecureKeyVault
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class VoiceSessionState(
  val active: Boolean = false,
  val listening: Boolean = false,
  val speaking: Boolean = false,
  val taskRunning: Boolean = false,
  val micMuted: Boolean = false,
  val continuousMode: Boolean = true,
  val voiceMode: VoiceListeningMode = VoiceListeningMode.ALWAYS,
  val requireWakeWord: Boolean = false,
  val activeAgentName: String = "Legend",
  val ttsReady: Boolean = false,
  val micRmsDb: Float = 0f,
  val partialTranscript: String = "",
  val lastUserSpoken: String = "",
  val lastAiReply: String = "",
  val detectedWakeWord: String? = null,
  val lastError: String? = null,
)

class CosmicVoiceEngine(context: Context) : TextToSpeech.OnInitListener {
  private val appContext = context.applicationContext
  private val mainHandler = Handler(Looper.getMainLooper())
  private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val httpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

  private val _state = MutableStateFlow(VoiceSessionState())
  val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private var ttsInitializing = false
  private var triedGoogleFallback = false
  private var pendingSpeech: PendingTtsPayload? = null
  private var ttsStartedAtMs = 0L

  private var cloudAudioPlayer: MediaPlayer? = null
  private var cloudSynthJob: Job? = null
  private var activeAudioFocusRequest: AudioFocusRequest? = null

  private var speechRecognizer: SpeechRecognizer? = null
  private var recognizerIntent: Intent? = null
  private var availableAgents: List<AgentProfile> = emptyList()
  @Volatile private var currentActiveAgent: AgentProfile = AgentProfile()
  private var onTranscriptReady: ((String, String?) -> Unit)? = null
  private var onInterruptCallback: (() -> Unit)? = null

  @Volatile private var monitorRunning = false
  private var monitorThread: Thread? = null

  private data class PendingTtsPayload(
    val text: String,
    val agent: AgentProfile?,
    val provider: ProviderConfig?,
  )

  private val restartRunnable = Runnable {
    val st = _state.value
    if (st.active && !st.speaking && !st.taskRunning && !st.micMuted) {
      startListeningInternal()
    }
  }

  init {
    initTts()
  }

  private fun initTts(enginePackage: String? = null) {
    if (ttsInitializing) return
    ttsInitializing = true
    runCatching {
      tts?.shutdown()
      val targetPkg = enginePackage ?: "com.google.android.tts".takeIf { pkgInstalled(it) }
      tts = if (targetPkg.isNullOrBlank()) {
        TextToSpeech(appContext, this)
      } else {
        TextToSpeech(appContext, this, targetPkg)
      }
    }.onFailure { err ->
      ttsInitializing = false
      ttsReady = false
      _state.value = _state.value.copy(
        ttsReady = false,
        lastError = "Text-to-Speech unavailable: ${err.message}",
      )
    }
  }

  private fun pkgInstalled(pkg: String): Boolean = runCatching {
    appContext.packageManager.getPackageInfo(pkg, 0)
    true
  }.getOrDefault(false)

  override fun onInit(status: Int) {
    ttsInitializing = false
    if (status == TextToSpeech.SUCCESS) {
      ttsReady = true
      runCatching {
        tts?.setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build(),
        )
      }
      applySafeLocale(tts, Locale.US)
      tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
          ttsStartedAtMs = System.currentTimeMillis()
          mainHandler.post {
            _state.value = _state.value.copy(speaking = true, listening = false, lastError = null)
            startBargeInMonitor()
          }
        }

        override fun onDone(utteranceId: String?) {
          finishSpeechPlaybackAndResumeConversation()
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
          handleTtsPlaybackError()
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
          handleTtsPlaybackError()
        }
      })

      _state.value = _state.value.copy(ttsReady = true, lastError = null)
      val queued = pendingSpeech
      if (queued != null) {
        pendingSpeech = null
        speakForAgent(queued.text, queued.agent, queued.provider)
      }
    } else {
      ttsReady = false
      if (!triedGoogleFallback) {
        triedGoogleFallback = true
        mainHandler.post { initTts(null) }
      } else {
        _state.value = _state.value.copy(
          ttsReady = false,
          speaking = false,
          lastError = "Android Text-to-Speech failed to initialize. Check Settings -> Accessibility -> Text-to-speech.",
        )
      }
    }
  }

  private fun finishSpeechPlaybackAndResumeConversation() {
    mainHandler.post {
      stopBargeInMonitor()
      abandonVoiceAudioFocus()
      _state.value = _state.value.copy(speaking = false)
      val st = _state.value
      if (st.active && !st.taskRunning) {
        if (st.voiceMode == VoiceListeningMode.SINGLE) {
          stopVoiceSession()
        } else if (st.continuousMode && !st.micMuted) {
          scheduleListeningRestart(220L)
        }
      }
    }
  }

  private fun handleTtsPlaybackError() {
    mainHandler.post {
      stopBargeInMonitor()
      abandonVoiceAudioFocus()
      _state.value = _state.value.copy(
        speaking = false,
        lastError = "Could not play voice audio. Check device TTS voice data.",
      )
      val st = _state.value
      if (st.active && st.continuousMode && !st.taskRunning && !st.micMuted) {
        scheduleListeningRestart(340L)
      }
    }
  }

  fun voicesForProvider(providerType: ProviderType): List<String> = when (providerType) {
    ProviderType.OPENAI -> listOf(
      "Onyx (Deep Male • Natural)",
      "Ash (Calm Male • Studio)",
      "Echo (Deep Baritone)",
      "Alloy (Balanced)",
      "Nova (Bright)",
      "Shimmer (Soft)",
      "Hinglish Natural",
    )
    ProviderType.GEMINI, ProviderType.GPT6_ASTRA -> listOf(
      "Orus (Deep Male • Natural)",
      "Charon (Deep Male • Calm)",
      "Fenrir (Bold Male • Studio)",
      "Aoede (Warm)",
      "Kore (Crisp)",
      "Puck (Energetic)",
      "Hinglish Natural",
    )
    else -> listOf(
      "Deep Male (Natural)",
      "Warm Male (Studio)",
      "Hinglish Natural",
      "Natural Female (Warm)",
      "en-US-Standard",
      "en-GB-Studio",
      "Warm Alto",
      "Deep Baritone",
    )
  }

  fun updateActiveAgent(agent: AgentProfile) {
    currentActiveAgent = agent
    _state.value = _state.value.copy(activeAgentName = agent.name)
  }

  fun setMicMuted(muted: Boolean) {
    _state.value = _state.value.copy(micMuted = muted, partialTranscript = "", micRmsDb = 0f)
    if (muted) {
      mainHandler.removeCallbacks(restartRunnable)
      mainHandler.post {
        runCatching { speechRecognizer?.cancel() }
        _state.value = _state.value.copy(listening = false)
      }
    } else if (_state.value.active && !_state.value.speaking && !_state.value.taskRunning) {
      scheduleListeningRestart(120L)
    }
  }

  fun setTaskRunning(running: Boolean) {
    _state.value = _state.value.copy(taskRunning = running)
    if (running) {
      mainHandler.removeCallbacks(restartRunnable)
      mainHandler.post { runCatching { speechRecognizer?.cancel() } }
      _state.value = _state.value.copy(listening = false)
    } else if (!_state.value.speaking) {
      stopBargeInMonitor()
      val st = _state.value
      if (st.active) {
        if (st.voiceMode == VoiceListeningMode.SINGLE) {
          stopVoiceSession()
        } else if (st.continuousMode && !st.listening && !st.micMuted) {
          scheduleListeningRestart(240L)
        }
      }
    }
  }

  fun startVoiceSession(
    agents: List<AgentProfile>,
    activeAgent: AgentProfile? = agents.firstOrNull(),
    mode: VoiceListeningMode = VoiceListeningMode.ALWAYS,
    continuous: Boolean = (mode == VoiceListeningMode.ALWAYS),
    requireWakeWord: Boolean = (mode == VoiceListeningMode.ALWAYS),
    onInterruptRequested: (() -> Unit)? = null,
    onTranscript: (transcript: String, matchedAgentId: String?) -> Unit,
  ) {
    availableAgents = agents
    if (activeAgent != null) {
      currentActiveAgent = activeAgent
    }
    onInterruptCallback = onInterruptRequested
    onTranscriptReady = onTranscript
    _state.value = _state.value.copy(
      active = true,
      micMuted = false,
      continuousMode = continuous,
      voiceMode = mode,
      requireWakeWord = requireWakeWord,
      activeAgentName = currentActiveAgent.name,
      lastError = null,
      partialTranscript = "",
      micRmsDb = 0f,
    )
    if (!ttsReady && !ttsInitializing) {
      triedGoogleFallback = false
      initTts()
    }
    mainHandler.post { startListeningInternal() }
  }

  fun triggerBargeInInterrupt() {
    mainHandler.removeCallbacks(restartRunnable)
    stopAllPlayback()
    _state.value = _state.value.copy(
      speaking = false,
      taskRunning = false,
      partialTranscript = "",
    )
    onInterruptCallback?.invoke()
    if (_state.value.active && !_state.value.micMuted) {
      scheduleListeningRestart(160L)
    }
  }

  fun interruptSpeech() {
    stopAllPlayback()
    _state.value = _state.value.copy(speaking = false)
  }

  private fun stopAllPlayback() {
    stopBargeInMonitor()
    cloudSynthJob?.cancel()
    cloudSynthJob = null
    runCatching {
      cloudAudioPlayer?.stop()
      cloudAudioPlayer?.release()
    }
    cloudAudioPlayer = null
    runCatching { tts?.stop() }
    abandonVoiceAudioFocus()
  }

  fun stopVoiceSession() {
    mainHandler.removeCallbacks(restartRunnable)
    stopAllPlayback()
    mainHandler.post {
      runCatching {
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
      }
      speechRecognizer = null
      recognizerIntent = null
    }
    _state.value = VoiceSessionState(active = false, ttsReady = ttsReady)
  }

  fun speakForAgent(
    text: String,
    agent: AgentProfile?,
    provider: ProviderConfig? = null,
  ) {
    val clean = text
      .replace(Regex("[*#`>_~]"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
      .take(900)
    if (clean.isBlank()) return

    _state.value = _state.value.copy(
      listening = false,
      speaking = true,
      taskRunning = false,
      lastAiReply = clean,
      lastError = null,
    )

    val prov = provider
    val openAiVoice = mapToOpenAiSpeechVoice(agent?.voiceName.orEmpty())
    val openAiKey = if (prov != null && prov.resolvedType() == ProviderType.OPENAI) {
      SecureKeyVault(appContext).getSecret(prov.id)
    } else ""

    if (openAiKey.isNotBlank() && OfflineAssistantEngine.isOnlineActive(appContext)) {
      val baseUrl = prov!!.baseUrl.ifBlank { ProviderType.OPENAI.defaultBaseUrl }.trimEnd('/')
      cloudSynthJob?.cancel()
      cloudSynthJob = engineScope.launch {
        val played = trySpeakViaOpenAiAudio(baseUrl, openAiKey, openAiVoice, clean)
        if (!played) {
          withContext(Dispatchers.Main) { speakViaAndroidTts(clean, agent, prov) }
        }
      }
      return
    }

    speakViaAndroidTts(clean, agent, prov)
  }

  private fun trySpeakViaOpenAiAudio(
    baseUrl: String,
    apiKey: String,
    voiceId: String,
    text: String,
  ): Boolean {
    return runCatching {
      val payload = JSONObject().apply {
        put("model", "tts-1")
        put("input", text)
        put("voice", voiceId)
        put("response_format", "mp3")
      }
      val req = Request.Builder()
        .url("$baseUrl/audio/speech")
        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Authorization", "Bearer $apiKey")
        .build()

      val bytes = httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return false
        resp.body?.bytes() ?: return false
      }
      if (bytes.isEmpty()) return false

      val tempFile = File(appContext.cacheDir, "cosmic_tts_${System.currentTimeMillis() % 10000}.mp3")
      FileOutputStream(tempFile).use { it.write(bytes) }

      mainHandler.post {
        mainHandler.removeCallbacks(restartRunnable)
        runCatching { speechRecognizer?.cancel() }
        requestVoiceAudioFocus()
        runCatching {
          cloudAudioPlayer?.release()
          val mp = MediaPlayer().apply {
            setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
            )
            setDataSource(tempFile.absolutePath)
            setOnPreparedListener { player ->
              ttsStartedAtMs = System.currentTimeMillis()
              _state.value = _state.value.copy(speaking = true, listening = false, lastError = null)
              startBargeInMonitor()
              player.start()
            }
            setOnCompletionListener { player ->
              runCatching { player.release() }
              cloudAudioPlayer = null
              runCatching { tempFile.delete() }
              finishSpeechPlaybackAndResumeConversation()
            }
            setOnErrorListener { player, _, _ ->
              runCatching { player.release() }
              cloudAudioPlayer = null
              runCatching { tempFile.delete() }
              handleTtsPlaybackError()
              true
            }
            prepareAsync()
          }
          cloudAudioPlayer = mp
        }.onFailure {
          handleTtsPlaybackError()
        }
      }
      true
    }.getOrDefault(false)
  }

  private fun speakViaAndroidTts(
    clean: String,
    agent: AgentProfile?,
    provider: ProviderConfig?,
  ) {
    if (!ttsReady || tts == null) {
      pendingSpeech = PendingTtsPayload(clean, agent, provider)
      if (!ttsInitializing) {
        triedGoogleFallback = false
        initTts()
      } else {
        _state.value = _state.value.copy(lastError = "Preparing natural voice engine...")
      }
      return
    }

    mainHandler.post {
      mainHandler.removeCallbacks(restartRunnable)
      runCatching { speechRecognizer?.cancel() }
      requestVoiceAudioFocus()

      val am = appContext.getSystemService(AudioManager::class.java)
      val mediaVol = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1
      val mutedWarning = if (mediaVol <= 0) "Media volume is 0 — turn up volume to hear voice." else null

      val params = Bundle().apply {
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
      }

      val voiceStyle = agent?.voiceName.orEmpty().lowercase(Locale.US)
      val tuning = resolveVoiceTuning(voiceStyle)
      val detectedTextLocale = detectTextScriptLocale(clean)
      val resolvedLocale = detectedTextLocale ?: tuning.locale

      val engine = tts ?: return@post
      val activeLocale = applySafeLocale(engine, resolvedLocale)
      val matchedMaleVoice = applyDistinctInstalledVoice(engine, activeLocale, voiceStyle, tuning.wantMale)

      // Natural deep male pitch: if device has genuine male neural voice, keep pitch crisp (~0.91-0.94);
      // if falling back onto neutral/default voice, shift smoothly (~0.84-0.88) without synthetic distortion.
      val finalPitch = when {
        tuning.wantMale && tuning.isDeep && matchedMaleVoice -> 0.90f
        tuning.wantMale && tuning.isDeep -> 0.84f
        tuning.wantMale && matchedMaleVoice -> 0.95f
        tuning.wantMale -> 0.89f
        else -> tuning.pitch
      }
      engine.setPitch(finalPitch)
      engine.setSpeechRate(tuning.rate)

      _state.value = _state.value.copy(
        listening = false,
        speaking = true,
        lastAiReply = clean,
        lastError = mutedWarning,
      )
      ttsStartedAtMs = System.currentTimeMillis()
      val res = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, "cosmic_${UUID.randomUUID()}")
      if (res == TextToSpeech.ERROR) {
        _state.value = _state.value.copy(
          speaking = false,
          lastError = "Voice playback error. Reinitializing TTS...",
        )
        ttsReady = false
        triedGoogleFallback = false
        pendingSpeech = PendingTtsPayload(clean, agent, provider)
        initTts()
      }
    }
  }

  fun resolveVoiceTuning(voiceStyleRaw: String): VoiceTuning {
    val s = voiceStyleRaw.lowercase(Locale.US)
    return when {
      s.contains("india") || s.contains("in-") || s.contains("hinglish") ->
        VoiceTuning(Locale("en", "IN"), pitch = 0.98f, rate = 0.97f, wantMale = false, isDeep = false)
      s.contains("gb") ->
        VoiceTuning(Locale.UK, pitch = 0.96f, rate = 0.96f, wantMale = false, isDeep = false)
      s.contains("charon") || s.contains("orus") || s.contains("onyx") || s.contains("echo") || s.contains("deep") || s.contains("baritone") ->
        VoiceTuning(Locale.US, pitch = 0.88f, rate = 0.94f, wantMale = true, isDeep = true)
      s.contains("fenrir") || s.contains("ash") || s.contains("bold") || s.contains("male") ->
        VoiceTuning(Locale.US, pitch = 0.93f, rate = 0.97f, wantMale = true, isDeep = false)
      s.contains("nova") || s.contains("kore") || s.contains("shimmer") || s.contains("bright") || s.contains("soft") ->
        VoiceTuning(Locale.US, pitch = 1.08f, rate = 1.01f, wantMale = false, isDeep = false)
      s.contains("puck") || s.contains("fast") || s.contains("energetic") ->
        VoiceTuning(Locale.US, pitch = 1.04f, rate = 1.08f, wantMale = false, isDeep = false)
      s.contains("aoede") || s.contains("alto") || s.contains("warm") || s.contains("natural female") ->
        VoiceTuning(Locale.US, pitch = 1.02f, rate = 0.96f, wantMale = false, isDeep = false)
      else ->
        VoiceTuning(Locale.US, pitch = 0.98f, rate = 0.98f, wantMale = false, isDeep = false)
    }
  }

  private fun mapToOpenAiSpeechVoice(voiceName: String): String {
    val s = voiceName.lowercase(Locale.US)
    return when {
      s.contains("onyx") || s.contains("deep male") || s.contains("charon") || s.contains("orus") -> "onyx"
      s.contains("ash") || s.contains("warm male") || s.contains("fenrir") -> "ash"
      s.contains("echo") || s.contains("baritone") -> "echo"
      s.contains("nova") -> "nova"
      s.contains("shimmer") || s.contains("soft") -> "shimmer"
      else -> "alloy"
    }
  }

  private fun detectTextScriptLocale(text: String): Locale? = when {
    text.any { it in '\u0900'..'\u097F' } -> Locale("hi", "IN")
    text.any { it in '\u0600'..'\u06FF' } -> Locale("ar")
    text.any { it in '\u0980'..'\u09FF' } -> Locale("bn", "IN")
    text.any { it in '\u0A80'..'\u0AFF' } -> Locale("gu", "IN")
    text.any { it in '\u0B80'..'\u0BFF' } -> Locale("ta", "IN")
    text.any { it in '\u0C00'..'\u0C7F' } -> Locale("te", "IN")
    text.any { it in '\u0A00'..'\u0A7F' } -> Locale("pa", "IN")
    text.any { it in '\u0400'..'\u04FF' } -> Locale("ru", "RU")
    text.any { it in '\u3040'..'\u30FF' } -> Locale.JAPANESE
    text.any { it in '\uAC00'..'\uD7AF' } -> Locale.KOREAN
    text.any { it in '\u4E00'..'\u9FFF' } -> Locale.SIMPLIFIED_CHINESE
    else -> null
  }

  private fun applySafeLocale(engine: TextToSpeech?, desired: Locale): Locale {
    if (engine == null) return Locale.US
    val candidates = listOf(desired, Locale.US, Locale.ENGLISH, Locale.getDefault())
    for (loc in candidates) {
      val avail = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
      if (avail >= TextToSpeech.LANG_AVAILABLE) {
        runCatching { engine.language = loc }
        return loc
      }
    }
    return Locale.US
  }

  /**
   * Selects the most natural neural/studio voice matching gender & locale.
   * Returns true if a male-identified Android voice was matched cleanly.
   */
  private fun applyDistinctInstalledVoice(
    engine: TextToSpeech,
    locale: Locale,
    voiceStyle: String,
    wantMale: Boolean,
  ): Boolean {
    return runCatching {
      val online = OfflineAssistantEngine.isOnlineActive(appContext)
      val pool = engine.voices.orEmpty().filter { v ->
        v.locale.language == locale.language && (online || !v.isNetworkConnectionRequired)
      }
      if (pool.isEmpty()) return false

      val localeMatched = pool.filter { it.locale.country.equals(locale.country, ignoreCase = true) }
        .ifEmpty { pool }

      fun isLikelyMaleVoice(v: Voice): Boolean {
        val n = v.name.lowercase(Locale.US)
        val features = v.features.orEmpty().joinToString(" ").lowercase(Locale.US)
        if (features.contains("female") || n.contains("female")) return false
        return n.contains("male") ||
          features.contains("male") ||
          n.contains("-iom") ||
          n.contains("-iol") ||
          n.contains("-tpd") ||
          n.contains("-ene") ||
          n.contains("-hid") ||
          n.contains("-hie") ||
          n.contains("-b-") ||
          n.contains("-d-") ||
          n.endsWith("-b") ||
          n.endsWith("-d")
      }

      fun naturalScore(v: Voice): Int {
        val n = v.name.lowercase(Locale.US)
        var score = v.quality
        if (n.contains("neural") || n.contains("wavenet") || n.contains("studio")) score += 250
        if (n.contains("-iom") || n.contains("-iol") || n.contains("-tpd") || n.contains("-tpf") || n.contains("-sfg")) score += 120
        if (v.isNetworkConnectionRequired && online) score += 90 // Google cloud/neural voices sound vastly more natural
        if (wantMale && isLikelyMaleVoice(v)) score += 400
        if (!wantMale && !isLikelyMaleVoice(v)) score += 300
        return score
      }

      val sorted = localeMatched.sortedWith(compareByDescending<Voice> { naturalScore(it) }.thenBy { it.name })
      val best = sorted.firstOrNull()
      if (best != null) {
        engine.voice = best
        return isLikelyMaleVoice(best)
      }
      false
    }.getOrDefault(false)
  }

  private fun requestVoiceAudioFocus() {
    runCatching {
      val am = appContext.getSystemService(AudioManager::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build(),
          )
          .build()
        activeAudioFocusRequest = req
        am.requestAudioFocus(req)
      }
    }
  }

  private fun abandonVoiceAudioFocus() {
    runCatching {
      val am = appContext.getSystemService(AudioManager::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        activeAudioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        activeAudioFocusRequest = null
      }
    }
  }

  private fun scheduleListeningRestart(delayMs: Long) {
    mainHandler.removeCallbacks(restartRunnable)
    mainHandler.postDelayed(restartRunnable, delayMs)
  }

  private fun ensurePersistentRecognizer(): SpeechRecognizer {
    val existing = speechRecognizer
    if (existing != null) return existing

    val created = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
      SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
    ) {
      runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext) }
        .getOrElse { SpeechRecognizer.createSpeechRecognizer(appContext) }
    } else {
      SpeechRecognizer.createSpeechRecognizer(appContext)
    }

    created.setRecognitionListener(object : RecognitionListener {
      override fun onReadyForSpeech(params: Bundle?) {
        _state.value = _state.value.copy(listening = true, lastError = null, micRmsDb = 0f)
      }

      override fun onBeginningOfSpeech() {
        if (_state.value.speaking && System.currentTimeMillis() - ttsStartedAtMs > 550L) {
          triggerBargeInInterrupt()
        }
      }

      override fun onRmsChanged(rmsdB: Float) {
        // Normalize [-2f..10f] Android speech RMS dB into smooth [0f..1f] visualizer amplitude
        val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        _state.value = _state.value.copy(micRmsDb = norm)
      }

      override fun onBufferReceived(buffer: ByteArray?) {}

      override fun onEndOfSpeech() {
        _state.value = _state.value.copy(listening = false, micRmsDb = 0f)
      }

      override fun onError(error: Int) {
        _state.value = _state.value.copy(listening = false, micRmsDb = 0f)
        val st = _state.value
        if (!st.active || st.micMuted) return
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
          _state.value = st.copy(active = false, lastError = "Microphone permission denied.")
          return
        }
        val msg = when (error) {
          SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network unstable — switching/retrying voice..."
          SpeechRecognizer.ERROR_AUDIO -> "Microphone busy — retrying..."
          SpeechRecognizer.ERROR_SERVER -> "Speech recognizer hiccup — reconnecting..."
          else -> null
        }
        if (msg != null) {
          _state.value = _state.value.copy(lastError = msg)
        }
        if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
          runCatching {
            speechRecognizer?.destroy()
          }
          speechRecognizer = null
        }
        if (st.continuousMode && !st.speaking && !st.taskRunning) {
          val delay = when (error) {
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 650L
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 180L
            else -> 750L
          }
          scheduleListeningRestart(delay)
        }
      }

      override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val spoken = matches.firstOrNull()?.trim().orEmpty()
        _state.value = _state.value.copy(listening = false, partialTranscript = "", micRmsDb = 0f)
        if (spoken.isNotBlank()) {
          handleFinalTranscript(spoken)
        } else {
          val after = _state.value
          if (after.active && after.continuousMode && !after.speaking && !after.taskRunning && !after.micMuted) {
            scheduleListeningRestart(200L)
          }
        }
      }

      override fun onPartialResults(partialResults: Bundle?) {
        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        if (partial.isNotBlank()) {
          _state.value = _state.value.copy(partialTranscript = partial)
        }
      }

      override fun onEvent(eventType: Int, params: Bundle?) {}
    })

    speechRecognizer = created
    return created
  }

  private fun startListeningInternal() {
    val st = _state.value
    if (!st.active || st.speaking || st.taskRunning || st.micMuted) return
    val hasMic = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      _state.value = st.copy(
        active = false,
        listening = false,
        lastError = "Microphone permission required for voice conversation.",
      )
      return
    }
    if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
      _state.value = st.copy(
        active = false,
        listening = false,
        lastError = "Speech service unavailable. Check Google Speech Recognition in Android Settings.",
      )
      return
    }

    runCatching {
      val sr = ensurePersistentRecognizer()
      val intent = (recognizerIntent ?: Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        // Conversational VAD pauses (~1.75s) instead of YouTube's abrupt search cutoff
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1750L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 900L)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !OfflineAssistantEngine.isOnlineActive(appContext))
      }
      recognizerIntent = intent
      sr.startListening(intent)
    }.onFailure { err ->
      runCatching { speechRecognizer?.destroy() }
      speechRecognizer = null
      _state.value = _state.value.copy(listening = false, lastError = err.message)
      if (_state.value.active && _state.value.continuousMode && !_state.value.micMuted) {
        scheduleListeningRestart(600L)
      }
    }
  }

  fun handleFinalTranscript(spoken: String) {
    val cleanSpoken = spoken.trim()
    if (cleanSpoken.isBlank()) return
    val lower = cleanSpoken.lowercase(Locale.US)
    if (isInterruptPhrase(lower)) {
      triggerBargeInInterrupt()
      return
    }
    if (lower == "stop voice" || lower == "voice off" || lower == "voice band karo" || lower == "end voice chat") {
      stopVoiceSession()
      return
    }

    val curState = _state.value
    if (curState.requireWakeWord) {
      val (matched, strippedCommand) = matchActiveAgentWakeWord(cleanSpoken, currentActiveAgent)
      if (!matched) {
        if (curState.continuousMode && !curState.speaking && !curState.taskRunning && !curState.micMuted) {
          scheduleListeningRestart(220L)
        }
        return
      }
      val resolvedPrompt = strippedCommand.ifBlank { "Hello" }
      _state.value = curState.copy(
        listening = false,
        taskRunning = true,
        lastUserSpoken = resolvedPrompt,
        detectedWakeWord = currentActiveAgent.wakeWord.ifBlank { currentActiveAgent.name },
      )
      onTranscriptReady?.invoke(resolvedPrompt, currentActiveAgent.id)
    } else {
      val matchedAgent = availableAgents.firstOrNull { agent ->
        matchActiveAgentWakeWord(cleanSpoken, agent).first
      }
      _state.value = curState.copy(
        listening = false,
        taskRunning = true,
        lastUserSpoken = cleanSpoken,
        detectedWakeWord = matchedAgent?.let { it.wakeWord.ifBlank { it.name } },
      )
      onTranscriptReady?.invoke(cleanSpoken, matchedAgent?.id)
    }
  }

  private fun isInterruptPhrase(lower: String): Boolean {
    val phrases = listOf("stop", "ruko", "cancel task", "band karo", "wait", "interrupt")
    return phrases.any { lower == it || lower.startsWith("$it ") }
  }

  private fun startBargeInMonitor() {
    if (monitorRunning || !_state.value.active || !_state.value.speaking) return
    val hasMic = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic) return

    monitorRunning = true
    monitorThread = thread(start = true, isDaemon = true, name = "CosmicBargeIn") {
      val sampleRate = 16000
      val minBuf = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(2048)

      var recorder: AudioRecord? = null
      try {
        recorder = AudioRecord(
          MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          sampleRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          minBuf,
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
          return@thread
        }
        recorder.startRecording()
        val buf = ShortArray(minBuf / 2)
        var hotFrames = 0
        while (monitorRunning && _state.value.speaking && _state.value.active) {
          val read = recorder.read(buf, 0, buf.size)
          val elapsedSinceTtsStart = System.currentTimeMillis() - ttsStartedAtMs
          if (read > 0 && elapsedSinceTtsStart > 650L) {
            var sumSq = 0.0
            for (i in 0 until read) {
              val s = buf[i].toDouble()
              sumSq += s * s
            }
            val rms = sqrt(sumSq / read)
            if (rms > 6000.0) {
              hotFrames++
              if (hotFrames >= 4) {
                monitorRunning = false
                mainHandler.post { triggerBargeInInterrupt() }
                break
              }
            } else {
              hotFrames = 0
            }
          }
          Thread.sleep(55L)
        }
      } catch (_: Throwable) {
      } finally {
        monitorRunning = false
        runCatching {
          recorder?.stop()
          recorder?.release()
        }
      }
    }
  }

  private fun stopBargeInMonitor() {
    monitorRunning = false
    monitorThread?.interrupt()
    monitorThread = null
  }

  fun shutdown() {
    stopVoiceSession()
    runCatching { tts?.shutdown() }
    tts = null
    ttsReady = false
  }

  data class VoiceTuning(
    val locale: Locale,
    val pitch: Float,
    val rate: Float,
    val wantMale: Boolean,
    val isDeep: Boolean,
  )

  companion object {
    fun matchActiveAgentWakeWord(spoken: String, activeAgent: AgentProfile): Pair<Boolean, String> {
      val trimmed = spoken.trim()
      if (trimmed.isBlank()) return false to ""

      val aliases = buildSet {
        activeAgent.wakeWord.split(',', '/', ';').forEach { w ->
          val clean = w.trim()
          if (clean.isNotBlank()) add(clean)
        }
        val cleanName = activeAgent.name.substringBefore(" (").trim()
        if (cleanName.isNotBlank()) add(cleanName)
      }

      for (alias in aliases) {
        val pattern = Regex("(?i)(?:\\bhey\\s+|\\bok\\s+|\\bhi\\s+)?\\b${Regex.escape(alias)}\\b[,.:!?\\s]*")
        val match = pattern.find(trimmed)
        if (match != null) {
          val remaining = trimmed.removeRange(match.range).trim()
          return true to remaining
        }
      }
      return false to ""
    }
  }
}
