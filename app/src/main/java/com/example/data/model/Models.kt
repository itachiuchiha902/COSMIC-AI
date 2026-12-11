package com.example.data.model

import java.util.UUID

enum class ProviderType(
  val label: String,
  val defaultBaseUrl: String,
  val defaultModels: List<String>,
) {
  GPT6_ASTRA(
    label = "LEGEND",
    defaultBaseUrl = "local://legend-core",
    defaultModels = listOf("legend-core", "legend-reasoning-max", "legend-vision-pro"),
  ),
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
  LOCAL_GGUF(
    label = "Local GGUF / Ollama",
    defaultBaseUrl = "http://127.0.0.1:11434/v1",
    defaultModels = listOf("llama-3.2-3b.gguf", "qwen2.5-coder-7b.gguf", "mistral-7b-instruct.gguf"),
  ),
  CUSTOM(
    label = "Custom OpenAI API",
    defaultBaseUrl = "https://openrouter.ai/api/v1",
    defaultModels = listOf("deepseek/deepseek-chat", "qwen/qwen-2.5-72b-instruct"),
  );

  companion object {
    fun safeValueOf(raw: String): ProviderType =
      entries.firstOrNull { it.name == raw } ?: GPT6_ASTRA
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
  LEGEND("LEGEND Reactor"),
  COSMIC("Cosmic Orbit"),
  JARVIS_HUD("Jarvis HUD"),
  ENERGY_RINGS("Energy Rings"),
  PARTICLE_FIELD("Starlight Particles"),
  HOLOGRAPHIC("Holographic Pulse"),
  NEBULA_WAVE("Nebula Visualizer"),
  CUSTOM_MEDIA("Custom Gallery Media");

  companion object {
    fun safeValueOf(raw: String): AnimationPreset =
      entries.firstOrNull { it.name == raw } ?: LEGEND
  }
}

enum class ThemeAppearanceMode(val label: String, val shortLabel: String) {
  SYSTEM("Default (System)", "Default"),
  LIGHT("Light (White)", "White"),
  DARK("Dark (Black)", "Black"),
  ;

  companion object {
    fun safeValueOf(raw: String): ThemeAppearanceMode =
      entries.firstOrNull { it.name == raw } ?: SYSTEM
  }
}

enum class MessageRole {
  USER,
  ASSISTANT,
  SYSTEM,
}

enum class WorkspaceDrawerDest {
  CHAT,
  BRAIN_HUB,
  APP_BUILDER,
  AGENTS,
  CONNECTORS,
  SOCIAL_ACCOUNTS,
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
  val displayName: String = "LEGEND",
  val providerType: String = ProviderType.GPT6_ASTRA.name,
  val baseUrl: String = ProviderType.GPT6_ASTRA.defaultBaseUrl,
  val selectedModel: String = "legend-core",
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
  val name: String = "Legend",
  val avatarKey: String = "orb_crimson",
  val providerConfigId: String = "prov_astra_default",
  val providerType: String = ProviderType.GPT6_ASTRA.name,
  val modelId: String = "legend-core",
  val personality: String = "Sharp, proactive Android AI assistant capable of device automation, research, and clear concise execution.",
  val wakeWord: String = "Legend",
  val voiceName: String = "Orus (Deep Male • Natural)",
  val active: Boolean = true,
  val allowWebSearch: Boolean = true,
  val allowTerminalCodex: Boolean = true,
  val specialistRole: String = SpecialistAgentRole.MAIN_INTELLIGENCE.name,
  val enableSharedBrainMemory: Boolean = true,
) {
  fun resolvedRole(): SpecialistAgentRole = SpecialistAgentRole.safeValueOf(specialistRole)
}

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
  val title: String = "New LEGEND Chat",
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
  val agentName: String = "Legend",
  val createdAtMs: Long = System.currentTimeMillis(),
  val attachmentNames: List<String> = emptyList(),
  val isTaskLog: Boolean = false,
  val generatedFilePath: String = "",
  val generatedFileName: String = "",
  val generatedMediaMime: String = "",
  val toolTraceSummary: String = "",
  val builderProjectId: String = "",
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
  val generatedFilePath: String = "",
  val generatedFileName: String = "",
  val generatedMediaMime: String = "",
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
  val id: String = "legend_crimson",
  val name: String = "LEGEND (Red + Black)",
  val isDark: Boolean = true,
  val primaryArgb: Long = 0xFFFF1E38,
  val secondaryArgb: Long = 0xFFFF4D6D,
  val tertiaryArgb: Long = 0xFFFF6B57,
  val quaternaryArgb: Long = 0xFFFF8A80,
  val backgroundArgb: Long = 0xFF040406,
  val surfaceArgb: Long = 0xFF0E090B,
  val textArgb: Long = 0xFFFAFAFA,
  val borderArgb: Long = 0xFF3A1219,
)

data class UserPreferences(
  val activeThemeId: String = "legend_crimson",
  val themeAppearanceMode: String = ThemeAppearanceMode.SYSTEM.name,
  val activeAgentId: String = "agent_cosmic_default",
  val activeProjectId: String = "proj_general",
  val activeSessionId: String = "chat_welcome",
  val activeCollabSessionId: String = "collab_welcome",
  val activeBuilderProjectId: String = "builder_welcome",
  val animationPreset: String = AnimationPreset.LEGEND.name,
  val animationSpeed: Float = 1.0f,
  val animationIntensity: Float = 0.95f,
  val customMediaUri: String = "",
  val chatBackgroundUri: String = "",
  val fontScale: Float = 1.0f,
  val floatingBallEnabled: Boolean = false,
  val thinkHarderDefault: Boolean = false,
  val useDynamicSystemColor: Boolean = false,
  val forceOfflineMode: Boolean = false,
  val reasoningLevel: String = ReasoningLevel.HIGH.name,
  val fallbackChainEnabled: Boolean = true,
  val fineTuneEndpointUrl: String = "",
) {
  fun resolvedReasoningLevel(): ReasoningLevel = ReasoningLevel.safeValueOf(reasoningLevel)
}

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
      id = "legend_crimson",
      name = "LEGEND Red",
      isDark = true,
      primaryArgb = 0xFFFF1E38,
      secondaryArgb = 0xFFFF4D6D,
      tertiaryArgb = 0xFFFF6B57,
      quaternaryArgb = 0xFFFF8A80,
      backgroundArgb = 0xFF040406,
      surfaceArgb = 0xFF0E090B,
      textArgb = 0xFFFAFAFA,
      borderArgb = 0xFF3A1219,
    ),
    CosmicThemeProfile(
      id = "cosmic_nebula",
      name = "COSMIC AI",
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
      id = "royal_purple",
      name = "Royal Purple",
      isDark = true,
      primaryArgb = 0xFFA855F7,
      secondaryArgb = 0xFFEC4899,
      tertiaryArgb = 0xFF38BDF8,
      quaternaryArgb = 0xFFF43F5E,
      backgroundArgb = 0xFF0A0614,
      surfaceArgb = 0xFF130D24,
      textArgb = 0xFFFAF5FF,
      borderArgb = 0xFF2E1E52,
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
      name = "Legend",
      avatarKey = "orb_crimson",
      providerConfigId = "prov_astra_default",
      providerType = ProviderType.GPT6_ASTRA.name,
      modelId = "legend-core",
      personality = "Core LEGEND orchestrator for deep reasoning, memory recall, multimodal analysis, and rapid execution.",
      wakeWord = "Legend",
      voiceName = "Orus (Deep Male • Natural)",
      specialistRole = SpecialistAgentRole.MAIN_INTELLIGENCE.name,
    ),
    AgentProfile(
      id = "agent_jarvis_ops",
      name = "Jarvis",
      avatarKey = "orb_gold",
      providerConfigId = "prov_astra_default",
      providerType = ProviderType.GPT6_ASTRA.name,
      modelId = "legend-reasoning-max",
      personality = "Precision systems engineer focused on step-by-step troubleshooting, code architecture, and automated verification.",
      wakeWord = "Jarvis",
      voiceName = "Orus (Deep Male • Natural)",
      specialistRole = SpecialistAgentRole.CODING.name,
    ),
  )

  val defaultProjects: List<ProjectWorkspace> = listOf(
    ProjectWorkspace(
      id = "proj_general",
      name = "General Workspace",
      description = "Main LEGEND AI assistant & live phone tasks.",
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

  val builtInConnectors: List<ConnectorProfile> = listOf(
    ConnectorProfile(
      id = "conn_github",
      name = "GitHub",
      description = "Access repositories, issues, commits, and create issues automatically via REST or GitHub MCP.",
      kind = ConnectorKind.BUILTIN.name,
      builtinKey = "github",
      serverOrAppUrl = "https://api.github.com",
      httpMethod = "GET",
      accountHandle = "",
      grantedPermissions = ConnectorPermission.entries.map { it.name },
    ),
    ConnectorProfile(
      id = "conn_notion",
      name = "Notion",
      description = "Read pages, knowledge bases, and project docs or push structured notes.",
      kind = ConnectorKind.BUILTIN.name,
      builtinKey = "notion",
      serverOrAppUrl = "https://api.notion.com/v1/search",
      httpMethod = "POST",
      grantedPermissions = listOf(
        ConnectorPermission.READ_DATA.name,
        ConnectorPermission.WRITE_ACTIONS.name,
        ConnectorPermission.OFFLINE_CACHE.name,
      ),
    ),
    ConnectorProfile(
      id = "conn_linear",
      name = "Linear",
      description = "Fetch active sprint issues, bug trackers, and engineering roadmaps.",
      kind = ConnectorKind.BUILTIN.name,
      builtinKey = "linear",
      serverOrAppUrl = "https://api.linear.app/graphql",
      httpMethod = "POST",
      grantedPermissions = ConnectorPermission.entries.map { it.name },
    ),
    ConnectorProfile(
      id = "conn_slack",
      name = "Slack Webhook",
      description = "Post instant status reports, summaries, and alerts directly to Slack channels.",
      kind = ConnectorKind.BUILTIN.name,
      builtinKey = "slack",
      serverOrAppUrl = "",
      httpMethod = "POST",
      grantedPermissions = listOf(
        ConnectorPermission.WRITE_ACTIONS.name,
        ConnectorPermission.EXECUTE_TOOLS.name,
      ),
    ),
    ConnectorProfile(
      id = "conn_gdrive",
      name = "Google Drive & Docs",
      description = "Search shared files, read documents, and sync project resources.",
      kind = ConnectorKind.BUILTIN.name,
      builtinKey = "gdrive",
      serverOrAppUrl = "https://www.googleapis.com/drive/v3/files",
      httpMethod = "GET",
      grantedPermissions = listOf(
        ConnectorPermission.READ_DATA.name,
        ConnectorPermission.OFFLINE_CACHE.name,
      ),
    ),
    ConnectorProfile(
      id = "conn_gmail",
      name = "Gmail & Email Bridge",
      description = "Draft and compose emails directly from agent prompts with user-approved context.",
      kind = ConnectorKind.BUILTIN.name,
      builtinKey = "gmail",
      serverOrAppUrl = "mailto:",
      httpMethod = "POST",
      grantedPermissions = listOf(
        ConnectorPermission.WRITE_ACTIONS.name,
        ConnectorPermission.APP_CONTROL.name,
      ),
    ),
    ConnectorProfile(
      id = "conn_spotify",
      name = "Spotify & Media",
      description = "Open Spotify, manage audio playback, and trigger playlists hands-free.",
      kind = ConnectorKind.BUILTIN.name,
      builtinKey = "spotify",
      packageName = "com.spotify.music",
      grantedPermissions = listOf(
        ConnectorPermission.APP_CONTROL.name,
        ConnectorPermission.EXECUTE_TOOLS.name,
      ),
    ),
    ConnectorProfile(
      id = "conn_rest",
      name = "Custom Web / REST API",
      description = "Bind any backend REST API, Supabase function, or web service via direct URL.",
      kind = ConnectorKind.DIRECT_URL.name,
      builtinKey = "rest_api",
      serverOrAppUrl = "",
      httpMethod = "GET",
      grantedPermissions = ConnectorPermission.entries.map { it.name },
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

enum class BuilderTargetType(val label: String) {
  ANDROID_APK("Android APK App"),
  WEB_APP("Web App / Game");

  companion object {
    fun safeValueOf(raw: String): BuilderTargetType =
      entries.firstOrNull { it.name == raw } ?: ANDROID_APK
  }
}

data class BuilderProjectFile(
  val path: String,
  val content: String,
)

data class BuilderAgentTestReport(
  val passed: Boolean,
  val scoreLabel: String,
  val checks: List<String>,
  val testedAtMs: Long = System.currentTimeMillis(),
)

data class BuilderMessage(
  val id: String = "bmsg_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val role: MessageRole,
  val agentName: String = "Legend",
  val text: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

data class AppBuilderProject(
  val id: String = "app_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val name: String = "New LEGEND App",
  val packageName: String = "com.legend.builder.app",
  val targetType: String = BuilderTargetType.ANDROID_APK.name,
  val agentId: String = "agent_cosmic_default",
  val description: String = "",
  val files: List<BuilderProjectFile> = emptyList(),
  val previewHtml: String = "",
  val messages: List<BuilderMessage> = emptyList(),
  val lastTestReport: BuilderAgentTestReport? = null,
  val exportedZipPath: String = "",
  val builtApkPath: String = "",
  val buildLogSteps: List<String> = emptyList(),
  val updatedAtMs: Long = System.currentTimeMillis(),
) {
  fun resolvedTargetType(): BuilderTargetType = BuilderTargetType.safeValueOf(targetType)
}

enum class ConnectorKind(val label: String) {
  BUILTIN("Built-in"),
  MCP_URL("MCP Server"),
  DIRECT_URL("Direct URL / App");

  companion object {
    fun safeValueOf(raw: String): ConnectorKind =
      entries.firstOrNull { it.name == raw } ?: BUILTIN
  }
}

enum class ConnectorPermission(val label: String, val summary: String) {
  READ_DATA("Read Data", "Fetch repositories, files, API JSON & endpoints"),
  WRITE_ACTIONS("Write Actions", "Create issues, post webhooks & submit data"),
  EXECUTE_TOOLS("Execute MCP Tools", "Invoke discovered MCP server tools"),
  APP_CONTROL("App Control", "Launch & operate connected Web or Android apps"),
  OFFLINE_CACHE("Offline Cache", "Allow agents to use synced data while offline");

  companion object {
    fun safeValueOf(raw: String): ConnectorPermission? =
      entries.firstOrNull { it.name == raw }
  }
}

data class McpToolInfo(
  val name: String,
  val description: String = "",
  val inputSchemaSummary: String = "",
)

data class ConnectorProfile(
  val id: String = "conn_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val name: String,
  val description: String = "",
  val kind: String = ConnectorKind.BUILTIN.name,
  val builtinKey: String = "",
  val serverOrAppUrl: String = "",
  val packageName: String = "",
  val httpMethod: String = "GET",
  val customHeaderName: String = "Authorization",
  val accountHandle: String = "",
  val connected: Boolean = false,
  val enabled: Boolean = true,
  val lastStatusMessage: String = "Not connected yet",
  val cachedSnapshotSummary: String = "",
  val lastSyncedMs: Long = 0L,
  val grantedPermissions: List<String> = ConnectorPermission.entries.map { it.name },
  val allowedAgentIds: List<String> = emptyList(), // Empty = granted to ALL agents
  val mcpTools: List<McpToolInfo> = emptyList(),
) {
  fun resolvedKind(): ConnectorKind = ConnectorKind.safeValueOf(kind)

  fun hasPermission(permission: ConnectorPermission): Boolean =
    permission.name in grantedPermissions

  fun isAuthorizedForAgent(agentId: String): Boolean =
    connected && enabled && (allowedAgentIds.isEmpty() || agentId in allowedAgentIds)
}

enum class SocialPlatformType(
  val displayName: String,
  val apiBaseUrl: String,
  val oauthAuthUrl: String,
  val oauthTokenUrl: String,
  val developerPortalUrl: String,
  val defaultScopes: List<String>,
  val keywordHint: String,
) {
  INSTAGRAM(
    displayName = "Instagram",
    apiBaseUrl = "https://graph.instagram.com/v21.0",
    oauthAuthUrl = "https://www.instagram.com/oauth/authorize",
    oauthTokenUrl = "https://api.instagram.com/oauth/access_token",
    developerPortalUrl = "https://developers.facebook.com/apps/",
    defaultScopes = listOf("instagram_business_basic", "instagram_business_content_publish", "instagram_business_manage_messages"),
    keywordHint = "instagram",
  ),
  FACEBOOK(
    displayName = "Facebook Page",
    apiBaseUrl = "https://graph.facebook.com/v21.0",
    oauthAuthUrl = "https://www.facebook.com/v21.0/dialog/oauth",
    oauthTokenUrl = "https://graph.facebook.com/v21.0/oauth/access_token",
    developerPortalUrl = "https://developers.facebook.com/apps/",
    defaultScopes = listOf("pages_show_list", "pages_read_engagement", "pages_manage_posts", "pages_messaging"),
    keywordHint = "facebook",
  ),
  YOUTUBE(
    displayName = "YouTube",
    apiBaseUrl = "https://www.googleapis.com/youtube/v3",
    oauthAuthUrl = "https://accounts.google.com/o/oauth2/v2/auth",
    oauthTokenUrl = "https://oauth2.googleapis.com/token",
    developerPortalUrl = "https://console.cloud.google.com/apis/library/youtube.googleapis.com",
    defaultScopes = listOf("https://www.googleapis.com/auth/youtube", "https://www.googleapis.com/auth/youtube.upload"),
    keywordHint = "youtube",
  ),
  X_TWITTER(
    displayName = "X (Twitter)",
    apiBaseUrl = "https://api.x.com/2",
    oauthAuthUrl = "https://x.com/i/oauth2/authorize",
    oauthTokenUrl = "https://api.x.com/2/oauth2/token",
    developerPortalUrl = "https://developer.x.com/en/portal/dashboard",
    defaultScopes = listOf("tweet.read", "tweet.write", "users.read", "dm.read", "dm.write", "offline.access"),
    keywordHint = "twitter",
  ),
  TIKTOK(
    displayName = "TikTok",
    apiBaseUrl = "https://open.tiktokapis.com/v2",
    oauthAuthUrl = "https://www.tiktok.com/v2/auth/authorize/",
    oauthTokenUrl = "https://open.tiktokapis.com/v2/oauth/token/",
    developerPortalUrl = "https://developers.tiktok.com/",
    defaultScopes = listOf("user.info.basic", "video.publish", "video.list"),
    keywordHint = "tiktok",
  ),
  LINKEDIN(
    displayName = "LinkedIn",
    apiBaseUrl = "https://api.linkedin.com/rest",
    oauthAuthUrl = "https://www.linkedin.com/oauth/v2/authorization",
    oauthTokenUrl = "https://www.linkedin.com/oauth/v2/accessToken",
    developerPortalUrl = "https://www.linkedin.com/developers/apps",
    defaultScopes = listOf("openid", "profile", "w_member_social"),
    keywordHint = "linkedin",
  ),
  PINTEREST(
    displayName = "Pinterest",
    apiBaseUrl = "https://api.pinterest.com/v5",
    oauthAuthUrl = "https://www.pinterest.com/oauth/",
    oauthTokenUrl = "https://api.pinterest.com/v5/oauth/token",
    developerPortalUrl = "https://developers.pinterest.com/apps/",
    defaultScopes = listOf("user_accounts:read", "boards:read", "pins:read", "pins:write"),
    keywordHint = "pinterest",
  ),
  REDDIT(
    displayName = "Reddit",
    apiBaseUrl = "https://oauth.reddit.com",
    oauthAuthUrl = "https://www.reddit.com/api/v1/authorize",
    oauthTokenUrl = "https://www.reddit.com/api/v1/access_token",
    developerPortalUrl = "https://www.reddit.com/prefs/apps",
    defaultScopes = listOf("identity", "submit", "read", "privatemessages"),
    keywordHint = "reddit",
  ),
  TELEGRAM(
    displayName = "Telegram Bot",
    apiBaseUrl = "https://api.telegram.org",
    oauthAuthUrl = "",
    oauthTokenUrl = "",
    developerPortalUrl = "https://core.telegram.org/bots",
    defaultScopes = listOf("bot.messages", "bot.channel_post", "bot.webhook"),
    keywordHint = "telegram",
  ),
  WHATSAPP_BUSINESS(
    displayName = "WhatsApp Business",
    apiBaseUrl = "https://graph.facebook.com/v21.0",
    oauthAuthUrl = "https://www.facebook.com/v21.0/dialog/oauth",
    oauthTokenUrl = "https://graph.facebook.com/v21.0/oauth/access_token",
    developerPortalUrl = "https://developers.facebook.com/docs/whatsapp/cloud-api",
    defaultScopes = listOf("whatsapp_business_management", "whatsapp_business_messaging"),
    keywordHint = "whatsapp",
  ),
  WORDPRESS(
    displayName = "WordPress",
    apiBaseUrl = "https://public-api.wordpress.com/wp/v2",
    oauthAuthUrl = "https://public-api.wordpress.com/oauth2/authorize",
    oauthTokenUrl = "https://public-api.wordpress.com/oauth2/token",
    developerPortalUrl = "https://developer.wordpress.com/apps/",
    defaultScopes = listOf("global"),
    keywordHint = "wordpress",
  ),
  BLOGGER(
    displayName = "Blogger",
    apiBaseUrl = "https://www.googleapis.com/blogger/v3",
    oauthAuthUrl = "https://accounts.google.com/o/oauth2/v2/auth",
    oauthTokenUrl = "https://oauth2.googleapis.com/token",
    developerPortalUrl = "https://console.cloud.google.com/apis/library/blogger.googleapis.com",
    defaultScopes = listOf("https://www.googleapis.com/auth/blogger"),
    keywordHint = "blogger",
  ),
  SHOPIFY(
    displayName = "Shopify",
    apiBaseUrl = "https://shopify.dev",
    oauthAuthUrl = "",
    oauthTokenUrl = "",
    developerPortalUrl = "https://partners.shopify.com/",
    defaultScopes = listOf("read_content", "write_content", "read_products"),
    keywordHint = "shopify",
  ),
  CUSTOM_OAUTH_API(
    displayName = "Custom OAuth / API",
    apiBaseUrl = "",
    oauthAuthUrl = "",
    oauthTokenUrl = "",
    developerPortalUrl = "",
    defaultScopes = emptyList(),
    keywordHint = "api",
  ),
  ;

  companion object {
    fun safeValueOf(raw: String): SocialPlatformType {
      return when (raw.trim().uppercase()) {
        "WHATSAPP", "WHATSAPP_BUSINESS" -> WHATSAPP_BUSINESS
        "DISCORD", "CUSTOM_WEB", "CUSTOM_APP", "CUSTOM_OAUTH_API" -> CUSTOM_OAUTH_API
        else -> entries.firstOrNull { it.name == raw.trim().uppercase() } ?: CUSTOM_OAUTH_API
      }
    }
  }
}

enum class SocialAuthMethod(val label: String) {
  OAUTH2_PKCE("OAuth 2.0 (PKCE)"),
  OFFICIAL_API_TOKEN("Official API / Bot Token"),
  ;

  companion object {
    fun safeValueOf(raw: String): SocialAuthMethod {
      return when (raw.trim().uppercase()) {
        "OFFICIAL_API_TOKEN", "API_OR_TOKEN" -> OFFICIAL_API_TOKEN
        else -> OAUTH2_PKCE
      }
    }
  }
}

enum class AccountJobStatus(val label: String) {
  PENDING("Scheduled"),
  RETRYING("Retrying"),
  COMPLETED("Confirmed"),
  FAILED("Failed"),
  CLOUD_DELEGATED("Cloud 24/7"),
  ;

  companion object {
    fun safeValueOf(raw: String): AccountJobStatus =
      entries.firstOrNull { it.name == raw } ?: PENDING
  }
}

data class SocialAccountActionLog(
  val id: String = "sal_${UUID.randomUUID().toString().replace("-", "").take(8)}",
  val timestampMs: Long = System.currentTimeMillis(),
  val actionType: String = "Action",
  val summary: String = "",
  val success: Boolean = true,
  val externalId: String = "",
  val httpStatus: Int = 0,
  val actorAgentName: String = "",
)

data class AccountScheduledJob(
  val id: String = "job_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val accountId: String,
  val platform: String,
  val actionType: String, // PUBLISH_POST, PUBLISH_BLOG, UPLOAD_VIDEO, REPLY_WEBHOOK, UPDATE_PROFILE
  val title: String = "",
  val contentText: String = "",
  val mediaUrl: String = "",
  val recipientId: String = "",
  val scheduledAtMs: Long = System.currentTimeMillis(),
  val status: String = AccountJobStatus.PENDING.name,
  val retryCount: Int = 0,
  val maxRetries: Int = 3,
  val lastAttemptMs: Long = 0L,
  val lastError: String = "",
  val externalConfirmationId: String = "",
  val createdAtMs: Long = System.currentTimeMillis(),
) {
  fun resolvedStatus(): AccountJobStatus = AccountJobStatus.safeValueOf(status)
}

data class WebhookEventRecord(
  val id: String = "whk_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val accountId: String,
  val platform: String,
  val senderId: String = "",
  val senderName: String = "",
  val conversationId: String = "",
  val messageText: String = "",
  val signatureVerified: Boolean = false,
  val aiReplyText: String = "",
  val replyExternalId: String = "",
  val status: String = "RECEIVED", // RECEIVED, REPLIED, FAILED, UNVERIFIED_REJECTED
  val receivedAtMs: Long = System.currentTimeMillis(),
)

data class CloudRelayConfig(
  val relayBaseUrl: String = "",
  val enabled: Boolean = false,
  val autoSyncJobs: Boolean = true,
  val autoProcessWebhooks: Boolean = true,
  val workerRegion: String = "Cloudflare / Cloud Edge",
  val lastSyncedMs: Long = 0L,
  val lastHeartbeatStatus: String = "Not configured — add your Cloud Worker URL for 24/7 phone-off automation",
)

data class SocialAccountProfile(
  val id: String = "soc_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val platform: String = SocialPlatformType.INSTAGRAM.name,
  val customName: String = "",
  val accountHandle: String = "",
  val externalAccountId: String = "",
  val authMethod: String = SocialAuthMethod.OAUTH2_PKCE.name,
  val apiBaseUrl: String = SocialPlatformType.INSTAGRAM.apiBaseUrl,
  val webUrl: String = SocialPlatformType.INSTAGRAM.apiBaseUrl,
  val oauthClientId: String = "",
  val oauthScopes: List<String> = SocialPlatformType.INSTAGRAM.defaultScopes,
  val oauthVerified: Boolean = false,
  val tokenExpiresAtMs: Long = 0L,
  val webhookUrl: String = "",
  val profileBio: String = "",
  val followersCount: Long = -1L,
  val assignedAgentId: String = "agent_cosmic_default",
  val brandVoicePrompt: String = "Manage posts, replies, and content cleanly in the brand's natural voice.",
  val connected: Boolean = false,
  val enabled: Boolean = true,
  val statusMessage: String = "OAuth / API verification required",
  val allowCreatePosts: Boolean = true,
  val allowChatDm: Boolean = true,
  val allowAutoReply: Boolean = false,
  val allowPromptControl: Boolean = true,
  val allowProfileManage: Boolean = true,
  val allowSchedulePosts: Boolean = true,
  val autoReplyActive: Boolean = false,
  val lastHandledAtMs: Long = 0L,
  val recentLogs: List<SocialAccountActionLog> = emptyList(),
) {
  fun resolvedPlatform(): SocialPlatformType = SocialPlatformType.safeValueOf(platform)
  fun resolvedAuthMethod(): SocialAuthMethod = SocialAuthMethod.safeValueOf(authMethod)
  fun displayTitle(): String = customName.ifBlank { resolvedPlatform().displayName }
  fun effectiveApiBaseUrl(): String = apiBaseUrl.trim().ifBlank { webUrl.trim() }.ifBlank { resolvedPlatform().apiBaseUrl }
  fun isAgentAuthorized(agentId: String): Boolean =
    connected && enabled && (assignedAgentId.isBlank() || assignedAgentId == agentId)
}

