package com.example.data.local

import android.content.Context
import com.example.data.model.AccountJobStatus
import com.example.data.model.AccountScheduledJob
import com.example.data.model.AgentProfile
import com.example.data.model.AppBuilderProject
import com.example.data.model.AutomationRoutine
import com.example.data.model.BuilderAgentTestReport
import com.example.data.model.BuilderMessage
import com.example.data.model.BuilderProjectFile
import com.example.data.model.BuilderTargetType
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.CloudRelayConfig
import com.example.data.model.CollabMessage
import com.example.data.model.CollabSession
import com.example.data.model.ConnectionStatus
import com.example.data.model.ConnectorKind
import com.example.data.model.ConnectorProfile
import com.example.data.model.DatabaseConfig
import com.example.data.model.DatabaseType
import com.example.data.model.HomeWidgetConfig
import com.example.data.model.McpToolInfo
import com.example.data.model.MessageRole
import com.example.data.model.ProjectWorkspace
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.model.ReasoningLevel
import com.example.data.model.RoutineTriggerType
import com.example.data.model.SkillDefinition
import com.example.data.model.SocialAccountActionLog
import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialAuthMethod
import com.example.data.model.SocialPlatformType
import com.example.data.model.SpecialistAgentRole
import com.example.data.model.ThemeAppearanceMode
import com.example.data.model.UserPreferences
import com.example.data.model.WebhookEventRecord
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class LocalCosmicRepository(context: Context) {
  private val appContext = context.applicationContext
  private val storeFile = File(appContext.filesDir, "cosmic_ram_storage_v1.json")
  private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private val _preferences = MutableStateFlow(UserPreferences())
  val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

  private val _providers = MutableStateFlow<List<ProviderConfig>>(emptyList())
  val providers: StateFlow<List<ProviderConfig>> = _providers.asStateFlow()

  private val _databases = MutableStateFlow<List<DatabaseConfig>>(emptyList())
  val databases: StateFlow<List<DatabaseConfig>> = _databases.asStateFlow()

  private val _agents = MutableStateFlow<List<AgentProfile>>(BuiltInCatalog.defaultAgents)
  val agents: StateFlow<List<AgentProfile>> = _agents.asStateFlow()

  private val _projects = MutableStateFlow<List<ProjectWorkspace>>(BuiltInCatalog.defaultProjects)
  val projects: StateFlow<List<ProjectWorkspace>> = _projects.asStateFlow()

  private val _skills = MutableStateFlow<List<SkillDefinition>>(BuiltInCatalog.defaultSkills)
  val skills: StateFlow<List<SkillDefinition>> = _skills.asStateFlow()

  private val _sessions = MutableStateFlow<List<ChatSession>>(emptyList())
  val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

  private val _messagesBySession = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())

  private val _collabSessions = MutableStateFlow<List<CollabSession>>(emptyList())
  val collabSessions: StateFlow<List<CollabSession>> = _collabSessions.asStateFlow()

  private val _collabMessagesBySession = MutableStateFlow<Map<String, List<CollabMessage>>>(emptyMap())

  private val _homeWidgets = MutableStateFlow<List<HomeWidgetConfig>>(BuiltInCatalog.defaultHomeWidgets)
  val homeWidgets: StateFlow<List<HomeWidgetConfig>> = _homeWidgets.asStateFlow()

  private val _routines = MutableStateFlow<List<AutomationRoutine>>(defaultRoutines())
  val routines: StateFlow<List<AutomationRoutine>> = _routines.asStateFlow()

  private val _builderProjects = MutableStateFlow<List<AppBuilderProject>>(defaultBuilderProjects())
  val builderProjects: StateFlow<List<AppBuilderProject>> = _builderProjects.asStateFlow()

  private val _connectors = MutableStateFlow<List<ConnectorProfile>>(BuiltInCatalog.builtInConnectors)
  val connectors: StateFlow<List<ConnectorProfile>> = _connectors.asStateFlow()

  private val _socialAccounts = MutableStateFlow<List<SocialAccountProfile>>(emptyList())
  val socialAccounts: StateFlow<List<SocialAccountProfile>> = _socialAccounts.asStateFlow()

  private val _accountJobs = MutableStateFlow<List<AccountScheduledJob>>(emptyList())
  val accountJobs: StateFlow<List<AccountScheduledJob>> = _accountJobs.asStateFlow()

  private val _webhookEvents = MutableStateFlow<List<WebhookEventRecord>>(emptyList())
  val webhookEvents: StateFlow<List<WebhookEventRecord>> = _webhookEvents.asStateFlow()

  private val _cloudRelayConfig = MutableStateFlow(CloudRelayConfig())
  val cloudRelayConfig: StateFlow<CloudRelayConfig> = _cloudRelayConfig.asStateFlow()

  init {
    loadFromDiskIntoRam()
  }

  fun observeMessages(sessionId: String): Flow<List<ChatMessage>> =
    _messagesBySession.map { it[sessionId].orEmpty() }

  fun observeCollabMessages(collabSessionId: String): Flow<List<CollabMessage>> =
    _collabMessagesBySession.map { it[collabSessionId].orEmpty() }

  fun updatePreferences(updated: UserPreferences) {
    _preferences.value = updated
    com.example.services.CosmicAppRuntime.setForceOffline(appContext, updated.forceOfflineMode)
    persistAsync()
  }

  fun saveProvider(config: ProviderConfig): Result<String> = runCatching {
    val current = _providers.value.toMutableList()
    val normalized = if (config.active) {
      current.replaceAll { it.copy(active = false) }
      config
    } else config
    val idx = current.indexOfFirst { it.id == normalized.id }
    if (idx >= 0) current[idx] = normalized else current.add(0, normalized)
    _providers.value = current
    persistAsync()
    normalized.id
  }

  fun activateProvider(providerId: String) {
    _providers.value = _providers.value.map { it.copy(active = it.id == providerId) }
    persistAsync()
  }

  fun deleteProvider(providerId: String) {
    val next = _providers.value.filterNot { it.id == providerId }
    _providers.value = if (next.isNotEmpty() && next.none { it.active }) {
      next.mapIndexed { idx, p -> p.copy(active = idx == 0) }
    } else next
    persistAsync()
  }

  fun saveDatabase(config: DatabaseConfig): Result<String> = runCatching {
    val current = _databases.value.toMutableList()
    val updatedList = if (config.active) current.map { it.copy(active = false) }.toMutableList() else current
    val idx = updatedList.indexOfFirst { it.id == config.id }
    if (idx >= 0) updatedList[idx] = config else updatedList.add(config)
    _databases.value = updatedList
    persistAsync()
    config.id
  }

  fun activateDatabase(dbId: String) {
    _databases.value = _databases.value.map { it.copy(active = it.id == dbId) }
    persistAsync()
  }

  fun deleteDatabase(dbId: String) {
    if (dbId == DEFAULT_LOCAL_DB_ID) return
    val next = _databases.value.filterNot { it.id == dbId }
    _databases.value = if (next.none { it.active }) {
      next.map { it.copy(active = it.id == DEFAULT_LOCAL_DB_ID) }
    } else next
    persistAsync()
  }

  fun saveAgent(agent: AgentProfile) {
    val list = _agents.value.toMutableList()
    val idx = list.indexOfFirst { it.id == agent.id }
    if (idx >= 0) list[idx] = agent else list.add(0, agent)
    _agents.value = list
    persistAsync()
  }

  fun deleteAgent(agentId: String) {
    val next = _agents.value.filterNot { it.id == agentId }
    _agents.value = next.ifEmpty { BuiltInCatalog.defaultAgents }
    persistAsync()
  }

  fun saveProject(project: ProjectWorkspace) {
    val list = _projects.value.toMutableList()
    val idx = list.indexOfFirst { it.id == project.id }
    if (idx >= 0) list[idx] = project else list.add(0, project)
    _projects.value = list
    persistAsync()
  }

  fun toggleSkill(skillId: String) {
    _skills.value = _skills.value.map { if (it.id == skillId) it.copy(enabled = !it.enabled) else it }
    persistAsync()
  }

  fun saveSkill(skill: SkillDefinition) {
    val list = _skills.value.toMutableList()
    val idx = list.indexOfFirst { it.id == skill.id }
    if (idx >= 0) list[idx] = skill else list.add(0, skill)
    _skills.value = list
    persistAsync()
  }

  fun createSession(title: String, projectId: String, agentId: String): ChatSession {
    val session = ChatSession(title = title, projectId = projectId, agentId = agentId)
    _sessions.value = listOf(session) + _sessions.value
    _preferences.value = _preferences.value.copy(activeSessionId = session.id)
    persistAsync()
    return session
  }

  fun deleteSession(sessionId: String) {
    val remaining = _sessions.value.filterNot { it.id == sessionId }
    val nextMap = _messagesBySession.value.toMutableMap().apply { remove(sessionId) }
    _messagesBySession.value = nextMap
    if (remaining.isEmpty()) {
      val fresh = ChatSession(id = "chat_welcome", title = "LEGEND Workspace", projectId = "proj_general", agentId = _preferences.value.activeAgentId)
      _sessions.value = listOf(fresh)
      _preferences.value = _preferences.value.copy(activeSessionId = fresh.id)
    } else {
      _sessions.value = remaining
      if (_preferences.value.activeSessionId == sessionId) {
        _preferences.value = _preferences.value.copy(activeSessionId = remaining.first().id)
      }
    }
    persistAsync()
  }

  fun addMessage(message: ChatMessage) {
    val currentMap = _messagesBySession.value.toMutableMap()
    val list = currentMap[message.sessionId].orEmpty() + message
    currentMap[message.sessionId] = list
    _messagesBySession.value = currentMap

    _sessions.value = _sessions.value.map { s ->
      if (s.id == message.sessionId) {
        val autoTitle = if ((s.title == "New LEGEND Chat" || s.title == "New Cosmic Chat") && message.role == MessageRole.USER) {
          message.text.trim().take(34).ifBlank { s.title }
        } else s.title
        s.copy(title = autoTitle, updatedAtMs = System.currentTimeMillis())
      } else s
    }.sortedByDescending { it.updatedAtMs }
    persistAsync()
  }

  fun replaceMessagesFrom(sessionId: String, keepBeforeMessageId: String) {
    val list = _messagesBySession.value[sessionId].orEmpty()
    val idx = list.indexOfFirst { it.id == keepBeforeMessageId }
    if (idx >= 0) {
      val map = _messagesBySession.value.toMutableMap()
      map[sessionId] = list.take(idx)
      _messagesBySession.value = map
      persistAsync()
    }
  }

  fun createCollabSession(
    topic: String,
    agentIds: List<String>,
    maxRounds: Int = 3,
  ): CollabSession {
    val cleanTitle = topic.trim().take(34).ifBlank { "Agent Roundtable" }
    val session = CollabSession(
      title = cleanTitle,
      topic = topic.trim(),
      participantAgentIds = agentIds,
      maxRounds = maxRounds.coerceIn(1, 8),
    )
    _collabSessions.value = listOf(session) + _collabSessions.value
    _preferences.value = _preferences.value.copy(activeCollabSessionId = session.id)
    persistAsync()
    return session
  }

  fun updateCollabSessionConfig(
    sessionId: String,
    agentIds: List<String>,
    topic: String? = null,
    maxRounds: Int? = null,
  ) {
    _collabSessions.value = _collabSessions.value.map { s ->
      if (s.id == sessionId) {
        val nextTopic = topic ?: s.topic
        val nextTitle = if (!topic.isNullOrBlank() && s.title == "Agent Roundtable") topic.trim().take(34) else s.title
        s.copy(
          title = nextTitle,
          topic = nextTopic,
          participantAgentIds = agentIds,
          maxRounds = maxRounds ?: s.maxRounds,
          updatedAtMs = System.currentTimeMillis(),
        )
      } else s
    }
    persistAsync()
  }

  fun addCollabMessage(message: CollabMessage) {
    val map = _collabMessagesBySession.value.toMutableMap()
    map[message.sessionId] = map[message.sessionId].orEmpty() + message
    _collabMessagesBySession.value = map
    _collabSessions.value = _collabSessions.value.map { s ->
      if (s.id == message.sessionId) s.copy(updatedAtMs = System.currentTimeMillis()) else s
    }.sortedByDescending { it.updatedAtMs }
    persistAsync()
  }

  fun saveHomeWidget(widget: HomeWidgetConfig, insertAtIndex: Int? = null) {
    val current = _homeWidgets.value.sortedBy { it.orderIndex }.toMutableList()
    val existingIdx = current.indexOfFirst { it.id == widget.id }
    if (existingIdx >= 0) {
      current.removeAt(existingIdx)
    }
    val targetIdx = (insertAtIndex ?: if (existingIdx >= 0) existingIdx else current.size)
      .coerceIn(0, current.size)
    current.add(targetIdx, widget)
    _homeWidgets.value = current.mapIndexed { idx, w -> w.copy(orderIndex = idx) }
    persistAsync()
  }

  fun moveHomeWidget(widgetId: String, delta: Int) {
    val list = _homeWidgets.value.sortedBy { it.orderIndex }.toMutableList()
    val idx = list.indexOfFirst { it.id == widgetId }
    if (idx < 0) return
    val newIdx = (idx + delta).coerceIn(0, list.lastIndex)
    if (newIdx == idx) return
    val item = list.removeAt(idx)
    list.add(newIdx, item)
    _homeWidgets.value = list.mapIndexed { i, w -> w.copy(orderIndex = i) }
    persistAsync()
  }

  fun resizeHomeWidget(widgetId: String, widthSpan: Int, heightDp: Int) {
    _homeWidgets.value = _homeWidgets.value.map { w ->
      if (w.id == widgetId) {
        w.copy(
          widthSpan = widthSpan.coerceIn(1, 2),
          heightDp = heightDp.coerceIn(120, 440),
        )
      } else w
    }
    persistAsync()
  }

  fun updateHomeWidgetContent(
    widgetId: String,
    cachedAgentOutput: String? = null,
    weatherCity: String? = null,
    cachedWeatherSummary: String? = null,
    noteText: String? = null,
  ) {
    _homeWidgets.value = _homeWidgets.value.map { w ->
      if (w.id == widgetId) {
        w.copy(
          cachedAgentOutput = cachedAgentOutput ?: w.cachedAgentOutput,
          weatherCity = weatherCity ?: w.weatherCity,
          cachedWeatherSummary = cachedWeatherSummary ?: w.cachedWeatherSummary,
          noteText = noteText ?: w.noteText,
          lastUpdatedMs = System.currentTimeMillis(),
        )
      } else w
    }
    persistAsync()
  }

  fun deleteHomeWidget(widgetId: String) {
    _homeWidgets.value = _homeWidgets.value
      .filterNot { it.id == widgetId }
      .sortedBy { it.orderIndex }
      .mapIndexed { idx, w -> w.copy(orderIndex = idx) }
    persistAsync()
  }

  fun saveRoutine(routine: AutomationRoutine) {
    val list = _routines.value.toMutableList()
    val idx = list.indexOfFirst { it.id == routine.id }
    if (idx >= 0) list[idx] = routine else list.add(0, routine)
    _routines.value = list
    persistAsync()
  }

  fun toggleRoutineEnabled(routineId: String) {
    _routines.value = _routines.value.map { if (it.id == routineId) it.copy(enabled = !it.enabled) else it }
    persistAsync()
  }

  fun markRoutineRan(routineId: String, ranAtMs: Long = System.currentTimeMillis()) {
    _routines.value = _routines.value.map { if (it.id == routineId) it.copy(lastRunMs = ranAtMs) else it }
    persistAsync()
  }

  fun deleteRoutine(routineId: String) {
    _routines.value = _routines.value.filterNot { it.id == routineId }
    persistAsync()
  }

  fun deleteCollabSession(sessionId: String) {
    val remaining = _collabSessions.value.filterNot { it.id == sessionId }
    val map = _collabMessagesBySession.value.toMutableMap().apply { remove(sessionId) }
    _collabMessagesBySession.value = map
    if (remaining.isEmpty()) {
      val fresh = defaultCollabSessions().first()
      _collabSessions.value = listOf(fresh)
      _preferences.value = _preferences.value.copy(activeCollabSessionId = fresh.id)
    } else {
      _collabSessions.value = remaining
      if (_preferences.value.activeCollabSessionId == sessionId) {
        _preferences.value = _preferences.value.copy(activeCollabSessionId = remaining.first().id)
      }
    }
    persistAsync()
  }

  fun clearAllMemoryCacheNotice(): Int = _messagesBySession.value.values.sumOf { it.size }

  fun saveBuilderProject(project: AppBuilderProject) {
    val updated = project.copy(updatedAtMs = System.currentTimeMillis())
    val list = _builderProjects.value.toMutableList()
    val idx = list.indexOfFirst { it.id == updated.id }
    if (idx >= 0) list[idx] = updated else list.add(0, updated)
    _builderProjects.value = list.sortedByDescending { it.updatedAtMs }
    _preferences.value = _preferences.value.copy(activeBuilderProjectId = updated.id)
    persistAsync()
  }

  fun selectBuilderProject(projectId: String) {
    _preferences.value = _preferences.value.copy(activeBuilderProjectId = projectId)
    persistAsync()
  }

  fun deleteBuilderProject(projectId: String) {
    val remaining = _builderProjects.value.filterNot { it.id == projectId }
    _builderProjects.value = remaining.ifEmpty { defaultBuilderProjects() }
    if (_preferences.value.activeBuilderProjectId == projectId) {
      _preferences.value = _preferences.value.copy(activeBuilderProjectId = _builderProjects.value.first().id)
    }
    persistAsync()
  }

  fun saveConnector(connector: ConnectorProfile) {
    val list = _connectors.value.toMutableList()
    val idx = list.indexOfFirst { it.id == connector.id }
    if (idx >= 0) list[idx] = connector else list.add(0, connector)
    _connectors.value = list
    persistAsync()
  }

  fun toggleConnectorEnabled(connectorId: String, enabled: Boolean? = null) {
    _connectors.value = _connectors.value.map { c ->
      if (c.id == connectorId) c.copy(enabled = enabled ?: !c.enabled) else c
    }
    persistAsync()
  }

  fun deleteConnector(connectorId: String) {
    val target = _connectors.value.firstOrNull { it.id == connectorId } ?: return
    if (target.id in BuiltInCatalog.builtInConnectors.map { it.id }) {
      val baseline = BuiltInCatalog.builtInConnectors.first { it.id == target.id }
      saveConnector(baseline)
    } else {
      _connectors.value = _connectors.value.filterNot { it.id == connectorId }
      persistAsync()
    }
  }

  fun saveSocialAccount(account: SocialAccountProfile) {
    val list = _socialAccounts.value.toMutableList()
    val idx = list.indexOfFirst { it.id == account.id }
    if (idx >= 0) list[idx] = account else list.add(0, account)
    _socialAccounts.value = list
    persistAsync()
  }

  fun appendSocialAccountLog(accountId: String, log: SocialAccountActionLog) {
    _socialAccounts.value = _socialAccounts.value.map { acc ->
      if (acc.id == accountId) {
        acc.copy(
          lastHandledAtMs = log.timestampMs,
          recentLogs = (listOf(log) + acc.recentLogs).take(30),
        )
      } else acc
    }
    persistAsync()
  }

  fun deleteSocialAccount(accountId: String) {
    _socialAccounts.value = _socialAccounts.value.filterNot { it.id == accountId }
    _accountJobs.value = _accountJobs.value.filterNot { it.accountId == accountId }
    _webhookEvents.value = _webhookEvents.value.filterNot { it.accountId == accountId }
    persistAsync()
  }

  fun saveAccountJob(job: AccountScheduledJob) {
    val list = _accountJobs.value.toMutableList()
    val idx = list.indexOfFirst { it.id == job.id }
    if (idx >= 0) list[idx] = job else list.add(0, job)
    _accountJobs.value = list.take(80)
    persistAsync()
  }

  fun deleteAccountJob(jobId: String) {
    _accountJobs.value = _accountJobs.value.filterNot { it.id == jobId }
    persistAsync()
  }

  fun saveWebhookEvent(event: WebhookEventRecord) {
    val list = _webhookEvents.value.toMutableList()
    val idx = list.indexOfFirst { it.id == event.id }
    if (idx >= 0) list[idx] = event else list.add(0, event)
    _webhookEvents.value = list.take(100)
    persistAsync()
  }

  fun updateCloudRelayConfig(config: CloudRelayConfig) {
    _cloudRelayConfig.value = config
    persistAsync()
  }

  fun exportWorkspaceSnapshotJson(): String {
    val root = JSONObject()
    root.put("preferences", prefsToJson(_preferences.value))
    root.put("providers", providersToJson(_providers.value))
    root.put("agents", agentsToJson(_agents.value))
    root.put("projects", projectsToJson(_projects.value))
    root.put("skills", skillsToJson(_skills.value))
    root.put("sessions", sessionsToJson(_sessions.value))
    root.put("messages", messagesMapToJson(_messagesBySession.value))
    root.put("collabSessions", collabSessionsToJson(_collabSessions.value))
    root.put("collabMessages", collabMessagesMapToJson(_collabMessagesBySession.value))
    root.put("homeWidgets", homeWidgetsToJson(_homeWidgets.value))
    root.put("routines", routinesToJson(_routines.value))
    root.put("connectors", connectorsToJson(_connectors.value))
    root.put("socialAccounts", socialAccountsToJson(_socialAccounts.value))
    root.put("accountJobs", accountJobsToJson(_accountJobs.value))
    root.put("webhookEvents", webhookEventsToJson(_webhookEvents.value))
    root.put("cloudRelayConfig", cloudRelayToJson(_cloudRelayConfig.value))
    return root.toString()
  }

  fun importWorkspaceSnapshotJson(rawJson: String): Result<Unit> = runCatching {
    val root = JSONObject(rawJson)
    root.optJSONObject("preferences")?.let { _preferences.value = jsonToPrefs(it) }
    root.optJSONArray("providers")?.let { _providers.value = jsonToProviders(it) }
    root.optJSONArray("agents")?.let { arr ->
      val parsed = jsonToAgents(arr)
      if (parsed.isNotEmpty()) _agents.value = parsed
    }
    root.optJSONArray("projects")?.let { arr ->
      val parsed = jsonToProjects(arr)
      if (parsed.isNotEmpty()) _projects.value = parsed
    }
    root.optJSONArray("skills")?.let { arr ->
      val parsed = jsonToSkills(arr)
      if (parsed.isNotEmpty()) _skills.value = parsed
    }
    root.optJSONArray("sessions")?.let { arr ->
      val parsed = jsonToSessions(arr)
      if (parsed.isNotEmpty()) _sessions.value = parsed
    }
    root.optJSONObject("messages")?.let { obj ->
      _messagesBySession.value = jsonToMessagesMap(obj)
    }
    root.optJSONArray("collabSessions")?.let { arr ->
      val parsed = jsonToCollabSessions(arr)
      if (parsed.isNotEmpty()) _collabSessions.value = parsed
    }
    root.optJSONObject("collabMessages")?.let { obj ->
      _collabMessagesBySession.value = jsonToCollabMessagesMap(obj)
    }
    root.optJSONArray("homeWidgets")?.let { arr ->
      _homeWidgets.value = jsonToHomeWidgets(arr)
    }
    root.optJSONArray("routines")?.let { arr ->
      _routines.value = jsonToRoutines(arr)
    }
    persistAsync()
  }

  private fun loadFromDiskIntoRam() {
    if (!storeFile.exists()) {
      seedDefaults()
      return
    }
    runCatching {
      val root = JSONObject(storeFile.readText())
      _preferences.value = root.optJSONObject("preferences")?.let(::jsonToPrefs) ?: UserPreferences()
      _providers.value = root.optJSONArray("providers")?.let(::jsonToProviders) ?: defaultProviders()
      val dbList = root.optJSONArray("databases")?.let(::jsonToDatabases).orEmpty()
      _databases.value = if (dbList.isEmpty()) defaultDatabases() else dbList
      _agents.value = root.optJSONArray("agents")?.let(::jsonToAgents)?.takeIf { it.isNotEmpty() } ?: BuiltInCatalog.defaultAgents
      _projects.value = root.optJSONArray("projects")?.let(::jsonToProjects)?.takeIf { it.isNotEmpty() } ?: BuiltInCatalog.defaultProjects
      _skills.value = root.optJSONArray("skills")?.let(::jsonToSkills)?.takeIf { it.isNotEmpty() } ?: BuiltInCatalog.defaultSkills
      val loadedSessions = root.optJSONArray("sessions")?.let(::jsonToSessions).orEmpty()
      _sessions.value = if (loadedSessions.isEmpty()) defaultSessions() else loadedSessions
      _messagesBySession.value = root.optJSONObject("messages")?.let(::jsonToMessagesMap) ?: defaultMessagesMap()
      val loadedCollab = root.optJSONArray("collabSessions")?.let(::jsonToCollabSessions).orEmpty()
      _collabSessions.value = if (loadedCollab.isEmpty()) defaultCollabSessions() else loadedCollab
      _collabMessagesBySession.value = root.optJSONObject("collabMessages")?.let(::jsonToCollabMessagesMap) ?: emptyMap()
      _homeWidgets.value = if (root.has("homeWidgets")) {
        root.optJSONArray("homeWidgets")?.let(::jsonToHomeWidgets).orEmpty()
      } else {
        BuiltInCatalog.defaultHomeWidgets
      }
      _routines.value = if (root.has("routines")) {
        root.optJSONArray("routines")?.let(::jsonToRoutines).orEmpty()
      } else {
        defaultRoutines()
      }
      _builderProjects.value = if (root.has("builderProjects")) {
        root.optJSONArray("builderProjects")?.let(::jsonToBuilderProjects)?.takeIf { it.isNotEmpty() }
          ?: defaultBuilderProjects()
      } else {
        defaultBuilderProjects()
      }
      _connectors.value = if (root.has("connectors")) {
        val loadedConn = root.optJSONArray("connectors")?.let(::jsonToConnectors).orEmpty()
        if (loadedConn.isEmpty()) BuiltInCatalog.builtInConnectors else {
          val existingIds = loadedConn.map { it.id }.toSet()
          loadedConn + BuiltInCatalog.builtInConnectors.filter { it.id !in existingIds }
        }
      } else {
        BuiltInCatalog.builtInConnectors
      }
      _socialAccounts.value = if (root.has("socialAccounts")) {
        root.optJSONArray("socialAccounts")?.let(::jsonToSocialAccounts).orEmpty()
      } else {
        emptyList()
      }
      _accountJobs.value = if (root.has("accountJobs")) {
        root.optJSONArray("accountJobs")?.let(::jsonToAccountJobs).orEmpty()
      } else {
        emptyList()
      }
      _webhookEvents.value = if (root.has("webhookEvents")) {
        root.optJSONArray("webhookEvents")?.let(::jsonToWebhookEvents).orEmpty()
      } else {
        emptyList()
      }
      _cloudRelayConfig.value = root.optJSONObject("cloudRelayConfig")?.let(::jsonToCloudRelay) ?: CloudRelayConfig()
      migrateCosmicToLegendIfNeeded()
      migrateAstraDefaultBrainIfNeeded()
      com.example.services.CosmicAppRuntime.setForceOffline(appContext, _preferences.value.forceOfflineMode)
    }.onFailure {
      seedDefaults()
    }
  }

  private fun migrateCosmicToLegendIfNeeded() {
    val migPrefs = appContext.getSharedPreferences("legend_migration_prefs", Context.MODE_PRIVATE)
    if (migPrefs.getBoolean("legend_v1_migrated", false)) return

    var changed = false
    val curPrefs = _preferences.value
    val nextTheme = if (curPrefs.activeThemeId == "cosmic_nebula") "legend_crimson" else curPrefs.activeThemeId
    val nextPreset = if (curPrefs.animationPreset == "COSMIC") "LEGEND" else curPrefs.animationPreset
    if (nextTheme != curPrefs.activeThemeId || nextPreset != curPrefs.animationPreset) {
      _preferences.value = curPrefs.copy(activeThemeId = nextTheme, animationPreset = nextPreset)
      changed = true
    }

    val updatedAgents = _agents.value.map { ag ->
      if (ag.id == "agent_cosmic_default" && ag.name.equals("Cosmic", ignoreCase = true)) {
        changed = true
        ag.copy(
          name = "Legend",
          wakeWord = if (ag.wakeWord.equals("Cosmic", ignoreCase = true)) "Legend" else ag.wakeWord,
          voiceName = if (ag.voiceName == "en-US-Standard") "Orus (Deep Male • Natural)" else ag.voiceName,
        )
      } else ag
    }
    if (changed) {
      _agents.value = updatedAgents
      persistAsync()
    }
    migPrefs.edit().putBoolean("legend_v1_migrated", true).apply()
  }

  private fun migrateAstraDefaultBrainIfNeeded() {
    val migPrefs = appContext.getSharedPreferences("legend_migration_prefs", Context.MODE_PRIVATE)
    if (migPrefs.getBoolean("astra_brain_v1_migrated", false)) return

    val currentProviders = _providers.value
    val hasAstra = currentProviders.any { it.resolvedType() == ProviderType.GPT6_ASTRA }
    if (!hasAstra) {
      val astraProv = defaultProviders().first()
      val onlyDefaultGemini = currentProviders.size == 1 && currentProviders.first().id == "prov_gemini_default"
      val updatedList = if (onlyDefaultGemini) {
        listOf(astraProv) + currentProviders.map { it.copy(active = false) }
      } else {
        listOf(astraProv.copy(active = currentProviders.none { it.active })) + currentProviders
      }
      _providers.value = updatedList
      if (onlyDefaultGemini) {
        _agents.value = _agents.value.map { ag ->
          if (ag.providerConfigId == "prov_gemini_default") {
            ag.copy(
              providerConfigId = astraProv.id,
              providerType = ProviderType.GPT6_ASTRA.name,
              modelId = if (ag.id == "agent_jarvis_ops") "legend-reasoning-max" else "legend-core",
            )
          } else ag
        }
      }
      persistAsync()
    }
    migPrefs.edit().putBoolean("astra_brain_v1_migrated", true).apply()
  }

  private fun seedDefaults() {
    _providers.value = defaultProviders()
    _databases.value = defaultDatabases()
    _agents.value = BuiltInCatalog.defaultAgents
    _projects.value = BuiltInCatalog.defaultProjects
    _skills.value = BuiltInCatalog.defaultSkills
    _sessions.value = defaultSessions()
    _messagesBySession.value = defaultMessagesMap()
    _collabSessions.value = defaultCollabSessions()
    _collabMessagesBySession.value = emptyMap()
    _homeWidgets.value = BuiltInCatalog.defaultHomeWidgets
    _routines.value = defaultRoutines()
    _builderProjects.value = defaultBuilderProjects()
    _connectors.value = BuiltInCatalog.builtInConnectors
    _socialAccounts.value = emptyList()
    _accountJobs.value = emptyList()
    _webhookEvents.value = emptyList()
    _cloudRelayConfig.value = CloudRelayConfig()
    _preferences.value = UserPreferences()
    persistAsync()
  }

  private fun defaultProviders(): List<ProviderConfig> = listOf(
    ProviderConfig(
      id = "prov_astra_default",
      displayName = "LEGEND",
      providerType = ProviderType.GPT6_ASTRA.name,
      baseUrl = ProviderType.GPT6_ASTRA.defaultBaseUrl,
      selectedModel = "legend-core",
      active = true,
    ),
  )

  private fun defaultDatabases(): List<DatabaseConfig> = listOf(
    DatabaseConfig(
      id = DEFAULT_LOCAL_DB_ID,
      displayName = "Mobile Storage + RAM",
      databaseType = DatabaseType.LOCAL_MOBILE.name,
      endpointUrl = DatabaseType.LOCAL_MOBILE.defaultEndpoint,
      tableName = DatabaseType.LOCAL_MOBILE.defaultTable,
      active = true,
      connectionStatus = ConnectionStatus.LOCAL_ONLY.name,
    ),
  )

  private fun defaultSessions(): List<ChatSession> = listOf(
    ChatSession(
      id = "chat_welcome",
      title = "LEGEND Workspace",
      projectId = "proj_general",
      agentId = "agent_cosmic_default",
    ),
  )

  private fun defaultMessagesMap(): Map<String, List<ChatMessage>> = mapOf(
    "chat_welcome" to listOf(
      ChatMessage(
        id = "msg_welcome_1",
        sessionId = "chat_welcome",
        role = MessageRole.ASSISTANT,
        agentName = "Legend",
        text = "Welcome to LEGEND! Chat normally with zero API key setup, inspect files or images, run autonomous plans in LEGEND Hub, or connect your own model endpoints anytime.",
      ),
    ),
  )

  private fun defaultCollabSessions(): List<CollabSession> = listOf(
    CollabSession(
      id = "collab_welcome",
      title = "Agent Roundtable",
      topic = "",
      participantAgentIds = BuiltInCatalog.defaultAgents.map { it.id },
      maxRounds = 3,
    ),
  )

  private fun persistAsync() {
    val snapshot = JSONObject().apply {
      put("preferences", prefsToJson(_preferences.value))
      put("providers", providersToJson(_providers.value))
      put("databases", databasesToJson(_databases.value))
      put("agents", agentsToJson(_agents.value))
      put("projects", projectsToJson(_projects.value))
      put("skills", skillsToJson(_skills.value))
      put("sessions", sessionsToJson(_sessions.value))
      put("messages", messagesMapToJson(_messagesBySession.value))
      put("collabSessions", collabSessionsToJson(_collabSessions.value))
      put("collabMessages", collabMessagesMapToJson(_collabMessagesBySession.value))
      put("homeWidgets", homeWidgetsToJson(_homeWidgets.value))
      put("routines", routinesToJson(_routines.value))
      put("builderProjects", builderProjectsToJson(_builderProjects.value))
      put("connectors", connectorsToJson(_connectors.value))
      put("socialAccounts", socialAccountsToJson(_socialAccounts.value))
      put("accountJobs", accountJobsToJson(_accountJobs.value))
      put("webhookEvents", webhookEventsToJson(_webhookEvents.value))
      put("cloudRelayConfig", cloudRelayToJson(_cloudRelayConfig.value))
    }.toString()

    ioScope.launch {
      runCatching {
        val tmp = File(storeFile.parentFile, "cosmic_ram_storage_v1.tmp")
        tmp.writeText(snapshot)
        tmp.renameTo(storeFile)
      }
    }
  }

  private fun prefsToJson(p: UserPreferences) = JSONObject().apply {
    put("activeThemeId", p.activeThemeId)
    put("themeAppearanceMode", p.themeAppearanceMode)
    put("activeAgentId", p.activeAgentId)
    put("activeProjectId", p.activeProjectId)
    put("activeSessionId", p.activeSessionId)
    put("activeCollabSessionId", p.activeCollabSessionId)
    put("activeBuilderProjectId", p.activeBuilderProjectId)
    put("animationPreset", p.animationPreset)
    put("animationSpeed", p.animationSpeed.toDouble())
    put("animationIntensity", p.animationIntensity.toDouble())
    put("customMediaUri", p.customMediaUri)
    put("chatBackgroundUri", p.chatBackgroundUri)
    put("fontScale", p.fontScale.toDouble())
    put("floatingBallEnabled", p.floatingBallEnabled)
    put("thinkHarderDefault", p.thinkHarderDefault)
    put("useDynamicSystemColor", p.useDynamicSystemColor)
    put("forceOfflineMode", p.forceOfflineMode)
    put("reasoningLevel", p.reasoningLevel)
    put("fallbackChainEnabled", p.fallbackChainEnabled)
    put("fineTuneEndpointUrl", p.fineTuneEndpointUrl)
  }

  private fun jsonToPrefs(o: JSONObject) = UserPreferences(
    activeThemeId = o.optString("activeThemeId", "legend_crimson"),
    themeAppearanceMode = o.optString("themeAppearanceMode", ThemeAppearanceMode.SYSTEM.name),
    activeAgentId = o.optString("activeAgentId", "agent_cosmic_default"),
    activeProjectId = o.optString("activeProjectId", "proj_general"),
    activeSessionId = o.optString("activeSessionId", "chat_welcome"),
    activeCollabSessionId = o.optString("activeCollabSessionId", "collab_welcome"),
    activeBuilderProjectId = o.optString("activeBuilderProjectId", "builder_welcome"),
    animationPreset = o.optString("animationPreset", "LEGEND"),
    animationSpeed = o.optDouble("animationSpeed", 1.0).toFloat(),
    animationIntensity = o.optDouble("animationIntensity", 0.95).toFloat(),
    customMediaUri = o.optString("customMediaUri", ""),
    chatBackgroundUri = o.optString("chatBackgroundUri", ""),
    fontScale = o.optDouble("fontScale", 1.0).toFloat(),
    floatingBallEnabled = o.optBoolean("floatingBallEnabled", false),
    thinkHarderDefault = o.optBoolean("thinkHarderDefault", false),
    useDynamicSystemColor = o.optBoolean("useDynamicSystemColor", false),
    forceOfflineMode = o.optBoolean("forceOfflineMode", false),
    reasoningLevel = ReasoningLevel.safeValueOf(o.optString("reasoningLevel", ReasoningLevel.HIGH.name)).name,
    fallbackChainEnabled = o.optBoolean("fallbackChainEnabled", true),
    fineTuneEndpointUrl = o.optString("fineTuneEndpointUrl", ""),
  )

  private fun providersToJson(list: List<ProviderConfig>) = JSONArray().apply {
    list.forEach { p ->
      put(JSONObject().apply {
        put("id", p.id)
        put("displayName", p.displayName)
        put("providerType", p.providerType)
        put("baseUrl", p.baseUrl)
        put("selectedModel", p.selectedModel)
        put("active", p.active)
        put("temperature", p.temperature.toDouble())
      })
    }
  }

  private fun jsonToProviders(arr: JSONArray): List<ProviderConfig> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    val rawDisplayName = o.optString("displayName", "AI Provider")
    val rawModel = o.optString("selectedModel", "legend-core")
    val rawBase = o.optString("baseUrl", ProviderType.GPT6_ASTRA.defaultBaseUrl)
    ProviderConfig(
      id = o.optString("id"),
      displayName = if (rawDisplayName == "GPT-6 Astra Brain" || rawDisplayName == "LEGEND Brain") "LEGEND" else rawDisplayName,
      providerType = o.optString("providerType", ProviderType.GPT6_ASTRA.name),
      baseUrl = if (rawBase == "local://astra-brain" || rawBase == "local://legend-brain") ProviderType.GPT6_ASTRA.defaultBaseUrl else rawBase,
      selectedModel = when (rawModel) {
        "gpt-6-astra", "legend-brain" -> "legend-core"
        "astra-reasoning-max" -> "legend-reasoning-max"
        "astra-vision-pro" -> "legend-vision-pro"
        else -> rawModel
      },
      active = o.optBoolean("active", false),
      temperature = o.optDouble("temperature", 0.7).toFloat(),
    )
  }

  private fun databasesToJson(list: List<DatabaseConfig>) = JSONArray().apply {
    list.forEach { d ->
      put(JSONObject().apply {
        put("id", d.id)
        put("displayName", d.displayName)
        put("databaseType", d.databaseType)
        put("endpointUrl", d.endpointUrl)
        put("tableName", d.tableName)
        put("active", d.active)
        put("autoSync", d.autoSync)
        put("connectionStatus", d.connectionStatus)
        put("lastSyncMs", d.lastSyncMs)
        put("lastError", d.lastError)
      })
    }
  }

  private fun jsonToDatabases(arr: JSONArray): List<DatabaseConfig> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    DatabaseConfig(
      id = o.optString("id", DEFAULT_LOCAL_DB_ID),
      displayName = o.optString("displayName", "Mobile Storage + RAM"),
      databaseType = o.optString("databaseType", DatabaseType.LOCAL_MOBILE.name),
      endpointUrl = o.optString("endpointUrl", DatabaseType.LOCAL_MOBILE.defaultEndpoint),
      tableName = o.optString("tableName", DatabaseType.LOCAL_MOBILE.defaultTable),
      active = o.optBoolean("active", false),
      autoSync = o.optBoolean("autoSync", false),
      connectionStatus = o.optString("connectionStatus", ConnectionStatus.LOCAL_ONLY.name),
      lastSyncMs = o.optLong("lastSyncMs", 0L),
      lastError = o.optString("lastError", ""),
    )
  }

  private fun agentsToJson(list: List<AgentProfile>) = JSONArray().apply {
    list.forEach { a ->
      put(JSONObject().apply {
        put("id", a.id)
        put("name", a.name)
        put("avatarKey", a.avatarKey)
        put("providerConfigId", a.providerConfigId)
        put("providerType", a.providerType)
        put("modelId", a.modelId)
        put("personality", a.personality)
        put("wakeWord", a.wakeWord)
        put("voiceName", a.voiceName)
        put("active", a.active)
        put("allowWebSearch", a.allowWebSearch)
        put("allowTerminalCodex", a.allowTerminalCodex)
        put("specialistRole", a.specialistRole)
        put("enableSharedBrainMemory", a.enableSharedBrainMemory)
      })
    }
  }

  private fun jsonToAgents(arr: JSONArray): List<AgentProfile> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    val rawModel = o.optString("modelId", "legend-core")
    val rawPersonality = o.optString("personality", "")
    AgentProfile(
      id = o.optString("id"),
      name = o.optString("name", "Legend"),
      avatarKey = o.optString("avatarKey", "orb_crimson"),
      providerConfigId = o.optString("providerConfigId", "prov_astra_default"),
      providerType = o.optString("providerType", ProviderType.GPT6_ASTRA.name),
      modelId = when (rawModel) {
        "gpt-6-astra", "legend-brain" -> "legend-core"
        "astra-reasoning-max" -> "legend-reasoning-max"
        "astra-vision-pro" -> "legend-vision-pro"
        else -> rawModel
      },
      personality = rawPersonality
        .replace("GPT-6 Astra Brain", "LEGEND")
        .replace("LEGEND Brain", "LEGEND"),
      wakeWord = o.optString("wakeWord", "Legend"),
      voiceName = o.optString("voiceName", "Orus (Deep Male • Natural)"),
      active = o.optBoolean("active", true),
      allowWebSearch = o.optBoolean("allowWebSearch", true),
      allowTerminalCodex = o.optBoolean("allowTerminalCodex", true),
      specialistRole = SpecialistAgentRole.safeValueOf(o.optString("specialistRole", SpecialistAgentRole.MAIN_INTELLIGENCE.name)).name,
      enableSharedBrainMemory = o.optBoolean("enableSharedBrainMemory", true),
    )
  }

  private fun projectsToJson(list: List<ProjectWorkspace>) = JSONArray().apply {
    list.forEach { p ->
      put(JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("description", p.description)
        put("systemInstruction", p.systemInstruction)
        put("updatedAtMs", p.updatedAtMs)
      })
    }
  }

  private fun jsonToProjects(arr: JSONArray): List<ProjectWorkspace> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    ProjectWorkspace(
      id = o.optString("id"),
      name = o.optString("name", "Workspace"),
      description = o.optString("description", ""),
      systemInstruction = o.optString("systemInstruction", ""),
      updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
    )
  }

  private fun skillsToJson(list: List<SkillDefinition>) = JSONArray().apply {
    list.forEach { s ->
      put(JSONObject().apply {
        put("id", s.id)
        put("name", s.name)
        put("summary", s.summary)
        put("promptTemplate", s.promptTemplate)
        put("enabled", s.enabled)
      })
    }
  }

  private fun jsonToSkills(arr: JSONArray): List<SkillDefinition> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    SkillDefinition(
      id = o.optString("id"),
      name = o.optString("name", "Skill"),
      summary = o.optString("summary", ""),
      promptTemplate = o.optString("promptTemplate", ""),
      enabled = o.optBoolean("enabled", true),
    )
  }

  private fun sessionsToJson(list: List<ChatSession>) = JSONArray().apply {
    list.forEach { s ->
      put(JSONObject().apply {
        put("id", s.id)
        put("title", s.title)
        put("projectId", s.projectId)
        put("agentId", s.agentId)
        put("updatedAtMs", s.updatedAtMs)
      })
    }
  }

  private fun jsonToSessions(arr: JSONArray): List<ChatSession> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    ChatSession(
      id = o.optString("id"),
      title = o.optString("title", "LEGEND Chat"),
      projectId = o.optString("projectId", "proj_general"),
      agentId = o.optString("agentId", "agent_cosmic_default"),
      updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
    )
  }

  private fun messagesMapToJson(map: Map<String, List<ChatMessage>>) = JSONObject().apply {
    map.forEach { (sid, msgs) ->
      val arr = JSONArray()
      msgs.takeLast(120).forEach { m ->
        arr.put(JSONObject().apply {
          put("id", m.id)
          put("sessionId", m.sessionId)
          put("role", m.role.name)
          put("text", m.text)
          put("agentName", m.agentName)
          put("createdAtMs", m.createdAtMs)
          put("attachmentNames", JSONArray(m.attachmentNames))
          put("isTaskLog", m.isTaskLog)
          put("generatedFilePath", m.generatedFilePath)
          put("generatedFileName", m.generatedFileName)
          put("generatedMediaMime", m.generatedMediaMime)
          put("toolTraceSummary", m.toolTraceSummary)
          put("builderProjectId", m.builderProjectId)
        })
      }
      put(sid, arr)
    }
  }

  private fun jsonToMessagesMap(obj: JSONObject): Map<String, List<ChatMessage>> {
    val out = linkedMapOf<String, List<ChatMessage>>()
    obj.keys().forEach { sid ->
      val arr = obj.optJSONArray(sid) ?: return@forEach
      val list = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val namesArr = o.optJSONArray("attachmentNames")
        val names = if (namesArr != null) (0 until namesArr.length()).map { namesArr.optString(it) } else emptyList()
        ChatMessage(
          id = o.optString("id"),
          sessionId = o.optString("sessionId", sid),
          role = runCatching { MessageRole.valueOf(o.optString("role", "ASSISTANT")) }.getOrDefault(MessageRole.ASSISTANT),
          text = o.optString("text", ""),
          agentName = o.optString("agentName", "Legend"),
          createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
          attachmentNames = names,
          isTaskLog = o.optBoolean("isTaskLog", false),
          generatedFilePath = o.optString("generatedFilePath", ""),
          generatedFileName = o.optString("generatedFileName", ""),
          generatedMediaMime = o.optString("generatedMediaMime", ""),
          toolTraceSummary = o.optString("toolTraceSummary", ""),
          builderProjectId = o.optString("builderProjectId", ""),
        )
      }
      out[sid] = list
    }
    return out
  }

  private fun collabSessionsToJson(list: List<CollabSession>) = JSONArray().apply {
    list.forEach { s ->
      put(JSONObject().apply {
        put("id", s.id)
        put("title", s.title)
        put("topic", s.topic)
        put("participantAgentIds", JSONArray(s.participantAgentIds))
        put("maxRounds", s.maxRounds)
        put("updatedAtMs", s.updatedAtMs)
      })
    }
  }

  private fun jsonToCollabSessions(arr: JSONArray): List<CollabSession> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    val pArr = o.optJSONArray("participantAgentIds")
    val pIds = if (pArr != null) (0 until pArr.length()).map { pArr.optString(it) } else emptyList()
    CollabSession(
      id = o.optString("id"),
      title = o.optString("title", "Agent Roundtable"),
      topic = o.optString("topic", ""),
      participantAgentIds = pIds,
      maxRounds = o.optInt("maxRounds", 3),
      updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
    )
  }

  private fun collabMessagesMapToJson(map: Map<String, List<CollabMessage>>) = JSONObject().apply {
    map.forEach { (sid, msgs) ->
      val arr = JSONArray()
      msgs.takeLast(160).forEach { m ->
        arr.put(JSONObject().apply {
          put("id", m.id)
          put("sessionId", m.sessionId)
          put("senderName", m.senderName)
          put("senderAgentId", m.senderAgentId)
          put("isUser", m.isUser)
          put("modelId", m.modelId)
          put("text", m.text)
          put("createdAtMs", m.createdAtMs)
          put("generatedFilePath", m.generatedFilePath)
          put("generatedFileName", m.generatedFileName)
          put("generatedMediaMime", m.generatedMediaMime)
        })
      }
      put(sid, arr)
    }
  }

  private fun jsonToCollabMessagesMap(obj: JSONObject): Map<String, List<CollabMessage>> {
    val out = linkedMapOf<String, List<CollabMessage>>()
    obj.keys().forEach { sid ->
      val arr = obj.optJSONArray(sid) ?: return@forEach
      val list = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        CollabMessage(
          id = o.optString("id"),
          sessionId = o.optString("sessionId", sid),
          senderName = o.optString("senderName", "Agent"),
          senderAgentId = o.optString("senderAgentId", ""),
          isUser = o.optBoolean("isUser", false),
          modelId = o.optString("modelId", ""),
          text = o.optString("text", ""),
          createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
          generatedFilePath = o.optString("generatedFilePath", ""),
          generatedFileName = o.optString("generatedFileName", ""),
          generatedMediaMime = o.optString("generatedMediaMime", ""),
        )
      }
      out[sid] = list
    }
    return out
  }

  private fun homeWidgetsToJson(list: List<HomeWidgetConfig>) = JSONArray().apply {
    list.sortedBy { it.orderIndex }.forEach { w ->
      put(JSONObject().apply {
        put("id", w.id)
        put("title", w.title)
        put("kind", w.kind)
        put("inbuiltType", w.inbuiltType)
        put("webUrl", w.webUrl)
        put("appWidgetId", w.appWidgetId)
        put("appWidgetProviderPackage", w.appWidgetProviderPackage)
        put("appWidgetProviderClass", w.appWidgetProviderClass)
        put("appWidgetLabel", w.appWidgetLabel)
        put("agentId", w.agentId)
        put("agentPrompt", w.agentPrompt)
        put("cachedAgentOutput", w.cachedAgentOutput)
        put("weatherCity", w.weatherCity)
        put("cachedWeatherSummary", w.cachedWeatherSummary)
        put("noteText", w.noteText)
        put("lastUpdatedMs", w.lastUpdatedMs)
        put("widthSpan", w.widthSpan)
        put("heightDp", w.heightDp)
        put("orderIndex", w.orderIndex)
        put("autoRefreshMinutes", w.autoRefreshMinutes)
      })
    }
  }

  private fun jsonToHomeWidgets(arr: JSONArray): List<HomeWidgetConfig> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    HomeWidgetConfig(
      id = o.optString("id"),
      title = o.optString("title", "Widget"),
      kind = o.optString("kind", "INBUILT"),
      inbuiltType = o.optString("inbuiltType", "CLOCK"),
      webUrl = o.optString("webUrl", ""),
      appWidgetId = o.optInt("appWidgetId", -1),
      appWidgetProviderPackage = o.optString("appWidgetProviderPackage", ""),
      appWidgetProviderClass = o.optString("appWidgetProviderClass", ""),
      appWidgetLabel = o.optString("appWidgetLabel", ""),
      agentId = o.optString("agentId", ""),
      agentPrompt = o.optString("agentPrompt", ""),
      cachedAgentOutput = o.optString("cachedAgentOutput", ""),
      weatherCity = o.optString("weatherCity", "New Delhi"),
      cachedWeatherSummary = o.optString("cachedWeatherSummary", ""),
      noteText = o.optString("noteText", ""),
      lastUpdatedMs = o.optLong("lastUpdatedMs", 0L),
      widthSpan = o.optInt("widthSpan", 1).coerceIn(1, 2),
      heightDp = o.optInt("heightDp", 172).coerceIn(120, 440),
      orderIndex = o.optInt("orderIndex", i),
      autoRefreshMinutes = o.optInt("autoRefreshMinutes", 0),
    )
  }.sortedBy { it.orderIndex }

  private fun defaultRoutines(): List<AutomationRoutine> = listOf(
    AutomationRoutine(
      id = "rtn_morning_brief",
      name = "Morning AI Brief",
      triggerType = RoutineTriggerType.TIME_DAILY.name,
      triggerValue = "08:00",
      taskPrompt = "Give me today's 3 priority productivity focus tips.",
      agentId = "agent_cosmic_default",
      enabled = false,
    ),
    AutomationRoutine(
      id = "rtn_battery_saver",
      name = "Low Battery Alert",
      triggerType = RoutineTriggerType.BATTERY_LOW.name,
      triggerValue = "20",
      taskPrompt = "Remind me to plug in charger and switch to power saving.",
      agentId = "agent_cosmic_default",
      enabled = false,
    ),
  )

  private fun routinesToJson(list: List<AutomationRoutine>) = JSONArray().apply {
    list.forEach { r ->
      put(JSONObject().apply {
        put("id", r.id)
        put("name", r.name)
        put("triggerType", r.triggerType)
        put("triggerValue", r.triggerValue)
        put("taskPrompt", r.taskPrompt)
        put("agentId", r.agentId)
        put("enabled", r.enabled)
        put("lastRunMs", r.lastRunMs)
      })
    }
  }

  private fun jsonToRoutines(arr: JSONArray): List<AutomationRoutine> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    AutomationRoutine(
      id = o.optString("id"),
      name = o.optString("name", "Routine"),
      triggerType = o.optString("triggerType", RoutineTriggerType.TIME_DAILY.name),
      triggerValue = o.optString("triggerValue", "08:00"),
      taskPrompt = o.optString("taskPrompt", ""),
      agentId = o.optString("agentId", "agent_cosmic_default"),
      enabled = o.optBoolean("enabled", false),
      lastRunMs = o.optLong("lastRunMs", 0L),
    )
  }

  private fun defaultBuilderProjects(): List<AppBuilderProject> = listOf(
    AppBuilderProject(
      id = "builder_welcome",
      name = "LEGEND Builder Studio",
      packageName = "com.legend.builder.welcome",
      targetType = BuilderTargetType.ANDROID_APK.name,
      agentId = "agent_cosmic_default",
      description = "Describe any Android APK app or Web App and watch any agent build, preview & test it.",
      messages = listOf(
        BuilderMessage(
          role = MessageRole.ASSISTANT,
          agentName = "LEGEND Builder",
          text = "Welcome to Application Builder! Tell me what Android app or Web App to build (for example: 'Build a sleek Expense Tracker APK app with charts and dark mode' or 'Ek Tic Tac Toe game app banao'), then switch to Preview or APK tabs to test & export.",
        ),
      ),
    ),
  )

  private fun builderProjectsToJson(list: List<AppBuilderProject>) = JSONArray().apply {
    list.take(25).forEach { p ->
      put(JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("packageName", p.packageName)
        put("targetType", p.targetType)
        put("agentId", p.agentId)
        put("description", p.description)
        put("previewHtml", p.previewHtml)
        put("exportedZipPath", p.exportedZipPath)
        put("builtApkPath", p.builtApkPath)
        put("buildLogSteps", JSONArray(p.buildLogSteps))
        put("updatedAtMs", p.updatedAtMs)
        put("files", JSONArray().apply {
          p.files.forEach { f ->
            put(JSONObject().apply {
              put("path", f.path)
              put("content", f.content)
            })
          }
        })
        put("messages", JSONArray().apply {
          p.messages.takeLast(80).forEach { m ->
            put(JSONObject().apply {
              put("id", m.id)
              put("role", m.role.name)
              put("agentName", m.agentName)
              put("text", m.text)
              put("createdAtMs", m.createdAtMs)
            })
          }
        })
        p.lastTestReport?.let { tr ->
          put("lastTestReport", JSONObject().apply {
            put("passed", tr.passed)
            put("scoreLabel", tr.scoreLabel)
            put("checks", JSONArray(tr.checks))
            put("testedAtMs", tr.testedAtMs)
          })
        }
      })
    }
  }

  private fun jsonToBuilderProjects(arr: JSONArray): List<AppBuilderProject> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    val filesArr = o.optJSONArray("files")
    val files = if (filesArr != null) {
      (0 until filesArr.length()).mapNotNull { j ->
        val fo = filesArr.optJSONObject(j) ?: return@mapNotNull null
        BuilderProjectFile(path = fo.optString("path"), content = fo.optString("content"))
      }
    } else emptyList()
    val msgArr = o.optJSONArray("messages")
    val msgs = if (msgArr != null) {
      (0 until msgArr.length()).mapNotNull { j ->
        val mo = msgArr.optJSONObject(j) ?: return@mapNotNull null
        BuilderMessage(
          id = mo.optString("id"),
          role = runCatching { MessageRole.valueOf(mo.optString("role", "ASSISTANT")) }.getOrDefault(MessageRole.ASSISTANT),
          agentName = mo.optString("agentName", "Agent"),
          text = mo.optString("text", ""),
          createdAtMs = mo.optLong("createdAtMs", System.currentTimeMillis()),
        )
      }
    } else emptyList()
    val trObj = o.optJSONObject("lastTestReport")
    val report = trObj?.let { tr ->
      val cArr = tr.optJSONArray("checks")
      val checks = if (cArr != null) (0 until cArr.length()).map { idx -> cArr.optString(idx) } else emptyList()
      BuilderAgentTestReport(
        passed = tr.optBoolean("passed", false),
        scoreLabel = tr.optString("scoreLabel", ""),
        checks = checks,
        testedAtMs = tr.optLong("testedAtMs", System.currentTimeMillis()),
      )
    }
    val logsArr = o.optJSONArray("buildLogSteps")
    val logs = if (logsArr != null) (0 until logsArr.length()).mapNotNull { idx -> logsArr.optString(idx).takeIf(String::isNotBlank) } else emptyList()
    AppBuilderProject(
      id = o.optString("id"),
      name = o.optString("name", "Cosmic App"),
      packageName = o.optString("packageName", "com.cosmic.builder.app"),
      targetType = o.optString("targetType", BuilderTargetType.ANDROID_APK.name),
      agentId = o.optString("agentId", "agent_cosmic_default"),
      description = o.optString("description", ""),
      files = files,
      previewHtml = o.optString("previewHtml", ""),
      messages = msgs,
      lastTestReport = report,
      exportedZipPath = o.optString("exportedZipPath", ""),
      builtApkPath = o.optString("builtApkPath", ""),
      buildLogSteps = logs,
      updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
    )
  }

  private fun connectorsToJson(list: List<ConnectorProfile>) = JSONArray().apply {
    list.forEach { c ->
      put(JSONObject().apply {
        put("id", c.id)
        put("name", c.name)
        put("description", c.description)
        put("kind", c.kind)
        put("builtinKey", c.builtinKey)
        put("serverOrAppUrl", c.serverOrAppUrl)
        put("packageName", c.packageName)
        put("httpMethod", c.httpMethod)
        put("customHeaderName", c.customHeaderName)
        put("accountHandle", c.accountHandle)
        put("connected", c.connected)
        put("enabled", c.enabled)
        put("lastStatusMessage", c.lastStatusMessage)
        put("cachedSnapshotSummary", c.cachedSnapshotSummary)
        put("lastSyncedMs", c.lastSyncedMs)
        put("grantedPermissions", JSONArray(c.grantedPermissions))
        put("allowedAgentIds", JSONArray(c.allowedAgentIds))
        put("mcpTools", JSONArray().apply {
          c.mcpTools.forEach { t ->
            put(JSONObject().apply {
              put("name", t.name)
              put("description", t.description)
              put("inputSchemaSummary", t.inputSchemaSummary)
            })
          }
        })
      })
    }
  }

  private fun jsonToConnectors(arr: JSONArray): List<ConnectorProfile> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    val permArr = o.optJSONArray("grantedPermissions")
    val perms = if (permArr != null) (0 until permArr.length()).mapNotNull { permArr.optString(it).takeIf(String::isNotBlank) } else emptyList()
    val agArr = o.optJSONArray("allowedAgentIds")
    val agents = if (agArr != null) (0 until agArr.length()).mapNotNull { agArr.optString(it).takeIf(String::isNotBlank) } else emptyList()
    val toolsArr = o.optJSONArray("mcpTools")
    val tools = if (toolsArr != null) {
      (0 until toolsArr.length()).mapNotNull { j ->
        val to = toolsArr.optJSONObject(j) ?: return@mapNotNull null
        val tName = to.optString("name").trim()
        if (tName.isBlank()) null else McpToolInfo(
          name = tName,
          description = to.optString("description", ""),
          inputSchemaSummary = to.optString("inputSchemaSummary", ""),
        )
      }
    } else emptyList()
    ConnectorProfile(
      id = o.optString("id"),
      name = o.optString("name", "Connector"),
      description = o.optString("description", ""),
      kind = o.optString("kind", ConnectorKind.BUILTIN.name),
      builtinKey = o.optString("builtinKey", ""),
      serverOrAppUrl = o.optString("serverOrAppUrl", ""),
      packageName = o.optString("packageName", ""),
      httpMethod = o.optString("httpMethod", "GET"),
      customHeaderName = o.optString("customHeaderName", "Authorization"),
      accountHandle = o.optString("accountHandle", ""),
      connected = o.optBoolean("connected", false),
      enabled = o.optBoolean("enabled", true),
      lastStatusMessage = o.optString("lastStatusMessage", "Not connected yet"),
      cachedSnapshotSummary = o.optString("cachedSnapshotSummary", ""),
      lastSyncedMs = o.optLong("lastSyncedMs", 0L),
      grantedPermissions = perms,
      allowedAgentIds = agents,
      mcpTools = tools,
    )
  }

  private fun socialAccountsToJson(list: List<SocialAccountProfile>) = JSONArray().apply {
    list.forEach { a ->
      put(JSONObject().apply {
        put("id", a.id)
        put("platform", a.platform)
        put("customName", a.customName)
        put("accountHandle", a.accountHandle)
        put("externalAccountId", a.externalAccountId)
        put("authMethod", a.authMethod)
        put("apiBaseUrl", a.apiBaseUrl)
        put("webUrl", a.webUrl)
        put("oauthClientId", a.oauthClientId)
        put("oauthScopes", JSONArray(a.oauthScopes))
        put("oauthVerified", a.oauthVerified)
        put("tokenExpiresAtMs", a.tokenExpiresAtMs)
        put("webhookUrl", a.webhookUrl)
        put("profileBio", a.profileBio)
        put("followersCount", a.followersCount)
        put("assignedAgentId", a.assignedAgentId)
        put("brandVoicePrompt", a.brandVoicePrompt)
        put("connected", a.connected)
        put("enabled", a.enabled)
        put("statusMessage", a.statusMessage)
        put("allowCreatePosts", a.allowCreatePosts)
        put("allowChatDm", a.allowChatDm)
        put("allowAutoReply", a.allowAutoReply)
        put("allowPromptControl", a.allowPromptControl)
        put("allowProfileManage", a.allowProfileManage)
        put("allowSchedulePosts", a.allowSchedulePosts)
        put("autoReplyActive", a.autoReplyActive)
        put("lastHandledAtMs", a.lastHandledAtMs)
        put("recentLogs", JSONArray().apply {
          a.recentLogs.take(30).forEach { log ->
            put(JSONObject().apply {
              put("id", log.id)
              put("timestampMs", log.timestampMs)
              put("actionType", log.actionType)
              put("summary", log.summary)
              put("success", log.success)
              put("externalId", log.externalId)
              put("httpStatus", log.httpStatus)
              put("actorAgentName", log.actorAgentName)
            })
          }
        })
      })
    }
  }

  private fun jsonToSocialAccounts(arr: JSONArray): List<SocialAccountProfile> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    val logArr = o.optJSONArray("recentLogs")
    val logs = if (logArr != null) {
      (0 until logArr.length()).mapNotNull { j ->
        val lo = logArr.optJSONObject(j) ?: return@mapNotNull null
        SocialAccountActionLog(
          id = lo.optString("id"),
          timestampMs = lo.optLong("timestampMs", System.currentTimeMillis()),
          actionType = lo.optString("actionType", "Action"),
          summary = lo.optString("summary", ""),
          success = lo.optBoolean("success", true),
          externalId = lo.optString("externalId", ""),
          httpStatus = lo.optInt("httpStatus", 0),
          actorAgentName = lo.optString("actorAgentName", ""),
        )
      }
    } else emptyList()
    val plat = SocialPlatformType.safeValueOf(o.optString("platform", SocialPlatformType.INSTAGRAM.name))
    val scopesArr = o.optJSONArray("oauthScopes")
    val scopes = if (scopesArr != null) {
      (0 until scopesArr.length()).mapNotNull { idx -> scopesArr.optString(idx).takeIf(String::isNotBlank) }
    } else plat.defaultScopes
    SocialAccountProfile(
      id = o.optString("id"),
      platform = plat.name,
      customName = o.optString("customName", ""),
      accountHandle = o.optString("accountHandle", ""),
      externalAccountId = o.optString("externalAccountId", ""),
      authMethod = SocialAuthMethod.safeValueOf(o.optString("authMethod", SocialAuthMethod.OAUTH2_PKCE.name)).name,
      apiBaseUrl = o.optString("apiBaseUrl", plat.apiBaseUrl),
      webUrl = o.optString("webUrl", plat.apiBaseUrl),
      oauthClientId = o.optString("oauthClientId", ""),
      oauthScopes = scopes,
      oauthVerified = o.optBoolean("oauthVerified", false),
      tokenExpiresAtMs = o.optLong("tokenExpiresAtMs", 0L),
      webhookUrl = o.optString("webhookUrl", ""),
      profileBio = o.optString("profileBio", ""),
      followersCount = o.optLong("followersCount", -1L),
      assignedAgentId = o.optString("assignedAgentId", "agent_cosmic_default"),
      brandVoicePrompt = o.optString("brandVoicePrompt", ""),
      connected = o.optBoolean("connected", false),
      enabled = o.optBoolean("enabled", true),
      statusMessage = o.optString("statusMessage", "OAuth / API verification required"),
      allowCreatePosts = o.optBoolean("allowCreatePosts", true),
      allowChatDm = o.optBoolean("allowChatDm", true),
      allowAutoReply = o.optBoolean("allowAutoReply", false),
      allowPromptControl = o.optBoolean("allowPromptControl", true),
      allowProfileManage = o.optBoolean("allowProfileManage", true),
      allowSchedulePosts = o.optBoolean("allowSchedulePosts", true),
      autoReplyActive = o.optBoolean("autoReplyActive", false),
      lastHandledAtMs = o.optLong("lastHandledAtMs", 0L),
      recentLogs = logs,
    )
  }

  private fun accountJobsToJson(list: List<AccountScheduledJob>) = JSONArray().apply {
    list.take(80).forEach { j ->
      put(JSONObject().apply {
        put("id", j.id)
        put("accountId", j.accountId)
        put("platform", j.platform)
        put("actionType", j.actionType)
        put("title", j.title)
        put("contentText", j.contentText)
        put("mediaUrl", j.mediaUrl)
        put("recipientId", j.recipientId)
        put("scheduledAtMs", j.scheduledAtMs)
        put("status", j.status)
        put("retryCount", j.retryCount)
        put("maxRetries", j.maxRetries)
        put("lastAttemptMs", j.lastAttemptMs)
        put("lastError", j.lastError)
        put("externalConfirmationId", j.externalConfirmationId)
        put("createdAtMs", j.createdAtMs)
      })
    }
  }

  private fun jsonToAccountJobs(arr: JSONArray): List<AccountScheduledJob> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    AccountScheduledJob(
      id = o.optString("id"),
      accountId = o.optString("accountId"),
      platform = o.optString("platform", SocialPlatformType.INSTAGRAM.name),
      actionType = o.optString("actionType", "PUBLISH_POST"),
      title = o.optString("title", ""),
      contentText = o.optString("contentText", ""),
      mediaUrl = o.optString("mediaUrl", ""),
      recipientId = o.optString("recipientId", ""),
      scheduledAtMs = o.optLong("scheduledAtMs", System.currentTimeMillis()),
      status = AccountJobStatus.safeValueOf(o.optString("status", AccountJobStatus.PENDING.name)).name,
      retryCount = o.optInt("retryCount", 0),
      maxRetries = o.optInt("maxRetries", 3),
      lastAttemptMs = o.optLong("lastAttemptMs", 0L),
      lastError = o.optString("lastError", ""),
      externalConfirmationId = o.optString("externalConfirmationId", ""),
      createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
    )
  }

  private fun webhookEventsToJson(list: List<WebhookEventRecord>) = JSONArray().apply {
    list.take(100).forEach { w ->
      put(JSONObject().apply {
        put("id", w.id)
        put("accountId", w.accountId)
        put("platform", w.platform)
        put("senderId", w.senderId)
        put("senderName", w.senderName)
        put("conversationId", w.conversationId)
        put("messageText", w.messageText)
        put("signatureVerified", w.signatureVerified)
        put("aiReplyText", w.aiReplyText)
        put("replyExternalId", w.replyExternalId)
        put("status", w.status)
        put("receivedAtMs", w.receivedAtMs)
      })
    }
  }

  private fun jsonToWebhookEvents(arr: JSONArray): List<WebhookEventRecord> = (0 until arr.length()).mapNotNull { i ->
    val o = arr.optJSONObject(i) ?: return@mapNotNull null
    WebhookEventRecord(
      id = o.optString("id"),
      accountId = o.optString("accountId"),
      platform = o.optString("platform", SocialPlatformType.INSTAGRAM.name),
      senderId = o.optString("senderId", ""),
      senderName = o.optString("senderName", ""),
      conversationId = o.optString("conversationId", ""),
      messageText = o.optString("messageText", ""),
      signatureVerified = o.optBoolean("signatureVerified", false),
      aiReplyText = o.optString("aiReplyText", ""),
      replyExternalId = o.optString("replyExternalId", ""),
      status = o.optString("status", "RECEIVED"),
      receivedAtMs = o.optLong("receivedAtMs", System.currentTimeMillis()),
    )
  }

  private fun cloudRelayToJson(c: CloudRelayConfig) = JSONObject().apply {
    put("relayBaseUrl", c.relayBaseUrl)
    put("enabled", c.enabled)
    put("autoSyncJobs", c.autoSyncJobs)
    put("autoProcessWebhooks", c.autoProcessWebhooks)
    put("workerRegion", c.workerRegion)
    put("lastSyncedMs", c.lastSyncedMs)
    put("lastHeartbeatStatus", c.lastHeartbeatStatus)
  }

  private fun jsonToCloudRelay(o: JSONObject) = CloudRelayConfig(
    relayBaseUrl = o.optString("relayBaseUrl", ""),
    enabled = o.optBoolean("enabled", false),
    autoSyncJobs = o.optBoolean("autoSyncJobs", true),
    autoProcessWebhooks = o.optBoolean("autoProcessWebhooks", true),
    workerRegion = o.optString("workerRegion", "Cloudflare / Cloud Edge"),
    lastSyncedMs = o.optLong("lastSyncedMs", 0L),
    lastHeartbeatStatus = o.optString("lastHeartbeatStatus", "Not configured — add your Cloud Worker URL for 24/7 phone-off automation"),
  )

  companion object {
    const val DEFAULT_LOCAL_DB_ID = "db_local_mobile"
  }
}
