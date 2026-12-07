package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.ai.StreamChunk
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.AgentProfile
import com.example.data.model.AnimationPreset
import com.example.data.model.AutomationRoutine
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.CollabMessage
import com.example.data.model.CollabSession
import com.example.data.model.ConnectionStatus
import com.example.data.model.DatabaseConfig
import com.example.data.model.DatabaseType
import com.example.data.model.GeneratedFileRecord
import com.example.data.model.HomeWidgetConfig
import com.example.data.model.HomeWidgetKind
import com.example.data.model.InbuiltWidgetType
import com.example.data.model.MessageRole
import com.example.data.model.PendingAttachment
import com.example.data.model.ProjectWorkspace
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.model.SkillDefinition
import com.example.data.model.UserPreferences
import com.example.data.model.VoiceListeningMode
import com.example.data.model.WorkspaceDrawerDest
import com.example.data.remote.DatabaseStorageClient
import com.example.data.security.SecureKeyVault
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import com.example.services.AccessibilityBridge
import com.example.services.AutonomousDeviceAgent
import com.example.services.CallAssistantManager
import com.example.services.CallAssistantState
import com.example.services.CapturedNotification
import com.example.services.CosmicAppRuntime
import com.example.services.CosmicOverlayService
import com.example.services.CosmicVoiceForegroundService
import com.example.services.DeviceTaskExecutor
import com.example.services.FloatingWindowKind
import com.example.services.FloatingWindowPin
import com.example.services.HomeWidgetRuntime
import com.example.services.InstalledLauncherApp
import com.example.services.NotificationReaderBridge
import com.example.services.OverlayStateBridge
import com.example.services.RoutineEvaluator
import com.example.services.ScreenSnapshot
import com.example.services.SensitiveActionGuard
import com.example.services.SensitiveConfirmRequest
import com.example.ui.theme.CosmicThemeTokens
import com.example.voice.CosmicVoiceEngine
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class CosmicViewModel(
  private val appContext: Context,
  private val repository: LocalCosmicRepository,
  private val keyVault: SecureKeyVault,
) : ViewModel() {

  private val aiClient: AiProviderClient = CosmicAppRuntime.getAiClient(appContext)
  private val databaseClient = DatabaseStorageClient(keyVault)
  private val documentEngine = DocumentEngine(appContext)
  private val taskExecutor = DeviceTaskExecutor(appContext)
  val voiceEngine: CosmicVoiceEngine = CosmicAppRuntime.getVoiceEngine(appContext)

  val preferences: StateFlow<UserPreferences> = repository.preferences
  val providers: StateFlow<List<ProviderConfig>> = repository.providers
  val databases: StateFlow<List<DatabaseConfig>> = repository.databases
  val agents: StateFlow<List<AgentProfile>> = repository.agents
  val projects: StateFlow<List<ProjectWorkspace>> = repository.projects
  val skills: StateFlow<List<SkillDefinition>> = repository.skills
  val sessions: StateFlow<List<ChatSession>> = repository.sessions
  val collabSessions: StateFlow<List<CollabSession>> = repository.collabSessions
  val homeWidgets: StateFlow<List<HomeWidgetConfig>> = repository.homeWidgets
  val routines: StateFlow<List<AutomationRoutine>> = repository.routines
  val notifications: StateFlow<List<CapturedNotification>> = NotificationReaderBridge.notifications
  val pendingSafetyConfirm: StateFlow<SensitiveConfirmRequest?> = SensitiveActionGuard.pendingRequest
  val callAssistantState: StateFlow<CallAssistantState> = CallAssistantManager.state
  val latestScreenSnapshot: StateFlow<ScreenSnapshot?> = AccessibilityBridge.latestSnapshot

  val activeThemeTokens: StateFlow<CosmicThemeTokens> = preferences.map { pref ->
    val profile = BuiltInCatalog.themes.firstOrNull { it.id == pref.activeThemeId }
      ?: BuiltInCatalog.themes.first()
    CosmicThemeTokens.fromProfile(profile)
  }.stateIn(viewModelScope, SharingStarted.Eagerly, CosmicThemeTokens.fromProfile(BuiltInCatalog.themes.first()))

  val currentMessages: StateFlow<List<ChatMessage>> = preferences
    .map { it.activeSessionId }
    .flatMapLatest { sid -> repository.observeMessages(sid) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val currentCollabMessages: StateFlow<List<CollabMessage>> = preferences
    .map { it.activeCollabSessionId }
    .flatMapLatest { sid -> repository.observeCollabMessages(sid) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _activePrimaryTab = MutableStateFlow(0) // 0=Home, 1=Chat, 2=Settings
  val activePrimaryTab: StateFlow<Int> = _activePrimaryTab.asStateFlow()

  private val _activeDrawerDest = MutableStateFlow(WorkspaceDrawerDest.CHAT)
  val activeDrawerDest: StateFlow<WorkspaceDrawerDest> = _activeDrawerDest.asStateFlow()

  private val _streamingText = MutableStateFlow<String?>(null)
  val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

  private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
  val pendingAttachments: StateFlow<List<PendingAttachment>> = _pendingAttachments.asStateFlow()

  private val _generatedFiles = MutableStateFlow<List<GeneratedFileRecord>>(documentEngine.listSavedFiles())
  val generatedFiles: StateFlow<List<GeneratedFileRecord>> = _generatedFiles.asStateFlow()

  private val _pinnedFloatingWindows = MutableStateFlow(CosmicAppRuntime.getPinnedFloatingWindows(appContext))
  val pinnedFloatingWindows: StateFlow<List<FloatingWindowPin>> = _pinnedFloatingWindows.asStateFlow()

  private val _floatingAppsConnected = MutableStateFlow(CosmicAppRuntime.isFloatingAppsConnected(appContext))
  val floatingAppsConnected: StateFlow<Boolean> = _floatingAppsConnected.asStateFlow()

  private val _thinkHarder = MutableStateFlow(false)
  val thinkHarder: StateFlow<Boolean> = _thinkHarder.asStateFlow()

  private val _collabBusy = MutableStateFlow(false)
  val collabBusy: StateFlow<Boolean> = _collabBusy.asStateFlow()

  private val _activeCollabSpeaker = MutableStateFlow<String?>(null)
  val activeCollabSpeaker: StateFlow<String?> = _activeCollabSpeaker.asStateFlow()

  private val _collabVoiceEnabled = MutableStateFlow(false)
  val collabVoiceEnabled: StateFlow<Boolean> = _collabVoiceEnabled.asStateFlow()

  private val _bannerError = MutableStateFlow<String?>(null)
  val bannerError: StateFlow<String?> = _bannerError.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  private var generationJob: Job? = null
  private var collabJob: Job? = null

  init {
    viewModelScope.launch {
      preferences.collect { pref ->
        syncOverlayFromState(pref, activeThemeTokens.value)
      }
    }
    viewModelScope.launch {
      activeThemeTokens.collect { tokens ->
        syncOverlayFromState(preferences.value, tokens)
      }
    }
    viewModelScope.launch {
      providers.collect {
        syncOverlayFromState(preferences.value, activeThemeTokens.value)
      }
    }
    viewModelScope.launch {
      agents.collect {
        syncOverlayFromState(preferences.value, activeThemeTokens.value)
      }
    }
    OverlayStateBridge.onRoutineTriggered = { rtn ->
      runRoutineNow(rtn)
    }
    viewModelScope.launch {
      var lastFgPkg = ""
      while (true) {
        kotlinx.coroutines.delay(25_000L)
        if (OverlayStateBridge.isRunning.value) continue
        val nowMs = System.currentTimeMillis()
        val batt = RoutineEvaluator.readBatteryPercent(appContext)
        val fgPkg = AccessibilityBridge.latestSnapshot.value?.packageName.orEmpty()
        routines.value.forEach { rtn ->
          if (RoutineEvaluator.shouldTriggerNow(rtn, nowMs, batt, fgPkg, lastFgPkg)) {
            runRoutineNow(rtn)
          }
        }
        if (fgPkg.isNotBlank()) lastFgPkg = fgPkg
      }
    }
  }

  private fun syncOverlayFromState(pref: UserPreferences, tokens: CosmicThemeTokens) {
    val active = activeAgent()
    voiceEngine.updateActiveAgent(active)
    val preset = AnimationPreset.safeValueOf(pref.animationPreset)
    OverlayStateBridge.syncThemeColors(
      primary = tokens.primary.toArgb(),
      secondary = tokens.secondary.toArgb(),
      tertiary = tokens.tertiary.toArgb(),
      surface = tokens.surface.toArgb(),
      text = tokens.text.toArgb(),
    )
    OverlayStateBridge.syncAnimation(
      preset = preset,
      speed = pref.animationSpeed,
      intensity = pref.animationIntensity,
      customMediaUri = pref.customMediaUri,
    )
    CosmicAppRuntime.saveRuntimeProviderAndStyle(
      context = appContext,
      provider = activeProvider(),
      agent = active,
      preset = preset,
      speed = pref.animationSpeed,
      intensity = pref.animationIntensity,
      customMediaUri = pref.customMediaUri,
      primaryColor = tokens.primary.toArgb(),
      secondaryColor = tokens.secondary.toArgb(),
      tertiaryColor = tokens.tertiary.toArgb(),
      surfaceColor = tokens.surface.toArgb(),
      textColor = tokens.text.toArgb(),
    )
  }

  fun selectPrimaryTab(index: Int) {
    _activePrimaryTab.value = index.coerceIn(0, 2)
  }

  fun navigateWorkspace(dest: WorkspaceDrawerDest) {
    _activePrimaryTab.value = 1
    _activeDrawerDest.value = dest
  }

  fun clearBanners() {
    _bannerError.value = null
    _statusBanner.value = null
  }

  fun showError(message: String) {
    _bannerError.value = message
  }

  fun showStatus(message: String) {
    _statusBanner.value = message
  }

  fun activeAgent(): AgentProfile =
    agents.value.firstOrNull { it.id == preferences.value.activeAgentId }
      ?: agents.value.firstOrNull()
      ?: BuiltInCatalog.defaultAgents.first()

  fun activeProvider(): ProviderConfig {
    val agent = activeAgent()
    return providers.value.firstOrNull { it.id == agent.providerConfigId }
      ?: providers.value.firstOrNull { it.active }
      ?: providers.value.firstOrNull()
      ?: ProviderConfig()
  }

  fun activeDatabase(): DatabaseConfig =
    databases.value.firstOrNull { it.active }
      ?: databases.value.firstOrNull()
      ?: DatabaseConfig()

  fun selectAgent(agentId: String) {
    repository.updatePreferences(preferences.value.copy(activeAgentId = agentId))
    agents.value.firstOrNull { it.id == agentId }?.let { voiceEngine.updateActiveAgent(it) }
  }

  fun switchAgentOnHome(agent: AgentProfile) {
    repository.updatePreferences(preferences.value.copy(activeAgentId = agent.id))
    voiceEngine.updateActiveAgent(agent)
    val nick = agent.wakeWord.ifBlank { agent.name }
    _statusBanner.value = "Switched to ${agent.name} (Say \"$nick\" in Always voice)"
  }

  // --- Home Screen Widgets ---
  fun addOrUpdateHomeWidget(widget: HomeWidgetConfig, insertAtIndex: Int? = null) {
    repository.saveHomeWidget(widget, insertAtIndex)
    if (widget.resolvedKind() == HomeWidgetKind.INBUILT &&
      widget.resolvedInbuiltType() == InbuiltWidgetType.WEATHER &&
      widget.cachedWeatherSummary.isBlank()
    ) {
      refreshWeatherWidget(widget.id, widget.weatherCity)
    } else if (widget.resolvedKind() == HomeWidgetKind.AGENT && widget.cachedAgentOutput.isBlank()) {
      refreshAgentWidget(widget.id)
    }
    _statusBanner.value = "Added \"${widget.title}\" to Home"
  }

  fun moveHomeWidget(widgetId: String, delta: Int) {
    repository.moveHomeWidget(widgetId, delta)
  }

  fun resizeHomeWidget(widgetId: String, widthSpan: Int, heightDp: Int) {
    repository.resizeHomeWidget(widgetId, widthSpan, heightDp)
  }

  fun updateHomeWidgetAutoRefresh(widgetId: String, minutes: Int) {
    val existing = homeWidgets.value.firstOrNull { it.id == widgetId } ?: return
    repository.saveHomeWidget(existing.copy(autoRefreshMinutes = minutes.coerceAtLeast(0)))
    _statusBanner.value = if (minutes > 0) "Auto-refresh set to every ${minutes}m" else "Auto-refresh set to Manual"
  }

  fun updateHomeWidgetNote(widgetId: String, text: String) {
    repository.updateHomeWidgetContent(widgetId = widgetId, noteText = text)
  }

  fun removeHomeWidget(widget: HomeWidgetConfig) {
    if (widget.resolvedKind() == HomeWidgetKind.APP_WIDGET && widget.appWidgetId > 0) {
      HomeWidgetRuntime.deleteAppWidgetId(appContext, widget.appWidgetId)
    }
    repository.deleteHomeWidget(widget.id)
    _statusBanner.value = "Removed widget ${widget.title}"
  }

  fun refreshWeatherWidget(widgetId: String, city: String) {
    val targetCity = city.trim().ifBlank { "New Delhi" }
    repository.updateHomeWidgetContent(
      widgetId = widgetId,
      weatherCity = targetCity,
      cachedWeatherSummary = "Fetching live weather for $targetCity...",
    )
    viewModelScope.launch {
      HomeWidgetRuntime.fetchLiveWeather(targetCity)
        .onSuccess { summary ->
          repository.updateHomeWidgetContent(
            widgetId = widgetId,
            weatherCity = targetCity,
            cachedWeatherSummary = summary,
          )
        }
        .onFailure { err ->
          repository.updateHomeWidgetContent(
            widgetId = widgetId,
            weatherCity = targetCity,
            cachedWeatherSummary = "Unavailable: ${err.message ?: "Check internet or city name"}",
          )
        }
    }
  }

  fun refreshAgentWidget(widgetId: String) {
    val widget = homeWidgets.value.firstOrNull { it.id == widgetId } ?: return
    val agent = agents.value.firstOrNull { it.id == widget.agentId } ?: activeAgent()
    val provider = providers.value.firstOrNull { it.id == agent.providerConfigId } ?: activeProvider()
    val prompt = widget.agentPrompt.ifBlank { "Give a crisp 3-bullet daily insight update." }

    repository.updateHomeWidgetContent(
      widgetId = widgetId,
      cachedAgentOutput = "${agent.name} is generating...",
    )
    viewModelScope.launch {
      if (!OfflineAssistantEngine.isNetworkAvailable(appContext) || !hasApiKey(provider.id)) {
        val offlineText = OfflineAssistantEngine.answerOfflineChat(prompt, agent)
        repository.updateHomeWidgetContent(
          widgetId = widgetId,
          cachedAgentOutput = "$offlineText\n(Offline mode)",
        )
        return@launch
      }
      val sysPrompt = "You are ${agent.name} generating content for a compact Home Screen widget titled '${widget.title}'. ${agent.personality}\nKeep output concise, crisp, scannable, and formatted cleanly without long essays."
      aiClient.completeOnce(
        provider = provider,
        systemPrompt = sysPrompt,
        userPrompt = prompt,
      ).onSuccess { output ->
        repository.updateHomeWidgetContent(
          widgetId = widgetId,
          cachedAgentOutput = output.trim(),
        )
      }.onFailure {
        val fallback = OfflineAssistantEngine.answerOfflineChat(prompt, agent)
        repository.updateHomeWidgetContent(
          widgetId = widgetId,
          cachedAgentOutput = fallback,
        )
      }
    }
  }

  fun selectSession(sessionId: String) {
    repository.updatePreferences(preferences.value.copy(activeSessionId = sessionId))
    _activePrimaryTab.value = 1
    _activeDrawerDest.value = WorkspaceDrawerDest.CHAT
  }

  fun createNewSession(title: String = "New Cosmic Chat") {
    val pref = preferences.value
    val created = repository.createSession(title, pref.activeProjectId, pref.activeAgentId)
    repository.updatePreferences(pref.copy(activeSessionId = created.id))
    _activePrimaryTab.value = 1
    _activeDrawerDest.value = WorkspaceDrawerDest.CHAT
  }

  fun deleteSession(sessionId: String) {
    repository.deleteSession(sessionId)
  }

  fun toggleThinkHarder() {
    _thinkHarder.value = !_thinkHarder.value
  }

  // --- Theme & Animation Customization ---
  fun selectTheme(themeId: String) {
    repository.updatePreferences(preferences.value.copy(activeThemeId = themeId))
  }

  fun updateAnimationPreset(preset: AnimationPreset) {
    repository.updatePreferences(preferences.value.copy(animationPreset = preset.name))
  }

  fun updateAnimationTuning(speed: Float, intensity: Float) {
    repository.updatePreferences(
      preferences.value.copy(
        animationSpeed = speed.coerceIn(0.4f, 2.8f),
        animationIntensity = intensity.coerceIn(0.2f, 1.5f),
      ),
    )
  }

  fun updateCustomMediaUri(uri: String) {
    repository.updatePreferences(
      preferences.value.copy(
        customMediaUri = uri,
        animationPreset = AnimationPreset.CUSTOM_MEDIA.name,
      ),
    )
  }

  fun updateChatBackgroundUri(uri: String) {
    repository.updatePreferences(preferences.value.copy(chatBackgroundUri = uri))
  }

  fun updateFontScale(scale: Float) {
    repository.updatePreferences(preferences.value.copy(fontScale = scale.coerceIn(0.85f, 1.3f)))
  }

  fun toggleDynamicSystemColor(enabled: Boolean) {
    repository.updatePreferences(preferences.value.copy(useDynamicSystemColor = enabled))
  }

  fun setFloatingBallEnabled(enabled: Boolean) {
    repository.updatePreferences(preferences.value.copy(floatingBallEnabled = enabled))
    if (enabled) {
      CosmicOverlayService.start(appContext)
    } else {
      CosmicOverlayService.stop(appContext)
    }
  }

  // --- AI Providers ---
  suspend fun testProviderConnection(
    providerType: ProviderType,
    apiKey: String,
    baseUrl: String,
    modelId: String,
  ): Result<String> = aiClient.testConnection(providerType, apiKey, baseUrl, modelId)

  fun saveProviderWithKey(
    config: ProviderConfig,
    apiKey: String,
    createCompanionAgent: Boolean = false,
  ) {
    val cleanId = config.id.ifBlank { "prov_${UUID.randomUUID().toString().replace("-", "").take(10)}" }
    val finalConfig = config.copy(id = cleanId)
    repository.saveProvider(finalConfig).onSuccess { id ->
      if (apiKey.isNotBlank()) keyVault.saveSecret(id, apiKey.trim())
      if (createCompanionAgent) {
        val agentName = when (finalConfig.resolvedType()) {
          ProviderType.GEMINI -> "Cosmic"
          ProviderType.OPENAI -> "Friday"
          ProviderType.ANTHROPIC -> "Alfred"
          ProviderType.META_LLAMA -> "Neo"
          ProviderType.CUSTOM -> finalConfig.displayName.take(16)
        }
        repository.saveAgent(
          AgentProfile(
            name = "$agentName (${finalConfig.selectedModel.take(14)})",
            providerConfigId = id,
            providerType = finalConfig.providerType,
            modelId = finalConfig.selectedModel,
            wakeWord = agentName,
          ),
        )
      }
      _statusBanner.value = "Saved provider ${finalConfig.displayName}"
    }.onFailure { err ->
      _bannerError.value = err.message ?: "Failed to save provider"
    }
  }

  fun activateProvider(providerId: String) {
    repository.activateProvider(providerId)
    _statusBanner.value = "Switched active AI provider"
  }

  fun removeProvider(providerId: String) {
    keyVault.removeSecret(providerId)
    repository.deleteProvider(providerId)
  }

  fun hasApiKey(providerId: String): Boolean = keyVault.hasSecret(providerId)

  // --- Database Connectors (Mobile Storage+RAM, Supabase, Custom DB REST) ---
  suspend fun testDatabaseConnection(
    dbType: DatabaseType,
    endpointUrl: String,
    tableName: String,
    apiKey: String,
  ): Result<String> = databaseClient.testConnection(dbType, endpointUrl, tableName, apiKey)

  fun saveDatabaseWithKey(
    config: DatabaseConfig,
    apiKey: String,
  ) {
    val targetId = config.id.ifBlank { "db_${UUID.randomUUID().toString().replace("-", "").take(10)}" }
    if (apiKey.isNotBlank()) {
      keyVault.saveSecret(databaseClient.vaultSlot(targetId), apiKey.trim())
    }
    repository.saveDatabase(config.copy(id = targetId))
      .onSuccess {
        _statusBanner.value = "Saved database ${config.displayName}"
        if (config.autoSync && config.resolvedType() != DatabaseType.LOCAL_MOBILE) {
          syncDatabaseNow(config.copy(id = targetId))
        }
      }
      .onFailure { err -> _bannerError.value = err.message ?: "Failed to save database" }
  }

  fun activateDatabase(dbId: String) {
    repository.activateDatabase(dbId)
    _statusBanner.value = "Active storage updated"
  }

  fun removeDatabase(dbId: String) {
    keyVault.removeSecret(databaseClient.vaultSlot(dbId))
    repository.deleteDatabase(dbId)
    _statusBanner.value = "Database removed (Mobile Storage + RAM active)"
  }

  fun hasDatabaseKey(dbId: String): Boolean = keyVault.hasSecret(databaseClient.vaultSlot(dbId))

  fun syncDatabaseNow(config: DatabaseConfig) {
    viewModelScope.launch {
      val snapshot = repository.exportWorkspaceSnapshotJson()
      databaseClient.pushSnapshot(config, snapshot).onSuccess { msg ->
        repository.saveDatabase(
          config.copy(
            connectionStatus = ConnectionStatus.CONNECTED.name,
            lastSyncMs = System.currentTimeMillis(),
            lastError = "",
          ),
        )
        _statusBanner.value = msg
      }.onFailure { err ->
        repository.saveDatabase(
          config.copy(
            connectionStatus = ConnectionStatus.ERROR.name,
            lastError = err.message.orEmpty(),
          ),
        )
        _bannerError.value = err.message ?: "Database sync failed"
      }
    }
  }

  fun pullDatabaseSnapshot(config: DatabaseConfig) {
    viewModelScope.launch {
      databaseClient.pullSnapshot(config).onSuccess { json ->
        repository.importWorkspaceSnapshotJson(json).onSuccess {
          _statusBanner.value = "Restored workspace from ${config.displayName}"
        }.onFailure { err ->
          _bannerError.value = err.message ?: "Snapshot parse failed"
        }
      }.onFailure { err ->
        _bannerError.value = err.message ?: "Pull failed"
      }
    }
  }

  // --- Agents, Projects, Skills, Documents ---
  fun saveAgent(agent: AgentProfile) {
    repository.saveAgent(agent)
    _statusBanner.value = "Saved agent ${agent.name}"
  }

  fun deleteAgent(agentId: String) {
    repository.deleteAgent(agentId)
  }

  fun saveProject(project: ProjectWorkspace) {
    repository.saveProject(project)
    repository.updatePreferences(preferences.value.copy(activeProjectId = project.id))
    _statusBanner.value = "Saved workspace ${project.name}"
  }

  fun selectProject(projectId: String) {
    repository.updatePreferences(preferences.value.copy(activeProjectId = projectId))
  }

  fun toggleSkill(skillId: String) {
    repository.toggleSkill(skillId)
  }

  fun saveSkill(skill: SkillDefinition) {
    repository.saveSkill(skill)
    _statusBanner.value = "Saved skill ${skill.name}"
  }

  fun exportDocument(title: String, body: String, format: ExportFileFormat) {
    val rec = documentEngine.saveExport(title, body, format)
    _generatedFiles.value = documentEngine.listSavedFiles()
    _statusBanner.value = "Exported ${rec.fileName}"
  }

  fun deleteExport(record: GeneratedFileRecord) {
    documentEngine.deleteExport(record.localPath)
    _generatedFiles.value = documentEngine.listSavedFiles()
  }

  fun shareExport(record: GeneratedFileRecord) {
    documentEngine.shareExport(appContext, record)
  }

  // --- Attachments ---
  fun addAttachmentFromUri(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val cr = appContext.contentResolver
      val mime = cr.getType(uri) ?: "application/octet-stream"
      var displayName = "attachment"
      cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) displayName = c.getString(0) ?: "attachment"
      }
      val base64 = if (mime.startsWith("image/")) {
        runCatching {
          cr.openInputStream(uri)?.use { stream ->
            val bytes = stream.readBytes()
            if (bytes.size <= 2_500_000) Base64.encodeToString(bytes, Base64.NO_WRAP) else ""
          }.orEmpty()
        }.getOrDefault("")
      } else ""

      val item = PendingAttachment(
        displayName = displayName,
        mimeType = mime,
        localUri = uri.toString(),
        base64Preview = base64,
      )
      _pendingAttachments.value = _pendingAttachments.value + item
    }
  }

  fun removePendingAttachment(id: String) {
    _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == id }
  }

  // --- Normal Chat + Unified Task Execution ---
  fun sendMessage(rawPrompt: String, speakResponse: Boolean = false) {
    val prompt = rawPrompt.trim()
    val attachments = _pendingAttachments.value
    if (prompt.isBlank() && attachments.isEmpty()) return
    _pendingAttachments.value = emptyList()

    val sid = preferences.value.activeSessionId
    val agent = activeAgent()
    val userMsg = ChatMessage(
      sessionId = sid,
      role = MessageRole.USER,
      text = prompt.ifBlank { "Analyze attached files" },
      attachmentNames = attachments.map { it.displayName },
    )
    repository.addMessage(userMsg)

    // Unified Chat: directly detect & execute phone tasks, screen reading, or full multi-step automation!
    val taskResult = taskExecutor.tryExecute(prompt)
    val provider = activeProvider()
    if (taskResult.handled) {
      val sensitiveCat = SensitiveActionGuard.classify(prompt)
      if (sensitiveCat != null) {
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
          val ok = SensitiveActionGuard.requestConfirmation(sensitiveCat, "Execute '${prompt.take(70)}'?")
          if (ok) {
            val confirmRes = taskExecutor.tryExecute(prompt)
            repository.addMessage(
              ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = confirmRes.summary,
                agentName = "${agent.name} Task",
                isTaskLog = true,
              ),
            )
            if (speakResponse) voiceEngine.speakForAgent(confirmRes.summary, agent)
          } else {
            val cancelMsg = "Cancelled: ${sensitiveCat.title} was not confirmed."
            repository.addMessage(
              ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = cancelMsg,
                agentName = "${agent.name} Guard",
                isTaskLog = true,
              ),
            )
          }
        }
        return
      }
      val reply = ChatMessage(
        sessionId = sid,
        role = MessageRole.ASSISTANT,
        text = taskResult.summary,
        agentName = "${agent.name} Task",
        isTaskLog = true,
      )
      repository.addMessage(reply)
      if (speakResponse) voiceEngine.speakForAgent(taskResult.summary, agent)
      return
    }

    if (taskResult.isScreenReadRequest || taskResult.requiresAutonomousLoop) {
      generationJob?.cancel()
      generationJob = viewModelScope.launch {
        _streamingText.value = if (taskResult.isScreenReadRequest) {
          "Reading current phone screen..."
        } else {
          "Planning phone automation..."
        }
        OverlayStateBridge.setAiBusy(true)
        voiceEngine.setTaskRunning(true)
        try {
          val deviceAgent = AutonomousDeviceAgent(appContext, aiClient)
          val finalSummary = if (taskResult.isScreenReadRequest) {
            deviceAgent.readCurrentScreen(provider = provider, agentName = agent.name, userQuestion = prompt)
          } else {
            deviceAgent.runGoalLoop(
              goal = prompt,
              provider = provider,
              maxSteps = if (taskResult.isSingleStepControl) 5 else 22,
              isSingleStepCommand = taskResult.isSingleStepControl,
              agentName = agent.name,
            ) { progress ->
              _streamingText.value = progress
            }
          }
          _streamingText.value = null
          repository.addMessage(
            ChatMessage(
              sessionId = sid,
              role = MessageRole.ASSISTANT,
              text = finalSummary,
              agentName = if (taskResult.isScreenReadRequest) "${agent.name} • Screen Reader" else "${agent.name} Control",
              isTaskLog = true,
            ),
          )
          if (speakResponse) voiceEngine.speakForAgent(finalSummary, agent)
        } catch (_: CancellationException) {
          _streamingText.value = null
        } finally {
          _streamingText.value = null
          OverlayStateBridge.setAiBusy(false)
          voiceEngine.setTaskRunning(false)
        }
      }
      return
    }

    val history = currentMessages.value
    val isOfflineOrNoKey = !OfflineAssistantEngine.isNetworkAvailable(appContext) || !hasApiKey(provider.id)
    if (isOfflineOrNoKey && attachments.isEmpty()) {
      val offlineAnswer = OfflineAssistantEngine.answerOfflineChat(userMsg.text, agent, history)
      repository.addMessage(
        ChatMessage(
          sessionId = sid,
          role = MessageRole.ASSISTANT,
          text = offlineAnswer,
          agentName = "${agent.name} (Offline)",
        ),
      )
      if (speakResponse) voiceEngine.speakForAgent(offlineAnswer, agent)
      return
    }

    val activeSkills = skills.value.filter { it.enabled }.joinToString("\n") { "- ${it.name}: ${it.promptTemplate}" }
    val project = projects.value.firstOrNull { it.id == preferences.value.activeProjectId }
    val liveSnap = if (AccessibilityBridge.connected.value) {
      AccessibilityBridge.getBestScreenSnapshot(preferExternal = true)
    } else null
    val systemPrompt = buildString {
      append("You are ${agent.name} inside COSMIC AI. ${agent.personality}\n")
      if (project != null) append("Workspace '${project.name}': ${project.systemInstruction}\n")
      if (_thinkHarder.value) append("Think step by step thoroughly before giving the final clear answer.\n")
      if (activeSkills.isNotBlank()) append("Enabled Skills:\n$activeSkills\n")
      if (liveSnap != null && liveSnap.promptSummary.isNotBlank()) {
        append("\nLive Phone Screen Context (${liveSnap.packageName.ifBlank { "foreground" }}):\n")
        append(liveSnap.promptSummary.take(2600))
        append("\n")
      }
    }

    generationJob?.cancel()
    generationJob = viewModelScope.launch {
      _streamingText.value = ""
      OverlayStateBridge.setAiBusy(true)
      voiceEngine.setTaskRunning(true)
      try {
        aiClient.streamChat(
          provider = provider,
          systemPrompt = systemPrompt,
          history = history,
          userPrompt = userMsg.text,
          attachments = attachments,
        ).collect { chunk ->
          when (chunk) {
            is StreamChunk.Delta -> _streamingText.value = chunk.text
            is StreamChunk.Completed -> {
              _streamingText.value = null
              val assistantMsg = ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = chunk.fullText,
                agentName = agent.name,
              )
              repository.addMessage(assistantMsg)
              if (speakResponse) voiceEngine.speakForAgent(chunk.fullText, agent)
            }
            is StreamChunk.Failed -> {
              _streamingText.value = null
              val offlineFallback = OfflineAssistantEngine.answerOfflineChat(userMsg.text, agent, history)
              repository.addMessage(
                ChatMessage(
                  sessionId = sid,
                  role = MessageRole.ASSISTANT,
                  text = offlineFallback,
                  agentName = "${agent.name} (Offline)",
                ),
              )
              if (speakResponse) voiceEngine.speakForAgent(offlineFallback, agent)
            }
          }
        }
      } catch (_: CancellationException) {
        _streamingText.value = null
      } finally {
        _streamingText.value = null
        OverlayStateBridge.setAiBusy(false)
        voiceEngine.setTaskRunning(false)
      }
    }
  }

  fun editUserMessageAndResend(message: ChatMessage, newText: String) {
    repository.replaceMessagesFrom(message.sessionId, message.id)
    sendMessage(newText)
  }

  fun stopGeneration() {
    generationJob?.cancel()
    generationJob = null
    _streamingText.value = null
    OverlayStateBridge.setAiBusy(false)
    voiceEngine.setTaskRunning(false)
    AccessibilityBridge.emergencyStop()
  }

  // --- Interactive Multi-Agent Collaboration with History & Voice Interrupt ---
  fun selectCollabSession(sessionId: String) {
    stopCollabDiscussion()
    repository.updatePreferences(preferences.value.copy(activeCollabSessionId = sessionId))
  }

  fun createNewCollabSession(
    topic: String = "",
    agentIds: List<String> = agents.value.take(2).map { it.id },
    maxRounds: Int = 3,
  ) {
    stopCollabDiscussion()
    repository.createCollabSession(topic, agentIds, maxRounds)
  }

  fun deleteCollabSession(sessionId: String) {
    stopCollabDiscussion()
    repository.deleteCollabSession(sessionId)
  }

  fun updateActiveCollabConfig(agentIds: List<String>, maxRounds: Int) {
    val sid = preferences.value.activeCollabSessionId
    repository.updateCollabSessionConfig(
      sessionId = sid,
      agentIds = agentIds,
      maxRounds = maxRounds.coerceIn(1, 6),
    )
  }

  fun toggleCollabVoiceEnabled(enabled: Boolean) {
    _collabVoiceEnabled.value = enabled
    if (!enabled) voiceEngine.stopVoiceSession()
  }

  fun stopCollabDiscussion() {
    collabJob?.cancel()
    collabJob = null
    _collabBusy.value = false
    _activeCollabSpeaker.value = null
    voiceEngine.setTaskRunning(false)
  }

  fun startOrResumeCollabDiscussion(
    rawText: String,
    selectedAgentIds: List<String>,
    maxRounds: Int = 3,
  ) {
    val prompt = rawText.trim()
    if (prompt.isBlank()) return

    // Interrupt any active turn immediately so agents pivot to the user's new input
    collabJob?.cancel()

    val pool = agents.value.filter { it.id in selectedAgentIds }.ifEmpty { agents.value.take(2) }
    val resolvedIds = pool.map { it.id }
    val rounds = maxRounds.coerceIn(1, 6)
    val sid = preferences.value.activeCollabSessionId

    repository.updateCollabSessionConfig(
      sessionId = sid,
      agentIds = resolvedIds,
      topic = prompt,
      maxRounds = rounds,
    )

    repository.addCollabMessage(
      CollabMessage(
        sessionId = sid,
        senderName = "You",
        isUser = true,
        text = prompt,
      ),
    )

    collabJob = viewModelScope.launch {
      _collabBusy.value = true
      voiceEngine.setTaskRunning(true)
      try {
        val wantsScreen = AccessibilityBridge.connected.value
        val (screenSnap, screenShot) = if (wantsScreen) {
          AutonomousDeviceAgent(appContext, aiClient).captureScreenContext(includeScreenshot = true)
        } else (null to null)

        for (round in 1..rounds) {
          for (ag in pool) {
            _activeCollabSpeaker.value = "${ag.name} (Round $round/$rounds)"
            val agentProvider = providers.value.firstOrNull { it.id == ag.providerConfigId }
              ?: activeProvider()
            val recentTranscript = currentCollabMessages.value
              .takeLast(14)
              .joinToString("\n") { m ->
                val tag = if (m.isUser) "USER" else "${m.senderName} (${m.modelId})"
                "$tag: ${m.text}"
              }

            val sysPrompt = buildString {
              append("You are ${ag.name}, collaborating in a live multi-agent roundtable chat with other AI agents and the user.\n")
              append("Your persona: ${ag.personality}\n")
              append("Respond directly to the latest messages, build on or respectfully challenge the other agents' points, and strictly prioritize any latest USER interruption/instruction.\n")
              append("Keep each turn conversational, natural, and crisp (2-4 sentences).")
              if (screenSnap != null && screenSnap.promptSummary.isNotBlank()) {
                append("\n\nLive Phone Screen Context visible to all agents (${screenSnap.packageName.ifBlank { "foreground" }}):\n")
                append(screenSnap.promptSummary.take(2000))
              }
            }

            val reply = if (!OfflineAssistantEngine.isNetworkAvailable(appContext) || !hasApiKey(agentProvider.id)) {
              OfflineAssistantEngine.answerOfflineChat(prompt, ag)
            } else {
              val res = aiClient.completeWithVision(
                provider = agentProvider,
                systemPrompt = sysPrompt,
                userPrompt = "Conversation so far:\n$recentTranscript\n\nReply now as ${ag.name} (Round $round of $rounds):",
                imageBase64 = screenShot,
              )
              res.getOrElse { OfflineAssistantEngine.answerOfflineChat(prompt, ag) }
            }
            repository.addCollabMessage(
              CollabMessage(
                sessionId = sid,
                senderName = ag.name,
                senderAgentId = ag.id,
                isUser = false,
                modelId = agentProvider.selectedModel.ifBlank { ag.modelId },
                text = reply,
              ),
            )
            if (_collabVoiceEnabled.value) {
              voiceEngine.speakForAgent(reply, ag)
            }
          }
        }
      } catch (_: CancellationException) {
        // Clean interruption or stop
      } finally {
        _collabBusy.value = false
        _activeCollabSpeaker.value = null
        voiceEngine.setTaskRunning(false)
      }
    }
  }

  fun toggleCollabVoiceSession(selectedAgentIds: List<String>, maxRounds: Int) {
    if (voiceEngine.state.value.active) {
      _collabVoiceEnabled.value = false
      voiceEngine.stopVoiceSession()
      return
    }
    _collabVoiceEnabled.value = true
    voiceEngine.startVoiceSession(
      agents = agents.value,
      continuous = true,
      onInterruptRequested = {
        stopCollabDiscussion()
      },
    ) { spoken, _ ->
      startOrResumeCollabDiscussion(spoken, selectedAgentIds, maxRounds)
    }
  }

  // --- Call Voice Bridge ---
  fun activateCallVoiceBridge(contactLabel: String = "Caller", instruction: String = "") {
    val msg = CallAssistantManager.activateCallVoiceBridge(
      context = appContext,
      contactLabel = contactLabel.ifBlank { "Caller" },
      instruction = instruction.ifBlank { "Answer politely and assist the caller on behalf of the user." },
    )
    _statusBanner.value = msg
  }

  fun stopCallVoiceBridge() {
    CallAssistantManager.stopCallVoiceBridge(appContext)
    _statusBanner.value = "AI Call Voice Assistant stopped."
  }

  // --- Floating Windows & App List ---
  fun loadInstalledApps(): List<InstalledLauncherApp> = CosmicAppRuntime.loadInstalledLauncherApps(appContext)

  fun toggleFloatingAppPin(app: InstalledLauncherApp) {
    val existing = _pinnedFloatingWindows.value.firstOrNull { it.packageName == app.packageName }
    _pinnedFloatingWindows.value = if (existing != null) {
      CosmicAppRuntime.removePinnedWindow(appContext, existing.id)
    } else {
      CosmicAppRuntime.addPinnedWindow(
        appContext,
        FloatingWindowPin(
          id = "pin_app_${app.packageName}",
          title = app.label,
          kind = FloatingWindowKind.INSTALLED_APP,
          packageName = app.packageName,
        ),
      )
    }
  }

  fun addFloatingWebPin(title: String, url: String) {
    val resolvedUrl = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
    _pinnedFloatingWindows.value = CosmicAppRuntime.addPinnedWindow(
      appContext,
      FloatingWindowPin(
        id = "pin_web_${System.currentTimeMillis() % 100000}",
        title = title.ifBlank { "Web Window" },
        kind = FloatingWindowKind.WEB_APP,
        url = resolvedUrl,
      ),
    )
    _statusBanner.value = "Added $title to Floating Windows"
  }

  fun removeFloatingPin(id: String) {
    _pinnedFloatingWindows.value = CosmicAppRuntime.removePinnedWindow(appContext, id)
  }

  fun launchInstalledAppInWindow(packageName: String, label: String) {
    val metrics = appContext.resources.displayMetrics
    val width = (metrics.widthPixels * 0.82f).toInt().coerceAtLeast(360)
    val height = (metrics.heightPixels * 0.62f).toInt().coerceAtLeast(420)
    val left = ((metrics.widthPixels - width) / 2).coerceAtLeast(24)
    val top = ((metrics.heightPixels - height) / 2).coerceAtLeast(80)
    val bounds = android.graphics.Rect(left, top, left + width, top + height)
    val ok = CosmicAppRuntime.launchAppInFloatingBounds(appContext, packageName, bounds)
    _statusBanner.value = if (ok) "Launched $label in floating window" else "Could not open $label"
  }

  fun setFloatingAppsConnected(connected: Boolean) {
    CosmicAppRuntime.setFloatingAppsConnected(appContext, connected)
    _floatingAppsConnected.value = connected
    _statusBanner.value = if (connected) "Floating Apps connector enabled" else "Floating Apps connector disabled"
  }

  // --- Routines, Safety Guard & Notification Reader ---
  fun saveRoutine(routine: AutomationRoutine) {
    repository.saveRoutine(routine)
    _statusBanner.value = "Saved routine: ${routine.name}"
  }

  fun toggleRoutine(routineId: String) {
    repository.toggleRoutineEnabled(routineId)
  }

  fun deleteRoutine(routineId: String) {
    repository.deleteRoutine(routineId)
  }

  fun runRoutineNow(routine: AutomationRoutine) {
    repository.markRoutineRan(routine.id)
    routine.agentId.takeIf { it.isNotBlank() }?.let { selectAgent(it) }
    sendMessage(routine.taskPrompt, speakResponse = true)
    _statusBanner.value = "Auto-Pilot ran: ${routine.name}"
  }

  fun resolveSafetyConfirm(requestId: String, confirmed: Boolean) {
    SensitiveActionGuard.resolve(requestId, confirmed)
  }

  fun sendNotificationQuickReply(key: String, replyText: String) {
    NotificationReaderBridge.sendQuickReply(appContext, key, replyText)
      .onSuccess { msg -> _statusBanner.value = msg }
      .onFailure { err -> _bannerError.value = err.message ?: "Could not send quick reply" }
  }

  suspend fun suggestRepliesForNotification(item: CapturedNotification): List<String> =
    NotificationReaderBridge.generateAiSmartReplies(
      item = item,
      provider = activeProvider(),
      aiClient = aiClient,
      context = appContext,
    )

  // --- Voice Modes (Single vs Always Wake-Word) & Barge-In ---
  fun startVoiceWithMode(mode: VoiceListeningMode, toggleIfActive: Boolean = false) {
    val cur = voiceEngine.state.value
    if (cur.active && (toggleIfActive || cur.voiceMode == mode)) {
      voiceEngine.stopVoiceSession()
      runCatching { appContext.stopService(Intent(appContext, CosmicVoiceForegroundService::class.java)) }
      _statusBanner.value = "Voice stopped"
      return
    }
    if (mode == VoiceListeningMode.ALWAYS) {
      val vIntent = Intent(appContext, CosmicVoiceForegroundService::class.java)
      runCatching {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) appContext.startForegroundService(vIntent)
        else appContext.startService(vIntent)
      }
    } else {
      runCatching { appContext.stopService(Intent(appContext, CosmicVoiceForegroundService::class.java)) }
    }

    val active = activeAgent()
    voiceEngine.startVoiceSession(
      agents = agents.value,
      activeAgent = active,
      mode = mode,
      continuous = (mode == VoiceListeningMode.ALWAYS),
      requireWakeWord = (mode == VoiceListeningMode.ALWAYS),
      onInterruptRequested = {
        stopGeneration()
        AccessibilityBridge.emergencyStop()
      },
    ) { transcript, _ ->
      sendMessage(transcript, speakResponse = true)
    }
    val nick = active.wakeWord.ifBlank { active.name }
    _statusBanner.value = if (mode == VoiceListeningMode.ALWAYS) {
      "Always Voice ON — say \"$nick\" to talk"
    } else {
      "Single Voice listening..."
    }
  }

  fun startVoiceChat(continuous: Boolean = true, toggleIfActive: Boolean = false) {
    startVoiceWithMode(
      mode = if (continuous) VoiceListeningMode.ALWAYS else VoiceListeningMode.SINGLE,
      toggleIfActive = toggleIfActive,
    )
  }

  override fun onCleared() {
    if (!OverlayStateBridge.isRunning.value) {
      voiceEngine.shutdown()
    }
    super.onCleared()
  }

  companion object {
    fun provideFactory(app: Application): ViewModelProvider.Factory = viewModelFactory {
      initializer {
        CosmicViewModel(
          appContext = app.applicationContext,
          repository = LocalCosmicRepository(app.applicationContext),
          keyVault = SecureKeyVault(app.applicationContext),
        )
      }
    }
  }
}
