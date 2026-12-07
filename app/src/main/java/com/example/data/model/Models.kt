package com.example.data.model

import java.util.UUID

enum class ProviderType(
  val label: String,
  val defaultBaseUrl: String,
  val defaultModels: List<String>,
) {
  GEMINI(
    label = "Google Gemini",
    defaultBaseUrl = "https://generativelanguage.googleapis.com",
    defaultModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
  ),
  OPENAI(
    label = "OpenAI",
    defaultBaseUrl = "https://api.openai.com/v1",
    defaultModels = listOf("gpt-4o", "gpt-4o-mini", "o3-mini"),
  ),
  ANTHROPIC(
    label = "Anthropic Claude",
    defaultBaseUrl = "https://api.anthropic.com/v1",
    defaultModels = listOf("claude-3-7-sonnet-latest", "claude-3-5-haiku-latest"),
  ),
  META_LLAMA(
    label = "Groq / Llama",
    defaultBaseUrl = "https://api.groq.com/openai/v1",
    defaultModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
  ),
  CUSTOM(
    label = "Custom OpenAI API",
    defaultBaseUrl = "https://openrouter.ai/api/v1",
    defaultModels = listOf("deepseek/deepseek-chat", "qwen/qwen-2.5-72b-instruct"),
  );

  companion object {
    fun safeValueOf(raw: String): ProviderType =
      entries.firstOrNull { it.name == raw } ?: GEMINI
  }
}

enum class DatabaseType(
  val label: String,
  val defaultEndpoint: String,
  val defaultTable: String,
) {
  LOCAL_MOBILE(
    label = "Mobile Storage + RAM (Instant)",
    defaultEndpoint = "device://local-ram-storage",
    defaultTable = "cosmic_workspace",
  ),
  SUPABASE(
    label = "Supabase REST API",
    defaultEndpoint = "https://YOUR_PROJECT.supabase.co",
    defaultTable = "cosmic_snapshots",
  ),
  CUSTOM_REST(
    label = "Custom Database API",
    defaultEndpoint = "https://your-db-api.example.com/snapshots",
    defaultTable = "cosmic_snapshots",
  );

  companion object {
    fun safeValueOf(raw: String): DatabaseType =
      entries.firstOrNull { it.name == raw } ?: LOCAL_MOBILE
  }
}

enum class ConnectionStatus(val label: String) {
  CONNECTED("Connected"),
  LOCAL_ONLY("Mobile RAM Active"),
  DISCONNECTED("Not Connected"),
  ERROR("Sync Error");

  companion object {
    fun safeValueOf(raw: String): ConnectionStatus =
      entries.firstOrNull { it.name == raw } ?: LOCAL_ONLY
  }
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

enum class MessageRole {
  USER,
  ASSISTANT,
  SYSTEM,
}

enum class WorkspaceDrawerDest {
  CHAT,
  AGENTS,
  PROJECTS,
  SKILLS,
  ROUTINES,
  FILES,
  COLLAB,
}

enum class VoiceListeningMode(val label: String) {
  SINGLE("Single"),
  ALWAYS("Always"),
}

enum class RoutineTriggerType(val label: String) {
  TIME_DAILY("Scheduled Time"),
  BATTERY_LOW("Battery Level"),
  APP_OPENED("App Opened"),
  ;

  companion object {
    fun safeValueOf(raw: String): RoutineTriggerType =
      entries.firstOrNull { it.name == raw } ?: TIME_DAILY
  }
}

data class AutomationRoutine(
  val id: String = "rtn_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val name: String = "Morning Brief",
  val triggerType: String = RoutineTriggerType.TIME_DAILY.name,
  val triggerValue: String = "08:00",
  val taskPrompt: String = "Give me a quick 3-bullet daily plan.",
  val agentId: String = "agent_cosmic_default",
  val enabled: Boolean = true,
  val lastRunMs: Long = 0L,
) {
  fun resolvedTriggerType(): RoutineTriggerType = RoutineTriggerType.safeValueOf(triggerType)
}

data class ProviderConfig(
  val id: String = "prov_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val displayName: String = "Gemini Fast",
  val providerType: String = ProviderType.GEMINI.name,
  val baseUrl: String = ProviderType.GEMINI.defaultBaseUrl,
  val selectedModel: String = "gemini-2.5-flash",
  val active: Boolean = true,
  val temperature: Float = 0.7f,
) {
  fun resolvedType(): ProviderType = ProviderType.safeValueOf(providerType)
}

data class DatabaseConfig(
  val id: String = "db_local_mobile",
  val displayName: String = "Mobile Storage + RAM",
  val databaseType: String = DatabaseType.LOCAL_MOBILE.name,
  val endpointUrl: String = DatabaseType.LOCAL_MOBILE.defaultEndpoint,
  val tableName: String = DatabaseType.LOCAL_MOBILE.defaultTable,
  val active: Boolean = true,
  val autoSync: Boolean = false,
  val connectionStatus: String = ConnectionStatus.LOCAL_ONLY.name,
  val lastSyncMs: Long = 0L,
  val lastError: String = "",
) {
  fun resolvedType(): DatabaseType = DatabaseType.safeValueOf(databaseType)
  fun resolvedStatus(): ConnectionStatus = ConnectionStatus.safeValueOf(connectionStatus)
}

data class AgentProfile(
  val id: String = "agent_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val name: String = "Cosmic",
  val avatarKey: String = "orb_cyan",
  val providerConfigId: String = "",
  val providerType: String = ProviderType.GEMINI.name,
  val modelId: String = "gemini-2.5-flash",
  val personality: String = "Sharp, proactive Android AI assistant capable of device automation, research, and clear concise execution.",
  val wakeWord: String = "Cosmic",
  val voiceName: String = "en-US-Standard",
  val active: Boolean = true,
)

data class ProjectWorkspace(
  val id: String = "proj_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val name: String = "Personal Assistant",
  val description: String = "Everyday chat, device tasks, and quick tools.",
  val systemInstruction: String = "Always keep answers crisp, actionable, and well-structured.",
  val updatedAtMs: Long = System.currentTimeMillis(),
)

data class SkillDefinition(
  val id: String = "skill_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val name: String,
  val summary: String,
  val promptTemplate: String,
  val enabled: Boolean = true,
)

data class ChatSession(
  val id: String = "chat_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val title: String = "New Cosmic Chat",
  val projectId: String = "",
  val agentId: String = "",
  val updatedAtMs: Long = System.currentTimeMillis(),
)

data class PendingAttachment(
  val id: String = UUID.randomUUID().toString().take(8),
  val displayName: String,
  val mimeType: String,
  val localUri: String,
  val base64Preview: String = "",
)

data class ChatMessage(
  val id: String = "msg_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val sessionId: String,
  val role: MessageRole,
  val text: String,
  val agentName: String = "Cosmic",
  val createdAtMs: Long = System.currentTimeMillis(),
  val attachmentNames: List<String> = emptyList(),
  val isTaskLog: Boolean = false,
)

data class CollabMessage(
  val id: String = "cmsg_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val sessionId: String,
  val senderName: String,
  val senderAgentId: String = "",
  val isUser: Boolean = false,
  val modelId: String = "",
  val text: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

data class CollabSession(
  val id: String = "collab_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val title: String = "Agent Roundtable",
  val topic: String = "",
  val participantAgentIds: List<String> = emptyList(),
  val maxRounds: Int = 3,
  val updatedAtMs: Long = System.currentTimeMillis(),
)

data class CosmicThemeProfile(
  val id: String = "cosmic_nebula",
  val name: String = "Nebula Cyan",
  val isDark: Boolean = true,
  val primaryArgb: Long = 0xFF38BDF8,
  val secondaryArgb: Long = 0xFFA855F7,
  val tertiaryArgb: Long = 0xFF2DD4BF,
  val quaternaryArgb: Long = 0xFFF43F5E,
  val backgroundArgb: Long = 0xFF070B16,
  val surfaceArgb: Long = 0xFF0F172A,
  val textArgb: Long = 0xFFF8FAFC,
  val borderArgb: Long = 0xFF1E293B,
)

data class UserPreferences(
  val activeThemeId: String = "cosmic_nebula",
  val activeAgentId: String = "agent_cosmic_default",
  val activeProjectId: String = "proj_general",
  val activeSessionId: String = "chat_welcome",
  val activeCollabSessionId: String = "collab_welcome",
  val animationPreset: String = AnimationPreset.COSMIC.name,
  val animationSpeed: Float = 1.0f,
  val animationIntensity: Float = 0.85f,
  val customMediaUri: String = "",
  val chatBackgroundUri: String = "",
  val fontScale: Float = 1.0f,
  val floatingBallEnabled: Boolean = false,
  val thinkHarderDefault: Boolean = false,
  val useDynamicSystemColor: Boolean = false,
)

data class GeneratedFileRecord(
  val id: String = UUID.randomUUID().toString().take(8),
  val fileName: String,
  val formatLabel: String,
  val localPath: String,
  val createdAtMs: Long = System.currentTimeMillis(),
  val sizeBytes: Long = 0L,
)

object BuiltInCatalog {
  val themes: List<CosmicThemeProfile> = listOf(
    CosmicThemeProfile(
      id = "cosmic_nebula",
      name = "Nebula Cyan",
      isDark = true,
      primaryArgb = 0xFF38BDF8,
      secondaryArgb = 0xFFA855F7,
      tertiaryArgb = 0xFF2DD4BF,
      quaternaryArgb = 0xFFF43F5E,
      backgroundArgb = 0xFF070B16,
      surfaceArgb = 0xFF0F172A,
      textArgb = 0xFFF8FAFC,
      borderArgb = 0xFF1E293B,
    ),
    CosmicThemeProfile(
      id = "solar_gold",
      name = "Solar Flare",
      isDark = true,
      primaryArgb = 0xFFF59E0B,
      secondaryArgb = 0xFFFB7185,
      tertiaryArgb = 0xFF34D399,
      quaternaryArgb = 0xFFEF4444,
      backgroundArgb = 0xFF0F0B07,
      surfaceArgb = 0xFF1C140D,
      textArgb = 0xFFFFFBEB,
      borderArgb = 0xFF3A2818,
    ),
    CosmicThemeProfile(
      id = "emerald_matrix",
      name = "Emerald Core",
      isDark = true,
      primaryArgb = 0xFF10B981,
      secondaryArgb = 0xFF06B6D4,
      tertiaryArgb = 0xFFA3E635,
      quaternaryArgb = 0xFFF97316,
      backgroundArgb = 0xFF04100C,
      surfaceArgb = 0xFF0B1F17,
      textArgb = 0xFFECFDF5,
      borderArgb = 0xFF164030,
    ),
    CosmicThemeProfile(
      id = "arctic_daylight",
      name = "Arctic Daylight",
      isDark = false,
      primaryArgb = 0xFF0284C7,
      secondaryArgb = 0xFF7C3AED,
      tertiaryArgb = 0xFF0D9488,
      quaternaryArgb = 0xFFE11D48,
      backgroundArgb = 0xFFF1F5F9,
      surfaceArgb = 0xFFFFFFFF,
      textArgb = 0xFF0F172A,
      borderArgb = 0xFFCBD5E1,
    ),
  )

  val defaultAgents: List<AgentProfile> = listOf(
    AgentProfile(
      id = "agent_cosmic_default",
      name = "Cosmic",
      avatarKey = "orb_cyan",
      providerConfigId = "prov_gemini_default",
      providerType = ProviderType.GEMINI.name,
      modelId = "gemini-2.5-flash",
      personality = "Versatile primary Cosmic AI assistant for chat, phone automation, and fast voice commands.",
      wakeWord = "Cosmic",
    ),
    AgentProfile(
      id = "agent_jarvis_ops",
      name = "Jarvis",
      avatarKey = "orb_gold",
      providerConfigId = "prov_gemini_default",
      providerType = ProviderType.GEMINI.name,
      modelId = "gemini-2.5-pro",
      personality = "Precision systems engineer focused on step-by-step troubleshooting, code, and automation.",
      wakeWord = "Jarvis",
    ),
  )

  val defaultProjects: List<ProjectWorkspace> = listOf(
    ProjectWorkspace(
      id = "proj_general",
      name = "General Workspace",
      description = "Main Cosmic AI assistant & live phone tasks.",
      systemInstruction = "Respond clearly and execute requested Android device actions cleanly.",
    ),
    ProjectWorkspace(
      id = "proj_research",
      name = "Deep Research & Notes",
      description = "Structured summaries, specs, and exportable docs.",
      systemInstruction = "Use bullet points, clear comparisons, and concise summaries.",
    ),
  )

  val defaultSkills: List<SkillDefinition> = listOf(
    SkillDefinition(
      id = "skill_phone_tasks",
      name = "Device Task Runner",
      summary = "Runs app launches, settings navigation, scrolls, and taps right from normal chat.",
      promptTemplate = "When the user asks to perform an Android action, confirm what was executed clearly.",
      enabled = true,
    ),
    SkillDefinition(
      id = "skill_concise_barge",
      name = "Voice Concise Mode",
      summary = "Keeps spoken answers brief so continuous voice & barge-in feel natural.",
      promptTemplate = "Keep voice responses under 3 sentences unless asked for details.",
      enabled = true,
    ),
    SkillDefinition(
      id = "skill_doc_writer",
      name = "Report & Export Writer",
      summary = "Formats notes and code cleanly so they export cleanly as Markdown, CSV, or TXT.",
      promptTemplate = "Format tables and checklists cleanly for export.",
      enabled = true,
    ),
  )

  val defaultHomeWidgets: List<HomeWidgetConfig> = listOf(
    HomeWidgetConfig(
      id = "hw_clock_default",
      title = "Live Clock",
      kind = HomeWidgetKind.INBUILT.name,
      inbuiltType = InbuiltWidgetType.CLOCK.name,
      widthSpan = 1,
      heightDp = 152,
      orderIndex = 0,
    ),
    HomeWidgetConfig(
      id = "hw_calendar_default",
      title = "Calendar",
      kind = HomeWidgetKind.INBUILT.name,
      inbuiltType = InbuiltWidgetType.CALENDAR.name,
      widthSpan = 1,
      heightDp = 152,
      orderIndex = 1,
    ),
  )
}

enum class HomeWidgetKind(val label: String) {
  INBUILT("Inbuilt"),
  WEB_EMBED("Web Embed"),
  APP_WIDGET("Apps Widgets"),
  AGENT("Agent"),
  ;

  companion object {
    fun safeValueOf(raw: String): HomeWidgetKind =
      entries.firstOrNull { it.name == raw } ?: INBUILT
  }
}

enum class InbuiltWidgetType(val label: String, val subtitle: String) {
  CLOCK("Time & Clock", "Live ticking clock & today's date"),
  CALENDAR("Calendar", "Monthly calendar with today's highlight"),
  WEATHER("Live Weather", "Real-time weather by city via Open-Meteo"),
  QUICK_NOTES("Quick Notes", "Instant scratchpad right on your Home screen"),
  SYSTEM_STATUS("System & AI Pulse", "Live battery, RAM & active model status"),
  ;

  companion object {
    fun safeValueOf(raw: String): InbuiltWidgetType =
      entries.firstOrNull { it.name == raw } ?: CLOCK
  }
}

data class HomeWidgetConfig(
  val id: String = "hw_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val title: String = "Widget",
  val kind: String = HomeWidgetKind.INBUILT.name,
  val inbuiltType: String = InbuiltWidgetType.CLOCK.name,
  val webUrl: String = "",
  val appWidgetId: Int = -1,
  val appWidgetProviderPackage: String = "",
  val appWidgetProviderClass: String = "",
  val appWidgetLabel: String = "",
  val agentId: String = "",
  val agentPrompt: String = "",
  val cachedAgentOutput: String = "",
  val weatherCity: String = "New Delhi",
  val cachedWeatherSummary: String = "",
  val noteText: String = "",
  val lastUpdatedMs: Long = 0L,
  val widthSpan: Int = 1, // 1 = Half Width, 2 = Full Width
  val heightDp: Int = 172,
  val orderIndex: Int = 0,
  val autoRefreshMinutes: Int = 0, // 0 = Manual, 15 / 30 / 60 = Auto-refresh
) {
  fun resolvedKind(): HomeWidgetKind = HomeWidgetKind.safeValueOf(kind)
  fun resolvedInbuiltType(): InbuiltWidgetType = InbuiltWidgetType.safeValueOf(inbuiltType)
}

