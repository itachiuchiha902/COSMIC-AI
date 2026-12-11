package com.example.brain

import android.content.Context
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.ai.OnlineWebKnowledgeClient
import com.example.ai.StreamChunk
import com.example.data.model.AgentProfile
import com.example.data.model.ChatMessage
import com.example.data.model.PendingAttachment
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.model.ReasoningLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

data class CloudInferenceRequest(
  val provider: ProviderConfig,
  val agent: AgentProfile,
  val systemPrompt: String,
  val history: List<ChatMessage>,
  val userPrompt: String,
  val attachments: List<PendingAttachment>,
  val reasoningLevel: ReasoningLevel,
  val webResearchContext: String = "",
  val memoryContext: String = "",
  val multimodalContext: String = "",
)

/**
 * Single generative inference boundary so cloud AI can connect to Firebase AI Logic
 * when enabled, or run transparently through external BYOK / Local GGUF / Built-In Astra Brain.
 */
interface AstraCloudInferenceGateway {
  val firebaseCloudAiEnabled: Boolean
  suspend fun generateReply(request: CloudInferenceRequest): AstraInferenceResult
  fun streamReply(request: CloudInferenceRequest): Flow<StreamChunk>
}

class DeclinedFirebaseAstraGateway(
  context: Context,
  private val aiClient: AiProviderClient,
) : AstraCloudInferenceGateway {
  private val appContext = context.applicationContext
  override val firebaseCloudAiEnabled: Boolean = false

  override suspend fun generateReply(request: CloudInferenceRequest): AstraInferenceResult = withContext(Dispatchers.IO) {
    val startMs = System.currentTimeMillis()
    val provider = request.provider
    val type = provider.resolvedType()
    val isOnline = OfflineAssistantEngine.isOnlineActive(appContext)
    val hasKey = aiClient.hasSavedKey(provider.id)
    val canReachConfiguredEndpoint = when (type) {
      ProviderType.LOCAL_GGUF -> !request.provider.baseUrl.startsWith("local://") && isOnline
      ProviderType.GPT6_ASTRA -> hasKey && AstraSecurityGuard.isSafeExternalUrl(provider.baseUrl) && isOnline
      else -> hasKey && isOnline
    }

    val augmentedSystem = buildString {
      appendLine(request.systemPrompt)
      appendLine("Reasoning Effort: ${request.reasoningLevel.label} (${request.reasoningLevel.summary})")
      if (request.memoryContext.isNotBlank()) {
        appendLine("\n[Recalled Long-Term Memory]:\n${request.memoryContext}")
      }
      if (request.multimodalContext.isNotBlank()) {
        appendLine("\n[Attached File & Media Insights]:\n${request.multimodalContext}")
      }
      if (request.webResearchContext.isNotBlank()) {
        appendLine("\n${request.webResearchContext}")
      }
    }.trim()

    if (canReachConfiguredEndpoint) {
      val extRes = aiClient.completeWithVision(
        provider = provider,
        systemPrompt = augmentedSystem,
        userPrompt = request.userPrompt,
        imageBase64 = request.attachments.firstOrNull { it.mimeType.startsWith("image/") }?.base64Preview,
      )
      if (extRes.isSuccess) {
        val text = extRes.getOrThrow().trim()
        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        return@withContext AstraInferenceResult(
          text = text,
          providerLabel = provider.displayName,
          modelId = provider.selectedModel,
          usedExternalCloud = type != ProviderType.LOCAL_GGUF,
          usedLocalBrain = type == ProviderType.LOCAL_GGUF,
          usedPlaceholderNotice = false,
          promptTokensEst = estimateTokens(augmentedSystem + request.userPrompt),
          completionTokensEst = estimateTokens(text),
          latencyMs = latency,
        )
      }
    }

    // Local Brain + Live Web Synthesis + Honest Firebase Cloud Notice
    val localDraft = OfflineAssistantEngine.answerOfflineChat(
      prompt = request.userPrompt,
      agent = request.agent,
      recentHistory = request.history,
      context = appContext,
      attachmentNames = request.attachments.map { it.displayName },
    )

    val isGenericLocalFallback = localDraft.contains("zero API needed", ignoreCase = true) ||
      localDraft.contains("bina API ke poora kaam", ignoreCase = true)

    val combined = buildString {
      if (request.multimodalContext.isNotBlank()) {
        appendLine(request.multimodalContext)
        appendLine()
      }
      if (request.webResearchContext.isNotBlank()) {
        val readableWeb = extractReadableWebSnippet(request.webResearchContext)
        if (readableWeb.isNotBlank()) {
          appendLine(readableWeb)
          appendLine()
        }
      }
      if (request.webResearchContext.isBlank() || !isGenericLocalFallback) {
        append(localDraft)
      }
      if (isGenericLocalFallback && request.webResearchContext.isBlank() && request.multimodalContext.isBlank()) {
        appendLine()
        appendLine()
        append("Cloud Gemini Notice: Cloud generative Gemini features require Firebase to be enabled. Built-in LEGEND answered using on-device reasoning, or you can connect OpenAI, Anthropic, Custom HTTPS API, or Local GGUF in Settings -> Providers.")
      }
    }.trim()

    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
    AstraInferenceResult(
      text = combined.ifBlank { localDraft },
      providerLabel = if (type == ProviderType.GPT6_ASTRA) "LEGEND" else "${provider.displayName} (Local Fallback)",
      modelId = provider.selectedModel.ifBlank { "legend-core" },
      usedExternalCloud = false,
      usedLocalBrain = true,
      usedPlaceholderNotice = isGenericLocalFallback && request.webResearchContext.isBlank(),
      promptTokensEst = estimateTokens(augmentedSystem + request.userPrompt),
      completionTokensEst = estimateTokens(combined),
      latencyMs = latency,
    )
  }

  override fun streamReply(request: CloudInferenceRequest): Flow<StreamChunk> = flow {
    val provider = request.provider
    val type = provider.resolvedType()
    val isOnline = OfflineAssistantEngine.isOnlineActive(appContext)
    val hasKey = aiClient.hasSavedKey(provider.id)

    val shouldStreamExternal = isOnline && when (type) {
      ProviderType.LOCAL_GGUF -> !provider.baseUrl.startsWith("local://")
      ProviderType.GPT6_ASTRA -> hasKey && AstraSecurityGuard.isSafeExternalUrl(provider.baseUrl)
      else -> hasKey
    }

    if (shouldStreamExternal) {
      val sys = buildString {
        appendLine(request.systemPrompt)
        appendLine("Reasoning Effort: ${request.reasoningLevel.label}")
        if (request.memoryContext.isNotBlank()) appendLine("\n[Memory]:\n${request.memoryContext}")
        if (request.multimodalContext.isNotBlank()) appendLine("\n[Attachments]:\n${request.multimodalContext}")
        if (request.webResearchContext.isNotBlank()) appendLine("\n${request.webResearchContext}")
      }.trim()

      var failedMsg: String? = null
      var completedText: String? = null
      aiClient.streamChat(
        provider = provider,
        systemPrompt = sys,
        history = request.history,
        userPrompt = request.userPrompt,
        attachments = request.attachments,
      ).collect { chunk ->
        when (chunk) {
          is StreamChunk.Delta -> emit(chunk)
          is StreamChunk.Completed -> completedText = chunk.fullText
          is StreamChunk.Failed -> failedMsg = chunk.errorMessage
        }
      }
      if (completedText != null) {
        emit(StreamChunk.Completed(completedText!!))
        return@flow
      }
      // Fall through cleanly if external provider errored
      if (failedMsg != null) {
        val fallback = generateReply(request.copy(provider = provider.copy(providerType = ProviderType.GPT6_ASTRA.name, baseUrl = ProviderType.GPT6_ASTRA.defaultBaseUrl)))
        emit(StreamChunk.Delta(fallback.text))
        emit(StreamChunk.Completed(fallback.text))
        return@flow
      }
    }

    val localResult = generateReply(request)
    emit(StreamChunk.Delta(localResult.text))
    emit(StreamChunk.Completed(localResult.text))
  }.flowOn(Dispatchers.IO)

  private fun extractReadableWebSnippet(webContext: String): String {
    val lines = webContext.lines()
      .filterNot { it.startsWith("[") && it.endsWith("]:") }
      .filterNot { it.trim().startsWith("URL:") }
      .map { it.replace(Regex("^\\d+\\.\\s*"), "").replace("Snippet:", "").trim() }
      .filter { it.length > 8 }
    return lines.take(4).joinToString("\n\n")
  }

  private fun estimateTokens(text: String): Int =
    (text.trim().length / 4).coerceAtLeast(1)
}
