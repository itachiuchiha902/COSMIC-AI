package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.AgentProfile
import com.example.data.model.AnimationPreset
import com.example.data.model.ArtifactItem
import com.example.data.model.BrowserBookmark
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ChatMessage
import com.example.data.model.ChatMode
import com.example.data.model.ChatSession
import com.example.data.model.ConnectionStatus
import com.example.data.model.ConnectorState
import com.example.data.model.CosmicThemeProfile
import com.example.data.model.DashboardPage
import com.example.data.model.ProjectWorkspace
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.model.SkillDefinition
import com.example.data.model.UserPreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CosmicRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id),
    ),
  )

  private val auth = Firebase.auth

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

  private fun userDoc(uid: String) = db.collection("users").document(uid)

  private inline fun <reified T> observeCollection(
    uid: String,
    collectionName: String,
    orderByField: String? = "updatedAt",
    descending: Boolean = true,
  ): Flow<List<T>> = flow {
    val activeUid = auth.currentUser?.uid
    if (activeUid.isNullOrBlank() || activeUid != uid) {
      emit(emptyList())
      return@flow
    }
    val colRef = userDoc(uid).collection(collectionName)
    val query: Query = if (orderByField != null) {
      colRef.orderBy(
        orderByField,
        if (descending) Query.Direction.DESCENDING else Query.Direction.ASCENDING,
      )
    } else {
      colRef
    }
    emitAll(
      query.snapshots()
        .map { snap ->
          snap.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsError == null && error is CancellationException) throw error
          val toLog = fsError ?: (error as? Exception)
          if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, OperationType.LIST, "users/$uid/$collectionName")
          }
          throw error
        },
    )
  }

  fun observeProviders(uid: String): Flow<List<ProviderConfig>> =
    observeCollection(uid, "providers")

  fun observeAgents(uid: String): Flow<List<AgentProfile>> =
    observeCollection(uid, "agents")

  fun observeChats(uid: String): Flow<List<ChatSession>> =
    observeCollection(uid, "chats")

  fun observeProjects(uid: String): Flow<List<ProjectWorkspace>> =
    observeCollection(uid, "projects")

  fun observeSkills(uid: String): Flow<List<SkillDefinition>> =
    observeCollection(uid, "skills")

  fun observeArtifacts(uid: String): Flow<List<ArtifactItem>> =
    observeCollection(uid, "artifacts")

  fun observeThemes(uid: String): Flow<List<CosmicThemeProfile>> =
    observeCollection(uid, "themes")

  fun observeDashboards(uid: String): Flow<List<DashboardPage>> =
    observeCollection(uid, "dashboards", orderByField = "pageOrder", descending = false)

  fun observeBookmarks(uid: String): Flow<List<BrowserBookmark>> =
    observeCollection(uid, "bookmarks")

  fun observeConnectors(uid: String): Flow<List<ConnectorState>> =
    observeCollection(uid, "connectors")

  fun observePreferences(uid: String): Flow<UserPreferences?> = flow {
    val activeUid = auth.currentUser?.uid
    if (activeUid.isNullOrBlank() || activeUid != uid) {
      emit(null)
      return@flow
    }
    val docRef = userDoc(uid).collection("preferences").document("main")
    emitAll(
      docRef.snapshots()
        .map { snap ->
          snap.toObject(UserPreferences::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsError == null && error is CancellationException) throw error
          val toLog = fsError ?: (error as? Exception)
          if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, OperationType.GET, docRef.path)
          }
          throw error
        },
    )
  }

  fun observeMessages(uid: String, chatId: String): Flow<List<ChatMessage>> = flow {
    val activeUid = auth.currentUser?.uid
    if (activeUid.isNullOrBlank() || activeUid != uid || chatId.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val colRef = userDoc(uid).collection("chats").document(chatId).collection("messages")
    emitAll(
      colRef.orderBy("createdAt", Query.Direction.ASCENDING)
        .snapshots()
        .map { snap ->
          snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (fsError == null && error is CancellationException) throw error
          val toLog = fsError ?: (error as? Exception)
          if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, OperationType.LIST, "users/$uid/chats/$chatId/messages")
          }
          throw error
        },
    )
  }

  suspend fun seedInitialWorkspaceIfNeeded(uid: String): Result<Unit> = runMutation("seed") {
    val activeUid = requireUserId()
    check(activeUid == uid)
    val prefRef = userDoc(uid).collection("preferences").document("main")
    val prefSnap = prefRef.get().await()
    if (prefSnap.exists()) return@runMutation

    val batch = db.batch()
    val defaultProvId = "prov_cosmic_cloud"
    batch.set(
      userDoc(uid).collection("providers").document(defaultProvId),
      mapOf(
        "userId" to uid,
        "providerType" to ProviderType.COSMIC_CLOUD.name,
        "displayName" to "Cosmic Cloud Gemini",
        "selectedModel" to "gemini-4-hydrogen",
        "baseUrl" to "",
        "connectionStatus" to ConnectionStatus.CONNECTED.name,
        "tokenCount" to 0L,
        "requestCount" to 0L,
        "estimatedCostUsd" to 0.0,
        "lastError" to "",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      ),
    )

    BuiltInCatalog.defaultAgents(uid, defaultProvId).forEach { agent ->
      batch.set(userDoc(uid).collection("agents").document(agent.id), agentToCreateMap(uid, agent))
    }

    BuiltInCatalog.builtInSkills(uid).forEach { skill ->
      batch.set(userDoc(uid).collection("skills").document(skill.id), skillToCreateMap(uid, skill))
    }

    BuiltInCatalog.builtInThemes(uid).forEach { theme ->
      batch.set(userDoc(uid).collection("themes").document(theme.id), themeToCreateMap(uid, theme))
    }

    BuiltInCatalog.defaultConnectors(uid).forEach { conn ->
      batch.set(userDoc(uid).collection("connectors").document(conn.id), connectorToCreateMap(uid, conn))
    }

    batch.set(
      userDoc(uid).collection("dashboards").document("page_main"),
      mapOf(
        "userId" to uid,
        "pageName" to "Command Center",
        "widgetsJson" to BuiltInCatalog.defaultDashboardWidgetsJson(),
        "pageOrder" to 0L,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      ),
    )

    batch.set(
      userDoc(uid).collection("bookmarks").document("bm_android"),
      mapOf(
        "userId" to uid,
        "title" to "Android Developers",
        "url" to "https://developer.android.com",
        "category" to "Dev",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      ),
    )

    batch.set(
      prefRef,
      mapOf(
        "userId" to uid,
        "activeThemeId" to "theme_cosmic",
        "activeAgentId" to "agent_jarvis",
        "animationPreset" to AnimationPreset.COSMIC.name,
        "animationSpeed" to 1.0,
        "animationIntensity" to 1.0,
        "customAnimationUri" to "",
        "appBackgroundUri" to "",
        "chatBackgroundUri" to "",
        "homeWallpaperUri" to "",
        "browserBackgroundUri" to "",
        "launcherIconStyle" to "DEFAULT",
        "onboardingDone" to false,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      ),
    )

    batch.commit().await()
  }

  suspend fun saveProvider(provider: ProviderConfig): Result<String> {
    val id = provider.id.ifBlank { "prov_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/providers/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("providers").document(id)
      val existing = ref.get().await()
      if (!existing.exists()) {
        val payload = mapOf(
          "userId" to uid,
          "providerType" to provider.providerType,
          "displayName" to provider.displayName.take(60).ifBlank { "AI Provider" },
          "selectedModel" to provider.selectedModel.take(120).ifBlank { "gemini-4-hydrogen" },
          "baseUrl" to provider.baseUrl.take(300),
          "connectionStatus" to provider.connectionStatus,
          "tokenCount" to provider.tokenCount.coerceAtLeast(0L),
          "requestCount" to provider.requestCount.coerceAtLeast(0L),
          "estimatedCostUsd" to provider.estimatedCostUsd.coerceAtLeast(0.0),
          "lastError" to provider.lastError.take(500),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        ref.set(payload).await()
      } else {
        ref.update(
          mapOf(
            "displayName" to provider.displayName.take(60).ifBlank { "AI Provider" },
            "selectedModel" to provider.selectedModel.take(120),
            "baseUrl" to provider.baseUrl.take(300),
            "connectionStatus" to provider.connectionStatus,
            "lastError" to provider.lastError.take(500),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun incrementProviderUsage(providerId: String, tokensDelta: Long, costDelta: Double): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/providers/$providerId") {
      val uid = requireUserId()
      if (providerId.isBlank()) return@runMutation
      userDoc(uid).collection("providers").document(providerId).update(
        mapOf(
          "tokenCount" to FieldValue.increment(tokensDelta.coerceAtLeast(0L)),
          "requestCount" to FieldValue.increment(1L),
          "estimatedCostUsd" to FieldValue.increment(costDelta.coerceAtLeast(0.0)),
          "connectionStatus" to ConnectionStatus.CONNECTED.name,
          "lastError" to "",
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
    }

  suspend fun deleteProvider(providerId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/providers/$providerId") {
      val uid = requireUserId()
      userDoc(uid).collection("providers").document(providerId).delete().await()
    }

  suspend fun saveAgent(agent: AgentProfile): Result<String> {
    val id = agent.id.ifBlank { "agent_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/agents/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("agents").document(id)
      val existing = ref.get().await()
      if (!existing.exists()) {
        ref.set(agentToCreateMap(uid, agent)).await()
      } else {
        ref.update(
          mapOf(
            "name" to agent.name.take(50).ifBlank { "Cosmic Agent" },
            "avatarKey" to agent.avatarKey.take(40).ifBlank { "orb_cyan" },
            "providerConfigId" to agent.providerConfigId.take(128).ifBlank { "prov_cosmic_cloud" },
            "providerType" to agent.providerType.take(40),
            "modelId" to agent.modelId.take(120),
            "personality" to agent.personality.take(200),
            "customInstructions" to agent.customInstructions.take(8000),
            "wakeWord" to agent.wakeWord.take(40),
            "memorySummary" to agent.memorySummary.take(8000),
            "voiceName" to agent.voiceName.take(80),
            "voiceLanguage" to agent.voiceLanguage.take(20),
            "voiceSpeed" to agent.voiceSpeed.coerceIn(0.25, 4.0),
            "voicePitch" to agent.voicePitch.coerceIn(0.25, 4.0),
            "voiceStyle" to agent.voiceStyle.take(60),
            "skillIds" to agent.skillIds.take(30),
            "enabledTools" to agent.enabledTools.take(30),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun deleteAgent(agentId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/agents/$agentId") {
      val uid = requireUserId()
      userDoc(uid).collection("agents").document(agentId).delete().await()
    }

  suspend fun createOrUpdateChat(session: ChatSession): Result<String> {
    val id = session.id.ifBlank { "chat_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/chats/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("chats").document(id)
      val snap = ref.get().await()
      if (!snap.exists()) {
        val payload = mapOf(
          "userId" to uid,
          "title" to session.title.take(120).ifBlank { "New Chat" },
          "chatMode" to session.chatMode,
          "agentId" to session.agentId.take(128),
          "projectId" to session.projectId.take(128),
          "thinkHarder" to session.thinkHarder,
          "collabAgentIds" to session.collabAgentIds.take(8),
          "lastMessagePreview" to session.lastMessagePreview.take(300),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        ref.set(payload).await()
      } else {
        ref.update(
          mapOf(
            "title" to session.title.take(120).ifBlank { "New Chat" },
            "agentId" to session.agentId.take(128),
            "projectId" to session.projectId.take(128),
            "thinkHarder" to session.thinkHarder,
            "collabAgentIds" to session.collabAgentIds.take(8),
            "lastMessagePreview" to session.lastMessagePreview.take(300),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun addMessage(chatId: String, message: ChatMessage): Result<String> {
    val msgId = message.id.ifBlank { "msg_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/chats/$chatId/messages/$msgId") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("chats").document(chatId).collection("messages").document(msgId)
      ref.set(
        mapOf(
          "userId" to uid,
          "role" to message.role,
          "senderName" to message.senderName.take(60).ifBlank { "Agent" },
          "agentId" to message.agentId.take(128),
          "modelId" to message.modelId.take(120),
          "content" to message.content.take(100000),
          "reasoningSummary" to message.reasoningSummary.take(30000),
          "attachmentLabels" to message.attachmentLabels.take(20),
          "artifactId" to message.artifactId.take(128),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      userDoc(uid).collection("chats").document(chatId).update(
        mapOf(
          "lastMessagePreview" to message.content.replace("\n", " ").take(280),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      msgId
    }
  }

  suspend fun updateMessage(chatId: String, messageId: String, newContent: String, artifactId: String = ""): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/chats/$chatId/messages/$messageId") {
      val uid = requireUserId()
      val updates = mutableMapOf<String, Any>(
        "content" to newContent.take(100000),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (artifactId.isNotBlank()) updates["artifactId"] = artifactId.take(128)
      userDoc(uid).collection("chats").document(chatId).collection("messages").document(messageId)
        .update(updates).await()
    }

  suspend fun deleteChat(chatId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/chats/$chatId") {
      val uid = requireUserId()
      userDoc(uid).collection("chats").document(chatId).delete().await()
    }

  suspend fun saveProject(project: ProjectWorkspace): Result<String> {
    val id = project.id.ifBlank { "proj_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/projects/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("projects").document(id)
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(
          mapOf(
            "userId" to uid,
            "name" to project.name.take(80).ifBlank { "Untitled Project" },
            "description" to project.description.take(1000),
            "customInstructions" to project.customInstructions.take(8000),
            "memorySummary" to project.memorySummary.take(8000),
            "knowledgeNotes" to project.knowledgeNotes.take(30000),
            "assignedAgentIds" to project.assignedAgentIds.take(20),
            "assignedSkillIds" to project.assignedSkillIds.take(30),
            "tasks" to project.tasks.take(50),
            "fileNames" to project.fileNames.take(50),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      } else {
        ref.update(
          mapOf(
            "name" to project.name.take(80).ifBlank { "Untitled Project" },
            "description" to project.description.take(1000),
            "customInstructions" to project.customInstructions.take(8000),
            "memorySummary" to project.memorySummary.take(8000),
            "knowledgeNotes" to project.knowledgeNotes.take(30000),
            "assignedAgentIds" to project.assignedAgentIds.take(20),
            "assignedSkillIds" to project.assignedSkillIds.take(30),
            "tasks" to project.tasks.take(50),
            "fileNames" to project.fileNames.take(50),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun deleteProject(projectId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/projects/$projectId") {
      val uid = requireUserId()
      userDoc(uid).collection("projects").document(projectId).delete().await()
    }

  suspend fun saveSkill(skill: SkillDefinition): Result<String> {
    val id = skill.id.ifBlank { "skill_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/skills/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("skills").document(id)
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(skillToCreateMap(uid, skill)).await()
      } else {
        ref.update(
          mapOf(
            "name" to skill.name.take(80).ifBlank { "Custom Skill" },
            "description" to skill.description.take(500),
            "instructions" to skill.instructions.take(12000),
            "workflowSteps" to skill.workflowSteps.take(6000),
            "toolDefinitions" to skill.toolDefinitions.take(4000),
            "referenceNotes" to skill.referenceNotes.take(6000),
            "enabled" to skill.enabled,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun deleteSkill(skillId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/skills/$skillId") {
      val uid = requireUserId()
      userDoc(uid).collection("skills").document(skillId).delete().await()
    }

  suspend fun saveArtifact(artifact: ArtifactItem): Result<String> {
    val id = artifact.id.ifBlank { "art_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/artifacts/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("artifacts").document(id)
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(
          mapOf(
            "userId" to uid,
            "title" to artifact.title.take(120).ifBlank { "Artifact" },
            "artifactType" to artifact.artifactType,
            "language" to artifact.language.take(40),
            "content" to artifact.content.take(150000),
            "versionNumber" to artifact.versionNumber.coerceAtLeast(1L),
            "versionHistory" to artifact.versionHistory.take(20),
            "projectId" to artifact.projectId.take(128),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      } else {
        ref.update(
          mapOf(
            "title" to artifact.title.take(120).ifBlank { "Artifact" },
            "artifactType" to artifact.artifactType,
            "language" to artifact.language.take(40),
            "content" to artifact.content.take(150000),
            "versionNumber" to artifact.versionNumber.coerceAtLeast(1L),
            "versionHistory" to artifact.versionHistory.take(20),
            "projectId" to artifact.projectId.take(128),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun deleteArtifact(artifactId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/artifacts/$artifactId") {
      val uid = requireUserId()
      userDoc(uid).collection("artifacts").document(artifactId).delete().await()
    }

  suspend fun saveTheme(theme: CosmicThemeProfile): Result<String> {
    val id = theme.id.ifBlank { "theme_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/themes/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("themes").document(id)
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(themeToCreateMap(uid, theme)).await()
      } else {
        ref.update(
          mapOf(
            "name" to theme.name.take(60).ifBlank { "Custom Theme" },
            "primaryHex" to theme.primaryHex,
            "secondaryHex" to theme.secondaryHex,
            "tertiaryHex" to theme.tertiaryHex,
            "quaternaryHex" to theme.quaternaryHex,
            "backgroundHex" to theme.backgroundHex,
            "surfaceHex" to theme.surfaceHex,
            "cardHex" to theme.cardHex,
            "textHex" to theme.textHex,
            "iconHex" to theme.iconHex,
            "borderHex" to theme.borderHex,
            "accentHex" to theme.accentHex,
            "darkMode" to theme.darkMode,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun deleteTheme(themeId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/themes/$themeId") {
      val uid = requireUserId()
      userDoc(uid).collection("themes").document(themeId).delete().await()
    }

  suspend fun saveDashboardPage(page: DashboardPage): Result<String> {
    val id = page.id.ifBlank { "page_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/dashboards/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("dashboards").document(id)
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(
          mapOf(
            "userId" to uid,
            "pageName" to page.pageName.take(60).ifBlank { "Dashboard" },
            "widgetsJson" to page.widgetsJson.take(80000),
            "pageOrder" to page.pageOrder.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      } else {
        ref.update(
          mapOf(
            "pageName" to page.pageName.take(60).ifBlank { "Dashboard" },
            "widgetsJson" to page.widgetsJson.take(80000),
            "pageOrder" to page.pageOrder.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
      id
    }
  }

  suspend fun deleteDashboardPage(pageId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/dashboards/$pageId") {
      val uid = requireUserId()
      userDoc(uid).collection("dashboards").document(pageId).delete().await()
    }

  suspend fun saveBookmark(bookmark: BrowserBookmark): Result<String> {
    val id = bookmark.id.ifBlank { "bm_${safeShortId()}" }
    return runMutationWithId("users/${auth.currentUser?.uid}/bookmarks/$id") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("bookmarks").document(id)
      ref.set(
        mapOf(
          "userId" to uid,
          "title" to bookmark.title.take(120).ifBlank { bookmark.url.take(40) },
          "url" to bookmark.url.take(1000),
          "category" to bookmark.category.take(40),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      id
    }
  }

  suspend fun deleteBookmark(bookmarkId: String): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/bookmarks/$bookmarkId") {
      val uid = requireUserId()
      userDoc(uid).collection("bookmarks").document(bookmarkId).delete().await()
    }

  suspend fun saveConnector(connector: ConnectorState): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/connectors/${connector.id}") {
      val uid = requireUserId()
      val id = connector.id.ifBlank { "conn_${safeShortId()}" }
      val ref = userDoc(uid).collection("connectors").document(id)
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(connectorToCreateMap(uid, connector)).await()
      } else {
        ref.update(
          mapOf(
            "displayName" to connector.displayName.take(80),
            "connected" to connector.connected,
            "permissionsSummary" to connector.permissionsSummary.take(400),
            "lastStatus" to connector.lastStatus.take(300),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
    }

  suspend fun updatePreferences(prefs: UserPreferences): Result<Unit> =
    runMutation("users/${auth.currentUser?.uid}/preferences/main") {
      val uid = requireUserId()
      val ref = userDoc(uid).collection("preferences").document("main")
      val snap = ref.get().await()
      if (!snap.exists()) {
        ref.set(
          mapOf(
            "userId" to uid,
            "activeThemeId" to prefs.activeThemeId.take(128),
            "activeAgentId" to prefs.activeAgentId.take(128),
            "animationPreset" to prefs.animationPreset.take(40),
            "animationSpeed" to prefs.animationSpeed.coerceIn(0.25, 3.0),
            "animationIntensity" to prefs.animationIntensity.coerceIn(0.1, 2.0),
            "customAnimationUri" to prefs.customAnimationUri.take(600),
            "appBackgroundUri" to prefs.appBackgroundUri.take(600),
            "chatBackgroundUri" to prefs.chatBackgroundUri.take(600),
            "homeWallpaperUri" to prefs.homeWallpaperUri.take(600),
            "browserBackgroundUri" to prefs.browserBackgroundUri.take(600),
            "launcherIconStyle" to prefs.launcherIconStyle.take(40),
            "onboardingDone" to prefs.onboardingDone,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      } else {
        ref.update(
          mapOf(
            "activeThemeId" to prefs.activeThemeId.take(128),
            "activeAgentId" to prefs.activeAgentId.take(128),
            "animationPreset" to prefs.animationPreset.take(40),
            "animationSpeed" to prefs.animationSpeed.coerceIn(0.25, 3.0),
            "animationIntensity" to prefs.animationIntensity.coerceIn(0.1, 2.0),
            "customAnimationUri" to prefs.customAnimationUri.take(600),
            "appBackgroundUri" to prefs.appBackgroundUri.take(600),
            "chatBackgroundUri" to prefs.chatBackgroundUri.take(600),
            "homeWallpaperUri" to prefs.homeWallpaperUri.take(600),
            "browserBackgroundUri" to prefs.browserBackgroundUri.take(600),
            "launcherIconStyle" to prefs.launcherIconStyle.take(40),
            "onboardingDone" to prefs.onboardingDone,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).await()
      }
    }

  private fun agentToCreateMap(uid: String, agent: AgentProfile): Map<String, Any> = mapOf(
    "userId" to uid,
    "name" to agent.name.take(50).ifBlank { "Agent" },
    "avatarKey" to agent.avatarKey.take(40).ifBlank { "orb_cyan" },
    "providerConfigId" to agent.providerConfigId.take(128).ifBlank { "prov_cosmic_cloud" },
    "providerType" to agent.providerType.take(40),
    "modelId" to agent.modelId.take(120),
    "personality" to agent.personality.take(200),
    "customInstructions" to agent.customInstructions.take(8000),
    "wakeWord" to agent.wakeWord.take(40),
    "memorySummary" to agent.memorySummary.take(8000),
    "voiceName" to agent.voiceName.take(80),
    "voiceLanguage" to agent.voiceLanguage.take(20),
    "voiceSpeed" to agent.voiceSpeed.coerceIn(0.25, 4.0),
    "voicePitch" to agent.voicePitch.coerceIn(0.25, 4.0),
    "voiceStyle" to agent.voiceStyle.take(60),
    "skillIds" to agent.skillIds.take(30),
    "enabledTools" to agent.enabledTools.take(30),
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp(),
  )

  private fun skillToCreateMap(uid: String, skill: SkillDefinition): Map<String, Any> = mapOf(
    "userId" to uid,
    "name" to skill.name.take(80).ifBlank { "Skill" },
    "description" to skill.description.take(500),
    "instructions" to skill.instructions.take(12000),
    "workflowSteps" to skill.workflowSteps.take(6000),
    "toolDefinitions" to skill.toolDefinitions.take(4000),
    "referenceNotes" to skill.referenceNotes.take(6000),
    "enabled" to skill.enabled,
    "builtIn" to skill.builtIn,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp(),
  )

  private fun themeToCreateMap(uid: String, theme: CosmicThemeProfile): Map<String, Any> = mapOf(
    "userId" to uid,
    "name" to theme.name.take(60).ifBlank { "Cosmic" },
    "primaryHex" to theme.primaryHex,
    "secondaryHex" to theme.secondaryHex,
    "tertiaryHex" to theme.tertiaryHex,
    "quaternaryHex" to theme.quaternaryHex,
    "backgroundHex" to theme.backgroundHex,
    "surfaceHex" to theme.surfaceHex,
    "cardHex" to theme.cardHex,
    "textHex" to theme.textHex,
    "iconHex" to theme.iconHex,
    "borderHex" to theme.borderHex,
    "accentHex" to theme.accentHex,
    "darkMode" to theme.darkMode,
    "builtIn" to theme.builtIn,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp(),
  )

  private fun connectorToCreateMap(uid: String, conn: ConnectorState): Map<String, Any> = mapOf(
    "userId" to uid,
    "serviceKey" to conn.serviceKey.take(40).ifBlank { "custom" },
    "displayName" to conn.displayName.take(80).ifBlank { "Connector" },
    "connected" to conn.connected,
    "permissionsSummary" to conn.permissionsSummary.take(400),
    "lastStatus" to conn.lastStatus.take(300),
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp(),
  )

  private suspend fun runMutation(path: String, block: suspend () -> Unit): Result<Unit> = try {
    block()
    Result.success(Unit)
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    handleFirestoreError(e, OperationType.WRITE, path)
    Result.failure(e)
  }

  private suspend fun runMutationWithId(path: String, block: suspend () -> String): Result<String> = try {
    Result.success(block())
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    handleFirestoreError(e, OperationType.WRITE, path)
    Result.failure(e)
  }

  private fun safeShortId(): String = UUID.randomUUID().toString().replace("-", "").take(16)
}
