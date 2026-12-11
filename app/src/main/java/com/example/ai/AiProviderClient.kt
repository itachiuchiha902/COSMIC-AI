package com.example.ai

import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.model.PendingAttachment
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.security.SecureKeyVault
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

sealed class StreamChunk {
  data class Delta(val text: String) : StreamChunk()
  data class Completed(val fullText: String) : StreamChunk()
  data class Failed(val errorMessage: String) : StreamChunk()
}

class AiProviderClient(
  private val keyVault: SecureKeyVault,
) {
  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(90, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  fun hasSavedKey(providerId: String): Boolean =
    providerId.isNotBlank() && keyVault.getSecret(providerId).isNotBlank()

  suspend fun testConnection(
    providerType: ProviderType,
    apiKey: String,
    baseUrl: String,
    modelId: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    val cleanKey = apiKey.trim()
    val cleanBase = baseUrl.trim().ifBlank { providerType.defaultBaseUrl }.trimEnd('/')
    val cleanModel = modelId.trim().ifBlank { providerType.defaultModels.first() }

    if (providerType == ProviderType.GPT6_ASTRA && (cleanBase.startsWith("local://") || cleanKey.isBlank())) {
      return@withContext Result.success("Built-in LEGEND ready ($cleanModel) — zero API key required.")
    }

    if (providerType != ProviderType.LOCAL_GGUF && cleanKey.isBlank()) {
      return@withContext Result.failure(IllegalArgumentException("API Key is required for ${providerType.label}."))
    }

    runCatching {
      val reply = executeSingleTurn(
        providerType = providerType,
        apiKey = cleanKey.ifBlank { "local-gguf" },
        baseUrl = cleanBase,
        modelId = cleanModel,
        systemPrompt = "Reply with only: Connected.",
        history = emptyList(),
        userPrompt = "Ping",
        attachments = emptyList(),
      )
      "Connected to $cleanModel: ${reply.take(60)}"
    }
  }

  fun streamChat(
    provider: ProviderConfig,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
  ): Flow<StreamChunk> = flow {
    val type = provider.resolvedType()
    val apiKey = keyVault.getSecret(provider.id)
    val base = provider.baseUrl.ifBlank { type.defaultBaseUrl }.trimEnd('/')
    val model = provider.selectedModel.ifBlank { type.defaultModels.first() }

    if (type == ProviderType.GPT6_ASTRA && (apiKey.isBlank() || base.startsWith("local://"))) {
      emit(StreamChunk.Failed("LEGEND external API endpoint not configured; routing through built-in LEGEND."))
      return@flow
    }

    if (type != ProviderType.LOCAL_GGUF && apiKey.isBlank()) {
      emit(StreamChunk.Failed("No API key saved for ${provider.displayName}. Open Settings -> AI Providers to add your key."))
      return@flow
    }

    try {
      if (type == ProviderType.OPENAI || type == ProviderType.META_LLAMA || type == ProviderType.CUSTOM ||
        type == ProviderType.LOCAL_GGUF || type == ProviderType.GPT6_ASTRA
      ) {
        val full = streamOpenAiCompatible(
          baseUrl = base,
          apiKey = apiKey.ifBlank { "local-gguf" },
          modelId = model,
          systemPrompt = systemPrompt,
          history = history,
          userPrompt = userPrompt,
          attachments = attachments,
          temperature = provider.temperature,
          onDelta = { delta -> emit(StreamChunk.Delta(delta)) },
        )
        emit(StreamChunk.Completed(full))
      } else {
        val full = executeSingleTurn(
          providerType = type,
          apiKey = apiKey,
          baseUrl = base,
          modelId = model,
          systemPrompt = systemPrompt,
          history = history,
          userPrompt = userPrompt,
          attachments = attachments,
        )
        emit(StreamChunk.Delta(full))
        emit(StreamChunk.Completed(full))
      }
    } catch (t: Throwable) {
      emit(StreamChunk.Failed(t.message ?: "AI request failed"))
    }
  }.flowOn(Dispatchers.IO)

  suspend fun completeOnce(
    provider: ProviderConfig,
    systemPrompt: String,
    userPrompt: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    val type = provider.resolvedType()
    val apiKey = keyVault.getSecret(provider.id)
    val base = provider.baseUrl.ifBlank { type.defaultBaseUrl }.trimEnd('/')
    if (type == ProviderType.GPT6_ASTRA && (apiKey.isBlank() || base.startsWith("local://"))) {
      return@withContext Result.failure(IllegalStateException("LEGEND using built-in local mode (no external key)."))
    }
    if (type != ProviderType.LOCAL_GGUF && apiKey.isBlank()) {
      return@withContext Result.failure(IllegalStateException("Add an API key in Settings -> AI Providers first."))
    }
    runCatching {
      executeSingleTurn(
        providerType = type,
        apiKey = apiKey.ifBlank { "local-gguf" },
        baseUrl = base,
        modelId = provider.selectedModel.ifBlank { type.defaultModels.first() },
        systemPrompt = systemPrompt,
        history = emptyList(),
        userPrompt = userPrompt,
        attachments = emptyList(),
      )
    }
  }

  suspend fun completeWithVision(
    provider: ProviderConfig,
    systemPrompt: String,
    userPrompt: String,
    imageBase64: String?,
  ): Result<String> = withContext(Dispatchers.IO) {
    val type = provider.resolvedType()
    val apiKey = keyVault.getSecret(provider.id)
    val base = provider.baseUrl.ifBlank { type.defaultBaseUrl }.trimEnd('/')
    if (type == ProviderType.GPT6_ASTRA && (apiKey.isBlank() || base.startsWith("local://"))) {
      return@withContext Result.failure(IllegalStateException("LEGEND using built-in local mode (no external key)."))
    }
    if (type != ProviderType.LOCAL_GGUF && apiKey.isBlank()) {
      return@withContext Result.failure(IllegalStateException("Add an API key in Settings -> AI Providers first."))
    }
    val effectiveKey = apiKey.ifBlank { "local-gguf" }
    val model = provider.selectedModel.ifBlank { type.defaultModels.first() }
    val useImage = !imageBase64.isNullOrBlank() && supportsVision(type, model)
    val attachments = if (useImage) {
      listOf(
        PendingAttachment(
          displayName = "screen_capture.jpg",
          mimeType = "image/jpeg",
          localUri = "memory://screen_capture",
          base64Preview = imageBase64.orEmpty(),
        ),
      )
    } else emptyList()

    val firstAttempt = runCatching {
      executeSingleTurn(
        providerType = type,
        apiKey = effectiveKey,
        baseUrl = base,
        modelId = model,
        systemPrompt = systemPrompt,
        history = emptyList(),
        userPrompt = userPrompt,
        attachments = attachments,
      )
    }
    if (firstAttempt.isSuccess || attachments.isEmpty()) {
      return@withContext firstAttempt
    }
    // Automatic graceful fallback to structured text tree if provider/model rejected image payload
    runCatching {
      executeSingleTurn(
        providerType = type,
        apiKey = effectiveKey,
        baseUrl = base,
        modelId = model,
        systemPrompt = systemPrompt,
        history = emptyList(),
        userPrompt = userPrompt,
        attachments = emptyList(),
      )
    }
  }

  private fun supportsVision(type: ProviderType, modelId: String): Boolean {
    val m = modelId.lowercase()
    return when (type) {
      ProviderType.GPT6_ASTRA -> true
      ProviderType.GEMINI -> true
      ProviderType.ANTHROPIC -> m.contains("claude-3") || m.contains("claude-4") || m.contains("sonnet") || m.contains("opus") || m.contains("haiku")
      ProviderType.OPENAI -> m.contains("gpt-4o") || m.contains("gpt-4.1") || m.contains("gpt-4-turbo") || m.contains("o1") || m.contains("o3") || m.contains("o4") || m.contains("vision")
      ProviderType.LOCAL_GGUF, ProviderType.META_LLAMA, ProviderType.CUSTOM ->
        m.contains("vision") || m.contains("vl") || m.contains("llava") || m.contains("gpt-4o") || m.contains("gemini") || m.contains("claude") || m.contains("gemma-3") || m.contains("pixtral")
    }
  }

  private suspend fun streamOpenAiCompatible(
    baseUrl: String,
    apiKey: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
    temperature: Float,
    onDelta: suspend (String) -> Unit,
  ): String {
    val messages = buildOpenAiMessages(systemPrompt, history, userPrompt, attachments)
    val payload = JSONObject().apply {
      put("model", modelId)
      put("messages", messages)
      put("temperature", temperature.toDouble())
      put("stream", true)
    }
    val req = Request.Builder()
      .url("$baseUrl/chat/completions")
      .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
      .addHeader("Authorization", "Bearer $apiKey")
      .addHeader("Content-Type", "application/json")
      .build()

    val sb = StringBuilder()
    client.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) {
        val err = resp.body?.string().orEmpty()
        throw IllegalStateException("HTTP ${resp.code}: ${err.take(200)}")
      }
      val stream = resp.body?.byteStream() ?: throw IllegalStateException("Empty stream")
      BufferedReader(InputStreamReader(stream)).use { reader ->
        while (true) {
          val line = reader.readLine() ?: break
          if (!line.startsWith("data:")) continue
          val data = line.removePrefix("data:").trim()
          if (data == "[DONE]") break
          val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
          val choices = obj.optJSONArray("choices") ?: continue
          if (choices.length() == 0) continue
          val delta = choices.getJSONObject(0).optJSONObject("delta")?.optString("content").orEmpty()
          if (delta.isNotEmpty()) {
            sb.append(delta)
            onDelta(sb.toString())
          }
        }
      }
    }
    return sb.toString().ifBlank { "No response received." }
  }

  private fun executeSingleTurn(
    providerType: ProviderType,
    apiKey: String,
    baseUrl: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
  ): String {
    val type = providerType
    return when (type) {
      ProviderType.GEMINI -> callGemini(baseUrl, apiKey, modelId, systemPrompt, history, userPrompt, attachments)
      ProviderType.ANTHROPIC -> callAnthropic(baseUrl, apiKey, modelId, systemPrompt, history, userPrompt, attachments)
      ProviderType.GPT6_ASTRA,
      ProviderType.OPENAI,
      ProviderType.META_LLAMA,
      ProviderType.LOCAL_GGUF,
      ProviderType.CUSTOM ->
        callOpenAiNonStream(baseUrl, apiKey, modelId, systemPrompt, history, userPrompt, attachments)
    }
  }

  private fun callGemini(
    baseUrl: String,
    apiKey: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
  ): String {
    val cleanBase = baseUrl.trimEnd('/')
    val url = "$cleanBase/v1beta/models/$modelId:generateContent?key=$apiKey"
    val contents = JSONArray()
    history.takeLast(14).forEach { msg ->
      if (msg.role == MessageRole.SYSTEM) return@forEach
      val role = if (msg.role == MessageRole.USER) "user" else "model"
      contents.put(JSONObject().apply {
        put("role", role)
        put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
      })
    }
    val userParts = JSONArray().apply {
      put(JSONObject().put("text", userPrompt))
      attachments.filter { it.base64Preview.isNotBlank() && it.mimeType.startsWith("image/") }.forEach { att ->
        put(JSONObject().put("inlineData", JSONObject().apply {
          put("mimeType", att.mimeType)
          put("data", att.base64Preview)
        }))
      }
    }
    contents.put(JSONObject().apply {
      put("role", "user")
      put("parts", userParts)
    })

    val bodyJson = JSONObject().apply {
      if (systemPrompt.isNotBlank()) {
        put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
      }
      put("contents", contents)
    }

    val req = Request.Builder()
      .url(url)
      .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
      .build()

    client.newCall(req).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) throw IllegalStateException("Gemini HTTP ${resp.code}: ${raw.take(200)}")
      val root = JSONObject(raw)
      val candidates = root.optJSONArray("candidates") ?: throw IllegalStateException("No candidates returned")
      val parts = candidates.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
      return buildString {
        for (i in 0 until parts.length()) {
          append(parts.getJSONObject(i).optString("text"))
        }
      }.ifBlank { "Empty Gemini response." }
    }
  }

  private fun callAnthropic(
    baseUrl: String,
    apiKey: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
  ): String {
    val messages = JSONArray()
    history.takeLast(14).forEach { msg ->
      if (msg.role == MessageRole.SYSTEM) return@forEach
      messages.put(JSONObject().apply {
        put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
        put("content", msg.text)
      })
    }
    val imageAtt = attachments.firstOrNull { it.base64Preview.isNotBlank() && it.mimeType.startsWith("image/") }
    if (imageAtt != null) {
      val contentArr = JSONArray().apply {
        put(JSONObject().apply {
          put("type", "image")
          put("source", JSONObject().apply {
            put("type", "base64")
            put("media_type", imageAtt.mimeType)
            put("data", imageAtt.base64Preview)
          })
        })
        put(JSONObject().put("type", "text").put("text", userPrompt))
      }
      messages.put(JSONObject().apply {
        put("role", "user")
        put("content", contentArr)
      })
    } else {
      messages.put(JSONObject().apply {
        put("role", "user")
        put("content", userPrompt)
      })
    }

    val payload = JSONObject().apply {
      put("model", modelId)
      put("max_tokens", 8192)
      if (systemPrompt.isNotBlank()) put("system", systemPrompt)
      put("messages", messages)
    }

    val req = Request.Builder()
      .url("$baseUrl/messages")
      .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
      .addHeader("x-api-key", apiKey)
      .addHeader("anthropic-version", "2023-06-01")
      .addHeader("Content-Type", "application/json")
      .build()

    client.newCall(req).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) throw IllegalStateException("Claude HTTP ${resp.code}: ${raw.take(200)}")
      val content = JSONObject(raw).optJSONArray("content") ?: return "Empty response."
      return buildString {
        for (i in 0 until content.length()) {
          append(content.getJSONObject(i).optString("text"))
        }
      }
    }
  }

  private fun callOpenAiNonStream(
    baseUrl: String,
    apiKey: String,
    modelId: String,
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
  ): String {
    val payload = JSONObject().apply {
      put("model", modelId)
      put("messages", buildOpenAiMessages(systemPrompt, history, userPrompt, attachments))
    }
    val req = Request.Builder()
      .url("$baseUrl/chat/completions")
      .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
      .addHeader("Authorization", "Bearer $apiKey")
      .addHeader("Content-Type", "application/json")
      .build()

    client.newCall(req).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) throw IllegalStateException("API HTTP ${resp.code}: ${raw.take(200)}")
      val choices = JSONObject(raw).optJSONArray("choices") ?: return "No response."
      return choices.getJSONObject(0).getJSONObject("message").optString("content", "Empty response.")
    }
  }

  private fun buildOpenAiMessages(
    systemPrompt: String,
    history: List<ChatMessage>,
    userPrompt: String,
    attachments: List<PendingAttachment>,
  ): JSONArray {
    val arr = JSONArray()
    if (systemPrompt.isNotBlank()) {
      arr.put(JSONObject().apply {
        put("role", "system")
        put("content", systemPrompt)
      })
    }
    history.takeLast(14).forEach { msg ->
      if (msg.role == MessageRole.SYSTEM) return@forEach
      arr.put(JSONObject().apply {
        put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
        put("content", msg.text)
      })
    }
    val imageAtt = attachments.firstOrNull { it.base64Preview.isNotBlank() && it.mimeType.startsWith("image/") }
    if (imageAtt != null) {
      val contentArr = JSONArray().apply {
        put(JSONObject().put("type", "text").put("text", userPrompt))
        put(JSONObject().apply {
          put("type", "image_url")
          put("image_url", JSONObject().put("url", "data:${imageAtt.mimeType};base64,${imageAtt.base64Preview}"))
        })
      }
      arr.put(JSONObject().put("role", "user").put("content", contentArr))
    } else {
      arr.put(JSONObject().put("role", "user").put("content", userPrompt))
    }
    return arr
  }
}
