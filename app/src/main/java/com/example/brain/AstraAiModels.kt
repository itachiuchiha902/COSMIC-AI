package com.example.brain

import com.example.brain.db.MemoryEntity
import com.example.data.model.AgentProfile
import com.example.data.model.ChatMessage
import com.example.data.model.PendingAttachment
import com.example.data.model.ReasoningLevel
import com.example.data.model.SpecialistAgentRole
import com.example.data.model.ToolCategory

enum class BrainExecutionMode {
  CHAT,
  REASONING_ONLY,
  AUTONOMOUS_TASK,
  MULTIMODAL,
  SOCIAL_COMMAND,
  APP_BUILDER,
  COLLAB,
  VOICE,
}

data class BrainReasoningTrace(
  val objective: String,
  val constraints: List<String>,
  val selectedTools: List<String>,
  val selectedSpecialists: List<SpecialistAgentRole>,
  val uncertaintyNotes: List<String>,
  val verificationPassesCompleted: Int,
  val confidenceScore: Float,
)

data class BrainPlanStep(
  val index: Int,
  val title: String,
  val actionCategory: ToolCategory,
  val specialist: SpecialistAgentRole,
  val toolName: String = "",
  val status: String = "PENDING",
  val output: String = "",
)

data class BrainExecutionPlan(
  val goal: String,
  val reasoningLevel: ReasoningLevel,
  val steps: List<BrainPlanStep>,
)

data class TokenUsageSnapshot(
  val totalRequests: Int = 0,
  val estimatedPromptTokens: Long = 0L,
  val estimatedCompletionTokens: Long = 0L,
  val lastProviderLabel: String = "LEGEND",
  val lastModelId: String = "legend-core",
  val lastLatencyMs: Long = 0L,
  val lastUsedCloudPlaceholder: Boolean = false,
)

data class AstraInferenceResult(
  val text: String,
  val providerLabel: String,
  val modelId: String,
  val usedExternalCloud: Boolean,
  val usedLocalBrain: Boolean,
  val usedPlaceholderNotice: Boolean,
  val promptTokensEst: Int,
  val completionTokensEst: Int,
  val latencyMs: Long,
)

data class GgufInspectionReport(
  val valid: Boolean,
  val fileName: String,
  val fileSizeBytes: Long,
  val magic: String,
  val formatVersion: Int = 0,
  val tensorCount: Long = 0L,
  val kvCount: Long = 0L,
  val message: String,
)

data class TrainingExportResult(
  val filePath: String,
  val fileName: String,
  val sampleCount: Int,
  val checkpointId: String,
)

data class BrainProcessRequest(
  val userPrompt: String,
  val agent: AgentProfile,
  val history: List<ChatMessage> = emptyList(),
  val attachments: List<PendingAttachment> = emptyList(),
  val systemInstruction: String = "",
  val reasoningLevel: ReasoningLevel = ReasoningLevel.HIGH,
  val mode: BrainExecutionMode = BrainExecutionMode.CHAT,
  val allowWebSearch: Boolean = true,
  val fallbackChainEnabled: Boolean = true,
  val sessionId: String = "",
  val sessionTitle: String = "",
  val projectId: String = "",
  val projectName: String = "",
)

data class BrainResult(
  val replyText: String,
  val modelId: String,
  val providerLabel: String,
  val reasoningTrace: BrainReasoningTrace,
  val plan: BrainExecutionPlan,
  val recalledMemories: List<MemoryEntity>,
  val usedTools: List<String>,
  val requiresFirebaseNotice: Boolean,
  val inferenceLatencyMs: Long,
  val workflowSuggestion: String? = null,
)
