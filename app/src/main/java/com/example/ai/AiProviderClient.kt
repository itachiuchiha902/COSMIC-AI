package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.model.PendingAttachment
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.security.SecureKeyVault
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class AiGenerationResult(
  val text: String,
  val estimatedTokens: Long,
  val modelUsed: String,
)

data class ImageGenSpec(
  val aspectRatio: String = "1:1",
  val resolution: String = "1K",
  val style: String = "Cosmic Digital Art",
)

class AiProviderClient(
  private val keyVault: SecureKeyVault,
) {
  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .readTimeout(90, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .build()
  }

  private fun createFirebaseModel(
    modelName: String,
    level: ThinkingLevel,
    systemInstructionText: String?,
  ): GenerativeModel = Firebase.ai.generativeModel(
    modelName = modelName,
    generationConfig = generationConfig {
      thinkingConfig = thinkingConfig {
        thinkingLevel = level
      }
    },
    systemInstruction = systemInstructionText?.takeIf { it.isNotBlank() }?.let { sys ->
      content { text(sys) }
    },
  )

  private fun isTransientAiFailure(e: Exception): Boolean {
    if (e is RequestTimeoutException || e is QuotaExceededException) return true
    if (e is ServerException) {
      val msg = e.message.orEmpty().lowercase()
      if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
      return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
        listOf("unavailable", "overloaded", "high demand", "resource exhausted", "quota", "rate limit")
          .any { it in msg }
    }
    return false
  }

  suspend fun testConnection(
    providerType: ProviderType,
    apiKey: String,
    baseUrl: String,
    modelId: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    try {
      when (providerType) {
        ProviderType.COSMIC_CLOUD -> {
          val model = createFirebaseModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, null)
          val res = withTimeout(25_000L) { model.generateContent("Reply with OK.") }
          val reply = res.text?.trim().orEmpty()
          if (reply.isNotBlank()) Result.success("Cosmic Cloud Connected ($reply)")
          else Result.failure(IllegalStateException("Empty response from Cosmic Cloud"))
        }
        ProviderType.GEMINI -> {
          require(apiKey.isNotBlank()) { "Gemini API key is required." }
          val url = "${baseUrl.ifBlank { providerType.defaultBaseUrl }.trimEnd('/')}/v1beta/models?key=$apiKey"
          val req = Request.Builder().url(url).get().build()
          httpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) Result.success("Gemini REST Connected (HTTP ${resp.code})")
            else Result.failure(IllegalStateException("HTTP ${resp.code}: ${resp.body?.string()?.take(200)}"))
          }
        }
        ProviderType.OPENAI, ProviderType.META_LLAMA, ProviderType.CUSTOM -> {
          require(apiKey.isNotBlank()) { "API key is required." }
          val root = baseUrl.ifBlank { providerType.defaultBaseUrl }.trimEnd('/')
          val req = Request.Builder()
            .url("$root/v1/models")
            .header("Authorization", "Bearer $apiKey")
            .get()
            .build()
          httpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) Result.success("Connected to $root (HTTP ${resp.code})")
            else {
              // Fallback tiny chat probe for endpoints without /v1/models
              val probeBody = JSONObject().apply {
                put("model", modelId.ifBlank { "gpt-4o-mini" })
                put("max_tokens", 8)
                put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Hi")))
              }.toString().toRequestBody(JSON_MEDIA)
              val probeReq = Request.Builder()
                .url("$root/v1/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .post(probeBody)
                .build()
              httpClient.newCall(probeReq).execute().use { probeResp ->
                if (probeResp.isSuccessful) Result.success("Endpoint Verified (HTTP ${probeResp.code})")
                else Result.failure(IllegalStateException("HTTP ${probeResp.code}: ${probeResp.body?.string()?.take(220)}"))
              }
            }
          }
        }
        ProviderType.ANTHROPIC -> {
          require(apiKey.isNotBlank()) { "Anthropic API key is required." }
          val root = baseUrl.ifBlank { providerType.defaultBaseUrl }.trimEnd('/')
          val body = JSONObject().apply {
            put("model", modelId.ifBlank { "claude-3-5-haiku-20241022" })
            put("max_tokens", 16)
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Reply OK.")))
          }.toString().toRequestBody(JSON_MEDIA)
          val req = Request.Builder()
            .url("$root/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(body)
            .build()
          httpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) Result.success("Anthropic Claude Connected")
            else Result.failure(IllegalStateException("HTTP ${resp.code}: ${resp.body?.string()?.take(220)}"))
          }
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Connection test failed", e)
      Result.failure(e)
    }
  }

  suspend fun streamChatCompletion(
    provider: ProviderConfig,
    modelOverride: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
    thinkHarder: Boolean,
    onDelta: suspend (String) -> Unit,
  ): AiGenerationResult {
    val type = provider.resolvedType()
    val modelId = modelOverride.ifBlank { provider.selectedModel }.ifBlank { "gemini-4-hydrogen" }
    val apiKey = keyVault.getSecret(provider.id)

    return when (type) {
      ProviderType.COSMIC_CLOUD -> streamFirebaseAiLogic(
        modelId = modelId,
        systemPrompt = systemPrompt,
        history = history,
        userPrompt = userPrompt,
        attachments = attachments,
        thinkHarder = thinkHarder,
        onDelta = onDelta,
      )
      ProviderType.GEMINI -> {
        if (apiKey.isBlank()) {
          // Graceful fallback to Firebase AI Logic if user hasn't added a separate Gemini key yet
          streamFirebaseAiLogic(modelId, systemPrompt, history, userPrompt, attachments, thinkHarder, onDelta)
        } else {
          streamGeminiRest(apiKey, provider.baseUrl, modelId, systemPrompt, history, userPrompt, attachments, thinkHarder, onDelta)
        }
      }
      ProviderType.OPENAI, ProviderType.META_LLAMA, ProviderType.CUSTOM -> {
        require(apiKey.isNotBlank()) { "API key missing for ${provider.displayName}. Configure it in Settings -> Providers." }
        streamOpenAiCompatible(
          apiKey = apiKey,
          baseUrl = provider.baseUrl.ifBlank { type.defaultBaseUrl },
          modelId = modelId,
          systemPrompt = systemPrompt,
          history = history,
          userPrompt = userPrompt,
          attachments = attachments,
          thinkHarder = thinkHarder,
          onDelta = onDelta,
        )
      }
      ProviderType.ANTHROPIC -> {
        require(apiKey.isNotBlank()) { "API key missing for ${provider.displayName}. Configure it in Settings -> Providers." }
        streamAnthropic(
          apiKey = apiKey,
          baseUrl = provider.baseUrl.ifBlank { type.defaultBaseUrl },
          modelId = modelId,
          systemPrompt = systemPrompt,
          history = history,
          userPrompt = userPrompt,
          attachments = attachments,
          thinkHarder = thinkHarder,
          onDelta = onDelta,
        )
      }
    }
  }

  private suspend fun streamFirebaseAiLogic(
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
    thinkHarder: Boolean,
    onDelta: suspend (String) -> Unit,
  ): AiGenerationResult {
    val safeModel = if (modelId.startsWith("gemini-")) modelId else "gemini-4-hydrogen"
    val primaryLevel = when {
      safeModel == "gemini-3.5-flash-lite" && !thinkHarder -> ThinkingLevel.MINIMAL
      thinkHarder -> ThinkingLevel.HIGH
      else -> ThinkingLevel.LOW
    }
    val primary = createFirebaseModel(safeModel, primaryLevel, systemPrompt)
    val fallback = createFirebaseModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemPrompt)

    val chatHistory = history.takeLast(14).map { msg ->
      val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "model"
      content(role) { text(msg.content) }
    }
    val userContent = content("user") {
      val enriched = buildString {
        append(userPrompt)
        attachments.filter { !it.textContent.isNullOrBlank() }.forEach { att ->
          append("\n\n[Attached File: ${att.label}]\n${att.textContent?.take(12000)}")
        }
      }
      text(enriched)
      attachments.mapNotNull { it.bitmap }.take(4).forEach { bmp ->
        image(bmp)
      }
    }

    suspend fun runAttempt(model: GenerativeModel): String {
      val buffer = StringBuilder()
      val chat = model.startChat(history = chatHistory)
      chat.sendMessageStream(userContent).collect { chunk ->
        val delta = chunk.text
        if (!delta.isNullOrEmpty()) {
          buffer.append(delta)
          onDelta(buffer.toString())
        }
      }
      return buffer.toString()
    }

    val text = try {
      withTimeout(if (thinkHarder) 40_000L else 25_000L) {
        runAttempt(primary)
      }
    } catch (e: TimeoutCancellationException) {
      currentCoroutineContext().ensureActive()
      Log.w(TAG, "Primary Firebase AI model timed out; failing over to gemini-3.5-flash-lite", e)
      withTimeout(35_000L) { runAttempt(fallback) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isTransientAiFailure(e)) throw e
      Log.w(TAG, "Primary Firebase AI model transient error; failing over", e)
      withTimeout(35_000L) { runAttempt(fallback) }
    }

    val estTokens = ((systemPrompt.length + userPrompt.length + text.length) / 4L).coerceAtLeast(1L)
    return AiGenerationResult(text = text, estimatedTokens = estTokens, modelUsed = safeModel)
  }

  private suspend fun streamGeminiRest(
    apiKey: String,
    baseUrl: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
    thinkHarder: Boolean,
    onDelta: suspend (String) -> Unit,
  ): AiGenerationResult = withContext(Dispatchers.IO) {
    val root = baseUrl.ifBlank { ProviderType.GEMINI.defaultBaseUrl }.trimEnd('/')
    val contents = JSONArray()
    history.takeLast(14).forEach { msg ->
      val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "model"
      contents.put(
        JSONObject().put("role", role).put(
          "parts",
          JSONArray().put(JSONObject().put("text", msg.content)),
        ),
      )
    }

    val userParts = JSONArray()
    val combinedPrompt = buildString {
      append(userPrompt)
      attachments.filter { !it.textContent.isNullOrBlank() }.forEach {
        append("\n\n[Attached File: ${it.label}]\n${it.textContent?.take(12000)}")
      }
    }
    userParts.put(JSONObject().put("text", combinedPrompt))
    attachments.mapNotNull { it.bitmap }.take(4).forEach { bmp ->
      userParts.put(
        JSONObject().put(
          "inlineData",
          JSONObject().put("mimeType", "image/jpeg").put("data", bitmapToBase64Jpeg(bmp)),
        ),
      )
    }
    contents.put(JSONObject().put("role", "user").put("parts", userParts))

    val payload = JSONObject().apply {
      if (systemPrompt.isNotBlank()) {
        put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
      }
      put("contents", contents)
      if (thinkHarder) {
        put("generationConfig", JSONObject().put("thinkingConfig", JSONObject().put("thinkingBudget", 2048)))
      }
    }

    val req = Request.Builder()
      .url("$root/v1beta/models/$modelId:streamGenerateContent?alt=sse&key=$apiKey")
      .post(payload.toString().toRequestBody(JSON_MEDIA))
      .build()

    val buffer = StringBuilder()
    httpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) {
        throw IllegalStateException("Gemini API HTTP ${resp.code}: ${resp.body?.string()?.take(300)}")
      }
      val reader = BufferedReader(InputStreamReader(resp.body!!.byteStream()))
      var line: String?
      while (reader.readLine().also { line = it } != null) {
        currentCoroutineContext().ensureActive()
        val trimmed = line.orEmpty().trim()
        if (trimmed.startsWith("data:")) {
          val jsonStr = trimmed.removePrefix("data:").trim()
          if (jsonStr == "[DONE]" || jsonStr.isEmpty()) continue
          val obj = JSONObject(jsonStr)
          val parts = obj.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
          if (parts != null) {
            for (i in 0 until parts.length()) {
              val t = parts.optJSONObject(i)?.optString("text", "").orEmpty()
              if (t.isNotEmpty()) {
                buffer.append(t)
                onDelta(buffer.toString())
              }
            }
          }
        }
      }
    }
    val text = buffer.toString()
    val tokens = ((systemPrompt.length + userPrompt.length + text.length) / 4L).coerceAtLeast(1L)
    AiGenerationResult(text = text, estimatedTokens = tokens, modelUsed = modelId)
  }

  private suspend fun streamOpenAiCompatible(
    apiKey: String,
    baseUrl: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
    thinkHarder: Boolean,
    onDelta: suspend (String) -> Unit,
  ): AiGenerationResult = withContext(Dispatchers.IO) {
    val root = baseUrl.trimEnd('/')
    val messages = JSONArray()
    if (systemPrompt.isNotBlank()) {
      messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
    }
    history.takeLast(14).forEach { msg ->
      val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "assistant"
      messages.put(JSONObject().put("role", role).put("content", msg.content))
    }

    val combinedText = buildString {
      append(userPrompt)
      attachments.filter { !it.textContent.isNullOrBlank() }.forEach {
        append("\n\n[Attached File: ${it.label}]\n${it.textContent?.take(12000)}")
      }
    }
    val bitmaps = attachments.mapNotNull { it.bitmap }
    if (bitmaps.isNotEmpty()) {
      val parts = JSONArray().put(JSONObject().put("type", "text").put("text", combinedText))
      bitmaps.take(3).forEach { bmp ->
        val dataUrl = "data:image/jpeg;base64,${bitmapToBase64Jpeg(bmp)}"
        parts.put(
          JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUrl)),
        )
      }
      messages.put(JSONObject().put("role", "user").put("content", parts))
    } else {
      messages.put(JSONObject().put("role", "user").put("content", combinedText))
    }

    val payload = JSONObject().apply {
      put("model", modelId)
      put("messages", messages)
      put("stream", true)
      if (thinkHarder && modelId.startsWith("o")) {
        put("reasoning_effort", "high")
      }
    }

    val req = Request.Builder()
      .url("$root/v1/chat/completions")
      .header("Authorization", "Bearer $apiKey")
      .post(payload.toString().toRequestBody(JSON_MEDIA))
      .build()

    val buffer = StringBuilder()
    httpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) {
        throw IllegalStateException("API HTTP ${resp.code}: ${resp.body?.string()?.take(300)}")
      }
      val reader = BufferedReader(InputStreamReader(resp.body!!.byteStream()))
      var line: String?
      while (reader.readLine().also { line = it } != null) {
        currentCoroutineContext().ensureActive()
        val trimmed = line.orEmpty().trim()
        if (trimmed.startsWith("data:")) {
          val jsonStr = trimmed.removePrefix("data:").trim()
          if (jsonStr == "[DONE]" || jsonStr.isEmpty()) continue
          val obj = JSONObject(jsonStr)
          val delta = obj.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("delta")
            ?.optString("content", "")
            .orEmpty()
          if (delta.isNotEmpty()) {
            buffer.append(delta)
            onDelta(buffer.toString())
          }
        }
      }
    }
    val text = buffer.toString()
    val tokens = ((systemPrompt.length + userPrompt.length + text.length) / 4L).coerceAtLeast(1L)
    AiGenerationResult(text = text, estimatedTokens = tokens, modelUsed = modelId)
  }

  private suspend fun streamAnthropic(
    apiKey: String,
    baseUrl: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
    thinkHarder: Boolean,
    onDelta: suspend (String) -> Unit,
  ): AiGenerationResult = withContext(Dispatchers.IO) {
    val root = baseUrl.trimEnd('/')
    val messages = JSONArray()
    history.takeLast(14).forEach { msg ->
      val role = if (msg.resolvedRole() == MessageRole.USER) "user" else "assistant"
      messages.put(JSONObject().put("role", role).put("content", msg.content))
    }

    val combinedText = buildString {
      append(userPrompt)
      attachments.filter { !it.textContent.isNullOrBlank() }.forEach {
        append("\n\n[Attached File: ${it.label}]\n${it.textContent?.take(12000)}")
      }
    }
    val contentArray = JSONArray()
    attachments.mapNotNull { it.bitmap }.take(3).forEach { bmp ->
      contentArray.put(
        JSONObject().put("type", "image").put(
          "source",
          JSONObject()
            .put("type", "base64")
            .put("media_type", "image/jpeg")
            .put("data", bitmapToBase64Jpeg(bmp)),
        ),
      )
    }
    contentArray.put(JSONObject().put("type", "text").put("text", combinedText))
    messages.put(JSONObject().put("role", "user").put("content", contentArray))

    val payload = JSONObject().apply {
      put("model", modelId)
      put("max_tokens", if (thinkHarder) 8192 else 4096)
      put("stream", true)
      if (systemPrompt.isNotBlank()) put("system", systemPrompt)
      if (thinkHarder) {
        put("thinking", JSONObject().put("type", "enabled").put("budget_tokens", 2048))
      }
      put("messages", messages)
    }

    val req = Request.Builder()
      .url("$root/v1/messages")
      .header("x-api-key", apiKey)
      .header("anthropic-version", "2023-06-01")
      .post(payload.toString().toRequestBody(JSON_MEDIA))
      .build()

    val buffer = StringBuilder()
    httpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) {
        throw IllegalStateException("Anthropic HTTP ${resp.code}: ${resp.body?.string()?.take(300)}")
      }
      val reader = BufferedReader(InputStreamReader(resp.body!!.byteStream()))
      var line: String?
      while (reader.readLine().also { line = it } != null) {
        currentCoroutineContext().ensureActive()
        val trimmed = line.orEmpty().trim()
        if (trimmed.startsWith("data:")) {
          val jsonStr = trimmed.removePrefix("data:").trim()
          if (jsonStr.isEmpty()) continue
          val obj = JSONObject(jsonStr)
          if (obj.optString("type") == "content_block_delta") {
            val deltaObj = obj.optJSONObject("delta")
            if (deltaObj?.optString("type") == "text_delta") {
              val chunk = deltaObj.optString("text", "")
              if (chunk.isNotEmpty()) {
                buffer.append(chunk)
                onDelta(buffer.toString())
              }
            }
          }
        }
      }
    }
    val text = buffer.toString()
    val tokens = ((systemPrompt.length + userPrompt.length + text.length) / 4L).coerceAtLeast(1L)
    AiGenerationResult(text = text, estimatedTokens = tokens, modelUsed = modelId)
  }

  suspend fun generateImage(
    provider: ProviderConfig,
    prompt: String,
    spec: ImageGenSpec,
    referenceBitmap: Bitmap? = null,
  ): Result<Bitmap> = withContext(Dispatchers.IO) {
    try {
      val fullPrompt = if (spec.style.isNotBlank()) "$prompt, style: ${spec.style}" else prompt
      when (provider.resolvedType()) {
        ProviderType.OPENAI -> {
          val apiKey = keyVault.getSecret(provider.id)
          require(apiKey.isNotBlank()) { "OpenAI API key missing." }
          val root = provider.baseUrl.ifBlank { ProviderType.OPENAI.defaultBaseUrl }.trimEnd('/')
          val size = when (spec.aspectRatio) {
            "16:9" -> "1792x1024"
            "9:16" -> "1024x1792"
            else -> "1024x1024"
          }
          val body = JSONObject().apply {
            put("model", "dall-e-3")
            put("prompt", fullPrompt)
            put("n", 1)
            put("size", size)
            put("response_format", "b64_json")
          }.toString().toRequestBody(JSON_MEDIA)
          val req = Request.Builder()
            .url("$root/v1/images/generations")
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build()
          val bmp = withTimeout(60_000L) {
            httpClient.newCall(req).execute().use { resp ->
              if (!resp.isSuccessful) {
                throw IllegalStateException("OpenAI Image HTTP ${resp.code}: ${resp.body?.string()?.take(250)}")
              }
              val b64 = JSONObject(resp.body!!.string())
                .getJSONArray("data")
                .getJSONObject(0)
                .getString("b64_json")
              val bytes = Base64.decode(b64, Base64.DEFAULT)
              BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Failed to decode image bytes")
            }
          }
          Result.success(bmp)
        }
        else -> {
          // Firebase AI Logic Nano Banana 2.1
          val aspect: AspectRatio? = when (spec.aspectRatio) {
            "16:9" -> AspectRatio.LANDSCAPE_16x9
            "9:16" -> AspectRatio.PORTRAIT_9x16
            "4:3" -> AspectRatio.LANDSCAPE_4x3
            "3:4" -> AspectRatio.PORTRAIT_3x4
            else -> null
          }
          val imgSize = when (spec.resolution) {
            "2K" -> ImageSize.SIZE_2K
            "4K" -> ImageSize.SIZE_4K
            else -> ImageSize.SIZE_1K
          }
          val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            imageConfig = ImageConfig.builder().apply {
              if (aspect != null) setAspectRatio(aspect)
              setImageSize(imgSize)
            }.build()
          }
          val model = Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = config,
          )
          val bmp = withTimeout(60_000L) {
            val response = if (referenceBitmap != null) {
              model.generateContent(
                content {
                  image(referenceBitmap)
                  text(fullPrompt)
                },
              )
            } else {
              model.generateContent(fullPrompt)
            }
            response.candidates.firstOrNull()
              ?.content?.parts?.filterIsInstance<ImagePart>()
              ?.firstOrNull()?.image
              ?: throw IllegalStateException("Model returned no image.")
          }
          Result.success(bmp)
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Image generation failed", e)
      Result.failure(e)
    }
  }

  private fun bitmapToBase64Jpeg(bitmap: Bitmap): String {
    val stream = ByteArrayOutputStream()
    val scaled = if (bitmap.width > 1280 || bitmap.height > 1280) {
      val ratio = minOf(1280f / bitmap.width, 1280f / bitmap.height)
      Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * ratio).toInt().coerceAtLeast(1),
        (bitmap.height * ratio).toInt().coerceAtLeast(1),
        true,
      )
    } else bitmap
    scaled.compress(Bitmap.CompressFormat.JPEG, 85, stream)
    return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
  }

  private companion object {
    const val TAG = "AiProviderClient"
    val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
  }
}
