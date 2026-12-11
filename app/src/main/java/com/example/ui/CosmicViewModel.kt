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
import com.example.ai.AgentTerminalCodexEngine
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.ai.OfflineBrainEngine
import com.example.ai.OnlineWebKnowledgeClient
import com.example.ai.StreamChunk
import com.example.brain.AstraAiBrain
import com.example.brain.AstraToolResult
import com.example.brain.BrainExecutionMode
import com.example.brain.BrainProcessRequest
import com.example.brain.GgufInspectionReport
import com.example.brain.SocialAccountGrowthAudit
import com.example.brain.TokenUsageSnapshot
import com.example.brain.db.AdaptiveUserProfileEntity
import com.example.brain.db.AstraBrainRepository
import com.example.brain.db.AutonomousTaskEntity
import com.example.brain.db.BrainAuditLogEntity
import com.example.brain.db.BusinessLedgerEntryEntity
import com.example.brain.db.BusinessProjectEntity
import com.example.brain.db.ConversationMemoryEntity
import com.example.brain.db.EvaluationSampleEntity
import com.example.brain.db.MemoryEntity
import com.example.brain.db.ModelCheckpointEntity
import com.example.brain.db.PendingApprovalEntity
import com.example.brain.db.ProjectMemoryEntity
import com.example.brain.db.SocialCalendarItemEntity
import com.example.builder.AppBuilderEngine
import com.example.builder.GitHubApkBuilder
import com.example.connectors.AccountAutomationEngine
import com.example.connectors.AccountSecurityEngine
import com.example.connectors.ConnectorEngine
import com.example.connectors.PlatformActionType
import com.example.connectors.PlatformCapabilityRegistry
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.AccountJobStatus
import com.example.data.model.AccountScheduledJob
import com.example.data.model.AgentProfile
import com.example.data.model.AnimationPreset
import com.example.data.model.AppBuilderProject
import com.example.data.model.AutomationRoutine
import com.example.data.model.BuilderMessage
import com.example.data.model.BuilderTargetType
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.CloudRelayConfig
import com.example.data.model.CollabMessage
import com.example.data.model.CollabSession
import com.example.data.model.ConnectionStatus
import com.example.data.model.ConnectorPermission
import com.example.data.model.ConnectorProfile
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
import com.example.data.model.ReasoningLevel
import com.example.data.model.SkillDefinition
import com.example.data.model.SocialAccountActionLog
import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialAuthMethod
import com.example.data.model.SocialPlatformType
import com.example.data.model.SpecialistAgentRole
import com.example.data.model.ThemeAppearanceMode
import com.example.data.model.UserPreferences
import com.example.data.model.VoiceListeningMode
import com.example.data.model.WebhookEventRecord
import com.example.data.model.WorkspaceDrawerDest
import com.example.data.remote.DatabaseStorageClient
import com.example.data.security.SecureKeyVault
import com.example.files.CommandMediaRouter
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import com.example.files.FileCreationSpec
import com.example.files.VideoGenerationEngine
import com.example.files.VideoGenerationSpec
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
import kotlinx.coroutines.flow.combine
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
  private val videoEngine = VideoGenerationEngine(appContext, documentEngine)
  private val builderEngine = AppBuilderEngine(appContext, documentEngine)
  private val githubApkBuilder = GitHubApkBuilder(documentEngine)
  private val taskExecutor = DeviceTaskExecutor(appContext)
  private val codexEngine = AgentTerminalCodexEngine(appContext)
  private val connectorEngine = ConnectorEngine(appContext, keyVault)
  private val accountEngine = AccountAutomationEngine(appContext, keyVault)
  val astraBrain: AstraAiBrain = AstraAiBrain.getInstance(appContext)
  private val brainRepo: AstraBrainRepository = astraBrain.brainRepository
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
  val builderProjects: StateFlow<List<AppBuilderProject>> = repository.builderProjects
  val connectors: StateFlow<List<ConnectorProfile>> = repository.connectors
  val socialAccounts: StateFlow<List<SocialAccountProfile>> = repository.socialAccounts
  val accountJobs: StateFlow<List<AccountScheduledJob>> = repository.accountJobs
  val webhookEvents: StateFlow<List<WebhookEventRecord>> = repository.webhookEvents
  val cloudRelayConfig: StateFlow<CloudRelayConfig> = repository.cloudRelayConfig
  val notifications: StateFlow<List<CapturedNotification>> = NotificationReaderBridge.notifications
  val pendingSafetyConfirm: StateFlow<SensitiveConfirmRequest?> = SensitiveActionGuard.pendingRequest
  val callAssistantState: StateFlow<CallAssistantState> = CallAssistantManager.state
  val latestScreenSnapshot: StateFlow<ScreenSnapshot?> = AccessibilityBridge.latestSnapshot

  private val _systemDarkTheme = MutableStateFlow(true)

  val activeThemeTokens: StateFlow<CosmicThemeTokens> = combine(preferences, _systemDarkTheme) { pref, sysDark ->
    val profile = BuiltInCatalog.themes.firstOrNull { it.id == pref.activeThemeId }
      ?: BuiltInCatalog.themes.first()
    CosmicThemeTokens.fromProfile(
      p = profile,
      appearanceMode = ThemeAppearanceMode.safeValueOf(pref.themeAppearanceMode),
      systemDark = sysDark,
    )
  }.stateIn(viewModelScope, SharingStarted.Eagerly, CosmicThemeTokens.fromProfile(BuiltInCatalog.themes.first()))

  val currentMessages: StateFlow<List<ChatMessage>> = preferences
    .map { it.activeSessionId }
    .flatMapLatest { sid -> repository.observeMessages(sid) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val currentCollabMessages: StateFlow<List<CollabMessage>> = preferences
    .map { it.activeCollabSessionId }
    .flatMapLatest { sid -> repository.observeCollabMessages(sid) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _activePrimaryTab = MutableStateFlow(0) // 0=Chat, 1=Settings
  val activePrimaryTab: StateFlow<Int> = _activePrimaryTab.asStateFlow()

  private val _activeDrawerDest = MutableStateFlow(WorkspaceDrawerDest.CHAT)
  val activeDrawerDest: StateFlow<WorkspaceDrawerDest> = _activeDrawerDest.asStateFlow()

  private val _streamingText = MutableStateFlow<String?>(null)
  val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

  private val _agentLiveStatus = MutableStateFlow<String?>(null)
  val agentLiveStatus: StateFlow<String?> = _agentLiveStatus.asStateFlow()

  private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
  val pendingAttachments: StateFlow<List<PendingAttachment>> = _pendingAttachments.asStateFlow()

  private val _generatedFiles = MutableStateFlow<List<GeneratedFileRecord>>(documentEngine.listSavedFiles())
  val generatedFiles: StateFlow<List<GeneratedFileRecord>> = _generatedFiles.asStateFlow()

  private val _playingVideoRecord = MutableStateFlow<GeneratedFileRecord?>(null)
  val playingVideoRecord: StateFlow<GeneratedFileRecord?> = _playingVideoRecord.asStateFlow()

  private val _vaultBusy = MutableStateFlow(false)
  val vaultBusy: StateFlow<Boolean> = _vaultBusy.asStateFlow()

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

  private val _builderBusy = MutableStateFlow(false)
  val builderBusy: StateFlow<Boolean> = _builderBusy.asStateFlow()

  private val _builderProgress = MutableStateFlow<String?>(null)
  val builderProgress: StateFlow<String?> = _builderProgress.asStateFlow()

  private val _apkBuildBusy = MutableStateFlow(false)
  val apkBuildBusy: StateFlow<Boolean> = _apkBuildBusy.asStateFlow()

  private val _apkBuildLog = MutableStateFlow<String?>(null)
  val apkBuildLog: StateFlow<String?> = _apkBuildLog.asStateFlow()

  private val _connectorBusy = MutableStateFlow(false)
  val connectorBusy: StateFlow<Boolean> = _connectorBusy.asStateFlow()

  private val _accountBusy = MutableStateFlow(false)
  val accountBusy: StateFlow<Boolean> = _accountBusy.asStateFlow()

  private val _activeOAuthAccount = MutableStateFlow<SocialAccountProfile?>(null)
  val activeOAuthAccount: StateFlow<SocialAccountProfile?> = _activeOAuthAccount.asStateFlow()

  private val _liveVoiceSheetVisible = MutableStateFlow(false)
  val liveVoiceSheetVisible: StateFlow<Boolean> = _liveVoiceSheetVisible.asStateFlow()

  private val _networkAvailable = MutableStateFlow(OfflineAssistantEngine.isNetworkAvailable(appContext))
  val networkAvailable: StateFlow<Boolean> = _networkAvailable.asStateFlow()

  private val _bannerError = MutableStateFlow<String?>(null)
  val bannerError: StateFlow<String?> = _bannerError.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  val brainMemories: StateFlow<List<MemoryEntity>> = brainRepo.observeMemories()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val conversationMemories: StateFlow<List<ConversationMemoryEntity>> = brainRepo.observeConversationMemories()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val projectMemories: StateFlow<List<ProjectMemoryEntity>> = brainRepo.observeProjectMemories()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val adaptiveProfile: StateFlow<AdaptiveUserProfileEntity> = brainRepo.observeAdaptiveProfile()
    .map { it ?: AdaptiveUserProfileEntity() }
    .stateIn(viewModelScope, SharingStarted.Eagerly, AdaptiveUserProfileEntity())
  val businessProjects: StateFlow<List<BusinessProjectEntity>> = brainRepo.observeBusinessProjects()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val businessLedger: StateFlow<List<BusinessLedgerEntryEntity>> = brainRepo.observeBusinessLedger()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val socialCalendar: StateFlow<List<SocialCalendarItemEntity>> = brainRepo.observeSocialCalendar()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val pendingApprovals: StateFlow<List<PendingApprovalEntity>> = brainRepo.observePendingApprovals()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val brainTasks: StateFlow<List<AutonomousTaskEntity>> = brainRepo.observeAutonomousTasks()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val brainAuditLogs: StateFlow<List<BrainAuditLogEntity>> = brainRepo.observeAuditLogs()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val evalSamples: StateFlow<List<EvaluationSampleEntity>> = brainRepo.observeEvaluationSamples()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val modelCheckpoints: StateFlow<List<ModelCheckpointEntity>> = brainRepo.observeCheckpoints()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val brainTelemetry: StateFlow<TokenUsageSnapshot> = astraBrain.modelRouter.telemetry

  private val _brainHubTabIndex = MutableStateFlow(0) // 0=Core, 1=Memory Center, 2=Business Autopilot, 3=Social Growth
  val brainHubTabIndex: StateFlow<Int> = _brainHubTabIndex.asStateFlow()

  private val _memorySearchResults = MutableStateFlow<List<MemoryEntity>?>(null)
  val memorySearchResults: StateFlow<List<MemoryEntity>?> = _memorySearchResults.asStateFlow()

  private val _lastWorkflowSuggestion = MutableStateFlow<String?>(null)
  val lastWorkflowSuggestion: StateFlow<String?> = _lastWorkflowSuggestion.asStateFlow()

  private val _selectedBusinessId = MutableStateFlow<String?>(null)
  val selectedBusinessId: StateFlow<String?> = _selectedBusinessId.asStateFlow()

  private val _businessBusy = MutableStateFlow(false)
  val businessBusy: StateFlow<Boolean> = _businessBusy.asStateFlow()

  private val _socialAudits = MutableStateFlow<List<SocialAccountGrowthAudit>>(emptyList())
  val socialAudits: StateFlow<List<SocialAccountGrowthAudit>> = _socialAudits.asStateFlow()

  private val _socialTrendsSummary = MutableStateFlow("")
  val socialTrendsSummary: StateFlow<String> = _socialTrendsSummary.asStateFlow()

  private val _socialGrowthBusy = MutableStateFlow(false)
  val socialGrowthBusy: StateFlow<Boolean> = _socialGrowthBusy.asStateFlow()

  private val _lastGgufReport = MutableStateFlow<GgufInspectionReport?>(null)
  val lastGgufReport: StateFlow<GgufInspectionReport?> = _lastGgufReport.asStateFlow()

  private val _lastToolOutput = MutableStateFlow<AstraToolResult?>(null)
  val lastToolOutput: StateFlow<AstraToolResult?> = _lastToolOutput.asStateFlow()

  private val _firebaseNoticeDismissed = MutableStateFlow(false)
  val firebaseNoticeDismissed: StateFlow<Boolean> = _firebaseNoticeDismissed.asStateFlow()
  val requiresFirebaseNotice: Boolean get() = astraBrain.requiresFirebaseNotice

  private var generationJob: Job? = null
  private var collabJob: Job? = null
  private var builderJob: Job? = null

  init {
    viewModelScope.launch(Dispatchers.IO) {
      OfflineBrainEngine.warmUp(appContext)
    }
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
    OverlayStateBridge.onFilesUpdated = {
      refreshGeneratedFiles()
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
    viewModelScope.launch(Dispatchers.IO) {
      if (accountJobs.value.any { it.status == AccountJobStatus.PENDING.name || it.status == AccountJobStatus.RETRYING.name }) {
        accountEngine.cloudWorker.schedulePersistedBackgroundWorker(15_000L)
      }
      while (true) {
        kotlinx.coroutines.delay(60_000L)
        if (!OfflineAssistantEngine.isNetworkAvailable(appContext)) continue
        runCatching {
          accountEngine.cloudWorker.processDueJobs(
            repo = repository,
            aiClient = aiClient,
            activeProvider = activeProvider(),
            agents = agents.value,
          )
        }
      }
    }
    registerConnectivityWatcher()
  }

  private fun registerConnectivityWatcher() {
    runCatching {
      val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return
      cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
          _networkAvailable.value = OfflineAssistantEngine.isNetworkAvailable(appContext)
        }
        override fun onLost(network: android.net.Network) {
          _networkAvailable.value = OfflineAssistantEngine.isNetworkAvailable(appContext)
        }
      })
    }
  }

  fun toggleForceOfflineMode(forceOffline: Boolean? = null) {
    val next = forceOffline ?: !preferences.value.forceOfflineMode
    repository.updatePreferences(preferences.value.copy(forceOfflineMode = next))
    _networkAvailable.value = OfflineAssistantEngine.isNetworkAvailable(appContext)
    _statusBanner.value = if (next) {
      "Switched to Offline Mode"
    } else if (_networkAvailable.value) {
      if (hasApiKey(activeProvider().id)) "Hybrid Online Cloud AI Active" else "Hybrid Online Web + Local AI Active"
    } else {
      "Auto Mode ON (Device currently offline)"
    }
  }

  fun isOnlineAiActive(): Boolean = !preferences.value.forceOfflineMode && _networkAvailable.value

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
    _activePrimaryTab.value = index.coerceIn(0, 1)
  }

  fun navigateWorkspace(dest: WorkspaceDrawerDest) {
    _activePrimaryTab.value = 0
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
    val prevRaw = homeWidgets.value.firstOrNull { it.id == widgetId }?.cachedWeatherSummary.orEmpty()
    val validCached = prevRaw
      .removePrefix("Offline (Cached) • ")
      .removePrefix("Cached • ")
      .takeIf {
        it.isNotBlank() &&
          !it.startsWith("Fetching", ignoreCase = true) &&
          !it.startsWith("Unavailable", ignoreCase = true) &&
          !it.startsWith("Offline", ignoreCase = true)
      }

    if (!OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)) {
      repository.updateHomeWidgetContent(
        widgetId = widgetId,
        weatherCity = targetCity,
        cachedWeatherSummary = if (validCached != null) {
          "Offline (Cached) • $validCached"
        } else {
          "Offline • Turn internet ON & tap refresh for live $targetCity weather"
        },
      )
      return
    }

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
            cachedWeatherSummary = if (validCached != null) {
              "Cached • $validCached"
            } else {
              "Unavailable: ${err.message ?: "Check internet or city name"}"
            },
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
      val onlineActive = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
      if (!onlineActive) {
        val offlineText = OfflineAssistantEngine.answerOfflineChat(prompt, agent, context = appContext)
        repository.updateHomeWidgetContent(
          widgetId = widgetId,
          cachedAgentOutput = "$offlineText\n(Offline mode)",
        )
        return@launch
      }
      val sysPrompt = "You are ${agent.name} generating content for a compact Home Screen widget titled '${widget.title}'. ${agent.personality}\nKeep output concise, crisp, scannable, and formatted cleanly without long essays."
      val res = astraBrain.process(
        request = BrainProcessRequest(
          userPrompt = prompt,
          agent = agent,
          systemInstruction = sysPrompt,
          reasoningLevel = preferences.value.resolvedReasoningLevel(),
          mode = BrainExecutionMode.CHAT,
          allowWebSearch = agent.allowWebSearch,
          fallbackChainEnabled = preferences.value.fallbackChainEnabled,
        ),
        providers = providers.value,
      )
      repository.updateHomeWidgetContent(
        widgetId = widgetId,
        cachedAgentOutput = res.replyText.trim(),
      )
    }
  }

  fun selectSession(sessionId: String) {
    repository.updatePreferences(preferences.value.copy(activeSessionId = sessionId))
    _activePrimaryTab.value = 0
    _activeDrawerDest.value = WorkspaceDrawerDest.CHAT
  }

  fun createNewSession(title: String = "New LEGEND Chat") {
    val pref = preferences.value
    val created = repository.createSession(title, pref.activeProjectId, pref.activeAgentId)
    repository.updatePreferences(pref.copy(activeSessionId = created.id))
    _activePrimaryTab.value = 0
    _activeDrawerDest.value = WorkspaceDrawerDest.CHAT
  }

  fun deleteSession(sessionId: String) {
    repository.deleteSession(sessionId)
  }

  fun toggleThinkHarder() {
    _thinkHarder.value = !_thinkHarder.value
  }

  // --- Theme & Animation Customization ---
  fun updateSystemDarkTheme(isDark: Boolean) {
    if (_systemDarkTheme.value != isDark) {
      _systemDarkTheme.value = isDark
    }
  }

  fun selectTheme(themeId: String) {
    repository.updatePreferences(preferences.value.copy(activeThemeId = themeId))
  }

  fun setThemeAppearanceMode(mode: ThemeAppearanceMode) {
    repository.updatePreferences(preferences.value.copy(themeAppearanceMode = mode.name))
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
          ProviderType.GPT6_ASTRA -> "LEGEND"
          ProviderType.GEMINI -> "Legend"
          ProviderType.OPENAI -> "Friday"
          ProviderType.ANTHROPIC -> "Alfred"
          ProviderType.META_LLAMA -> "Neo"
          ProviderType.LOCAL_GGUF -> "Local GGUF"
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

  // --- GPT-6 Astra Central Brain Controls ---
  fun dismissFirebaseNotice() {
    _firebaseNoticeDismissed.value = true
  }

  fun setReasoningLevel(level: ReasoningLevel) {
    repository.updatePreferences(preferences.value.copy(reasoningLevel = level.name))
    _statusBanner.value = "LEGEND reasoning effort: ${level.label}"
  }

  fun toggleFallbackChain(enabled: Boolean? = null) {
    val next = enabled ?: !preferences.value.fallbackChainEnabled
    repository.updatePreferences(preferences.value.copy(fallbackChainEnabled = next))
    _statusBanner.value = if (next) "Model failover chain enabled" else "Model failover chain paused"
  }

  fun rateAssistantMessage(msg: ChatMessage, positive: Boolean) {
    val msgs = currentMessages.value
    val idx = msgs.indexOfFirst { it.id == msg.id }
    val promptText = if (idx > 0) {
      msgs.subList(0, idx).lastOrNull { it.role == MessageRole.USER }?.text.orEmpty()
    } else ""
    viewModelScope.launch {
      astraBrain.learningEngine.recordInteractionFeedback(
        sessionId = msg.sessionId,
        messageId = msg.id,
        promptText = promptText,
        responseText = msg.text,
        modelId = activeProvider().selectedModel.ifBlank { "legend-core" },
        reasoningLevel = preferences.value.resolvedReasoningLevel().name,
        positive = positive,
      )
      if (!positive && promptText.isNotBlank()) {
        astraBrain.adaptiveEngine.recordExplicitCorrection(
          ruleText = "User marked response unhelpful for '${promptText.take(80)}' — improve accuracy & clarity next time.",
          agentName = msg.agentName,
        )
      }
      _statusBanner.value = if (positive) "Saved helpful feedback for LEGEND evals" else "Recorded improvement correction for Adaptive Intelligence"
    }
  }

  fun selectBrainHubTab(tabIndex: Int) {
    _brainHubTabIndex.value = tabIndex.coerceIn(0, 3)
  }

  fun openBrainHubTab(tabIndex: Int) {
    _brainHubTabIndex.value = tabIndex.coerceIn(0, 3)
    navigateWorkspace(WorkspaceDrawerDest.BRAIN_HUB)
  }

  fun dismissWorkflowSuggestion() {
    _lastWorkflowSuggestion.value = null
  }

  fun addBrainMemory(
    summary: String,
    category: String = "USER_FACT",
    importance: Int = 3,
    scope: String = "PERSONAL",
    projectId: String = "",
  ) {
    if (summary.isBlank()) return
    viewModelScope.launch {
      val active = activeAgent()
      astraBrain.remember(
        summary = summary,
        category = category,
        importance = importance,
        scope = scope,
        projectId = projectId,
        sourceSessionId = preferences.value.activeSessionId,
        sourceAgentId = active.id,
        sourceAgentName = active.name,
      )
      _statusBanner.value = "Saved to LEGEND Memory Center"
    }
  }

  fun editBrainMemory(id: String, newSummary: String, newDetail: String, newImportance: Int) {
    viewModelScope.launch {
      val ok = brainRepo.editMemory(id, newSummary, newDetail, newImportance)
      if (ok) {
        _statusBanner.value = "Updated memory record"
      } else {
        _bannerError.value = "Could not update memory record"
      }
    }
  }

  fun searchMemories(query: String, scopeFilter: String = "ALL", page: Int = 0) {
    if (query.isBlank() && scopeFilter == "ALL" && page == 0) {
      _memorySearchResults.value = null
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val hits = brainRepo.listMemoriesPaged(query = query, scopeFilter = scopeFilter, page = page, pageSize = 25)
      _memorySearchResults.value = hits
    }
  }

  fun deleteBrainMemory(id: String) {
    viewModelScope.launch {
      val deleted = brainRepo.deleteMemory(id)
      _memorySearchResults.value = _memorySearchResults.value?.filterNot { it.id == id }
      if (deleted) _statusBanner.value = "Deleted memory from database"
    }
  }

  fun clearCurrentChatMemory() {
    val sid = preferences.value.activeSessionId
    viewModelScope.launch {
      val count = brainRepo.clearSessionMemories(sid)
      _statusBanner.value = if (count > 0) "Cleared $count current chat memory item(s)" else "No saved memory for current chat"
    }
  }

  fun clearLongTermMemory() {
    viewModelScope.launch {
      val count = brainRepo.clearLongTermGlobalMemories()
      _memorySearchResults.value = null
      _statusBanner.value = if (count > 0) "Cleared $count long-term global memory item(s)" else "Long-term memory already empty"
    }
  }

  fun saveProjectMemory(entity: ProjectMemoryEntity) {
    viewModelScope.launch {
      brainRepo.upsertProjectMemory(entity)
      _statusBanner.value = "Saved isolated memory for project ${entity.projectName}"
    }
  }

  fun deleteProjectMemory(projectId: String) {
    viewModelScope.launch {
      val count = brainRepo.deleteProjectMemory(projectId)
      _statusBanner.value = if (count > 0) "Deleted isolated project memory" else "Nothing to delete for this project"
    }
  }

  fun updateAdaptivePreferences(
    language: String? = null,
    tone: String? = null,
    detailLevel: String? = null,
    adaptiveLearningEnabled: Boolean? = null,
    memorySystemEnabled: Boolean? = null,
    crossAgentSharingEnabled: Boolean? = null,
    clearTemporaryInstruction: Boolean = false,
  ) {
    viewModelScope.launch {
      astraBrain.adaptiveEngine.updateUserPreferencesExplicitly(
        language = language,
        tone = tone,
        detailLevel = detailLevel,
        adaptiveLearningEnabled = adaptiveLearningEnabled,
        memorySystemEnabled = memorySystemEnabled,
        crossAgentSharingEnabled = crossAgentSharingEnabled,
        clearTemporaryInstruction = clearTemporaryInstruction,
      )
      _statusBanner.value = "Updated Adaptive & Shared Brain preferences"
    }
  }

  // --- AI Business Autopilot Controls (System 2) ---
  fun selectBusinessProject(businessId: String) {
    _selectedBusinessId.value = businessId
  }

  fun createBusinessProject(
    name: String,
    industry: String,
    stage: String,
    goalSummary: String,
    monthlyTarget: Double,
    currency: String = "USD",
  ) {
    viewModelScope.launch {
      val created = astraBrain.businessEngine.createBusinessProject(
        name = name,
        industry = industry,
        stage = stage,
        goalSummary = goalSummary,
        monthlyTarget = monthlyTarget,
        currency = currency,
      )
      _selectedBusinessId.value = created.id
      _statusBanner.value = "Created Business Autopilot workspace: ${created.name}"
    }
  }

  fun deleteBusinessProject(businessId: String) {
    viewModelScope.launch {
      brainRepo.deleteBusinessProject(businessId)
      if (_selectedBusinessId.value == businessId) _selectedBusinessId.value = null
      _statusBanner.value = "Removed business project"
    }
  }

  fun runBusinessPlanAndResearch(businessId: String) {
    viewModelScope.launch {
      val target = brainRepo.findBusinessProject(businessId) ?: return@launch
      _businessBusy.value = true
      try {
        val updated = astraBrain.businessEngine.generateStrategyResearchAndPlans(
          project = target,
          agent = activeAgent(),
          providers = providers.value,
          brain = astraBrain,
        )
        _statusBanner.value = "Updated strategy, research & D/W/M plans for ${updated.name}"
      } finally {
        _businessBusy.value = false
      }
    }
  }

  fun logBusinessEntry(
    businessId: String,
    entryType: String,
    amount: Double,
    currency: String,
    note: String,
  ) {
    if (amount <= 0.0 && note.isBlank()) return
    viewModelScope.launch {
      brainRepo.insertBusinessLedgerEntry(
        BusinessLedgerEntryEntity(
          businessId = businessId,
          entryType = entryType,
          amount = amount.coerceAtLeast(0.0),
          currency = currency.ifBlank { "USD" },
          note = note.trim(),
          sourceLabel = "User Verified Entry",
        ),
      )
      _statusBanner.value = "Logged $entryType entry ($currency $amount)"
    }
  }

  fun deleteBusinessLedgerEntry(entryId: String) {
    viewModelScope.launch {
      brainRepo.deleteBusinessLedgerEntry(entryId)
    }
  }

  fun exportBusinessReport(businessId: String, format: ExportFileFormat = ExportFileFormat.PDF) {
    viewModelScope.launch {
      val proj = brainRepo.findBusinessProject(businessId) ?: return@launch
      val rec = astraBrain.businessEngine.exportBusinessReport(proj, format)
      refreshGeneratedFiles()
      _statusBanner.value = "Exported ${rec.fileName} to Vault & Downloads"
    }
  }

  fun requestSensitiveBusinessAction(
    businessId: String,
    actionTitle: String,
    actionDetail: String,
    amountNote: String = "",
  ) {
    viewModelScope.launch {
      val proj = brainRepo.findBusinessProject(businessId) ?: return@launch
      astraBrain.businessEngine.requestSensitiveBusinessAction(proj, actionTitle, actionDetail, amountNote)
      _statusBanner.value = "Queued '$actionTitle' for your explicit confirmation"
    }
  }

  // --- AI Social Media Growth Agent Controls (System 3 - Strictly Official APIs) ---
  fun analyzeConnectedSocialAccounts() {
    viewModelScope.launch {
      _socialGrowthBusy.value = true
      try {
        val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
        val audits = astraBrain.socialGrowthEngine.auditAndCompareAccounts(
          accounts = socialAccounts.value,
          accountEngine = accountEngine,
          onlineActive = online,
        )
        _socialAudits.value = audits
        _statusBanner.value = "Audited ${audits.size} official social account(s)"
      } finally {
        _socialGrowthBusy.value = false
      }
    }
  }

  fun researchSocialTrends(niche: String) {
    viewModelScope.launch {
      _socialGrowthBusy.value = true
      try {
        val report = astraBrain.socialGrowthEngine.researchPlatformTrends(niche)
        _socialTrendsSummary.value = report
      } finally {
        _socialGrowthBusy.value = false
      }
    }
  }

  fun generateSocialCalendarPost(
    accountId: String,
    topic: String,
    format: String = "POST",
    dateIso: String = "",
  ) {
    viewModelScope.launch {
      _socialGrowthBusy.value = true
      try {
        val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: socialAccounts.value.firstOrNull()
        val draft = astraBrain.socialGrowthEngine.generateCalendarDraft(
          account = acc,
          topic = topic,
          format = format,
          dateIso = dateIso,
          agent = activeAgent(),
          providers = providers.value,
          brain = astraBrain,
        )
        _statusBanner.value = "Drafted ${draft.platformName} content item: ${draft.title}"
      } finally {
        _socialGrowthBusy.value = false
      }
    }
  }

  fun deleteSocialCalendarItem(itemId: String) {
    viewModelScope.launch {
      brainRepo.deleteSocialCalendarItem(itemId)
    }
  }

  fun requestPublishCalendarApproval(calendarItem: SocialCalendarItemEntity, mediaUrl: String = "") {
    val acc = socialAccounts.value.firstOrNull { it.id == calendarItem.accountId }
      ?: socialAccounts.value.firstOrNull { it.resolvedPlatform().displayName == calendarItem.platformName }
    if (acc == null) {
      _bannerError.value = "Connect a ${calendarItem.platformName} account in Accounts & Pages first before requesting publish."
      return
    }
    viewModelScope.launch {
      astraBrain.socialGrowthEngine.requestPublishApproval(acc, calendarItem, mediaUrl)
      _statusBanner.value = "Publish queued for your explicit confirmation in Approvals"
    }
  }

  fun exportSocialGrowthReport(format: ExportFileFormat = ExportFileFormat.PDF) {
    viewModelScope.launch {
      _socialGrowthBusy.value = true
      try {
        val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
        val audits = _socialAudits.value.ifEmpty {
          astraBrain.socialGrowthEngine.auditAndCompareAccounts(socialAccounts.value, accountEngine, online)
        }
        val rec = astraBrain.socialGrowthEngine.exportGrowthReport(audits, socialCalendar.value, format)
        refreshGeneratedFiles()
        _statusBanner.value = "Exported ${rec.fileName} to Vault & Downloads"
      } finally {
        _socialGrowthBusy.value = false
      }
    }
  }

  fun approvePendingAction(approvalId: String) {
    viewModelScope.launch {
      val item = brainRepo.findApproval(approvalId) ?: return@launch
      brainRepo.updateApprovalStatus(approvalId, "APPROVED")
      val updatedItem = item.copy(status = "APPROVED")
      if (item.domain == "BUSINESS_AUTOPILOT") {
        val msg = astraBrain.businessEngine.executeApprovedAction(updatedItem)
        _statusBanner.value = msg
      } else {
        val payload = runCatching { org.json.JSONObject(item.payloadJson) }.getOrDefault(org.json.JSONObject())
        val accId = payload.optString("accountId", "")
        val acc = socialAccounts.value.firstOrNull { it.id == accId }
        val (ok, msg) = astraBrain.socialGrowthEngine.executeApprovedPublish(updatedItem, acc, accountEngine)
        if (ok) _statusBanner.value = msg else _bannerError.value = msg
      }
    }
  }

  fun rejectPendingAction(approvalId: String) {
    viewModelScope.launch {
      brainRepo.updateApprovalStatus(approvalId, "REJECTED")
      _statusBanner.value = "Action rejected by user"
    }
  }

  fun launchAutonomousBrainGoal(goal: String) {
    val cleanGoal = goal.trim()
    if (cleanGoal.isBlank()) return
    viewModelScope.launch {
      val task = astraBrain.taskEngine.enqueueGoal(
        goalPrompt = cleanGoal,
        reasoningLevel = preferences.value.resolvedReasoningLevel(),
        scheduleWorker = true,
      )
      _statusBanner.value = "Running autonomous task: ${task.title}"
      astraBrain.executeTask(task.id, activeAgent(), providers.value)
    }
  }

  fun runAutonomousBrainTaskNow(taskId: String) {
    viewModelScope.launch {
      _statusBanner.value = "Executing autonomous task..."
      astraBrain.executeTask(taskId, activeAgent(), providers.value)
    }
  }

  fun deleteBrainTask(id: String) {
    viewModelScope.launch {
      brainRepo.deleteTask(id)
    }
  }

  fun exportSftDataset() {
    viewModelScope.launch {
      astraBrain.learningEngine.exportSftJsonlDataset()
        .onSuccess { exp ->
          refreshGeneratedFiles()
          _statusBanner.value = "Exported ${exp.sampleCount} samples to ${exp.fileName}"
        }
        .onFailure { err ->
          _bannerError.value = err.message ?: "Export failed"
        }
    }
  }

  fun inspectLocalGgufPath(path: String) {
    val trimmed = path.trim()
    if (trimmed.isBlank()) {
      _bannerError.value = "Enter a local .gguf file path or pick a .gguf file."
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      val report = astraBrain.modelRouter.inspectGgufFile(java.io.File(trimmed))
      _lastGgufReport.value = report
      if (report.valid) _statusBanner.value = "Verified ${report.fileName} (GGUF v${report.formatVersion})"
      else _bannerError.value = report.message
    }
  }

  fun inspectLocalGgufUri(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        val header = ByteArray(24)
        var totalSize = 0L
        var displayName = "model.gguf"
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
          if (c.moveToFirst()) {
            displayName = c.getString(0) ?: displayName
            val szIdx = c.getColumnIndex(OpenableColumns.SIZE)
            if (szIdx >= 0 && !c.isNull(szIdx)) totalSize = c.getLong(szIdx)
          }
        }
        val readCount = appContext.contentResolver.openInputStream(uri)?.use { it.read(header) } ?: 0
        val tempFile = java.io.File(appContext.cacheDir, "inspect_${System.currentTimeMillis()}.gguf")
        tempFile.writeBytes(header.copyOf(readCount.coerceAtLeast(0)))
        val rawReport = astraBrain.modelRouter.inspectGgufFile(tempFile)
        tempFile.delete()
        rawReport.copy(
          fileName = displayName,
          fileSizeBytes = if (totalSize > 0L) totalSize else rawReport.fileSizeBytes,
        )
      }.onSuccess { report ->
        _lastGgufReport.value = report
        if (report.valid) _statusBanner.value = "Verified ${report.fileName} (GGUF v${report.formatVersion})"
        else _bannerError.value = report.message
      }.onFailure { err ->
        _bannerError.value = err.message ?: "Could not read GGUF URI"
      }
    }
  }

  fun verifyFineTuneEndpoint(url: String) {
    val cleanUrl = url.trim()
    repository.updatePreferences(preferences.value.copy(fineTuneEndpointUrl = cleanUrl))
    viewModelScope.launch {
      astraBrain.learningEngine.verifyRemoteTrainingEndpoint(cleanUrl)
        .onSuccess { msg -> _statusBanner.value = msg }
        .onFailure { err -> _bannerError.value = err.message ?: "Verification failed" }
    }
  }

  fun invokeBrainTool(toolId: String, input: String) {
    viewModelScope.launch {
      val res = astraBrain.callTool(toolId, input, activeAgent())
      _lastToolOutput.value = res
    }
  }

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

  // --- Plugins, MCP Servers & Direct URL Connectors ---
  fun connectorHasSavedToken(connectorId: String): Boolean = connectorEngine.hasToken(connectorId)

  fun connectOrUpdateConnector(profile: ConnectorProfile, tokenInput: String?) {
    viewModelScope.launch {
      _connectorBusy.value = true
      try {
        val synced = connectorEngine.testAndConnect(profile, tokenInput)
        repository.saveConnector(synced)
        if (synced.connected) {
          _statusBanner.value = "${synced.name}: ${synced.lastStatusMessage}"
        } else {
          _bannerError.value = synced.lastStatusMessage
        }
      } finally {
        _connectorBusy.value = false
      }
    }
  }

  fun toggleConnectorEnabled(connectorId: String) {
    repository.toggleConnectorEnabled(connectorId)
  }

  fun toggleConnectorPermission(connectorId: String, permission: ConnectorPermission) {
    val target = connectors.value.firstOrNull { it.id == connectorId } ?: return
    val current = target.grantedPermissions.toMutableSet()
    if (!current.add(permission.name)) {
      current.remove(permission.name)
    }
    repository.saveConnector(target.copy(grantedPermissions = current.toList()))
  }

  fun setAllConnectorPermissions(connectorId: String, grantAll: Boolean) {
    val target = connectors.value.firstOrNull { it.id == connectorId } ?: return
    val perms = if (grantAll) ConnectorPermission.entries.map { it.name } else emptyList()
    repository.saveConnector(target.copy(grantedPermissions = perms))
  }

  fun toggleConnectorAgentAccess(connectorId: String, agentId: String) {
    val target = connectors.value.firstOrNull { it.id == connectorId } ?: return
    val current = target.allowedAgentIds.toMutableList()
    if (agentId in current) current.remove(agentId) else current.add(agentId)
    repository.saveConnector(target.copy(allowedAgentIds = current))
  }

  fun allowAllAgentsOnConnector(connectorId: String) {
    val target = connectors.value.firstOrNull { it.id == connectorId } ?: return
    repository.saveConnector(target.copy(allowedAgentIds = emptyList()))
  }

  fun disconnectConnector(connectorId: String) {
    connectorEngine.removeToken(connectorId)
    val target = connectors.value.firstOrNull { it.id == connectorId } ?: return
    val builtIn = BuiltInCatalog.builtInConnectors.firstOrNull { it.id == connectorId }
    if (builtIn != null) {
      repository.saveConnector(
        builtIn.copy(
          grantedPermissions = target.grantedPermissions,
          allowedAgentIds = target.allowedAgentIds,
        ),
      )
    } else {
      repository.saveConnector(
        target.copy(
          connected = false,
          lastStatusMessage = "Disconnected",
        ),
      )
    }
    _statusBanner.value = "Disconnected ${target.name}"
  }

  fun deleteConnector(connectorId: String) {
    connectorEngine.removeToken(connectorId)
    repository.deleteConnector(connectorId)
    _statusBanner.value = "Removed connector"
  }

  // --- Universal AI Accounts & Pages (Official OAuth 2.0, Webhooks, Publishing, 24/7 Cloud) ---
  fun hasSavedAccountToken(accountId: String): Boolean = accountEngine.hasAccessToken(accountId)
  fun hasSavedWebhookSecret(accountId: String): Boolean = accountEngine.hasWebhookSecret(accountId)
  fun hasSavedCloudRelaySecret(): Boolean = accountEngine.security.hasCloudRelaySecret()

  fun connectAccountWithApiToken(
    profile: SocialAccountProfile,
    accessTokenInput: String?,
    refreshTokenInput: String?,
    clientSecretInput: String?,
    webhookSecretInput: String?,
  ) {
    repository.saveSocialAccount(profile)
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
        val updated = accountEngine.connectWithVerifiedToken(
          profile = profile,
          accessTokenInput = accessTokenInput,
          refreshTokenInput = refreshTokenInput,
          clientSecretInput = clientSecretInput,
          webhookSecretInput = webhookSecretInput,
          onlineActive = online,
        )
        repository.saveSocialAccount(updated)
        if (updated.connected && updated.oauthVerified) {
          _statusBanner.value = "${updated.displayTitle()}: ${updated.statusMessage}"
        } else if (updated.connected) {
          _statusBanner.value = updated.statusMessage
        } else {
          _bannerError.value = updated.statusMessage
        }
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun openOAuthModalForAccount(account: SocialAccountProfile) {
    _activeOAuthAccount.value = account
  }

  fun closeOAuthModalForAccount() {
    _activeOAuthAccount.value = null
  }

  fun buildOAuthPkceAuthorizeUri(
    account: SocialAccountProfile,
    clientSecretInput: String? = null,
    authEndpointOverride: String = "",
  ): Result<Uri> {
    if (!clientSecretInput.isNullOrBlank()) {
      accountEngine.security.saveOAuthTokens(account.id, null, clientSecret = clientSecretInput)
    }
    repository.saveSocialAccount(account)
    _activeOAuthAccount.value = account
    val pkce = accountEngine.security.createPkceSession(account.id, account.resolvedPlatform())
    return accountEngine.security.buildOAuthAuthorizeUri(account, pkce, authEndpointOverride)
  }

  fun handleOAuthRedirectUri(uri: Uri) {
    val err = uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error")
    if (!err.isNullOrBlank()) {
      _bannerError.value = "OAuth cancelled or denied: $err"
      return
    }
    val code = uri.getQueryParameter("code").orEmpty()
    val state = uri.getQueryParameter("state").orEmpty()
    if (code.isBlank() || state.isBlank()) {
      _bannerError.value = "OAuth callback missing code or state."
      return
    }
    val session = accountEngine.security.findPendingPkceByState(state)
    val acc = socialAccounts.value.firstOrNull { it.id == session?.accountId } ?: _activeOAuthAccount.value
    if (acc == null) {
      _bannerError.value = "No matching pending OAuth account found for callback state."
      return
    }
    completeOAuthCodeExchange(acc.id, code, state)
  }

  fun completeOAuthCodeExchange(
    accountId: String,
    code: String,
    state: String,
    tokenEndpointOverride: String = "",
    clientSecretOverride: String? = null,
  ) {
    val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: _activeOAuthAccount.value ?: return
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val tokRes = withContext(Dispatchers.IO) {
          accountEngine.security.exchangeOAuthCode(acc, code, state, tokenEndpointOverride, clientSecretOverride)
        }
        tokRes.onSuccess { tok ->
          val scopes = tok.scope.split(' ', ',').map { it.trim() }.filter { it.isNotBlank() }
          val enriched = acc.copy(
            authMethod = SocialAuthMethod.OAUTH2_PKCE.name,
            oauthScopes = if (scopes.isNotEmpty()) scopes else acc.oauthScopes,
            tokenExpiresAtMs = tok.expiresAtMs,
            oauthVerified = true,
            connected = true,
            enabled = true,
          )
          val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
          val verified = if (online) {
            withContext(Dispatchers.IO) {
              accountEngine.apiClient.fetchProfile(enriched, tok.accessToken).getOrNull()
            }
          } else null
          val finalAcc = if (verified != null) {
            enriched.copy(
              externalAccountId = verified.externalId.ifBlank { enriched.externalAccountId },
              accountHandle = verified.handle.ifBlank { enriched.accountHandle },
              profileBio = verified.bio.ifBlank { enriched.profileBio },
              followersCount = if (verified.followersCount >= 0L) verified.followersCount else enriched.followersCount,
              statusMessage = "${verified.summary} • OAuth 2.0 PKCE active",
            )
          } else {
            enriched.copy(statusMessage = "OAuth 2.0 PKCE connected • Encrypted token stored")
          }
          repository.saveSocialAccount(finalAcc)
          repository.appendSocialAccountLog(
            finalAcc.id,
            SocialAccountActionLog(
              actionType = "OAuth Connected",
              summary = finalAcc.statusMessage,
              success = true,
              externalId = finalAcc.externalAccountId,
              httpStatus = verified?.httpStatus ?: 200,
              actorAgentName = "OAuth 2.0 PKCE",
            ),
          )
          _activeOAuthAccount.value = null
          _statusBanner.value = "${finalAcc.displayTitle()} connected via OAuth 2.0!"
        }.onFailure { err ->
          repository.appendSocialAccountLog(
            acc.id,
            SocialAccountActionLog(actionType = "OAuth Error", summary = err.message ?: "Exchange failed", success = false),
          )
          _bannerError.value = err.message ?: "OAuth token exchange failed."
        }
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun refreshAccountProfileFromApi(accountId: String) {
    val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: return
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
        if (!online) {
          _bannerError.value = "Connect to internet to inspect ${acc.displayTitle()} profile."
          return@launch
        }
        val res = withContext(Dispatchers.IO) {
          accountEngine.security.refreshOAuthTokenIfNeeded(acc).getOrNull()?.let { refreshed ->
            if (refreshed.expiresAtMs > 0L) repository.saveSocialAccount(acc.copy(tokenExpiresAtMs = refreshed.expiresAtMs))
          }
          val tok = accountEngine.security.getAccessToken(acc.id)
          val prof = accountEngine.apiClient.fetchProfile(acc, tok)
          val act = accountEngine.apiClient.fetchRecentActivity(acc, tok)
          prof to act
        }
        val (prof, act) = res
        prof.onSuccess { p ->
          val updated = acc.copy(
            externalAccountId = p.externalId.ifBlank { acc.externalAccountId },
            accountHandle = p.handle.ifBlank { acc.accountHandle },
            profileBio = p.bio.ifBlank { acc.profileBio },
            followersCount = if (p.followersCount >= 0L) p.followersCount else acc.followersCount,
            connected = true,
            oauthVerified = true,
            statusMessage = "${p.summary} • ${act.summary.take(70)}",
          )
          repository.saveSocialAccount(updated)
          act.incomingMessages.forEach { repository.saveWebhookEvent(it) }
          repository.appendSocialAccountLog(
            acc.id,
            SocialAccountActionLog(actionType = "Profile Synced", summary = p.summary, success = true, externalId = p.externalId, httpStatus = p.httpStatus),
          )
          _statusBanner.value = p.summary
        }.onFailure { err ->
          _bannerError.value = err.message ?: "Profile verification failed."
        }
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun updateAccountProfileViaApi(accountId: String, newBio: String, newDisplayName: String = "") {
    val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: return
    val token = accountEngine.security.getAccessToken(acc.id)
    val check = PlatformCapabilityRegistry.checkCapability(acc, token.isNotBlank(), PlatformActionType.UPDATE_PROFILE)
    if (!check.allowed) {
      _bannerError.value = check.reason
      return
    }
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val out = withContext(Dispatchers.IO) {
          accountEngine.apiClient.updateProfile(acc, token, newBio, newDisplayName)
        }
        repository.appendSocialAccountLog(
          acc.id,
          SocialAccountActionLog(
            actionType = if (out.success) "Profile Updated" else "Profile Failed",
            summary = out.message,
            success = out.success,
            httpStatus = out.httpStatus,
          ),
        )
        if (out.success) {
          repository.saveSocialAccount(acc.copy(profileBio = newBio))
          _statusBanner.value = out.message
        } else {
          _bannerError.value = out.message
        }
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun publishOrScheduleContent(
    accountId: String,
    title: String,
    bodyText: String,
    mediaUrl: String = "",
    localFilePath: String = "",
    isBlog: Boolean = false,
    scheduleDelayMinutes: Int = 0,
    generateWithAi: Boolean = true,
  ) {
    val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: return
    val targetAgent = agents.value.firstOrNull { it.id == acc.assignedAgentId } ?: activeAgent()
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
        val prov = providers.value.firstOrNull { it.id == targetAgent.providerConfigId } ?: activeProvider()
        val token = accountEngine.security.getAccessToken(acc.id)
        val finalText = if (generateWithAi && bodyText.isNotBlank()) {
          accountEngine.generateContent(bodyText, acc, targetAgent, prov, aiClient, online, isBlog)
        } else bodyText

        if (scheduleDelayMinutes > 0) {
          val cap = PlatformCapabilityRegistry.checkCapability(acc, token.isNotBlank(), PlatformActionType.SCHEDULE_CONTENT)
          if (!cap.allowed) {
            _bannerError.value = cap.reason
            return@launch
          }
          val delayMs = scheduleDelayMinutes * 60_000L
          val job = AccountScheduledJob(
            accountId = acc.id,
            platform = acc.platform,
            actionType = if (isBlog) "PUBLISH_BLOG" else "PUBLISH_POST",
            title = title.trim(),
            contentText = finalText,
            mediaUrl = mediaUrl.trim().ifBlank { localFilePath },
            scheduledAtMs = System.currentTimeMillis() + delayMs,
          )
          repository.saveAccountJob(job)
          accountEngine.cloudWorker.schedulePersistedBackgroundWorker(delayMs)
          repository.appendSocialAccountLog(
            acc.id,
            SocialAccountActionLog(actionType = "Scheduled ($scheduleDelayMinutes min)", summary = finalText.take(90), success = true, externalId = job.id, actorAgentName = targetAgent.name),
          )
          _statusBanner.value = "Scheduled ${acc.displayTitle()} publish in $scheduleDelayMinutes min."
          return@launch
        }

        val action = when {
          isBlog -> PlatformActionType.PUBLISH_BLOG
          localFilePath.endsWith(".mp4", true) -> PlatformActionType.PUBLISH_VIDEO
          mediaUrl.isNotBlank() -> PlatformActionType.PUBLISH_IMAGE
          else -> PlatformActionType.PUBLISH_TEXT
        }
        val cap = PlatformCapabilityRegistry.checkCapability(acc, token.isNotBlank(), action)
        if (!cap.allowed) {
          _bannerError.value = cap.reason
          return@launch
        }
        val res = withContext(Dispatchers.IO) {
          accountEngine.publishApi.publishContent(acc, token, title, finalText, mediaUrl, localFilePath, isBlog)
        }
        repository.appendSocialAccountLog(
          acc.id,
          SocialAccountActionLog(
            actionType = if (res.success) "Published" else "Publish Failed",
            summary = res.message,
            success = res.success,
            externalId = res.externalId,
            httpStatus = res.httpStatus,
            actorAgentName = targetAgent.name,
          ),
        )
        if (res.success) _statusBanner.value = res.message else _bannerError.value = res.message
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun processIncomingWebhookEvent(
    accountId: String,
    senderId: String,
    senderName: String,
    messageText: String,
    headers: Map<String, String>,
    rawBody: ByteArray,
    requireSignatureVerification: Boolean = true,
  ) {
    val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: return
    val targetAgent = agents.value.firstOrNull { it.id == acc.assignedAgentId } ?: activeAgent()
    val prov = providers.value.firstOrNull { it.id == targetAgent.providerConfigId } ?: activeProvider()
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val (rec, log) = accountEngine.processVerifiedWebhookPayload(
          account = acc,
          senderId = senderId,
          senderName = senderName,
          conversationId = senderId,
          messageText = messageText,
          rawBody = rawBody,
          headers = headers,
          agent = targetAgent,
          provider = prov,
          aiClient = aiClient,
          requireSignatureVerification = requireSignatureVerification,
        )
        repository.saveWebhookEvent(rec)
        repository.appendSocialAccountLog(acc.id, log)
        if (rec.status == "UNVERIFIED_REJECTED") {
          _bannerError.value = "Webhook rejected: invalid cryptographic signature."
        } else {
          _statusBanner.value = "${acc.displayTitle()} webhook ${rec.status}: ${log.summary}"
        }
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun replyToWebhookEvent(eventId: String, customReply: String = "") {
    val ev = webhookEvents.value.firstOrNull { it.id == eventId } ?: return
    val acc = socialAccounts.value.firstOrNull { it.id == ev.accountId } ?: return
    val targetAgent = agents.value.firstOrNull { it.id == acc.assignedAgentId } ?: activeAgent()
    val token = accountEngine.security.getAccessToken(acc.id)
    val check = PlatformCapabilityRegistry.checkCapability(acc, token.isNotBlank(), PlatformActionType.SEND_REPLY)
    if (!check.allowed) {
      _bannerError.value = check.reason
      return
    }
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val replyText = customReply.trim().ifBlank {
          val prov = providers.value.firstOrNull { it.id == targetAgent.providerConfigId } ?: activeProvider()
          aiClient.completeOnce(
            prov,
            "Write a short, polite reply on ${acc.displayTitle()} (${acc.brandVoicePrompt}). Output ONLY the reply text.",
            "From ${ev.senderName}: \"${ev.messageText}\"",
          ).getOrNull()?.trim().orEmpty().ifBlank { "Thanks for reaching out! How can we help?" }
        }
        val sent = withContext(Dispatchers.IO) {
          accountEngine.apiClient.sendOfficialReply(acc, token, ev.senderId, replyText, ev.conversationId)
        }
        repository.saveWebhookEvent(
          ev.copy(
            aiReplyText = replyText,
            replyExternalId = sent.externalId,
            status = if (sent.success) "REPLIED" else "FAILED",
          ),
        )
        repository.appendSocialAccountLog(
          acc.id,
          SocialAccountActionLog(actionType = if (sent.success) "Replied" else "Reply Failed", summary = sent.message, success = sent.success, externalId = sent.externalId, httpStatus = sent.httpStatus, actorAgentName = targetAgent.name),
        )
        if (sent.success) _statusBanner.value = sent.message else _bannerError.value = sent.message
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun runPendingAccountJobsNow() {
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val report = withContext(Dispatchers.IO) {
          accountEngine.cloudWorker.processDueJobs(
            repo = repository,
            aiClient = aiClient,
            activeProvider = activeProvider(),
            agents = agents.value,
          )
        }
        _statusBanner.value = if (report.processedCount == 0) {
          "No due scheduled jobs right now."
        } else {
          "Processed ${report.processedCount} job(s): ${report.succeededCount} confirmed, ${report.rescheduledCount} retrying, ${report.failedCount} failed."
        }
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun deleteAccountJob(jobId: String) {
    repository.deleteAccountJob(jobId)
  }

  fun saveAndSyncCloudRelay(
    relayBaseUrl: String,
    cloudSecret: String?,
    autoSyncJobs: Boolean,
    autoProcessWebhooks: Boolean,
  ) {
    if (!cloudSecret.isNullOrBlank()) {
      accountEngine.security.saveCloudRelaySecret(cloudSecret.trim())
    }
    val nextCfg = cloudRelayConfig.value.copy(
      relayBaseUrl = relayBaseUrl.trim(),
      autoSyncJobs = autoSyncJobs,
      autoProcessWebhooks = autoProcessWebhooks,
    )
    repository.updateCloudRelayConfig(nextCfg)
    viewModelScope.launch {
      _accountBusy.value = true
      try {
        val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
        if (!online) {
          _statusBanner.value = "Saved Cloud Worker settings offline. Connect to internet to sync 24/7 jobs."
          return@launch
        }
        val synced = withContext(Dispatchers.IO) {
          accountEngine.cloudWorker.syncWithCloudRelay(nextCfg, socialAccounts.value, accountJobs.value)
        }
        synced.onSuccess { updated ->
          repository.updateCloudRelayConfig(updated)
          _statusBanner.value = updated.lastHeartbeatStatus
        }.onFailure { err ->
          repository.updateCloudRelayConfig(nextCfg.copy(enabled = false, lastHeartbeatStatus = err.message ?: "Sync failed"))
          _bannerError.value = err.message ?: "Cloud Relay sync failed"
        }
      } finally {
        _accountBusy.value = false
      }
    }
  }

  fun toggleSocialAccountFlag(accountId: String, field: String) {
    val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: return
    val updated = when (field) {
      "enabled" -> acc.copy(enabled = !acc.enabled)
      "autoReplyActive" -> acc.copy(autoReplyActive = !acc.autoReplyActive, allowAutoReply = if (!acc.autoReplyActive) true else acc.allowAutoReply)
      "allowCreatePosts" -> acc.copy(allowCreatePosts = !acc.allowCreatePosts)
      "allowChatDm" -> acc.copy(allowChatDm = !acc.allowChatDm)
      "allowAutoReply" -> acc.copy(allowAutoReply = !acc.allowAutoReply, autoReplyActive = if (acc.allowAutoReply) false else acc.autoReplyActive)
      "allowPromptControl" -> acc.copy(allowPromptControl = !acc.allowPromptControl)
      "allowProfileManage" -> acc.copy(allowProfileManage = !acc.allowProfileManage)
      "allowSchedulePosts" -> acc.copy(allowSchedulePosts = !acc.allowSchedulePosts)
      else -> acc
    }
    repository.saveSocialAccount(updated)
  }

  fun assignSocialAccountAgent(accountId: String, agentId: String) {
    val acc = socialAccounts.value.firstOrNull { it.id == accountId } ?: return
    repository.saveSocialAccount(acc.copy(assignedAgentId = agentId))
  }

  fun deleteSocialAccount(accountId: String) {
    accountEngine.removeSecrets(accountId)
    repository.deleteSocialAccount(accountId)
    accountEngine.cloudWorker.cancelBackgroundWorkerIfIdle(accountJobs.value, cloudRelayConfig.value)
    _statusBanner.value = "Disconnected & scrubbed encrypted tokens"
  }

  // --- Agents, Projects, Skills, Documents ---
  fun saveAgent(agent: AgentProfile) {
    repository.saveAgent(agent)
    _statusBanner.value = "Saved agent ${agent.name}"
  }

  fun toggleAgentCapabilities(
    agentId: String,
    allowWebSearch: Boolean? = null,
    allowTerminalCodex: Boolean? = null,
    enableSharedBrainMemory: Boolean? = null,
  ) {
    val target = agents.value.firstOrNull { it.id == agentId } ?: return
    val updated = target.copy(
      allowWebSearch = allowWebSearch ?: target.allowWebSearch,
      allowTerminalCodex = allowTerminalCodex ?: target.allowTerminalCodex,
      enableSharedBrainMemory = enableSharedBrainMemory ?: target.enableSharedBrainMemory,
    )
    repository.saveAgent(updated)
  }

  suspend fun runAgentTerminalCommand(rawCommand: String): Pair<Boolean, String> {
    val active = activeAgent()
    if (!active.allowTerminalCodex) {
      return false to "Terminal Codex is disabled for ${active.name}. Enable it in Agents."
    }
    val online = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
    return codexEngine.runSandboxedCommand(
      rawCommand = rawCommand,
      onlineActive = online,
      allowWebSearch = active.allowWebSearch,
    )
  }

  fun openBuiltProjectPreview(projectId: String) {
    repository.selectBuilderProject(projectId)
    navigateWorkspace(WorkspaceDrawerDest.APP_BUILDER)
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

  fun refreshGeneratedFiles() {
    _generatedFiles.value = documentEngine.listSavedFiles()
  }

  fun exportDocument(title: String, body: String, format: ExportFileFormat) {
    val rec = documentEngine.saveExport(title, body, format)
    _generatedFiles.value = documentEngine.listSavedFiles()
    _statusBanner.value = "Saved ${rec.fileName} to Vault & Downloads"
  }

  fun generateAgentFileFromVault(agentId: String, topicPrompt: String, format: ExportFileFormat) {
    val cleanTopic = topicPrompt.trim().ifBlank { "cosmic_document" }
    val agent = agents.value.firstOrNull { it.id == agentId } ?: activeAgent()
    val provider = providers.value.firstOrNull { it.id == agent.providerConfigId } ?: activeProvider()
    viewModelScope.launch {
      _vaultBusy.value = true
      try {
        val spec = FileCreationSpec(
          title = cleanTopic.take(28).replace(Regex("[^a-zA-Z0-9]+"), "_").trim('_').ifBlank { "cosmic_file" },
          format = format,
          topicPrompt = cleanTopic,
        )
        val rec = documentEngine.generateAndSaveAgentFile(
          agent = agent,
          provider = provider,
          aiClient = aiClient,
          spec = spec,
          hasApiKey = hasApiKey(provider.id),
        )
        refreshGeneratedFiles()
        _statusBanner.value = "${agent.name} created ${rec.fileName}"
      } catch (t: Throwable) {
        _bannerError.value = t.message ?: "File creation failed"
      } finally {
        _vaultBusy.value = false
      }
    }
  }

  fun generateAgentVideoFromVault(agentId: String, topic: String, landscape: Boolean = false) {
    val cleanTopic = topic.trim().ifBlank { "Cosmic Journey" }
    val agent = agents.value.firstOrNull { it.id == agentId } ?: activeAgent()
    val provider = providers.value.firstOrNull { it.id == agent.providerConfigId } ?: activeProvider()
    viewModelScope.launch {
      _vaultBusy.value = true
      try {
        val spec = VideoGenerationSpec(topic = cleanTopic, durationSeconds = 8, landscape = landscape)
        videoEngine.generateVideoForAgent(
          agent = agent,
          provider = provider,
          aiClient = aiClient,
          spec = spec,
          hasApiKey = hasApiKey(provider.id),
        ).onSuccess { out ->
          refreshGeneratedFiles()
          _playingVideoRecord.value = out.record
          _statusBanner.value = "${agent.name} generated ${out.record.fileName}"
        }.onFailure { err ->
          _bannerError.value = err.message ?: "Video generation failed"
        }
      } finally {
        _vaultBusy.value = false
      }
    }
  }

  fun openOrPlayGeneratedFile(record: GeneratedFileRecord) {
    val f = java.io.File(record.localPath)
    if (!f.exists()) {
      _bannerError.value = "File no longer exists on disk."
      refreshGeneratedFiles()
      return
    }
    if (f.extension.equals("mp4", ignoreCase = true) || record.formatLabel.contains("MP4", ignoreCase = true)) {
      _playingVideoRecord.value = record
      return
    }
    val opened = documentEngine.openExportExternal(appContext, record)
    if (!opened) {
      _statusBanner.value = "Saved at ${record.fileName} — tap Share to open in external viewer."
    }
  }

  fun openOrPlayFilePath(path: String, fileName: String, mimeType: String) {
    val file = java.io.File(path)
    val rec = GeneratedFileRecord(
      id = fileName,
      fileName = fileName,
      formatLabel = ExportFileFormat.fromExtension(file.extension).label,
      localPath = path,
      createdAtMs = file.lastModified(),
      sizeBytes = file.length(),
    )
    if (mimeType == "video/mp4" || file.extension.equals("mp4", ignoreCase = true)) {
      _playingVideoRecord.value = rec
    } else {
      openOrPlayGeneratedFile(rec)
    }
  }

  fun shareFileByPath(path: String, fileName: String) {
    val file = java.io.File(path)
    val rec = GeneratedFileRecord(
      id = fileName,
      fileName = fileName,
      formatLabel = ExportFileFormat.fromExtension(file.extension).label,
      localPath = path,
      createdAtMs = file.lastModified(),
      sizeBytes = file.length(),
    )
    documentEngine.shareExport(appContext, rec)
  }

  fun dismissVideoPlayer() {
    _playingVideoRecord.value = null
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

    // Universal AI Account commands MUST NEVER invoke phone device automation or open mobile apps.
    val isAccountManagementCommand = AccountAutomationEngine.isAccountManagementPrompt(prompt, socialAccounts.value)
    val taskResult = if (isAccountManagementCommand) {
      com.example.services.TaskExecutionResult(handled = false, summary = "")
    } else {
      taskExecutor.tryExecute(prompt)
    }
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
            if (speakResponse) voiceEngine.speakForAgent(confirmRes.summary, agent, provider)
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
      if (speakResponse) voiceEngine.speakForAgent(taskResult.summary, agent, provider)
      return
    }

    if (taskResult.isVideoGenRequest) {
      val spec = CommandMediaRouter.detectVideoGenerationCommand(prompt)
        ?: VideoGenerationSpec(topic = prompt)
      generationJob?.cancel()
      generationJob = viewModelScope.launch {
        _streamingText.value = null
        _agentLiveStatus.value = "Sketching"
        OverlayStateBridge.setAiBusy(true)
        voiceEngine.setTaskRunning(true)
        try {
          val outcome = videoEngine.generateVideoForAgent(
            agent = agent,
            provider = provider,
            aiClient = aiClient,
            spec = spec,
            hasApiKey = hasApiKey(provider.id),
            onProgress = { progress -> _agentLiveStatus.value = toShortLiveStatus(progress) },
          )
          _agentLiveStatus.value = null
          _streamingText.value = null
          outcome.onSuccess { res ->
            refreshGeneratedFiles()
            repository.addMessage(
              ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = res.summaryText,
                agentName = "${agent.name} • Video Studio",
                isTaskLog = true,
                generatedFilePath = res.record.localPath,
                generatedFileName = res.record.fileName,
                generatedMediaMime = ExportFileFormat.MP4.mimeType,
              ),
            )
            if (speakResponse) {
              voiceEngine.speakForAgent("${agent.name} created your video ${res.record.fileName} and saved it to Files.", agent, provider)
            }
          }.onFailure { err ->
            val errMsg = "Video generation failed: ${err.message ?: "Hardware encoder unavailable"}"
            repository.addMessage(
              ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = errMsg,
                agentName = "${agent.name} • Video Studio",
                isTaskLog = true,
              ),
            )
            if (speakResponse) voiceEngine.speakForAgent(errMsg, agent, provider)
          }
        } catch (_: CancellationException) {
          _agentLiveStatus.value = null
          _streamingText.value = null
        } finally {
          _agentLiveStatus.value = null
          _streamingText.value = null
          OverlayStateBridge.setAiBusy(false)
          voiceEngine.setTaskRunning(false)
        }
      }
      return
    }

    if (taskResult.isAppBuildRequest) {
      val appSpec = CommandMediaRouter.detectAppBuildCommand(prompt)
      val targetType = BuilderTargetType.safeValueOf(appSpec?.targetTypeName ?: BuilderTargetType.ANDROID_APK.name)
      generationJob?.cancel()
      generationJob = viewModelScope.launch {
        _streamingText.value = null
        _agentLiveStatus.value = "Making first draft"
        OverlayStateBridge.setAiBusy(true)
        voiceEngine.setTaskRunning(true)
        try {
          val outcome = builderEngine.generateOrUpdateApp(
            agent = agent,
            provider = provider,
            aiClient = aiClient,
            targetType = targetType,
            instruction = appSpec?.instruction ?: prompt,
            existingProject = null,
            hasApiKey = hasApiKey(provider.id),
            onProgress = { progress -> _agentLiveStatus.value = toShortLiveStatus(progress) },
          )
          _agentLiveStatus.value = "Final touch"
          val newProject = AppBuilderProject(
            name = outcome.appName,
            packageName = outcome.packageName,
            targetType = targetType.name,
            agentId = agent.id,
            description = prompt,
            files = outcome.files,
            previewHtml = outcome.previewHtml,
            lastTestReport = outcome.testReport,
            buildLogSteps = outcome.buildSteps,
            messages = listOf(
              BuilderMessage(role = MessageRole.USER, agentName = "You", text = prompt),
              BuilderMessage(role = MessageRole.ASSISTANT, agentName = "${agent.name} • App Builder", text = outcome.summary),
            ),
          )
          repository.saveBuilderProject(newProject)
          val htmlRec = runCatching { builderEngine.exportStandaloneWebHtml(newProject) }.getOrNull()
          if (htmlRec != null) refreshGeneratedFiles()

          _agentLiveStatus.value = null
          _streamingText.value = null
          repository.addMessage(
            ChatMessage(
              sessionId = sid,
              role = MessageRole.ASSISTANT,
              text = "${outcome.summary}\n\nOpen Live Preview below to run and test ${outcome.appName}.",
              agentName = agent.name,
              isTaskLog = true,
              generatedFilePath = htmlRec?.localPath.orEmpty(),
              generatedFileName = htmlRec?.fileName.orEmpty(),
              generatedMediaMime = if (htmlRec != null) ExportFileFormat.HTML.mimeType else "",
              builderProjectId = newProject.id,
            ),
          )
          if (speakResponse) {
            voiceEngine.speakForAgent("Built ${outcome.appName}. Open Live Preview to test it.", agent, provider)
          }
        } catch (_: CancellationException) {
          _agentLiveStatus.value = null
          _streamingText.value = null
        } catch (t: Throwable) {
          _agentLiveStatus.value = null
          _streamingText.value = null
          repository.addMessage(
            ChatMessage(
              sessionId = sid,
              role = MessageRole.ASSISTANT,
              text = "App build encountered an issue: ${t.message ?: "unknown error"}",
              agentName = agent.name,
              isTaskLog = true,
            ),
          )
        } finally {
          _agentLiveStatus.value = null
          _streamingText.value = null
          OverlayStateBridge.setAiBusy(false)
          voiceEngine.setTaskRunning(false)
        }
      }
      return
    }

    if (taskResult.isFileCreateRequest) {
      val spec = CommandMediaRouter.detectFileCreationCommand(prompt)
      if (spec != null) {
        val recentCtx = currentMessages.value.takeLast(6).joinToString("\n") { "${it.agentName}: ${it.text}" }
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
          _streamingText.value = null
          _agentLiveStatus.value = "Creating"
          OverlayStateBridge.setAiBusy(true)
          voiceEngine.setTaskRunning(true)
          try {
            val rec = documentEngine.generateAndSaveAgentFile(
              agent = agent,
              provider = provider,
              aiClient = aiClient,
              spec = spec,
              hasApiKey = hasApiKey(provider.id),
              conversationContext = recentCtx,
            )
            _agentLiveStatus.value = "Final touch"
            refreshGeneratedFiles()
            _agentLiveStatus.value = null
            _streamingText.value = null
            val doneMsg = "Created ${rec.formatLabel} file: ${rec.fileName} (${rec.sizeBytes} bytes).\nSaved to Files Vault & Downloads/LEGEND."
            repository.addMessage(
              ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = doneMsg,
                agentName = "${agent.name} • File Creator",
                isTaskLog = true,
                generatedFilePath = rec.localPath,
                generatedFileName = rec.fileName,
                generatedMediaMime = spec.format.mimeType,
              ),
            )
            if (speakResponse) {
              voiceEngine.speakForAgent("${agent.name} created file ${rec.fileName} and saved it.", agent, provider)
            }
          } catch (_: CancellationException) {
            _agentLiveStatus.value = null
            _streamingText.value = null
          } catch (t: Throwable) {
            _agentLiveStatus.value = null
            _streamingText.value = null
            repository.addMessage(
              ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = "Could not create file: ${t.message ?: "unknown error"}",
                agentName = "${agent.name} • File Creator",
                isTaskLog = true,
              ),
            )
          } finally {
            _agentLiveStatus.value = null
            _streamingText.value = null
            OverlayStateBridge.setAiBusy(false)
            voiceEngine.setTaskRunning(false)
          }
        }
        return
      }
    }

    val history = currentMessages.value
    val onlineActive = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
    val hasCloudKey = hasApiKey(provider.id)
    val attNames = attachments.map { it.displayName }
    val activeConnectors = connectors.value
    val activeSocialAccounts = socialAccounts.value
    val connectorPromptBlock = ConnectorEngine.buildAgentConnectorsPromptBlock(agent, activeConnectors)
    val accountPromptBlock = AccountAutomationEngine.buildAgentAccountsPromptBlock(agent, activeSocialAccounts)
    val isComplexUiLoop = taskResult.requiresAutonomousLoop && !taskResult.isSingleStepControl

    generationJob?.cancel()
    generationJob = viewModelScope.launch {
      _streamingText.value = null
      _agentLiveStatus.value = "Thinking"
      OverlayStateBridge.setAiBusy(true)
      voiceEngine.setTaskRunning(true)
      try {
        // 0. Universal AI Account & Pages API Execution (Zero phone control / Zero app launching)
        val accountOut = if (isAccountManagementCommand || !taskResult.isScreenReadRequest) {
          if (activeSocialAccounts.any { it.connected && it.enabled } || isAccountManagementCommand) {
            _agentLiveStatus.value = "Connecting"
          }
          accountEngine.executeAccountPrompt(
            prompt = userMsg.text,
            agent = agent,
            accounts = activeSocialAccounts,
            provider = provider,
            aiClient = aiClient,
            videoEngine = videoEngine,
            onlineActive = onlineActive,
            pendingWebhooks = webhookEvents.value,
          )
        } else null

        if (accountOut != null) {
          accountOut.updatedProfile?.let { repository.saveSocialAccount(it) }
          accountOut.logEntry?.let { repository.appendSocialAccountLog(accountOut.accountId, it) }
          accountOut.scheduledJob?.let { repository.saveAccountJob(it) }
          accountOut.newWebhooks.forEach { repository.saveWebhookEvent(it) }
          accountOut.openOAuthAccountId?.let { id ->
            _activeOAuthAccount.value = socialAccounts.value.firstOrNull { it.id == id }
          }
          _agentLiveStatus.value = null
          _streamingText.value = null
          repository.addMessage(
            ChatMessage(
              sessionId = sid,
              role = MessageRole.ASSISTANT,
              text = accountOut.summary,
              agentName = "${agent.name} • ${accountOut.accountLabel}",
              isTaskLog = true,
            ),
          )
          astraBrain.fullHistoryEngine.recordCrossAgentTaskHandoff(
            sessionId = sid,
            activeProjectId = preferences.value.activeProjectId,
            agent = agent,
            providerId = agent.providerConfigId,
            taskTitle = "Official Account Action: ${userMsg.text}",
            outcomeSummary = accountOut.summary,
          )
          if (speakResponse) voiceEngine.speakForAgent(accountOut.summary, agent, provider)
          return@launch
        }

        if (isAccountManagementCommand) {
          _agentLiveStatus.value = null
          _streamingText.value = null
          val guideMsg = "No connected official API account matched that request. Open Accounts & Pages to connect the platform via OAuth 2.0 or an official API token. Phone UI control will not be used."
          repository.addMessage(
            ChatMessage(
              sessionId = sid,
              role = MessageRole.ASSISTANT,
              text = guideMsg,
              agentName = "${agent.name} • Accounts",
              isTaskLog = true,
            ),
          )
          if (speakResponse) voiceEngine.speakForAgent(guideMsg, agent, provider)
          return@launch
        }

        // 1. Try authorized Plugins / MCP / GitHub / Direct URL / Connected App execution next
        val connectorOutput = if (!taskResult.isScreenReadRequest) {
          if (activeConnectors.any { it.connected && it.enabled }) {
            _agentLiveStatus.value = "Connecting"
          }
          connectorEngine.executeForPrompt(
            prompt = userMsg.text,
            agent = agent,
            connectors = activeConnectors,
            onlineActive = onlineActive,
            allowPackageLaunch = !isComplexUiLoop,
          )
        } else null

        if (connectorOutput != null && (!onlineActive || !hasCloudKey || connectorOutput.permissionDenied)) {
          _agentLiveStatus.value = null
          _streamingText.value = null
          repository.addMessage(
            ChatMessage(
              sessionId = sid,
              role = MessageRole.ASSISTANT,
              text = connectorOutput.summaryText,
              agentName = "${agent.name} • ${connectorOutput.connectorName}",
              isTaskLog = true,
            ),
          )
          if (speakResponse) voiceEngine.speakForAgent(connectorOutput.summaryText, agent, provider)
          return@launch
        }

        // 2. If no connector handled it and it's a device screen read or UI automation command, run AutonomousDeviceAgent
        if (connectorOutput == null && (taskResult.isScreenReadRequest || taskResult.requiresAutonomousLoop)) {
          _agentLiveStatus.value = if (taskResult.isScreenReadRequest) "Reading" else "Working"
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
              _agentLiveStatus.value = toShortLiveStatus(progress)
            }
          }
          _agentLiveStatus.value = null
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
          astraBrain.fullHistoryEngine.recordCrossAgentTaskHandoff(
            sessionId = sid,
            activeProjectId = preferences.value.activeProjectId,
            agent = agent,
            providerId = agent.providerConfigId,
            taskTitle = "Device Control Task: $prompt",
            outcomeSummary = finalSummary,
          )
          if (speakResponse) voiceEngine.speakForAgent(finalSummary, agent, provider)
          return@launch
        }

        val activeSkills = skills.value.filter { it.enabled }.joinToString("\n") { "- ${it.name}: ${it.promptTemplate}" }
        val project = projects.value.firstOrNull { it.id == preferences.value.activeProjectId }
        val liveSnap = if (AccessibilityBridge.connected.value) {
          AccessibilityBridge.getBestScreenSnapshot(preferExternal = true)
        } else null
        val requestedLevel = if (_thinkHarder.value) {
          ReasoningLevel.EXTRA_HIGH
        } else {
          preferences.value.resolvedReasoningLevel()
        }
        val systemPrompt = buildString {
          append("You are ${agent.name}, an elite AI assistant and developer inside LEGEND. ${agent.personality}\n")
          append("Answer clearly in clean, natural plain text without using `#`, `*`, `_`, `~~`, or markdown formatting symbols for styling.\n")
          append("- When programming or HTML code is requested, place the code inside a fenced code block (e.g. ```html or ```kotlin) so it can be copied or run.\n")
          append("- NEVER output raw HTML wrapper tags (`<div>`, `<br>`) in normal prose, and NEVER output internal process logs or search traces.\n")
          if (project != null) append("Workspace '${project.name}': ${project.systemInstruction}\n")
          if (speakResponse) {
            append("Live voice conversation mode: answer warmly, naturally, and directly in 1 to 3 crisp spoken sentences suitable for natural speech synthesis in the user's language (Hindi, Hinglish, English, etc.), without markdown tables, code fences, or bullet asterisks.\n")
          }
          if (_thinkHarder.value) append("Think step by step thoroughly before giving the final clear answer.\n")
          if (activeSkills.isNotBlank()) append("Enabled Skills:\n$activeSkills\n")
          if (accountPromptBlock.isNotBlank()) append("\n$accountPromptBlock\n")
          if (connectorPromptBlock.isNotBlank()) append("\n$connectorPromptBlock\n")
          if (connectorOutput != null) {
            append("\n[Live Executed Connector Result from ${connectorOutput.connectorName}]:\n")
            append(connectorOutput.summaryText)
            append("\nUse this live result directly to answer the user accurately.\n")
          }
          if (liveSnap != null && liveSnap.promptSummary.isNotBlank()) {
            append("\nLive Phone Screen Context (${liveSnap.packageName.ifBlank { "foreground" }}):\n")
            append(liveSnap.promptSummary.take(2600))
            append("\n")
          }
        }

        // 3. Explicit Terminal / Codex tasks when online or offline coding loop applies
        val lowerTrimmed = userMsg.text.lowercase()
        val isExplicitCodexTask = agent.allowTerminalCodex &&
          attNames.isEmpty() &&
          !speakResponse &&
          (lowerTrimmed.startsWith("terminal:") ||
            lowerTrimmed.startsWith("bash:") ||
            lowerTrimmed.startsWith("codex:") ||
            AgentTerminalCodexEngine.looksLikeCodingOrTerminalTask(userMsg.text))

        if (isExplicitCodexTask) {
          val codexOutcome = runCatching {
            codexEngine.runAgentWithResearchAndCodex(
              prompt = userMsg.text,
              agent = agent,
              provider = provider,
              aiClient = aiClient,
              history = history,
              baseSystemPrompt = systemPrompt,
              onlineActive = onlineActive,
              hasCloudKey = hasCloudKey,
              onProgress = { prog -> _agentLiveStatus.value = toShortLiveStatus(prog) },
            )
          }.getOrNull()
          if (codexOutcome != null) {
            _agentLiveStatus.value = null
            _streamingText.value = null
            repository.addMessage(
              ChatMessage(
                sessionId = sid,
                role = MessageRole.ASSISTANT,
                text = codexOutcome.finalAnswer,
                agentName = if (onlineActive) agent.name else "${agent.name} (Offline)",
              ),
            )
            if (speakResponse) voiceEngine.speakForAgent(codexOutcome.finalAnswer, agent, provider)
            return@launch
          }
        }

        // 4. Unified Central LEGEND Pipeline (Adaptive + Layered Memory + Reasoning + Multimodal + Tools + Failover)
        _agentLiveStatus.value = if (requestedLevel.ordinal >= ReasoningLevel.HIGH.ordinal) "Reasoning" else "Thinking"
        val activeSession = sessions.value.firstOrNull { it.id == sid }
        val brainResult = astraBrain.streamProcess(
          request = BrainProcessRequest(
            userPrompt = userMsg.text,
            agent = agent,
            history = history,
            attachments = attachments,
            systemInstruction = systemPrompt,
            reasoningLevel = requestedLevel,
            mode = when {
              speakResponse -> BrainExecutionMode.VOICE
              attachments.isNotEmpty() -> BrainExecutionMode.MULTIMODAL
              else -> BrainExecutionMode.CHAT
            },
            allowWebSearch = onlineActive && agent.allowWebSearch,
            fallbackChainEnabled = preferences.value.fallbackChainEnabled,
            sessionId = sid,
            sessionTitle = activeSession?.title ?: "Chat",
            projectId = project?.id.orEmpty(),
            projectName = project?.name.orEmpty(),
          ),
          providers = providers.value,
          onChunk = { partial ->
            _agentLiveStatus.value = null
            _streamingText.value = partial
          },
        )
        _agentLiveStatus.value = null
        _streamingText.value = null
        brainResult.workflowSuggestion?.let { _lastWorkflowSuggestion.value = it }
        val displayReply = if (connectorOutput != null && brainResult.replyText.isBlank()) {
          connectorOutput.summaryText
        } else {
          brainResult.replyText
        }
        val agentLabel = when {
          connectorOutput != null -> "${agent.name} • ${connectorOutput.connectorName}"
          !onlineActive -> "${agent.name} (Offline)"
          else -> agent.name
        }
        repository.addMessage(
          ChatMessage(
            sessionId = sid,
            role = MessageRole.ASSISTANT,
            text = displayReply,
            agentName = agentLabel,
            toolTraceSummary = "${brainResult.modelId} • ${brainResult.reasoningTrace.verificationPassesCompleted} pass(es) • ${brainResult.inferenceLatencyMs}ms",
          ),
        )
        if (speakResponse) voiceEngine.speakForAgent(displayReply, agent, provider)
      } catch (_: CancellationException) {
        _agentLiveStatus.value = null
        _streamingText.value = null
      } finally {
        _agentLiveStatus.value = null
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
    _agentLiveStatus.value = null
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

            val collabConnectorBlock = ConnectorEngine.buildAgentConnectorsPromptBlock(ag, connectors.value)
            val sysPrompt = buildString {
              append("You are ${ag.name}, collaborating in a live multi-agent roundtable chat with other AI agents and the user.\n")
              append("Your persona: ${ag.personality}\n")
              append("Respond directly to the latest messages, build on or respectfully challenge the other agents' points, and strictly prioritize any latest USER interruption/instruction.\n")
              append("Reply in clean, natural plain text without #, *, _, or markdown formatting symbols (only use fenced code blocks if code is requested) and with zero debug logs.")
              if (collabConnectorBlock.isNotBlank()) {
                append("\n\n")
                append(collabConnectorBlock)
              }
              if (screenSnap != null && screenSnap.promptSummary.isNotBlank()) {
                append("\n\nLive Phone Screen Context visible to all agents (${screenSnap.packageName.ifBlank { "foreground" }}):\n")
                append(screenSnap.promptSummary.take(2000))
              }
            }

            val onlineActive = OfflineAssistantEngine.isOnlineActive(appContext, preferences.value.forceOfflineMode)
            val prevSpeakerText = currentCollabMessages.value.lastOrNull { !it.isUser }?.text.orEmpty()
            val reply = if (!onlineActive) {
              OfflineAssistantEngine.answerForCollabRound(prompt, ag, round, prevSpeakerText, appContext)
            } else if (!hasApiKey(agentProvider.id)) {
              val webFact = if (round == 1 && ag.id == pool.first().id) {
                OnlineWebKnowledgeClient.searchWebAnswer(prompt, ag)
              } else null
              webFact ?: OfflineAssistantEngine.answerForCollabRound(prompt, ag, round, prevSpeakerText, appContext)
            } else {
              val res = aiClient.completeWithVision(
                provider = agentProvider,
                systemPrompt = sysPrompt,
                userPrompt = "Conversation so far:\n$recentTranscript\n\nReply now as ${ag.name} (Round $round of $rounds):",
                imageBase64 = screenShot,
              )
              res.getOrElse {
                OfflineAssistantEngine.answerForCollabRound(prompt, ag, round, prevSpeakerText, appContext)
              }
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
              voiceEngine.speakForAgent(reply, ag, agentProvider)
            }
          }
        }

        val collabVideoSpec = CommandMediaRouter.detectVideoGenerationCommand(prompt)
        val collabFileSpec = if (collabVideoSpec == null) CommandMediaRouter.detectFileCreationCommand(prompt) else null
        val leadAgent = pool.last()
        val leadProvider = providers.value.firstOrNull { it.id == leadAgent.providerConfigId } ?: activeProvider()

        if (collabVideoSpec != null) {
          _activeCollabSpeaker.value = "${leadAgent.name} (Generating Video...)"
          videoEngine.generateVideoForAgent(
            agent = leadAgent,
            provider = leadProvider,
            aiClient = aiClient,
            spec = collabVideoSpec,
            hasApiKey = hasApiKey(leadProvider.id),
          ).onSuccess { out ->
            refreshGeneratedFiles()
            repository.addCollabMessage(
              CollabMessage(
                sessionId = sid,
                senderName = "${leadAgent.name} Video Studio",
                senderAgentId = leadAgent.id,
                isUser = false,
                modelId = leadProvider.selectedModel.ifBlank { leadAgent.modelId },
                text = out.summaryText,
                generatedFilePath = out.record.localPath,
                generatedFileName = out.record.fileName,
                generatedMediaMime = ExportFileFormat.MP4.mimeType,
              ),
            )
          }
        } else if (collabFileSpec != null) {
          _activeCollabSpeaker.value = "${leadAgent.name} (Creating ${collabFileSpec.format.label}...)"
          val collabContext = currentCollabMessages.value.takeLast(12).joinToString("\n") { "${it.senderName}: ${it.text}" }
          val rec = documentEngine.generateAndSaveAgentFile(
            agent = leadAgent,
            provider = leadProvider,
            aiClient = aiClient,
            spec = collabFileSpec,
            hasApiKey = hasApiKey(leadProvider.id),
            conversationContext = collabContext,
          )
          refreshGeneratedFiles()
          repository.addCollabMessage(
            CollabMessage(
              sessionId = sid,
              senderName = "${leadAgent.name} File Creator",
              senderAgentId = leadAgent.id,
              isUser = false,
              modelId = leadProvider.selectedModel.ifBlank { leadAgent.modelId },
              text = "Saved team deliverable ${rec.fileName} (${rec.sizeBytes} bytes) to Files Vault & Downloads.",
              generatedFilePath = rec.localPath,
              generatedFileName = rec.fileName,
              generatedMediaMime = collabFileSpec.format.mimeType,
            ),
          )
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

  // --- Live Two-Way Voice Conversation (ChatGPT-Style) + Floating Modes ---
  fun openLiveVoiceConversation() {
    _liveVoiceSheetVisible.value = true
    val cur = voiceEngine.state.value
    if (!cur.active || cur.requireWakeWord || cur.voiceMode == VoiceListeningMode.SINGLE) {
      startLiveVoiceConversation(continuous = true)
    }
  }

  fun closeLiveVoiceConversation() {
    _liveVoiceSheetVisible.value = false
    voiceEngine.stopVoiceSession()
    runCatching { appContext.stopService(Intent(appContext, CosmicVoiceForegroundService::class.java)) }
  }

  fun toggleVoiceMicMute() {
    val cur = voiceEngine.state.value
    voiceEngine.setMicMuted(!cur.micMuted)
  }

  fun switchActiveAgentVoice(voiceName: String, speakSample: Boolean = true) {
    val active = activeAgent()
    val updated = active.copy(voiceName = voiceName)
    repository.saveAgent(updated)
    voiceEngine.updateActiveAgent(updated)
    if (speakSample) {
      voiceEngine.speakForAgent(
        "Hello! I am ${updated.name}, speaking with the $voiceName voice.",
        updated,
        activeProvider(),
      )
    }
    _statusBanner.value = "Voice changed to $voiceName"
  }

  fun startLiveVoiceConversation(continuous: Boolean = true) {
    runCatching { appContext.stopService(Intent(appContext, CosmicVoiceForegroundService::class.java)) }
    val active = activeAgent()
    voiceEngine.startVoiceSession(
      agents = agents.value,
      activeAgent = active,
      mode = if (continuous) VoiceListeningMode.ALWAYS else VoiceListeningMode.SINGLE,
      continuous = continuous,
      requireWakeWord = false,
      onInterruptRequested = {
        stopGeneration()
        AccessibilityBridge.emergencyStop()
      },
    ) { transcript, _ ->
      sendMessage(transcript, speakResponse = true)
    }
  }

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
    val cur = voiceEngine.state.value
    if (cur.active && toggleIfActive) {
      closeLiveVoiceConversation()
      return
    }
    openLiveVoiceConversation()
  }

  // --- Application Builder (All Agents: Android APK + Web Apps + Live Preview + Self-Test) ---
  fun activeBuilderProject(): AppBuilderProject =
    builderProjects.value.firstOrNull { it.id == preferences.value.activeBuilderProjectId }
      ?: builderProjects.value.firstOrNull()
      ?: AppBuilderProject()

  fun selectBuilderProject(projectId: String) {
    repository.selectBuilderProject(projectId)
  }

  fun createNewBuilderProject(targetType: BuilderTargetType = BuilderTargetType.ANDROID_APK) {
    val active = activeAgent()
    val fresh = AppBuilderProject(
      name = if (targetType == BuilderTargetType.ANDROID_APK) "New Android App" else "New Web App",
      packageName = "com.cosmic.apps.newapp${System.currentTimeMillis() % 1000}",
      targetType = targetType.name,
      agentId = active.id,
      messages = listOf(
        BuilderMessage(
          role = MessageRole.ASSISTANT,
          agentName = active.name,
          text = "Ready to build a ${targetType.label}. Describe what features, screens, colors, and logic you want!",
        ),
      ),
    )
    repository.saveBuilderProject(fresh)
  }

  fun deleteBuilderProject(projectId: String) {
    repository.deleteBuilderProject(projectId)
  }

  fun switchBuilderTargetType(targetType: BuilderTargetType) {
    val current = activeBuilderProject()
    repository.saveBuilderProject(current.copy(targetType = targetType.name, updatedAtMs = System.currentTimeMillis()))
  }

  fun sendBuilderInstruction(
    rawPrompt: String,
    agentId: String = activeAgent().id,
    targetType: BuilderTargetType = activeBuilderProject().resolvedTargetType(),
  ) {
    val prompt = rawPrompt.trim()
    if (prompt.isBlank()) return
    val agent = agents.value.firstOrNull { it.id == agentId } ?: activeAgent()
    val provider = providers.value.firstOrNull { it.id == agent.providerConfigId } ?: activeProvider()
    val current = activeBuilderProject()

    val withUserMsg = current.copy(
      targetType = targetType.name,
      agentId = agent.id,
      messages = current.messages + BuilderMessage(
        role = MessageRole.USER,
        agentName = "You",
        text = prompt,
      ),
      updatedAtMs = System.currentTimeMillis(),
    )
    repository.saveBuilderProject(withUserMsg)

    builderJob?.cancel()
    builderJob = viewModelScope.launch {
      _builderBusy.value = true
      _builderProgress.value = "${agent.name} is planning your app..."
      try {
        val outcome = builderEngine.generateOrUpdateApp(
          agent = agent,
          provider = provider,
          aiClient = aiClient,
          targetType = targetType,
          instruction = prompt,
          existingProject = current.takeIf { it.files.isNotEmpty() },
          hasApiKey = hasApiKey(provider.id),
          onProgress = { msg -> _builderProgress.value = msg },
        )
        val latest = builderProjects.value.firstOrNull { it.id == withUserMsg.id } ?: withUserMsg
        val updated = latest.copy(
          name = outcome.appName,
          packageName = outcome.packageName,
          targetType = targetType.name,
          agentId = agent.id,
          description = prompt,
          files = outcome.files,
          previewHtml = outcome.previewHtml,
          lastTestReport = outcome.testReport,
          buildLogSteps = outcome.buildSteps,
          messages = latest.messages + BuilderMessage(
            role = MessageRole.ASSISTANT,
            agentName = "${agent.name} • App Builder",
            text = outcome.summary,
          ),
          updatedAtMs = System.currentTimeMillis(),
        )
        repository.saveBuilderProject(updated)
        _statusBanner.value = "${agent.name} built ${updated.name} (${outcome.testReport.scoreLabel})"
      } catch (_: CancellationException) {
        // Cancelled by user
      } catch (t: Throwable) {
        _bannerError.value = t.message ?: "App build failed"
      } finally {
        _builderBusy.value = false
        _builderProgress.value = null
      }
    }
  }

  fun runBuilderStaticTests() {
    val current = activeBuilderProject()
    if (current.files.isEmpty() && current.previewHtml.isBlank()) {
      _bannerError.value = "Build or describe an app first before running tests."
      return
    }
    val report = builderEngine.runStaticVerification(current)
    repository.saveBuilderProject(current.copy(lastTestReport = report, updatedAtMs = System.currentTimeMillis()))
    _statusBanner.value = "Agent self-test: ${report.scoreLabel}"
  }

  fun reportBuilderWebViewRuntimeAudit(auditJson: String) {
    val current = activeBuilderProject()
    val staticRep = current.lastTestReport ?: builderEngine.runStaticVerification(current)
    val merged = builderEngine.mergeWebViewRuntimeAudit(staticRep, auditJson)
    repository.saveBuilderProject(current.copy(lastTestReport = merged, updatedAtMs = System.currentTimeMillis()))
    _statusBanner.value = "Live Preview Agent Test: ${merged.scoreLabel}"
  }

  fun exportBuilderProjectZip() {
    val current = activeBuilderProject()
    if (current.files.isEmpty()) {
      _bannerError.value = "No generated project files yet. Ask an agent to build an app first."
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      runCatching { builderEngine.exportProjectZip(current) }
        .onSuccess { rec ->
          refreshGeneratedFiles()
          repository.saveBuilderProject(
            current.copy(exportedZipPath = rec.localPath, updatedAtMs = System.currentTimeMillis()),
          )
          _statusBanner.value = "Exported ${rec.fileName} to Files Vault & Downloads"
        }
        .onFailure { err ->
          _bannerError.value = err.message ?: "ZIP export failed"
        }
    }
  }

  fun exportBuilderStandaloneHtml() {
    val current = activeBuilderProject()
    if (current.previewHtml.isBlank()) {
      _bannerError.value = "Generate an app preview first."
      return
    }
    viewModelScope.launch(Dispatchers.IO) {
      runCatching { builderEngine.exportStandaloneWebHtml(current) }
        .onSuccess { rec ->
          refreshGeneratedFiles()
          _statusBanner.value = "Exported ${rec.fileName} to Files Vault & Downloads"
        }
        .onFailure { err ->
          _bannerError.value = err.message ?: "HTML export failed"
        }
    }
  }

  fun getSavedGitHubApkToken(): String = keyVault.getSecret(VAULT_GITHUB_PAT)
  fun saveGitHubApkConfig(token: String, repoName: String) {
    if (token.isNotBlank()) keyVault.saveSecret(VAULT_GITHUB_PAT, token.trim())
    appContext.getSharedPreferences("cosmic_builder_prefs", Context.MODE_PRIVATE)
      .edit()
      .putString("github_repo_name", repoName.trim().ifBlank { "legend-built-apps" })
      .apply()
  }

  fun getSavedGitHubRepoName(): String =
    appContext.getSharedPreferences("cosmic_builder_prefs", Context.MODE_PRIVATE)
      .getString("github_repo_name", "legend-built-apps")
      ?.ifBlank { "legend-built-apps" } ?: "legend-built-apps"

  fun buildRealApkOnGitHub(tokenInput: String, repoInput: String) {
    val current = activeBuilderProject()
    if (current.files.isEmpty()) {
      _bannerError.value = "Generate an Android app first before building .APK."
      return
    }
    val token = tokenInput.trim().ifBlank { getSavedGitHubApkToken() }
    val repo = repoInput.trim().ifBlank { getSavedGitHubRepoName() }
    if (token.isBlank()) {
      _bannerError.value = "Enter your GitHub Personal Access Token (repo + workflow scopes) to compile a real .APK."
      return
    }
    saveGitHubApkConfig(token, repo)

    viewModelScope.launch {
      _apkBuildBusy.value = true
      _apkBuildLog.value = "Starting cloud .APK compilation..."
      githubApkBuilder.buildApk(
        project = current,
        githubToken = token,
        repoNameInput = repo,
        onProgress = { msg -> _apkBuildLog.value = msg },
      ).onSuccess { apkRec ->
        refreshGeneratedFiles()
        val latest = builderProjects.value.firstOrNull { it.id == current.id } ?: current
        repository.saveBuilderProject(
          latest.copy(
            builtApkPath = apkRec.localPath,
            messages = latest.messages + BuilderMessage(
              role = MessageRole.ASSISTANT,
              agentName = "APK Compiler",
              text = "Compiled real Android APK: ${apkRec.fileName} (${apkRec.sizeBytes / 1024} KB). Saved in Files Vault & Downloads/LEGEND!",
            ),
            updatedAtMs = System.currentTimeMillis(),
          ),
        )
        _apkBuildLog.value = "Ready: ${apkRec.fileName} (${apkRec.sizeBytes / 1024} KB)"
        _statusBanner.value = "Built ${apkRec.fileName}! Saved to Downloads/LEGEND."
      }.onFailure { err ->
        _apkBuildLog.value = "Build error: ${err.message ?: "Unknown failure"}"
        _bannerError.value = err.message ?: "Cloud APK build failed"
      }
      _apkBuildBusy.value = false
    }
  }

  override fun onCleared() {
    if (!OverlayStateBridge.isRunning.value) {
      voiceEngine.shutdown()
    }
    super.onCleared()
  }

  companion object {
    private const val VAULT_GITHUB_PAT = "github_apk_builder_pat"

    private val exactShortStatuses = setOf(
      "thinking",
      "web searching",
      "terminal",
      "coding",
      "testing",
      "connecting",
      "working",
      "creating",
      "sketching",
      "making first draft",
      "final touch",
      "reading",
      "analyzing",
    )

    fun toShortLiveStatus(raw: String): String {
      val clean = raw.trim()
      if (clean.isBlank()) return "Thinking"
      val lower = clean.lowercase()
      exactShortStatuses.firstOrNull { it == lower }?.let { match ->
        return match.replaceFirstChar { c -> c.uppercase() }
      }
      return when {
        lower.contains("final touch") || lower.contains("auto-fix") || lower.contains("repair") ||
          lower.contains("polish") || lower.contains("verified") || lower.contains("mux") -> "Final touch"
        lower.contains("first draft") || lower.contains("draft") || lower.contains("plan") ||
          lower.contains("architect") || lower.contains("blueprint") -> "Making first draft"
        lower.contains("sketch") || lower.contains("storyboard") || lower.contains("scene") ||
          lower.contains("canvas") -> "Sketching"
        lower.contains("test") || lower.contains("lint") || lower.contains("check") ||
          lower.contains("verify") || lower.contains("audit") -> "Testing"
        lower.contains("terminal") || lower.contains("bash") || lower.contains("shell") -> "Terminal"
        lower.contains("web search") || lower.contains("searching web") || lower.contains("search") -> "Web searching"
        lower.contains("reading") || lower.contains("fetch") || lower.contains("screen") -> "Reading"
        lower.contains("connect") || lower.contains("mcp") || lower.contains("account") ||
          lower.contains("login") -> "Connecting"
        lower.contains("coding") || lower.contains("codex") || lower.contains("writing") ||
          lower.contains("source file") -> "Coding"
        lower.contains("creat") || lower.contains("generat") || lower.contains("render") ||
          lower.contains("build") -> "Creating"
        lower.contains("think") || lower.contains("reason") -> "Thinking"
        else -> "Working"
      }
    }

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
