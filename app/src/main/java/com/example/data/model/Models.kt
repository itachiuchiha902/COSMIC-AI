package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.CosmicThemeTokens
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ProviderType(val label: String, val defaultBaseUrl: String) {
  COSMIC_CLOUD("Cosmic Cloud (Gemini)", ""),
  GEMINI("Google Gemini API", "https://generativelanguage.googleapis.com"),
  OPENAI("OpenAI", "https://api.openai.com"),
  ANTHROPIC("Anthropic Claude", "https://api.anthropic.com"),
  META_LLAMA("Meta Llama / Endpoint", "https://api.together.xyz"),
  CUSTOM("Custom OpenAI-Compatible", "https://api.openai.com");

  companion object {
    fun safeValueOf(raw: String): ProviderType =
      entries.firstOrNull { it.name == raw } ?: GEMINI
  }
}

enum class ConnectionStatus {
  CONNECTED,
  UNTESTED,
  ERROR;

  companion object {
    fun safeValueOf(raw: String): ConnectionStatus =
      entries.firstOrNull { it.name == raw } ?: UNTESTED
  }
}

enum class ChatMode {
  STANDARD,
  COLLAB,
  PROJECT,
  VOICE;

  companion object {
    fun safeValueOf(raw: String): ChatMode =
      entries.firstOrNull { it.name == raw } ?: STANDARD
  }
}

enum class MessageRole {
  USER,
  ASSISTANT,
  SYSTEM,
  ORCHESTRATOR,
  AGENT;

  companion object {
    fun safeValueOf(raw: String): MessageRole =
      entries.firstOrNull { it.name == raw } ?: ASSISTANT
  }
}

enum class ArtifactType(val label: String, val defaultExt: String) {
  HTML("HTML App", "html"),
  REACT("React / JSX", "jsx"),
  SVG("Vector SVG", "svg"),
  MARKDOWN("Markdown Doc", "md"),
  CODE("Code Project", "txt"),
  CHART("Interactive Chart", "html"),
  REPORT("Executive Report", "html"),
  IMAGE("Generated Visual", "png");

  companion object {
    fun safeValueOf(raw: String): ArtifactType =
      entries.firstOrNull { it.name == raw } ?: HTML
  }
}

enum class AiActivityState(val label: String) {
  IDLE("Ready"),
  THINKING("Thinking"),
  REASONING("Deep Reasoning"),
  CODING("Synthesizing Code"),
  RESEARCH("Researching"),
  FILE_GEN("Generating File"),
  IMAGE_GEN("Rendering Image"),
  BROWSER("Analyzing Web"),
  PHONE_CONTROL("Controlling Device"),
  COLLABORATION("Multi-Agent Sync"),
  COMPLETED("Task Complete"),
  ERROR("Action Failed"),
}

enum class AnimationPreset(val label: String) {
  COSMIC("Cosmic Orbit"),
  JARVIS_HUD("Jarvis HUD"),
  ENERGY_RINGS("Energy Rings"),
  PARTICLE_FIELD("Starlight Particles"),
  HOLOGRAPHIC("Holographic Pulse"),
  NEBULA_WAVE("Nebula Visualizer"),
  CUSTOM_MEDIA("Custom Gallery Media");

  companion object {
    fun safeValueOf(raw: String): AnimationPreset =
      entries.firstOrNull { it.name == raw } ?: COSMIC
  }
}

@Keep
@IgnoreExtraProperties
data class ProviderConfig(
  @DocumentId val id: String = "",
  val userId: String = "",
  val providerType: String = ProviderType.COSMIC_CLOUD.name,
  val displayName: String = "",
  val selectedModel: String = "",
  val baseUrl: String = "",
  val connectionStatus: String = ConnectionStatus.UNTESTED.name,
  val tokenCount: Long = 0L,
  val requestCount: Long = 0L,
  val estimatedCostUsd: Double = 0.0,
  val lastError: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedType(): ProviderType = ProviderType.safeValueOf(providerType)
  fun resolvedStatus(): ConnectionStatus = ConnectionStatus.safeValueOf(connectionStatus)
}

@Keep
@IgnoreExtraProperties
data class AgentProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "",
  val avatarKey: String = "orb_cyan",
  val providerConfigId: String = "",
  val providerType: String = ProviderType.COSMIC_CLOUD.name,
  val modelId: String = "gemini-4-hydrogen",
  val personality: String = "",
  val customInstructions: String = "",
  val wakeWord: String = "",
  val memorySummary: String = "",
  val voiceName: String = "System Default",
  val voiceLanguage: String = "en-US",
  val voiceSpeed: Double = 1.0,
  val voicePitch: Double = 1.0,
  val voiceStyle: String = "Balanced",
  val skillIds: List<String> = emptyList(),
  val enabledTools: List<String> = emptyList(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatSession(
  @DocumentId val id: String = "",
  val userId: String = "",
  val title: String = "New Chat",
  val chatMode: String = ChatMode.STANDARD.name,
  val agentId: String = "",
  val projectId: String = "",
  val thinkHarder: Boolean = false,
  val collabAgentIds: List<String> = emptyList(),
  val lastMessagePreview: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedMode(): ChatMode = ChatMode.safeValueOf(chatMode)
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
  @DocumentId val id: String = "",
  val userId: String = "",
  val role: String = MessageRole.USER.name,
  val senderName: String = "You",
  val agentId: String = "",
  val modelId: String = "",
  val content: String = "",
  val reasoningSummary: String = "",
  val attachmentLabels: List<String> = emptyList(),
  val artifactId: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedRole(): MessageRole = MessageRole.safeValueOf(role)
}

@Keep
@IgnoreExtraProperties
data class ProjectWorkspace(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "",
  val description: String = "",
  val customInstructions: String = "",
  val memorySummary: String = "",
  val knowledgeNotes: String = "",
  val assignedAgentIds: List<String> = emptyList(),
  val assignedSkillIds: List<String> = emptyList(),
  val tasks: List<String> = emptyList(),
  val fileNames: List<String> = emptyList(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SkillDefinition(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "",
  val description: String = "",
  val instructions: String = "",
  val workflowSteps: String = "",
  val toolDefinitions: String = "",
  val referenceNotes: String = "",
  val enabled: Boolean = true,
  val builtIn: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ArtifactItem(
  @DocumentId val id: String = "",
  val userId: String = "",
  val title: String = "",
  val artifactType: String = ArtifactType.HTML.name,
  val language: String = "html",
  val content: String = "",
  val versionNumber: Long = 1L,
  val versionHistory: List<String> = emptyList(),
  val projectId: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun resolvedType(): ArtifactType = ArtifactType.safeValueOf(artifactType)
}

@Keep
@IgnoreExtraProperties
data class CosmicThemeProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val name: String = "Cosmic",
  val primaryHex: Long = 0xFF38BDF8L,
  val secondaryHex: Long = 0xFFA855F7L,
  val tertiaryHex: Long = 0xFF22D3EEL,
  val quaternaryHex: Long = 0xFFF472B6L,
  val backgroundHex: Long = 0xFF070916L,
  val surfaceHex: Long = 0xFF10152DL,
  val cardHex: Long = 0xFF171E3EL,
  val textHex: Long = 0xFFF1F5F9L,
  val iconHex: Long = 0xFF94A3B8L,
  val borderHex: Long = 0xFF2B3666L,
  val accentHex: Long = 0xFF6366F1L,
  val darkMode: Boolean = true,
  val builtIn: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toTokens(): CosmicThemeTokens = CosmicThemeTokens(
    id = id.ifBlank { "theme_${name.lowercase()}" },
    name = name,
    primary = Color(primaryHex.toInt()),
    secondary = Color(secondaryHex.toInt()),
    tertiary = Color(tertiaryHex.toInt()),
    quaternary = Color(quaternaryHex.toInt()),
    background = Color(backgroundHex.toInt()),
    surface = Color(surfaceHex.toInt()),
    card = Color(cardHex.toInt()),
    text = Color(textHex.toInt()),
    icon = Color(iconHex.toInt()),
    border = Color(borderHex.toInt()),
    accent = Color(accentHex.toInt()),
    darkMode = darkMode,
  )
}

@Keep
@IgnoreExtraProperties
data class DashboardPage(
  @DocumentId val id: String = "",
  val userId: String = "",
  val pageName: String = "Command",
  val widgetsJson: String = "[]",
  val pageOrder: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class DashboardWidgetItem(
  val id: String,
  val type: String,
  val title: String,
  val subtitle: String = "",
  val spanCols: Int = 2,
  val targetId: String = "",
  val url: String = "",
)

@Keep
@IgnoreExtraProperties
data class BrowserBookmark(
  @DocumentId val id: String = "",
  val userId: String = "",
  val title: String = "",
  val url: String = "",
  val category: String = "General",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ConnectorState(
  @DocumentId val id: String = "",
  val userId: String = "",
  val serviceKey: String = "",
  val displayName: String = "",
  val connected: Boolean = false,
  val permissionsSummary: String = "",
  val lastStatus: String = "Disconnected",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserPreferences(
  @DocumentId val id: String = "",
  val userId: String = "",
  val activeThemeId: String = "theme_cosmic",
  val activeAgentId: String = "agent_jarvis",
  val animationPreset: String = AnimationPreset.COSMIC.name,
  val animationSpeed: Double = 1.0,
  val animationIntensity: Double = 1.0,
  val customAnimationUri: String = "",
  val appBackgroundUri: String = "",
  val chatBackgroundUri: String = "",
  val homeWallpaperUri: String = "",
  val browserBackgroundUri: String = "",
  val launcherIconStyle: String = "DEFAULT",
  val onboardingDone: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class VoiceOption(
  val id: String,
  val displayName: String,
  val locale: String,
  val source: String,
  val supportsStyle: Boolean = false,
)

data class PendingAttachment(
  val id: String,
  val label: String,
  val mimeType: String,
  val textContent: String? = null,
  val bitmap: android.graphics.Bitmap? = null,
  val byteSize: Long = 0L,
)
