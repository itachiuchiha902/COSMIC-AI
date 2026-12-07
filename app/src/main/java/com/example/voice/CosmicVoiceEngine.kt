package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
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
import com.example.data.model.ProviderType
import com.example.data.model.VoiceListeningMode
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VoiceSessionState(
  val active: Boolean = false,
  val listening: Boolean = false,
  val speaking: Boolean = false,
  val taskRunning: Boolean = false,
  val continuousMode: Boolean = true,
  val voiceMode: VoiceListeningMode = VoiceListeningMode.ALWAYS,
  val requireWakeWord: Boolean = false,
  val activeAgentName: String = "Cosmic",
  val ttsReady: Boolean = false,
  val partialTranscript: String = "",
  val detectedWakeWord: String? = null,
  val lastError: String? = null,
)

class CosmicVoiceEngine(context: Context) : TextToSpeech.OnInitListener {
  private val appContext = context.applicationContext
  private val mainHandler = Handler(Looper.getMainLooper())

  private val _state = MutableStateFlow(VoiceSessionState())
  val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private var ttsInitializing = false
  private var triedGoogleFallback = false
  private var pendingSpeech: Pair<String, AgentProfile?>? = null
  private var ttsStartedAtMs = 0L

  private var speechRecognizer: SpeechRecognizer? = null
  private var availableAgents: List<AgentProfile> = emptyList()
  @Volatile private var currentActiveAgent: AgentProfile = AgentProfile()
  private var onTranscriptReady: ((String, String?) -> Unit)? = null
  private var onInterruptCallback: (() -> Unit)? = null

  @Volatile
  private var monitorRunning = false
  private var monitorThread: Thread? = null

  private val restartRunnable = Runnable {
    if (_state.value.active && !_state.value.speaking && !_state.value.taskRunning) {
      startListeningOnce()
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
      tts = if (enginePackage.isNullOrBlank()) {
        TextToSpeech(appContext, this)
      } else {
        TextToSpeech(appContext, this, enginePackage)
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
          mainHandler.post {
            stopBargeInMonitor()
            _state.value = _state.value.copy(speaking = false)
            if (_state.value.active && !_state.value.taskRunning) {
              if (_state.value.voiceMode == VoiceListeningMode.SINGLE) {
                stopVoiceSession()
              } else if (_state.value.continuousMode) {
                scheduleListeningRestart(280L)
              }
            }
          }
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
        speakForAgent(queued.first, queued.second)
      }
    } else {
      ttsReady = false
      if (!triedGoogleFallback) {
        triedGoogleFallback = true
        val fallbackEngine = runCatching {
          tts?.engines?.firstOrNull { it.name == "com.google.android.tts" }?.name
            ?: tts?.engines?.firstOrNull()?.name
        }.getOrNull() ?: "com.google.android.tts"
        mainHandler.post { initTts(fallbackEngine) }
      } else {
        _state.value = _state.value.copy(
          ttsReady = false,
          speaking = false,
          lastError = "Android Text-to-Speech engine failed to initialize. Check Settings -> Accessibility -> Text-to-speech output.",
        )
      }
    }
  }

  private fun handleTtsPlaybackError() {
    mainHandler.post {
      stopBargeInMonitor()
      _state.value = _state.value.copy(
        speaking = false,
        lastError = "Could not play voice audio. Check device TTS voice data.",
      )
      if (_state.value.active && _state.value.continuousMode && !_state.value.taskRunning) {
        scheduleListeningRestart(360L)
      }
    }
  }

  fun voicesForProvider(providerType: ProviderType): List<String> = when (providerType) {
    ProviderType.OPENAI -> listOf("Alloy (Balanced)", "Echo (Deep)", "Nova (Bright)", "Shimmer (Soft)", "Onyx (Warm)", "Hinglish India")
    ProviderType.GEMINI -> listOf("Aoede (Warm)", "Charon (Deep)", "Fenrir (Bold)", "Kore (Crisp)", "Puck (Energetic)", "Hinglish India")
    else -> listOf("en-US-Standard", "en-IN-Neural", "en-GB-Studio", "Warm Alto", "Deep Baritone", "Fast Assistant")
  }

  fun updateActiveAgent(agent: AgentProfile) {
    currentActiveAgent = agent
    _state.value = _state.value.copy(activeAgentName = agent.name)
  }

  fun setTaskRunning(running: Boolean) {
    _state.value = _state.value.copy(taskRunning = running)
    if (running) {
      mainHandler.removeCallbacks(restartRunnable)
      mainHandler.post { runCatching { speechRecognizer?.cancel() } }
      _state.value = _state.value.copy(listening = false)
    } else if (!_state.value.speaking) {
      stopBargeInMonitor()
      if (_state.value.active) {
        if (_state.value.voiceMode == VoiceListeningMode.SINGLE) {
          stopVoiceSession()
        } else if (_state.value.continuousMode && !_state.value.listening) {
          scheduleListeningRestart(320L)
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
      continuousMode = continuous,
      voiceMode = mode,
      requireWakeWord = requireWakeWord,
      activeAgentName = currentActiveAgent.name,
      lastError = null,
      partialTranscript = "",
    )
    if (!ttsReady && !ttsInitializing) {
      triedGoogleFallback = false
      initTts()
    }
    mainHandler.post { startListeningOnce() }
  }

  fun triggerBargeInInterrupt() {
    mainHandler.removeCallbacks(restartRunnable)
    stopBargeInMonitor()
    runCatching { tts?.stop() }
    _state.value = _state.value.copy(
      speaking = false,
      taskRunning = false,
      partialTranscript = "",
    )
    onInterruptCallback?.invoke()
    if (_state.value.active) {
      scheduleListeningRestart(180L)
    }
  }

  fun interruptSpeech() {
    stopBargeInMonitor()
    runCatching { tts?.stop() }
    _state.value = _state.value.copy(speaking = false)
  }

  fun stopVoiceSession() {
    mainHandler.removeCallbacks(restartRunnable)
    stopBargeInMonitor()
    runCatching { tts?.stop() }
    mainHandler.post {
      runCatching {
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
      }
      speechRecognizer = null
    }
    _state.value = VoiceSessionState(active = false, ttsReady = ttsReady)
  }

  fun speakForAgent(text: String, agent: AgentProfile?) {
    val clean = text
      .replace(Regex("[*#`>]"), "")
      .replace(Regex("\\s+"), " ")
      .trim()
      .take(900)
    if (clean.isBlank()) return

    if (!ttsReady || tts == null) {
      pendingSpeech = clean to agent
      if (!ttsInitializing) {
        triedGoogleFallback = false
        initTts()
      } else {
        _state.value = _state.value.copy(lastError = "Starting voice engine, speaking shortly...")
      }
      return
    }

    _state.value = _state.value.copy(listening = false, speaking = true, lastError = null)
    ttsStartedAtMs = System.currentTimeMillis()

    mainHandler.post {
      mainHandler.removeCallbacks(restartRunnable)
      runCatching { speechRecognizer?.cancel() }

      val am = appContext.getSystemService(AudioManager::class.java)
      val mediaVol = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1
      val mutedWarning = if (mediaVol <= 0) "Media volume is 0 — turn up device volume to hear voice." else null

      val params = Bundle().apply {
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
      }

      val voiceStyle = agent?.voiceName.orEmpty().lowercase(Locale.US)
      val (desiredLocale, pitch, rate, wantMale) = when {
        voiceStyle.contains("india") || voiceStyle.contains("in-") || voiceStyle.contains("hinglish") ->
          VoiceTuning(Locale("en", "IN"), 1.04f, 0.98f, wantMale = false)
        voiceStyle.contains("gb") ->
          VoiceTuning(Locale.UK, 0.96f, 0.96f, wantMale = false)
        voiceStyle.contains("charon") || voiceStyle.contains("echo") || voiceStyle.contains("deep") || voiceStyle.contains("baritone") ->
          VoiceTuning(Locale.US, 0.78f, 0.93f, wantMale = true)
        voiceStyle.contains("fenrir") || voiceStyle.contains("onyx") || voiceStyle.contains("bold") ->
          VoiceTuning(Locale.US, 0.85f, 1.02f, wantMale = true)
        voiceStyle.contains("nova") || voiceStyle.contains("kore") || voiceStyle.contains("shimmer") || voiceStyle.contains("bright") || voiceStyle.contains("soft") ->
          VoiceTuning(Locale.US, 1.22f, 1.04f, wantMale = false)
        voiceStyle.contains("puck") || voiceStyle.contains("fast") || voiceStyle.contains("energetic") ->
          VoiceTuning(Locale.US, 1.14f, 1.16f, wantMale = false)
        voiceStyle.contains("aoede") || voiceStyle.contains("alto") || voiceStyle.contains("warm") ->
          VoiceTuning(Locale.US, 1.08f, 0.96f, wantMale = false)
        else ->
          VoiceTuning(Locale.US, 1.0f, 1.0f, wantMale = false)
      }

      val detectedTextLocale = detectTextScriptLocale(clean)
      val resolvedLocale = detectedTextLocale ?: desiredLocale

      val engine = tts ?: return@post
      val activeLocale = applySafeLocale(engine, resolvedLocale)
      applyDistinctInstalledVoice(engine, activeLocale, voiceStyle, wantMale)
      engine.setPitch(pitch)
      engine.setSpeechRate(rate)

      _state.value = _state.value.copy(
        listening = false,
        speaking = true,
        lastError = mutedWarning,
      )
      ttsStartedAtMs = System.currentTimeMillis()
      val res = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, "cosmic_${UUID.randomUUID()}")
      if (res == TextToSpeech.ERROR) {
        _state.value = _state.value.copy(
          speaking = false,
          lastError = "TTS failed to speak. Reinitializing voice engine...",
        )
        ttsReady = false
        triedGoogleFallback = false
        pendingSpeech = clean to agent
        initTts()
      }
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

  private fun applyDistinctInstalledVoice(
    engine: TextToSpeech,
    locale: Locale,
    voiceStyle: String,
    wantMale: Boolean,
  ) {
    runCatching {
      val installed = engine.voices.orEmpty()
        .filter { !it.isNetworkConnectionRequired && it.locale.language == locale.language }
      if (installed.isEmpty()) return

      val exactLocaleVoices = installed.filter { it.locale.country.equals(locale.country, ignoreCase = true) }
        .ifEmpty { installed }
        .sortedBy { it.name }

      val preferred: Voice? = if (exactLocaleVoices.size > 1) {
        val maleHint = exactLocaleVoices.firstOrNull {
          it.name.contains("male", ignoreCase = true) ||
            it.name.contains("sfg", ignoreCase = true) ||
            it.name.contains("-b", ignoreCase = true) ||
            it.name.contains("-d", ignoreCase = true)
        }
        val femaleHint = exactLocaleVoices.firstOrNull {
          it.name.contains("female", ignoreCase = true) ||
            it.name.contains("-a", ignoreCase = true) ||
            it.name.contains("-c", ignoreCase = true)
        }
        if (wantMale) maleHint ?: exactLocaleVoices[kotlin.math.abs(voiceStyle.hashCode()) % exactLocaleVoices.size]
        else femaleHint ?: exactLocaleVoices[kotlin.math.abs(voiceStyle.hashCode()) % exactLocaleVoices.size]
      } else {
        exactLocaleVoices.firstOrNull()
      }

      if (preferred != null) {
        engine.voice = preferred
      }
    }
  }

  private fun scheduleListeningRestart(delayMs: Long) {
    mainHandler.removeCallbacks(restartRunnable)
    mainHandler.postDelayed(restartRunnable, delayMs)
  }

  private fun startListeningOnce() {
    if (!_state.value.active || _state.value.speaking || _state.value.taskRunning) return
    val hasMic = ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      _state.value = _state.value.copy(
        active = false,
        listening = false,
        lastError = "Microphone permission required for voice chat.",
      )
      return
    }
    if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
      _state.value = _state.value.copy(
        active = false,
        listening = false,
        lastError = "Speech recognition service unavailable. Ensure Google App / Speech Services is enabled.",
      )
      return
    }

    runCatching {
      speechRecognizer?.destroy()
      val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
      speechRecognizer = sr
      sr.setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
          _state.value = _state.value.copy(listening = true, lastError = null)
        }

        override fun onBeginningOfSpeech() {
          // Only trigger barge-in if TTS is actively speaking (NOT during AI thinking!)
          if (_state.value.speaking && System.currentTimeMillis() - ttsStartedAtMs > 550L) {
            triggerBargeInInterrupt()
          }
        }

        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
          _state.value = _state.value.copy(listening = false)
        }

        override fun onError(error: Int) {
          _state.value = _state.value.copy(listening = false)
          if (!_state.value.active) return
          if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            _state.value = _state.value.copy(active = false, lastError = "Microphone permission denied.")
            return
          }
          val msg = when (error) {
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice network unreachable — retrying..."
            SpeechRecognizer.ERROR_AUDIO -> "Microphone busy — retrying..."
            SpeechRecognizer.ERROR_SERVER -> "Speech server error — retrying..."
            else -> null
          }
          if (msg != null) {
            _state.value = _state.value.copy(lastError = msg)
          }
          if (_state.value.continuousMode && !_state.value.speaking && !_state.value.taskRunning) {
            val delay = when (error) {
              SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 700L
              SpeechRecognizer.ERROR_NO_MATCH,
              SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
              SpeechRecognizer.ERROR_CLIENT -> 320L
              else -> 950L
            }
            scheduleListeningRestart(delay)
          }
        }

        override fun onResults(results: Bundle?) {
          val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
          val spoken = matches.firstOrNull()?.trim().orEmpty()
          _state.value = _state.value.copy(listening = false, partialTranscript = "")
          if (spoken.isNotBlank()) {
            handleFinalTranscript(spoken)
          } else if (_state.value.active && _state.value.continuousMode && !_state.value.speaking && !_state.value.taskRunning) {
            scheduleListeningRestart(300L)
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

      val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        if (!OfflineAssistantEngine.isNetworkAvailable(appContext)) {
          putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
      }
      sr.startListening(intent)
    }.onFailure { err ->
      _state.value = _state.value.copy(listening = false, lastError = err.message)
    }
  }

  private fun handleFinalTranscript(spoken: String) {
    val lower = spoken.lowercase(Locale.US)
    if (isInterruptPhrase(lower)) {
      triggerBargeInInterrupt()
      return
    }
    if (lower == "stop voice" || lower == "voice off" || lower == "voice band karo") {
      stopVoiceSession()
      return
    }

    val curState = _state.value
    if (curState.requireWakeWord) {
      val (matched, strippedCommand) = matchActiveAgentWakeWord(spoken, currentActiveAgent)
      if (!matched) {
        // Background voice is active, but speaker did NOT say the currently active switched agent's nickname -> stay quiet
        if (curState.continuousMode && !curState.speaking && !curState.taskRunning) {
          scheduleListeningRestart(260L)
        }
        return
      }
      val resolvedPrompt = strippedCommand.ifBlank { "Hello" }
      _state.value = curState.copy(detectedWakeWord = currentActiveAgent.wakeWord.ifBlank { currentActiveAgent.name })
      onTranscriptReady?.invoke(resolvedPrompt, currentActiveAgent.id)
    } else {
      val matchedAgent = availableAgents.firstOrNull { agent ->
        matchActiveAgentWakeWord(spoken, agent).first
      }
      if (matchedAgent != null) {
        _state.value = curState.copy(detectedWakeWord = matchedAgent.wakeWord.ifBlank { matchedAgent.name })
      }
      onTranscriptReady?.invoke(spoken, matchedAgent?.id)
    }

    mainHandler.postDelayed({
      val after = _state.value
      if (after.active && after.continuousMode && !after.speaking && !after.taskRunning && !after.listening) {
        scheduleListeningRestart(320L)
      }
    }, 350L)
  }

  private fun isInterruptPhrase(lower: String): Boolean {
    val phrases = listOf("stop", "ruko", "cancel task", "band karo", "wait", "interrupt")
    return phrases.any { lower == it || lower.startsWith("$it ") }
  }

  private fun startBargeInMonitor() {
    // Only monitor barge-in while TTS is actively speaking (never cancel AI HTTP response waiting!)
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
            if (rms > 6200.0) {
              hotFrames++
              if (hotFrames >= 5) {
                monitorRunning = false
                mainHandler.post { triggerBargeInInterrupt() }
                break
              }
            } else {
              hotFrames = 0
            }
          }
          Thread.sleep(60L)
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

  private data class VoiceTuning(
    val locale: Locale,
    val pitch: Float,
    val rate: Float,
    val wantMale: Boolean,
  )

  companion object {
    /**
     * Checks whether the spoken phrase addresses the currently switched active agent's nickname/wakeWord.
     * Supports prefixes like "Hey Jarvis ...", "Jarvis ...", "... Jarvis".
     * Returns (matched, remainingCommandWithoutWakeWord).
     */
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
