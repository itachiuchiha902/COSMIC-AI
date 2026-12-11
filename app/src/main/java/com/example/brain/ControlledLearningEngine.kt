package com.example.brain

import com.example.brain.db.AstraBrainRepository
import com.example.brain.db.EvaluationSampleEntity
import com.example.brain.db.ModelCheckpointEntity
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class EvalMetricsSummary(
  val totalSamples: Int = 0,
  val positiveCount: Int = 0,
  val negativeCount: Int = 0,
  val acceptanceRatePercent: Int = 0,
)

class ControlledLearningEngine(
  private val repository: AstraBrainRepository,
  private val documentEngine: DocumentEngine,
) {

  suspend fun recordInteractionFeedback(
    sessionId: String,
    messageId: String,
    promptText: String,
    responseText: String,
    modelId: String,
    reasoningLevel: String,
    positive: Boolean,
    notes: String = "",
  ): EvaluationSampleEntity {
    val cleanPrompt = AstraSecurityGuard.redactSecrets(promptText)
    val cleanResp = AstraSecurityGuard.redactSecrets(responseText)
    val sample = repository.recordFeedback(
      sessionId = sessionId,
      messageId = messageId,
      promptText = cleanPrompt,
      responseText = cleanResp,
      modelId = modelId,
      reasoningLevel = reasoningLevel,
      positive = positive,
      notes = notes,
    )
    repository.logAudit(
      eventType = "EVAL_FEEDBACK",
      actorAgent = "LEGENDLearning",
      summary = "Recorded ${if (positive) "positive" else "negative"} feedback for $modelId ($reasoningLevel)",
      success = true,
    )
    return sample
  }

  fun computeMetrics(samples: List<EvaluationSampleEntity>): EvalMetricsSummary {
    if (samples.isEmpty()) return EvalMetricsSummary()
    val pos = samples.count { it.rating > 0 }
    val neg = samples.count { it.rating < 0 }
    val rate = ((pos.toFloat() / samples.size.toFloat()) * 100f).toInt()
    return EvalMetricsSummary(
      totalSamples = samples.size,
      positiveCount = pos,
      negativeCount = neg,
      acceptanceRatePercent = rate,
    )
  }

  suspend fun exportSftJsonlDataset(): Result<TrainingExportResult> = withContext(Dispatchers.IO) {
    runCatching {
      val samples = repository.listAllSamples()
      val preferred = samples.filter { it.rating > 0 }.ifEmpty { samples }
      if (preferred.isEmpty()) {
        throw IllegalStateException("Rate at least 1 assistant response (thumbs up/down) before exporting an SFT dataset.")
      }

      val jsonlBody = preferred.joinToString("\n") { s ->
        val msgs = JSONArray().apply {
          put(JSONObject().put("role", "system").put("content", "You are LEGEND (${s.reasoningLevel})."))
          put(JSONObject().put("role", "user").put("content", s.promptText))
          put(JSONObject().put("role", "assistant").put("content", s.responseText))
        }
        JSONObject().apply {
          put("id", s.id)
          put("model", s.modelId)
          put("rating", s.rating)
          put("messages", msgs)
        }.toString()
      }

      val rec = documentEngine.saveExport(
        title = "legend_sft_dataset_${preferred.size}.jsonl",
        body = jsonlBody,
        format = ExportFileFormat.JSON,
        explicitFileName = "legend_sft_dataset_${System.currentTimeMillis() % 10000}.jsonl",
        authorLabel = "LEGENDLearningEngine",
      )

      val ckpt = ModelCheckpointEntity(
        modelName = "legend-sft-export-${preferred.size}",
        providerType = "JSONL_DATASET",
        sourcePathOrEndpoint = rec.localPath,
        sampleCount = preferred.size,
        status = "EXPORTED_LOCAL",
      )
      repository.saveCheckpoint(ckpt)
      repository.logAudit(
        eventType = "DATASET_EXPORT",
        actorAgent = "LEGENDLearning",
        summary = "Exported ${preferred.size} verified SFT samples to ${rec.fileName}",
        success = true,
      )
      TrainingExportResult(
        filePath = rec.localPath,
        fileName = rec.fileName,
        sampleCount = preferred.size,
        checkpointId = ckpt.id,
      )
    }
  }

  suspend fun verifyRemoteTrainingEndpoint(url: String): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      if (!AstraSecurityGuard.isSafeExternalUrl(url)) {
        throw IllegalArgumentException("Fine-tuning server URL must be a public https:// endpoint.")
      }
      val conn = (URL(url.trim()).openConnection() as HttpURLConnection).apply {
        requestMethod = "HEAD"
        connectTimeout = 8000
        readTimeout = 8000
      }
      val code = conn.responseCode
      conn.disconnect()
      if (code in 200..499) {
        "Training endpoint reachable (HTTP $code). Local on-device weight backpropagation is not simulated."
      } else {
        throw IllegalStateException("Endpoint responded HTTP $code")
      }
    }
  }
}
