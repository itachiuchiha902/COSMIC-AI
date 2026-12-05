package com.example.ui

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.AiProviderClient
import com.example.ai.CollabProgress
import com.example.ai.ImageGenSpec
import com.example.ai.MultiAgentOrchestrator
import com.example.ai.SkillEngine
import com.example.data.firebase.CosmicRepository
import com.example.data.model.AgentProfile
import com.example.data.model.AiActivityState
import com.example.data.model.ArtifactItem
import com.example.data.model.ArtifactType
import com.example.data.model.BrowserBookmark
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ChatMessage
import com.example.data.model.ChatMode
import com.example.data.model.ChatSession
import com.example.data.model.ConnectionStatus
import com.example.data.model.ConnectorState
import com.example.data.model.CosmicThemeProfile
import com.example.data.model.DashboardPage
import com.example.data.model.DashboardWidgetItem
import com.example.data.model.MessageRole
import com.example.data.model.PendingAttachment
import com.example.data.model.ProjectWorkspace
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.model.SkillDefinition
import com.example.data.model.UserPreferences
import com.example.data.security.SecureKeyVault
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import com.example.files.GeneratedFileRecord
import com.example.services.LauncherIconManager
import com.example.services.OverlayStateBridge
import com.example.ui.theme.CosmicDefaultTokens
import com.example.ui.theme.CosmicThemeTokens
import com.example.voice.CosmicVoiceEngine
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

sealed interface StreamState<out T> {
  data object Loading : StreamState<Nothing>
  data class Success<T>(val data: T) : StreamState<T>
  data class Error(val message: String) : StreamState<Nothing>
}

data class GeneratedImageEntry(
  val id: String,
  val prompt: String,
  val style: String,
  val aspectRatio: String,
  val bitmap: Bitmap,
  val createdAtMs: Long = System.currentTimeMillis(),
)

enum class WorkspaceDrawerDest(val label: String) {
  CHAT("Chat"),
  COLLAB("Collab Chat"),
  AGENTS("Agents"),
  PROJECTS("Projects"),
  SKILLS("Skills"),
  ARTIFACTS("Saved Artifacts"),
  IMAGE_GEN("Image Studio"),
  FILES("File Studio"),
  CONNECTORS("Connectors"),
  KNOWLEDGE("Knowledge Base"),
  BROWSER("Cosmic Browser"),
}

class CosmicViewModel(
  private val appContext: Context,
  private val repository: CosmicRepository,
  private val keyVault: SecureKeyVault,
  private val currentUserId: String,
) : ViewModel() {

  private val aiClient = AiProviderClient(keyVault)
  private val orchestrator = MultiAgentOrchestrator(aiClient)
  val voiceEngine = CosmicVoiceEngine(appContext, keyVault)

  private fun <T> Flow<List<T>>.toSafeListState(tagName: String): StateFlow<List<T>> =
    catch { error ->
      val fsError = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
      if (fsError == null && error is CancellationException) throw error
      Log.w(TAG, "Stream error in $tagName", fsError ?: error)
      _bannerError.value = (fsError ?: error).message ?: "Sync error in $tagName"
      emit(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

  private val _bannerError = MutableStateFlow<String?>(null)
  val bannerError = _bannerError.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner = _statusBanner.asStateFlow()

  val providers: StateFlow<List<ProviderConfig>> =
    repository.observeProviders(currentUserId).toSafeListState("providers")

  val agents: StateFlow<List<AgentProfile>> =
    repository.observeAgents(currentUserId).toSafeListState("agents")

  val chats: StateFlow<List<ChatSession>> =
    repository.observeChats(currentUserId).toSafeListState("chats")

  val projects: StateFlow<List<ProjectWorkspace>> =
    repository.observeProjects(currentUserId).toSafeListState("projects")

  val skills: StateFlow<List<SkillDefinition>> =
    repository.observeSkills(currentUserId).toSafeListState("skills")

  val artifacts: StateFlow<List<ArtifactItem>> =
    repository.observeArtifacts(currentUserId).toSafeListState("artifacts")

  val themes: StateFlow<List<CosmicThemeProfile>> =
    repository.observeThemes(currentUserId).toSafeListState("themes")

  val dashboards: StateFlow<List<DashboardPage>> =
    repository.observeDashboards(currentUserId).toSafeListState("dashboards")

  val bookmarks: StateFlow<List<BrowserBookmark>> =
    repository.observeBookmarks(currentUserId).toSafeListState("bookmarks")

  val connectors: StateFlow<List<ConnectorState>> =
    repository.observeConnectors(currentUserId).toSafeListState("connectors")

  val preferences: StateFlow<UserPreferences?> =
    repository.observePreferences(currentUserId)
      .catch { error ->
        val fsError = generateSequence(error) { it.cause }
          .filterIsInstance<FirebaseFirestoreException>()
          .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        Log.w(TAG, "Preferences stream error", fsError ?: error)
        emit(null)
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

  val activeThemeTokens: StateFlow<CosmicThemeTokens> =
    combine(themes, preferences) { themeList, pref ->
      val targetId = pref?.activeThemeId ?: "theme_cosmic"
      val found = themeList.firstOrNull { it.id == targetId }
        ?: BuiltInCatalog.builtInThemes(currentUserId).firstOrNull { it.id == targetId }
      val tokens = found?.toTokens() ?: CosmicDefaultTokens
      OverlayStateBridge.syncThemeColors(
        primary = tokens.primary.value.toInt(),
        surface = tokens.surface.value.toInt(),
        text = tokens.text.value.toInt(),
      )
      tokens
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CosmicDefaultTokens)

  private val _activePrimaryTab = MutableStateFlow(0) // 0=Chat, 1=Home, 2=Settings
  val activePrimaryTab = _activePrimaryTab.asStateFlow()

  private val _workspaceDest = MutableStateFlow(WorkspaceDrawerDest.CHAT)
  val workspaceDest = _workspaceDest.asStateFlow()

  private val _activeChatId = MutableStateFlow("")
  val activeChatId = _activeChatId.asStateFlow()

  private val _activeProjectId = MutableStateFlow<String?>(null)
  val activeProjectId = _activeProjectId.asStateFlow()

  private val _activeArtifactId = MutableStateFlow<String?>(null)
  val activeArtifactId = _activeArtifactId.asStateFlow()

  private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
  val pendingAttachments = _pendingAttachments.asStateFlow()

  private val _streamingContent = MutableStateFlow<String?>(null)
  val streamingContent = _streamingContent.asStateFlow()

  private val _aiActivity = MutableStateFlow(AiActivityState.IDLE)
  val aiActivity = _aiActivity.asStateFlow()

  private val _collabProgress = MutableStateFlow<CollabProgress?>(null)
  val collabProgress = _collabProgress.asStateFlow()

  private val _thinkHarder = MutableStateFlow(false)
  val thinkHarder = _thinkHarder.asStateFlow()

  private val _generatedImages = MutableStateFlow<List<GeneratedImageEntry>>(emptyList())
  val generatedImages = _generatedImages.asStateFlow()

  private val _imageGenLoading = MutableStateFlow(false)
  val imageGenLoading = _imageGenLoading.asStateFlow()

  private val _generatedFiles = MutableStateFlow<List<GeneratedFileRecord>>(emptyList())
  val generatedFiles = _generatedFiles.asStateFlow()

  private val _browserUrl = MutableStateFlow("https://developer.android.com")
  val browserUrl = _browserUrl.asStateFlow()

  private val _browserPageTitle = MutableStateFlow("Cosmic Browser")
  val browserPageTitle = _browserPageTitle.asStateFlow()

  private val _browserPageSummaryInput = MutableStateFlow("")
  val browserPageSummaryInput = _browserPageSummaryInput.asStateFlow()

  private val _browserHistory = MutableStateFlow<List<String>>(emptyList())
  val browserHistory = _browserHistory.asStateFlow()

  private var generationJob: Job? = null

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  val activeMessages: StateFlow<List<ChatMessage>> =
    _activeChatId.flatMapLatest { chatId ->
      if (chatId.isBlank()) flowOf(emptyList())
      else repository.observeMessages(currentUserId, chatId)
    }.toSafeListState("messages")

  init {
    viewModelScope.launch {
      repository.seedInitialWorkspaceIfNeeded(currentUserId)
    }
  }

  fun clearAlerts() {
    _bannerError.value = null
    _statusBanner.value = null
  }

  fun selectPrimaryTab(index: Int) {
    _activePrimaryTab.value = index.coerceIn(0, 2)
  }

  fun navigateWorkspace(dest: WorkspaceDrawerDest) {
    _activePrimaryTab.value = 0
    _workspaceDest.value = dest
  }

  fun toggleThinkHarder() {
    _thinkHarder.value = !_thinkHarder.value
  }

  fun selectChat(chatId: String) {
    _activeChatId.value = chatId
    val chat = chats.value.firstOrNull { it.id == chatId }
    if (chat != null) {
      _activeProjectId.value = chat.projectId.ifBlank { null }
      _thinkHarder.value = chat.thinkHarder
      _workspaceDest.value = if (chat.resolvedMode() == ChatMode.COLLAB) WorkspaceDrawerDest.COLLAB else WorkspaceDrawerDest.CHAT
      _activePrimaryTab.value = 0
    }
  }

  fun startNewChat(mode: ChatMode = ChatMode.STANDARD, projectId: String = "") {
    val activeAgentId = preferences.value?.activeAgentId?.ifBlank { "agent_jarvis" } ?: "agent_jarvis"
    viewModelScope.launch {
      val res = repository.createOrUpdateChat(
        ChatSession(
          userId = currentUserId,
          title = when (mode) {
            ChatMode.COLLAB -> "4-Agent Collab"
            ChatMode.PROJECT -> "Project Session"
            ChatMode.VOICE -> "Voice Session"
            ChatMode.STANDARD -> "New Chat"
          },
          chatMode = mode.name,
          agentId = activeAgentId,
          projectId = projectId,
          thinkHarder = _thinkHarder.value,
          collabAgentIds = agents.value.take(4).map { it.id },
        ),
      )
      res.onSuccess { newId ->
        _activeChatId.value = newId
        _activeProjectId.value = projectId.ifBlank { null }
        _workspaceDest.value = if (mode == ChatMode.COLLAB) WorkspaceDrawerDest.COLLAB else WorkspaceDrawerDest.CHAT
        _activePrimaryTab.value = 0
      }.onFailure { err ->
        _bannerError.value = err.message ?: "Failed to create chat"
      }
    }
  }

  fun deleteChat(chatId: String) {
    viewModelScope.launch {
      repository.deleteChat(chatId)
      if (_activeChatId.value == chatId) _activeChatId.value = ""
    }
  }

  fun selectAgent(agentId: String) {
    val pref = preferences.value ?: UserPreferences(userId = currentUserId)
    viewModelScope.launch {
      repository.updatePreferences(pref.copy(activeAgentId = agentId))
    }
  }

  fun activeAgent(): AgentProfile {
    val prefId = preferences.value?.activeAgentId.orEmpty()
    return agents.value.firstOrNull { it.id == prefId }
      ?: agents.value.firstOrNull()
      ?: BuiltInCatalog.defaultAgents(currentUserId, "prov_cosmic_cloud").first()
  }

  fun providerForAgent(agent: AgentProfile): ProviderConfig {
    return providers.value.firstOrNull { it.id == agent.providerConfigId }
      ?: providers.value.firstOrNull()
      ?: ProviderConfig(
        id = "prov_cosmic_cloud",
        userId = currentUserId,
        providerType = ProviderType.COSMIC_CLOUD.name,
        displayName = "Cosmic Cloud Gemini",
        selectedModel = "gemini-4-hydrogen",
        connectionStatus = ConnectionStatus.CONNECTED.name,
      )
  }

  fun completeOnboarding() {
    val pref = preferences.value ?: UserPreferences(userId = currentUserId)
    viewModelScope.launch {
      repository.updatePreferences(pref.copy(onboardingDone = true))
    }
  }

  // --- Provider Management ---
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
    viewModelScope.launch {
      val res = repository.saveProvider(config)
      res.onSuccess { id ->
        if (apiKey.isNotBlank()) keyVault.saveSecret(id, apiKey.trim())
        if (createCompanionAgent) {
          val agentName = when (config.resolvedType()) {
            ProviderType.GEMINI, ProviderType.COSMIC_CLOUD -> "Jarvis"
            ProviderType.OPENAI -> "Friday"
            ProviderType.ANTHROPIC -> "Alfred"
            ProviderType.META_LLAMA -> "Neo"
            ProviderType.CUSTOM -> config.displayName.take(20)
          }
          repository.saveAgent(
            AgentProfile(
              userId = currentUserId,
              name = "$agentName (${config.displayName.take(16)})",
              avatarKey = "orb_cyan",
              providerConfigId = id,
              providerType = config.providerType,
              modelId = config.selectedModel,
              personality = "Dedicated agent powered by ${config.displayName}",
              wakeWord = agentName,
            ),
          )
        }
        // Automatically ensure provider widget exists on primary dashboard
        ensureProviderDashboardWidget(id, config.displayName, config.selectedModel)
        _statusBanner.value = "Saved provider ${config.displayName}"
      }.onFailure { err ->
        _bannerError.value = err.message ?: "Failed to save provider"
      }
    }
  }

  fun removeProvider(providerId: String) {
    viewModelScope.launch {
      keyVault.removeSecret(providerId)
      repository.deleteProvider(providerId)
    }
  }

  fun hasApiKey(providerId: String): Boolean = keyVault.hasSecret(providerId)

  // --- Chat & Streaming Inference ---
  fun addAttachmentFromUri(uri: Uri) {
    viewModelScope.launch {
      val att = DocumentEngine.readAttachmentFromUri(appContext, uri)
      if (att != null) {
        _pendingAttachments.value = _pendingAttachments.value + att
        _statusBanner.value = "Attached ${att.label}"
      } else {
        _bannerError.value = "Could not attach file (ensure images are under 20MB)."
      }
    }
  }

  fun removePendingAttachment(id: String) {
    _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == id }
  }

  fun sendMessage(rawPrompt: String, speakResponse: Boolean = false) {
    val prompt = rawPrompt.trim()
    if (prompt.isBlank() && _pendingAttachments.value.isEmpty()) return

    // Name-based Agent addressing (e.g., "@Friday check this" or "Alfred, build...")
    val addressedAgent = agents.value.firstOrNull { agent ->
      val lower = prompt.lowercase()
      val name = agent.name.lowercase()
      lower.startsWith("@$name") || lower.startsWith("$name,") || lower.startsWith("$name:")
    } ?: activeAgent()

    val attachmentsSnapshot = _pendingAttachments.value
    _pendingAttachments.value = emptyList()

    generationJob?.cancel()
    generationJob = viewModelScope.launch {
      try {
        var chatId = _activeChatId.value
        if (chatId.isBlank()) {
          val createRes = repository.createOrUpdateChat(
            ChatSession(
              userId = currentUserId,
              title = prompt.take(42).ifBlank { "New Chat" },
              chatMode = if (_activeProjectId.value != null) ChatMode.PROJECT.name else ChatMode.STANDARD.name,
              agentId = addressedAgent.id,
              projectId = _activeProjectId.value.orEmpty(),
              thinkHarder = _thinkHarder.value,
            ),
          )
          chatId = createRes.getOrThrow()
          _activeChatId.value = chatId
        }

        repository.addMessage(
          chatId,
          ChatMessage(
            userId = currentUserId,
            role = MessageRole.USER.name,
            senderName = "You",
            content = prompt,
            attachmentLabels = attachmentsSnapshot.map { it.label },
          ),
        )

        val project = _activeProjectId.value?.let { pid -> projects.value.firstOrNull { it.id == pid } }
        val activeSkills = SkillEngine.matchRelevantSkills(prompt, addressedAgent, project, skills.value)
        val systemPrompt = SkillEngine.buildSystemPrompt(addressedAgent, project, activeSkills, _thinkHarder.value)

        _aiActivity.value = when {
          _thinkHarder.value -> AiActivityState.REASONING
          prompt.contains("code", ignoreCase = true) || prompt.contains("build", ignoreCase = true) -> AiActivityState.CODING
          prompt.contains("research", ignoreCase = true) -> AiActivityState.RESEARCH
          else -> AiActivityState.THINKING
        }
        _streamingContent.value = ""

        val provider = providerForAgent(addressedAgent)
        val result = aiClient.streamChatCompletion(
          provider = provider,
          modelOverride = addressedAgent.modelId,
          systemPrompt = systemPrompt,
          history = activeMessages.value,
          userPrompt = prompt,
          attachments = attachmentsSnapshot,
          thinkHarder = _thinkHarder.value,
          onDelta = { partial -> _streamingContent.value = partial },
        )

        _streamingContent.value = null
        val savedArtifactId = maybeAutoSaveCodeArtifact(result.text, prompt, project?.id.orEmpty())

        repository.addMessage(
          chatId,
          ChatMessage(
            userId = currentUserId,
            role = MessageRole.ASSISTANT.name,
            senderName = addressedAgent.name,
            agentId = addressedAgent.id,
            modelId = result.modelUsed,
            content = result.text,
            reasoningSummary = if (_thinkHarder.value) "Deep Reasoning • Skills: ${activeSkills.joinToString { it.name }}" else "",
            artifactId = savedArtifactId,
          ),
        )
        repository.incrementProviderUsage(
          providerId = provider.id,
          tokensDelta = result.estimatedTokens,
          costDelta = result.estimatedTokens * 0.000002,
        )
        _aiActivity.value = AiActivityState.COMPLETED
        if (speakResponse) {
          voiceEngine.speakForAgent(result.text, addressedAgent)
        }
      } catch (e: CancellationException) {
        _streamingContent.value = null
        _aiActivity.value = AiActivityState.IDLE
        throw e
      } catch (e: Exception) {
        _streamingContent.value = null
        _aiActivity.value = AiActivityState.ERROR
        _bannerError.value = e.localizedMessage ?: "AI request failed"
      }
    }
  }

  fun stopGeneration() {
    generationJob?.cancel()
    _streamingContent.value = null
    _aiActivity.value = AiActivityState.IDLE
    _collabProgress.value = null
  }

  fun regenerateLastResponse() {
    val lastUser = activeMessages.value.lastOrNull { it.resolvedRole() == MessageRole.USER } ?: return
    sendMessage(lastUser.content)
  }

  fun editUserMessageAndResend(message: ChatMessage, newText: String) {
    val chatId = _activeChatId.value
    if (chatId.isBlank()) return
    viewModelScope.launch {
      repository.updateMessage(chatId, message.id, newText)
      sendMessage(newText)
    }
  }

  // --- Multi-Agent 4-Agent Collab Chat ---
  fun startFourAgentCollab(task: String, selectedAgentIds: List<String>) {
    if (task.isBlank()) return
    generationJob?.cancel()
    generationJob = viewModelScope.launch {
      try {
        val chosenAgents = if (selectedAgentIds.isNotEmpty()) {
          agents.value.filter { it.id in selectedAgentIds }.take(4)
        } else {
          agents.value.take(4)
        }
        val chatRes = repository.createOrUpdateChat(
          ChatSession(
            userId = currentUserId,
            title = "Collab: ${task.take(36)}",
            chatMode = ChatMode.COLLAB.name,
            agentId = chosenAgents.firstOrNull()?.id.orEmpty(),
            thinkHarder = _thinkHarder.value,
            collabAgentIds = chosenAgents.map { it.id },
          ),
        )
        val chatId = chatRes.getOrThrow()
        _activeChatId.value = chatId
        _workspaceDest.value = WorkspaceDrawerDest.COLLAB

        repository.addMessage(
          chatId,
          ChatMessage(
            userId = currentUserId,
            role = MessageRole.USER.name,
            senderName = "You",
            content = task,
          ),
        )

        val provMap = providers.value.associateBy { it.id }
        val fallbackProv = providers.value.firstOrNull()
          ?: ProviderConfig(id = "prov_cosmic_cloud", providerType = ProviderType.COSMIC_CLOUD.name, displayName = "Cosmic Cloud", selectedModel = "gemini-4-hydrogen")

        val attachmentsSnapshot = _pendingAttachments.value
        _pendingAttachments.value = emptyList()

        val result = orchestrator.runFourAgentCollaboration(
          task = task,
          agents = chosenAgents,
          providersById = provMap,
          fallbackProvider = fallbackProv,
          attachments = attachmentsSnapshot,
          thinkHarder = _thinkHarder.value,
          onProgress = { _collabProgress.value = it },
          onActivity = { _aiActivity.value = it },
          onMessageProduced = { msg -> repository.addMessage(chatId, msg.copy(userId = currentUserId)) },
          onUsageRecorded = { pid, tokens -> repository.incrementProviderUsage(pid, tokens, tokens * 0.000002) },
        )
        _collabProgress.value = null
        result.onFailure { err -> _bannerError.value = err.message ?: "Collaboration failed" }
      } catch (e: CancellationException) {
        _collabProgress.value = null
        _aiActivity.value = AiActivityState.IDLE
        throw e
      } catch (e: Exception) {
        _collabProgress.value = null
        _aiActivity.value = AiActivityState.ERROR
        _bannerError.value = e.message ?: "Collaboration error"
      }
    }
  }

  // --- Agents, Projects, Skills, Artifacts CRUD ---
  fun saveAgent(agent: AgentProfile) {
    viewModelScope.launch {
      repository.saveAgent(agent.copy(userId = currentUserId))
        .onSuccess { _statusBanner.value = "Saved agent ${agent.name}" }
        .onFailure { _bannerError.value = it.message }
    }
  }

  fun duplicateAgent(agent: AgentProfile) {
    saveAgent(agent.copy(id = "", name = "${agent.name} Copy"))
  }

  fun deleteAgent(agentId: String) {
    viewModelScope.launch { repository.deleteAgent(agentId) }
  }

  fun saveProject(project: ProjectWorkspace) {
    viewModelScope.launch {
      repository.saveProject(project.copy(userId = currentUserId))
        .onSuccess { _statusBanner.value = "Project ${project.name} saved" }
        .onFailure { _bannerError.value = it.message }
    }
  }

  fun deleteProject(projectId: String) {
    viewModelScope.launch { repository.deleteProject(projectId) }
  }

  fun openProjectChat(project: ProjectWorkspace) {
    _activeProjectId.value = project.id
    startNewChat(ChatMode.PROJECT, project.id)
  }

  fun saveSkill(skill: SkillDefinition) {
    viewModelScope.launch {
      repository.saveSkill(skill.copy(userId = currentUserId))
        .onSuccess { _statusBanner.value = "Skill ${skill.name} saved" }
        .onFailure { _bannerError.value = it.message }
    }
  }

  fun deleteSkill(skillId: String) {
    viewModelScope.launch { repository.deleteSkill(skillId) }
  }

  fun saveArtifact(artifact: ArtifactItem, updateExistingVersion: Boolean = true) {
    viewModelScope.launch {
      val updated = if (updateExistingVersion && artifact.id.isNotBlank()) {
        val existing = artifacts.value.firstOrNull { it.id == artifact.id }
        val prevHistory = existing?.versionHistory.orEmpty()
        val nextHistory = if (existing != null && existing.content != artifact.content) {
          (prevHistory + existing.content.take(8000)).takeLast(12)
        } else prevHistory
        artifact.copy(
          userId = currentUserId,
          versionNumber = (existing?.versionNumber ?: artifact.versionNumber) + 1L,
          versionHistory = nextHistory,
        )
      } else {
        artifact.copy(userId = currentUserId)
      }
      repository.saveArtifact(updated)
        .onSuccess { id ->
          _activeArtifactId.value = id
          _statusBanner.value = "Artifact saved (v${updated.versionNumber})"
        }
        .onFailure { _bannerError.value = it.message }
    }
  }

  fun duplicateArtifact(artifact: ArtifactItem) {
    saveArtifact(
      artifact.copy(id = "", title = "${artifact.title} Copy", versionNumber = 1L, versionHistory = emptyList()),
      updateExistingVersion = false,
    )
  }

  fun deleteArtifact(artifactId: String) {
    viewModelScope.launch {
      repository.deleteArtifact(artifactId)
      if (_activeArtifactId.value == artifactId) _activeArtifactId.value = null
    }
  }

  fun openArtifact(artifactId: String) {
    _activeArtifactId.value = artifactId
    navigateWorkspace(WorkspaceDrawerDest.ARTIFACTS)
  }

  fun refineArtifactWithAi(artifact: ArtifactItem, instruction: String) {
    viewModelScope.launch {
      _aiActivity.value = AiActivityState.CODING
      val agent = activeAgent()
      val provider = providerForAgent(agent)
      val res = runCatching {
        aiClient.streamChatCompletion(
          provider = provider,
          modelOverride = agent.modelId,
          systemPrompt = "You are updating an existing ${artifact.artifactType} artifact titled '${artifact.title}'. Output ONLY the complete updated code without commentary.",
          history = emptyList(),
          userPrompt = "Current code:\n${artifact.content}\n\nRequested modification:\n$instruction",
          attachments = emptyList(),
          thinkHarder = _thinkHarder.value,
          onDelta = {},
        )
      }
      res.onSuccess { out ->
        val cleaned = extractFencedCode(out.text)?.second ?: out.text
        saveArtifact(artifact.copy(content = cleaned), updateExistingVersion = true)
        _aiActivity.value = AiActivityState.COMPLETED
      }.onFailure { err ->
        _aiActivity.value = AiActivityState.ERROR
        _bannerError.value = err.message ?: "Artifact update failed"
      }
    }
  }

  private suspend fun maybeAutoSaveCodeArtifact(responseText: String, prompt: String, projectId: String): String {
    val block = extractFencedCode(responseText) ?: return ""
    val (lang, code) = block
    if (code.length < 60) return ""
    val type = when (lang.lowercase()) {
      "html", "htm" -> ArtifactType.HTML
      "jsx", "tsx", "react" -> ArtifactType.REACT
      "svg" -> ArtifactType.SVG
      "md", "markdown" -> ArtifactType.MARKDOWN
      else -> ArtifactType.CODE
    }
    val existingId = _activeArtifactId.value
    val shouldUpdate = existingId != null && (prompt.contains("update", true) || prompt.contains("change", true) || prompt.contains("fix", true))
    val target = if (shouldUpdate) {
      val prev = artifacts.value.firstOrNull { it.id == existingId }
      if (prev != null) {
        prev.copy(
          content = code,
          language = lang,
          versionNumber = prev.versionNumber + 1L,
          versionHistory = (prev.versionHistory + prev.content.take(8000)).takeLast(12),
        )
      } else null
    } else null

    val toSave = target ?: ArtifactItem(
      userId = currentUserId,
      title = prompt.take(40).ifBlank { "Generated $lang" },
      artifactType = type.name,
      language = lang.ifBlank { "html" },
      content = code,
      projectId = projectId,
    )
    return repository.saveArtifact(toSave).getOrDefault("")
  }

  private fun extractFencedCode(text: String): Pair<String, String>? {
    val regex = Regex("```([a-zA-Z0-9_-]*)\\n([\\s\\S]*?)```")
    val match = regex.find(text) ?: return null
    return match.groupValues[1].ifBlank { "txt" } to match.groupValues[2].trim()
  }

  // --- Image Generation Studio ---
  fun generateImage(prompt: String, spec: ImageGenSpec, referenceBitmap: Bitmap? = null) {
    if (prompt.isBlank()) return
    viewModelScope.launch {
      _imageGenLoading.value = true
      _aiActivity.value = AiActivityState.IMAGE_GEN
      val preferred = providers.value.firstOrNull {
        it.resolvedType() == ProviderType.COSMIC_CLOUD || it.resolvedType() == ProviderType.GEMINI || it.resolvedType() == ProviderType.OPENAI
      } ?: providerForAgent(activeAgent())

      val result = aiClient.generateImage(preferred, prompt, spec, referenceBitmap)
      _imageGenLoading.value = false
      result.onSuccess { bmp ->
        _aiActivity.value = AiActivityState.COMPLETED
        val entry = GeneratedImageEntry(
          id = UUID.randomUUID().toString(),
          prompt = prompt,
          style = spec.style,
          aspectRatio = spec.aspectRatio,
          bitmap = bmp,
        )
        _generatedImages.value = listOf(entry) + _generatedImages.value
        _statusBanner.value = "Image generated successfully"
      }.onFailure { err ->
        _aiActivity.value = AiActivityState.ERROR
        _bannerError.value = err.localizedMessage ?: "Image generation failed"
      }
    }
  }

  fun saveBitmapToGallery(bitmap: Bitmap, title: String) {
    viewModelScope.launch {
      val saved = runCatching {
        val values = ContentValues().apply {
          put(MediaStore.Images.Media.DISPLAY_NAME, "${title.take(24)}_${System.currentTimeMillis()}.png")
          put(MediaStore.Images.Media.MIME_TYPE, "image/png")
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CosmicAI")
          }
        }
        val uri = appContext.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
          ?: throw IllegalStateException("MediaStore insert failed")
        appContext.contentResolver.openOutputStream(uri)?.use { out ->
          bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
      }
      saved.onSuccess { _statusBanner.value = "Saved to Photos Gallery" }
        .onFailure { _bannerError.value = "Gallery save failed: ${it.message}" }
    }
  }

  // --- File Studio ---
  fun generateRealDocument(title: String, body: String, format: ExportFileFormat) {
    viewModelScope.launch {
      _aiActivity.value = AiActivityState.FILE_GEN
      runCatching {
        DocumentEngine.generateRealFile(appContext, title, body, format)
      }.onSuccess { record ->
        _generatedFiles.value = listOf(record) + _generatedFiles.value
        _aiActivity.value = AiActivityState.COMPLETED
        _statusBanner.value = "Created ${record.file.name} (${record.sizeBytes} bytes)"
      }.onFailure { err ->
        _aiActivity.value = AiActivityState.ERROR
        _bannerError.value = err.message ?: "File generation failed"
      }
    }
  }

  fun shareGeneratedFile(record: GeneratedFileRecord) {
    DocumentEngine.shareFile(appContext, record)
  }

  // --- Browser & URL-to-Widget ---
  fun updateBrowserLocation(url: String, title: String) {
    _browserUrl.value = url
    if (title.isNotBlank()) _browserPageTitle.value = title
    if (url.startsWith("http") && _browserHistory.value.firstOrNull() != url) {
      _browserHistory.value = (listOf(url) + _browserHistory.value).take(50)
    }
  }

  fun setExtractedBrowserText(text: String) {
    _browserPageSummaryInput.value = text
  }

  fun addBookmark(title: String, url: String) {
    viewModelScope.launch {
      repository.saveBookmark(BrowserBookmark(userId = currentUserId, title = title, url = url))
        .onSuccess { _statusBanner.value = "Bookmarked $title" }
    }
  }

  fun deleteBookmark(id: String) {
    viewModelScope.launch { repository.deleteBookmark(id) }
  }

  fun addUrlAsDashboardWidget(title: String, url: String, spanCols: Int = 2) {
    viewModelScope.launch {
      val page = dashboards.value.firstOrNull() ?: DashboardPage(
        id = "page_main",
        userId = currentUserId,
        pageName = "Command Center",
        widgetsJson = BuiltInCatalog.defaultDashboardWidgetsJson(),
      )
      val list = parseWidgetsJson(page.widgetsJson).toMutableList()
      list.add(
        0,
        DashboardWidgetItem(
          id = "w_url_${System.currentTimeMillis()}",
          type = "WEB_EMBED",
          title = title.ifBlank { url.removePrefix("https://").take(28) },
          subtitle = url,
          spanCols = spanCols.coerceIn(1, 2),
          url = url,
        ),
      )
      repository.saveDashboardPage(page.copy(widgetsJson = serializeWidgetsJson(list)))
        .onSuccess { _statusBanner.value = "Added $title widget to Home Dashboard" }
    }
  }

  private suspend fun ensureProviderDashboardWidget(providerId: String, name: String, model: String) {
    val page = dashboards.value.firstOrNull() ?: return
    val list = parseWidgetsJson(page.widgetsJson).toMutableList()
    if (list.any { it.targetId == providerId }) return
    list.add(
      0,
      DashboardWidgetItem(
        id = "w_prov_$providerId",
        type = "PROVIDER_STATS",
        title = name,
        subtitle = model,
        spanCols = 1,
        targetId = providerId,
      ),
    )
    repository.saveDashboardPage(page.copy(widgetsJson = serializeWidgetsJson(list)))
  }

  fun saveDashboardWidgets(page: DashboardPage, widgets: List<DashboardWidgetItem>) {
    viewModelScope.launch {
      repository.saveDashboardPage(page.copy(widgetsJson = serializeWidgetsJson(widgets)))
    }
  }

  fun createDashboardPage(name: String) {
    viewModelScope.launch {
      repository.saveDashboardPage(
        DashboardPage(
          userId = currentUserId,
          pageName = name.ifBlank { "Workspace ${dashboards.value.size + 1}" },
          widgetsJson = BuiltInCatalog.defaultDashboardWidgetsJson(),
          pageOrder = dashboards.value.size.toLong(),
        ),
      )
    }
  }

  fun deleteDashboardPage(pageId: String) {
    viewModelScope.launch {
      repository.deleteDashboardPage(pageId)
    }
  }

  fun resetPrimaryDashboard() {
    val page = dashboards.value.firstOrNull() ?: DashboardPage(id = "page_main", userId = currentUserId)
    saveDashboardWidgets(page, parseWidgetsJson(BuiltInCatalog.defaultDashboardWidgetsJson()))
  }

  fun showStatus(msg: String) {
    _statusBanner.value = msg
  }

  fun showError(msg: String) {
    _bannerError.value = msg
  }

  fun saveImageAsArtifact(entry: GeneratedImageEntry, projectId: String = "") {
    val stream = java.io.ByteArrayOutputStream()
    entry.bitmap.compress(Bitmap.CompressFormat.PNG, 90, stream)
    val b64 = android.util.Base64.encodeToString(stream.toByteArray(), android.util.Base64.NO_WRAP)
    val html = """<!DOCTYPE html><html><body style="margin:0;background:#070916;display:flex;flex-direction:column;align-items:center;justify-content:center;min-height:100vh;color:#f1f5f9;font-family:sans-serif;padding:16px;"><img src="data:image/png;base64,$b64" style="max-width:100%;border-radius:16px;box-shadow:0 8px 32px rgba(0,0,0,0.6);"/><p style="margin-top:12px;opacity:0.85;">${entry.prompt}</p></body></html>"""
    saveArtifact(
      ArtifactItem(
        userId = currentUserId,
        title = entry.prompt.take(40).ifBlank { "Cosmic Visual" },
        artifactType = ArtifactType.IMAGE.name,
        language = "html",
        content = html,
        projectId = projectId,
      ),
      updateExistingVersion = false,
    )
  }

  fun runQuickAiTask(
    systemPrompt: String,
    userPrompt: String,
    activity: AiActivityState = AiActivityState.THINKING,
    speakResponse: Boolean = false,
    onResult: (String) -> Unit,
  ) {
    viewModelScope.launch {
      _aiActivity.value = activity
      val agent = activeAgent()
      val provider = providerForAgent(agent)
      val res = runCatching {
        aiClient.streamChatCompletion(
          provider = provider,
          modelOverride = agent.modelId,
          systemPrompt = systemPrompt,
          history = emptyList(),
          userPrompt = userPrompt,
          attachments = emptyList(),
          thinkHarder = _thinkHarder.value,
          onDelta = {},
        )
      }
      res.onSuccess { out ->
        _aiActivity.value = AiActivityState.COMPLETED
        repository.incrementProviderUsage(provider.id, out.estimatedTokens, out.estimatedTokens * 0.000002)
        if (speakResponse) voiceEngine.speakForAgent(out.text, agent)
        onResult(out.text)
      }.onFailure { err ->
        _aiActivity.value = AiActivityState.ERROR
        _bannerError.value = err.message ?: "AI task failed"
      }
    }
  }

  // --- Customization, Themes, Animations, Gallery & Icons ---
  fun selectTheme(themeId: String) {
    val pref = preferences.value ?: UserPreferences(userId = currentUserId)
    viewModelScope.launch { repository.updatePreferences(pref.copy(activeThemeId = themeId)) }
  }

  fun saveCustomTheme(theme: CosmicThemeProfile, activate: Boolean = true) {
    viewModelScope.launch {
      repository.saveTheme(theme.copy(userId = currentUserId, builtIn = false))
        .onSuccess { id ->
          if (activate) selectTheme(id)
          _statusBanner.value = "Theme ${theme.name} saved"
        }
        .onFailure { _bannerError.value = it.message }
    }
  }

  fun deleteTheme(themeId: String) {
    viewModelScope.launch {
      repository.deleteTheme(themeId)
      if (preferences.value?.activeThemeId == themeId) selectTheme("theme_cosmic")
    }
  }

  fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
    val current = preferences.value ?: UserPreferences(userId = currentUserId)
    viewModelScope.launch {
      repository.updatePreferences(transform(current))
    }
  }

  fun applyLauncherIcon(styleKey: String) {
    LauncherIconManager.applyIconStyle(appContext, styleKey)
    updatePreferences { it.copy(launcherIconStyle = styleKey) }
    _statusBanner.value = "Launcher icon updated to $styleKey"
  }

  fun toggleConnector(connector: ConnectorState, connected: Boolean, status: String) {
    viewModelScope.launch {
      repository.saveConnector(connector.copy(connected = connected, lastStatus = status))
    }
  }

  // --- Voice Activation ---
  fun startVoiceChat(continuous: Boolean = true) {
    voiceEngine.startVoiceSession(agents.value, continuous) { transcript, matchedAgentId ->
      if (matchedAgentId != null) {
        selectAgent(matchedAgentId)
      }
      sendMessage(transcript, speakResponse = true)
    }
  }

  fun parseWidgetsJson(json: String): List<DashboardWidgetItem> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
      val o = arr.getJSONObject(i)
      DashboardWidgetItem(
        id = o.optString("id", "w_$i"),
        type = o.optString("type", "AGENTS"),
        title = o.optString("title", "Widget"),
        subtitle = o.optString("subtitle", ""),
        spanCols = o.optInt("spanCols", 2),
        targetId = o.optString("targetId", ""),
        url = o.optString("url", ""),
      )
    }
  }.getOrDefault(emptyList())

  private fun serializeWidgetsJson(list: List<DashboardWidgetItem>): String {
    val arr = JSONArray()
    list.forEach { w ->
      arr.put(
        JSONObject().apply {
          put("id", w.id)
          put("type", w.type)
          put("title", w.title)
          put("subtitle", w.subtitle)
          put("spanCols", w.spanCols)
          put("targetId", w.targetId)
          put("url", w.url)
        },
      )
    }
    return arr.toString()
  }

  override fun onCleared() {
    voiceEngine.shutdown()
    super.onCleared()
  }

  companion object {
    private const val TAG = "CosmicViewModel"

    fun provideFactory(app: Application, currentUserId: String): ViewModelProvider.Factory =
      viewModelFactory {
        initializer {
          val dbId = app.getString(R.string.firestore_database_id)
          val db = FirebaseFirestore.getInstance(dbId)
          CosmicViewModel(
            appContext = app.applicationContext,
            repository = CosmicRepository(db),
            keyVault = SecureKeyVault(app.applicationContext),
            currentUserId = currentUserId,
          )
        }
      }
  }
}
