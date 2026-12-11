package com.example.brain

import com.example.ai.AiProviderClient
import com.example.data.model.AgentProfile
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ModelRouter(
  private val aiClient: AiProviderClient,
) {
  private val _telemetry = MutableStateFlow(TokenUsageSnapshot())
  val telemetry: StateFlow<TokenUsageSnapshot> = _telemetry.asStateFlow()

  fun resolveRoutingOrder(
    providers: List<ProviderConfig>,
    activeAgent: AgentProfile,
    fallbackChainEnabled: Boolean,
  ): List<ProviderConfig> {
    if (providers.isEmpty()) {
      return listOf(
        ProviderConfig(
          id = "prov_astra_default",
          displayName = "LEGEND",
          providerType = ProviderType.GPT6_ASTRA.name,
          baseUrl = ProviderType.GPT6_ASTRA.defaultBaseUrl,
          selectedModel = "legend-core",
          active = true,
        ),
      )
    }

    val agentSpecific = providers.firstOrNull { it.id == activeAgent.providerConfigId }
    val active = providers.firstOrNull { it.active }
    val primary = agentSpecific ?: active ?: providers.first()

    if (!fallbackChainEnabled) return listOf(primary)

    val secondary = providers.filter { p ->
      p.id != primary.id && (
        p.resolvedType() == ProviderType.GPT6_ASTRA ||
          p.resolvedType() == ProviderType.LOCAL_GGUF ||
          aiClient.hasSavedKey(p.id)
        )
    }
    return listOf(primary) + secondary
  }

  fun recordTelemetry(result: AstraInferenceResult) {
    val cur = _telemetry.value
    _telemetry.value = TokenUsageSnapshot(
      totalRequests = cur.totalRequests + 1,
      estimatedPromptTokens = cur.estimatedPromptTokens + result.promptTokensEst,
      estimatedCompletionTokens = cur.estimatedCompletionTokens + result.completionTokensEst,
      lastProviderLabel = result.providerLabel,
      lastModelId = result.modelId,
      lastLatencyMs = result.latencyMs,
      lastUsedCloudPlaceholder = result.usedPlaceholderNotice,
    )
  }

  /**
   * Inspects local `.gguf` binary header to verify GGUF magic bytes (`GGUF`),
   * format version, tensor count, and metadata key-value count without external runtime dependencies.
   */
  fun inspectGgufFile(file: File): GgufInspectionReport {
    if (!file.exists() || !file.isFile) {
      return GgufInspectionReport(
        valid = false,
        fileName = file.name,
        fileSizeBytes = 0L,
        magic = "",
        message = "GGUF file not found on disk: ${file.absolutePath}",
      )
    }
    if (file.length() < 24L) {
      return GgufInspectionReport(
        valid = false,
        fileName = file.name,
        fileSizeBytes = file.length(),
        magic = "",
        message = "File is smaller than 24-byte GGUF header (${file.length()} bytes).",
      )
    }
    return runCatching {
      val header = ByteArray(24)
      RandomAccessFile(file, "r").use { raf ->
        raf.readFully(header)
      }
      val magic = String(header, 0, 4, Charsets.US_ASCII)
      if (magic != "GGUF") {
        return@runCatching GgufInspectionReport(
          valid = false,
          fileName = file.name,
          fileSizeBytes = file.length(),
          magic = magic,
          message = "Invalid GGUF header magic '$magic' (expected 'GGUF').",
        )
      }
      val buf = ByteBuffer.wrap(header, 4, 20).order(ByteOrder.LITTLE_ENDIAN)
      val version = buf.int
      val tensorCount = buf.long
      val kvCount = buf.long
      GgufInspectionReport(
        valid = version in 1..4 && tensorCount >= 0 && kvCount >= 0,
        fileName = file.name,
        fileSizeBytes = file.length(),
        magic = magic,
        formatVersion = version,
        tensorCount = tensorCount,
        kvCount = kvCount,
        message = "Verified GGUF v$version • $tensorCount tensors • $kvCount metadata keys (${file.length() / 1024} KB). Point Local GGUF URL to your llama.cpp/Ollama server to run inference.",
      )
    }.getOrElse { err ->
      GgufInspectionReport(
        valid = false,
        fileName = file.name,
        fileSizeBytes = file.length(),
        magic = "",
        message = "Could not inspect GGUF file: ${err.message ?: "I/O error"}",
      )
    }
  }
}
