package com.example.brain.db

import android.content.Context
import com.example.brain.AstraSecurityGuard
import com.example.brain.SemanticVectorIndex
import com.example.data.model.ReasoningLevel
import java.util.Locale
import kotlin.math.exp
import kotlinx.coroutines.flow.Flow

class AstraBrainRepository private constructor(
  private val db: AstraBrainDatabase,
) {
  constructor(context: Context) : this(AstraBrainDatabase.getInstance(context))

  fun observeMemories(): Flow<List<MemoryEntity>> = db.memoryDao().observeAll()
  fun observeConversationMemories(): Flow<List<ConversationMemoryEntity>> = db.conversationMemoryDao().observeAll()
  fun observeProjectMemories(): Flow<List<ProjectMemoryEntity>> = db.projectMemoryDao().observeAll()
  fun observeAdaptiveProfile(): Flow<AdaptiveUserProfileEntity?> = db.adaptiveUserProfileDao().observeDefault()
  fun observeBusinessProjects(): Flow<List<BusinessProjectEntity>> = db.businessAutopilotDao().observeProjects()
  fun observeBusinessLedger(): Flow<List<BusinessLedgerEntryEntity>> = db.businessAutopilotDao().observeAllLedgerEntries()
  fun observeSocialCalendar(): Flow<List<SocialCalendarItemEntity>> = db.socialGrowthDao().observeCalendar()
  fun observePendingApprovals(): Flow<List<PendingApprovalEntity>> = db.pendingApprovalDao().observeAll()
  fun observeAutonomousTasks(): Flow<List<AutonomousTaskEntity>> = db.autonomousTaskDao().observeAll()
  fun observeAuditLogs(): Flow<List<BrainAuditLogEntity>> = db.auditLogDao().observeRecent()
  fun observeEvaluationSamples(): Flow<List<EvaluationSampleEntity>> = db.evaluationDao().observeAllSamples()
  fun observeCheckpoints(): Flow<List<ModelCheckpointEntity>> = db.evaluationDao().observeCheckpoints()

  /**
   * Stores or updates an episodic/semantic memory record with project isolation,
   * Jaccard deduplication within identical scope+project, and vector indexing.
   */
  suspend fun remember(
    summary: String,
    category: String = "USER_FACT",
    detail: String = "",
    tags: List<String> = emptyList(),
    importance: Int = 3,
    scope: String = "PERSONAL",
    projectId: String = "",
    sourceSessionId: String = "",
    sourceAgentId: String = "",
    sourceAgentName: String = "Legend",
    sourceProviderId: String = "",
    confirmedByUser: Boolean = true,
  ): MemoryEntity {
    val safeSummary = AstraSecurityGuard.redactSecrets(summary.trim()).take(380)
    val safeDetail = AstraSecurityGuard.redactSecrets(detail.trim()).take(1400)
    if (safeSummary.isBlank()) {
      return MemoryEntity(category = category, scope = scope, summary = "", detail = safeDetail)
    }
    val now = System.currentTimeMillis()
    val candidateTokens = tokenize(safeSummary)
    val existing = db.memoryDao().listRecentSnapshot()

    val duplicate = existing.firstOrNull { item ->
      item.scope == scope &&
        item.projectId == projectId &&
        jaccardSimilarity(candidateTokens, tokenize(item.summary)) >= 0.72
    }

    val entity = if (duplicate != null) {
      val mergedSummary = if (safeSummary.length >= duplicate.summary.length) safeSummary else duplicate.summary
      val mergedDetail = safeDetail.ifBlank { duplicate.detail }
      val vec = SemanticVectorIndex.encode(SemanticVectorIndex.embed("$mergedSummary $mergedDetail"))
      duplicate.copy(
        summary = mergedSummary,
        detail = mergedDetail,
        tagsCsv = mergeTags(duplicate.tagsCsv, tags),
        embeddingBlob = vec,
        importance = maxOf(duplicate.importance, importance.coerceIn(1, 5)),
        sourceSessionId = sourceSessionId.ifBlank { duplicate.sourceSessionId },
        sourceAgentId = sourceAgentId.ifBlank { duplicate.sourceAgentId },
        sourceAgentName = sourceAgentName.ifBlank { duplicate.sourceAgentName },
        sourceProviderId = sourceProviderId.ifBlank { duplicate.sourceProviderId },
        lastAccessedAtMs = now,
        accessCount = duplicate.accessCount + 1,
      )
    } else {
      val vec = SemanticVectorIndex.encode(SemanticVectorIndex.embed("$safeSummary $safeDetail"))
      MemoryEntity(
        category = category,
        scope = scope,
        projectId = projectId,
        sourceSessionId = sourceSessionId,
        sourceAgentId = sourceAgentId,
        sourceAgentName = sourceAgentName.ifBlank { "Legend" },
        sourceProviderId = sourceProviderId,
        summary = safeSummary,
        detail = safeDetail,
        tagsCsv = tags.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct().joinToString(","),
        embeddingBlob = vec,
        confirmedByUser = confirmedByUser,
        importance = importance.coerceIn(1, 5),
        createdAtMs = now,
        lastAccessedAtMs = now,
        accessCount = 1,
      )
    }
    db.memoryDao().upsert(entity)
    return entity
  }

  /**
   * Supersedes older conflicting instructions sharing key domain terms so newer corrections win.
   */
  suspend fun supersedeAndRemember(
    conflictKeyword: String,
    newSummary: String,
    category: String,
    scope: String = "PERSONAL",
    projectId: String = "",
    detail: String = "",
    tags: List<String> = emptyList(),
    importance: Int = 4,
    sourceSessionId: String = "",
    sourceAgentId: String = "",
    sourceAgentName: String = "Legend",
  ): MemoryEntity {
    val saved = remember(
      summary = newSummary,
      category = category,
      detail = detail,
      tags = tags,
      importance = importance,
      scope = scope,
      projectId = projectId,
      sourceSessionId = sourceSessionId,
      sourceAgentId = sourceAgentId,
      sourceAgentName = sourceAgentName,
    )
    if (conflictKeyword.isNotBlank()) {
      val keyLower = conflictKeyword.lowercase(Locale.ROOT)
      val recent = db.memoryDao().listRecentSnapshot()
      recent.filter { mem ->
        mem.id != saved.id &&
          mem.projectId == projectId &&
          (mem.category == category || mem.scope == scope) &&
          mem.summary.lowercase(Locale.ROOT).contains(keyLower)
      }.forEach { old ->
        db.memoryDao().upsert(old.copy(supersededById = saved.id))
      }
    }
    return saved
  }

  /**
   * Hybrid semantic vector + token Jaccard + recency + importance memory recall.
   * Enforces strict project isolation: records belonging to a different projectId are excluded.
   */
  suspend fun recall(
    query: String,
    limit: Int = 5,
    activeProjectId: String = "",
    includeCrossAgentHandoffs: Boolean = true,
    scopeFilter: String? = null,
    includeOtherProjects: Boolean = false,
  ): List<MemoryEntity> {
    val all = db.memoryDao().listRecentSnapshot()
    if (all.isEmpty()) return emptyList()

    val qTokens = tokenize(query)
    val qVec = SemanticVectorIndex.embed(query)
    val now = System.currentTimeMillis()
    val queryPrefix = query.trim().lowercase(Locale.ROOT).take(28)

    val filtered = all.filter { mem ->
      val projectIsolatedOk = includeOtherProjects ||
        mem.projectId.isBlank() ||
        (activeProjectId.isNotBlank() && mem.projectId == activeProjectId)
      val handoffOk = includeCrossAgentHandoffs || mem.scope != "CROSS_AGENT_HANDOFF"
      val scopeOk = scopeFilter.isNullOrBlank() || scopeFilter == "ALL" || mem.scope.equals(scopeFilter, ignoreCase = true)
      projectIsolatedOk && handoffOk && scopeOk
    }

    val ranked = filtered.map { mem ->
      val memTokens = tokenize("${mem.summary} ${mem.detail} ${mem.tagsCsv}")
      val overlap = if (qTokens.isEmpty()) 0.25 else jaccardSimilarity(qTokens, memTokens)
      val memVec = if (mem.embeddingBlob.isNotBlank()) {
        SemanticVectorIndex.decode(mem.embeddingBlob)
      } else {
        SemanticVectorIndex.embed("${mem.summary} ${mem.detail}")
      }
      val cosine = SemanticVectorIndex.cosineSimilarity(qVec, memVec).coerceAtLeast(0.0)
      val substringBoost = if (queryPrefix.length >= 4 && mem.summary.lowercase(Locale.ROOT).contains(queryPrefix)) 0.85 else 0.0
      val projectMatchBoost = if (activeProjectId.isNotBlank() && mem.projectId == activeProjectId) 0.55 else 0.0
      val ageDays = ((now - mem.lastAccessedAtMs).coerceAtLeast(0L)).toDouble() / 86_400_000.0
      val recencyScore = exp(-0.08 * ageDays)
      val importanceScore = mem.importance.coerceIn(1, 5) / 5.0
      val totalScore = cosine * 3.8 + overlap * 3.2 + substringBoost + projectMatchBoost + recencyScore * 1.0 + importanceScore * 1.1
      mem to totalScore
    }
      .filter { (mem, score) -> qTokens.isEmpty() || score >= 0.45 || mem.importance >= 4 }
      .sortedByDescending { it.second }
      .take(limit)
      .map { it.first }

    ranked.forEach { mem ->
      db.memoryDao().upsert(mem.copy(lastAccessedAtMs = now, accessCount = mem.accessCount + 1))
    }
    return ranked
  }

  suspend fun listRecentCrossAgentHandoffs(limit: Int = 6): List<MemoryEntity> =
    db.memoryDao().listRecentCrossAgentHandoffs().take(limit)

  suspend fun listMemoriesPaged(
    query: String = "",
    scopeFilter: String = "ALL",
    page: Int = 0,
    pageSize: Int = 25,
  ): List<MemoryEntity> {
    val cleanQuery = query.trim()
    val all = db.memoryDao().listRecentSnapshot().filter { mem ->
      scopeFilter == "ALL" || mem.scope.equals(scopeFilter, ignoreCase = true)
    }
    val matched = if (cleanQuery.isBlank()) {
      all
    } else {
      val qTokens = tokenize(cleanQuery)
      val qVec = SemanticVectorIndex.embed(cleanQuery)
      val lowerQ = cleanQuery.lowercase(Locale.ROOT)
      all.mapNotNull { mem ->
        val text = "${mem.summary} ${mem.detail} ${mem.tagsCsv} ${mem.sourceAgentName}"
        val directHit = text.lowercase(Locale.ROOT).contains(lowerQ)
        val sim = SemanticVectorIndex.cosineSimilarity(
          qVec,
          if (mem.embeddingBlob.isNotBlank()) SemanticVectorIndex.decode(mem.embeddingBlob) else SemanticVectorIndex.embed(text),
        )
        val overlap = jaccardSimilarity(qTokens, tokenize(text))
        val score = (if (directHit) 2.5 else 0.0) + sim * 3.0 + overlap * 2.5
        if (directHit || score >= 0.35) mem to score else null
      }.sortedByDescending { it.second }.map { it.first }
    }
    val offset = (page.coerceAtLeast(0) * pageSize).coerceAtMost(matched.size)
    return matched.drop(offset).take(pageSize)
  }

  suspend fun editMemory(
    id: String,
    newSummary: String,
    newDetail: String,
    newImportance: Int,
  ): Boolean {
    val existing = db.memoryDao().listRecentSnapshot().firstOrNull { it.id == id } ?: return false
    val safeSummary = AstraSecurityGuard.redactSecrets(newSummary.trim()).take(380)
    if (safeSummary.isBlank()) return false
    val safeDetail = AstraSecurityGuard.redactSecrets(newDetail.trim()).take(1400)
    val vec = SemanticVectorIndex.encode(SemanticVectorIndex.embed("$safeSummary $safeDetail"))
    db.memoryDao().upsert(
      existing.copy(
        summary = safeSummary,
        detail = safeDetail,
        importance = newImportance.coerceIn(1, 5),
        embeddingBlob = vec,
        lastAccessedAtMs = System.currentTimeMillis(),
      ),
    )
    return true
  }

  suspend fun deleteMemory(id: String): Boolean = db.memoryDao().deleteById(id) > 0

  suspend fun deleteMatchingMemories(topicQuery: String, sessionId: String = ""): Int {
    val clean = topicQuery.trim().lowercase(Locale.ROOT)
    if (clean.isBlank()) return 0
    val tokens = tokenize(clean)
    val qVec = SemanticVectorIndex.embed(clean)
    val all = db.memoryDao().listRecentSnapshot()
    var removed = 0
    for (mem in all) {
      if (sessionId.isNotBlank() && mem.sourceSessionId == sessionId) {
        if (mem.summary.lowercase(Locale.ROOT).contains(clean)) {
          removed += db.memoryDao().deleteById(mem.id)
          continue
        }
      }
      val haystack = "${mem.summary} ${mem.detail} ${mem.tagsCsv}".lowercase(Locale.ROOT)
      val vec = if (mem.embeddingBlob.isNotBlank()) SemanticVectorIndex.decode(mem.embeddingBlob) else SemanticVectorIndex.embed(haystack)
      val sim = SemanticVectorIndex.cosineSimilarity(qVec, vec)
      val jac = jaccardSimilarity(tokens, tokenize(haystack))
      if (haystack.contains(clean) || (tokens.isNotEmpty() && (jac >= 0.45 || sim >= 0.58))) {
        removed += db.memoryDao().deleteById(mem.id)
      }
    }
    return removed
  }

  suspend fun clearSessionMemories(sessionId: String): Int {
    val m = db.memoryDao().deleteBySessionId(sessionId)
    val c = db.conversationMemoryDao().deleteBySessionId(sessionId)
    return m + c
  }

  suspend fun clearLongTermGlobalMemories(): Int = db.memoryDao().clearGlobalMemories()

  suspend fun clearMemories(): Int {
    val m = db.memoryDao().clearAll()
    val c = db.conversationMemoryDao().clearAll()
    return m + c
  }

  // --- Conversation Memory (Layer A & Layer C) ---
  suspend fun getConversationMemory(sessionId: String): ConversationMemoryEntity? =
    db.conversationMemoryDao().findBySessionId(sessionId)

  suspend fun upsertConversationMemory(entity: ConversationMemoryEntity) {
    val embedInput = "${entity.sessionTitle} ${entity.rollingSummary} ${entity.keyDecisions} ${entity.pendingTasks}"
    val withVec = entity.copy(
      embeddingBlob = SemanticVectorIndex.encode(SemanticVectorIndex.embed(embedInput)),
      updatedAtMs = System.currentTimeMillis(),
    )
    db.conversationMemoryDao().upsert(withVec)
  }

  suspend fun searchConversationMemories(query: String, limit: Int = 5): List<ConversationMemoryEntity> {
    val list = db.conversationMemoryDao().listPaged(limit = 100, offset = 0)
    if (list.isEmpty()) return emptyList()
    if (query.isBlank()) return list.take(limit)
    val qVec = SemanticVectorIndex.embed(query)
    val qTokens = tokenize(query)
    return list.mapNotNull { conv ->
      val text = "${conv.sessionTitle} ${conv.rollingSummary} ${conv.keyDecisions} ${conv.pendingTasks}"
      val vec = if (conv.embeddingBlob.isNotBlank()) SemanticVectorIndex.decode(conv.embeddingBlob) else SemanticVectorIndex.embed(text)
      val score = SemanticVectorIndex.cosineSimilarity(qVec, vec) * 3.5 + jaccardSimilarity(qTokens, tokenize(text)) * 3.0
      if (score >= 0.35 || text.lowercase(Locale.ROOT).contains(query.lowercase(Locale.ROOT).take(24))) conv to score else null
    }.sortedByDescending { it.second }.take(limit).map { it.first }
  }

  suspend fun listConversationMemoriesPaged(page: Int, pageSize: Int = 20): List<ConversationMemoryEntity> =
    db.conversationMemoryDao().listPaged(limit = pageSize, offset = page.coerceAtLeast(0) * pageSize)

  suspend fun deleteConversationMemory(sessionId: String): Int =
    db.conversationMemoryDao().deleteBySessionId(sessionId)

  // --- Strictly Isolated Project Memory (Layer D) ---
  suspend fun getProjectMemory(projectId: String): ProjectMemoryEntity? =
    if (projectId.isBlank()) null else db.projectMemoryDao().findByProjectId(projectId)

  suspend fun upsertProjectMemory(entity: ProjectMemoryEntity) {
    if (entity.projectId.isBlank()) return
    db.projectMemoryDao().upsert(entity.copy(updatedAtMs = System.currentTimeMillis()))
  }

  suspend fun deleteProjectMemory(projectId: String): Int {
    val p = db.projectMemoryDao().deleteByProjectId(projectId)
    val m = db.memoryDao().deleteByProjectId(projectId)
    return p + m
  }

  // --- Adaptive User Profile (System 1 & Layer B) ---
  suspend fun getOrCreateAdaptiveProfile(): AdaptiveUserProfileEntity {
    return db.adaptiveUserProfileDao().getDefault() ?: AdaptiveUserProfileEntity().also {
      db.adaptiveUserProfileDao().upsert(it)
    }
  }

  suspend fun saveAdaptiveProfile(profile: AdaptiveUserProfileEntity) {
    db.adaptiveUserProfileDao().upsert(profile.copy(updatedAtMs = System.currentTimeMillis()))
  }

  // --- Business Autopilot Persistence (System 2) ---
  suspend fun findBusinessProject(id: String): BusinessProjectEntity? = db.businessAutopilotDao().findProject(id)

  suspend fun upsertBusinessProject(project: BusinessProjectEntity) {
    db.businessAutopilotDao().upsertProject(project.copy(updatedAtMs = System.currentTimeMillis()))
  }

  suspend fun deleteBusinessProject(id: String): Int = db.businessAutopilotDao().deleteProject(id)

  suspend fun insertBusinessLedgerEntry(entry: BusinessLedgerEntryEntity) {
    db.businessAutopilotDao().insertLedgerEntry(entry)
  }

  suspend fun listLedgerForBusiness(businessId: String): List<BusinessLedgerEntryEntity> =
    db.businessAutopilotDao().listLedgerForBusiness(businessId)

  suspend fun deleteBusinessLedgerEntry(id: String): Int = db.businessAutopilotDao().deleteLedgerEntry(id)

  // --- Social Growth Calendar Persistence (System 3) ---
  suspend fun upsertSocialCalendarItem(item: SocialCalendarItemEntity) {
    db.socialGrowthDao().upsertCalendarItem(item)
  }

  suspend fun deleteSocialCalendarItem(id: String): Int = db.socialGrowthDao().deleteCalendarItem(id)

  // --- User Confirmation / Approval Queue (Systems 2 & 3) ---
  suspend fun enqueueApproval(item: PendingApprovalEntity): PendingApprovalEntity {
    db.pendingApprovalDao().upsert(item)
    return item
  }

  suspend fun findApproval(id: String): PendingApprovalEntity? = db.pendingApprovalDao().findById(id)

  suspend fun updateApprovalStatus(id: String, status: String) {
    val existing = db.pendingApprovalDao().findById(id) ?: return
    db.pendingApprovalDao().upsert(existing.copy(status = status))
  }

  suspend fun deleteApproval(id: String): Int = db.pendingApprovalDao().deleteById(id)

  // --- Autonomous Tasks, Audit Logs & Evaluations ---
  suspend fun enqueueAutonomousTask(
    title: String,
    goalPrompt: String,
    reasoningLevel: ReasoningLevel,
    totalSteps: Int = 3,
    planJson: String = "[]",
    scheduledAtMs: Long = System.currentTimeMillis(),
  ): AutonomousTaskEntity {
    val task = AutonomousTaskEntity(
      title = title.trim().ifBlank { goalPrompt.take(48) },
      goalPrompt = goalPrompt.trim(),
      reasoningLevel = reasoningLevel.name,
      status = "QUEUED",
      currentStepIndex = 0,
      totalSteps = totalSteps.coerceAtLeast(1),
      planJson = planJson,
      scheduledAtMs = scheduledAtMs,
      updatedAtMs = System.currentTimeMillis(),
    )
    db.autonomousTaskDao().upsert(task)
    return task
  }

  suspend fun upsertTask(task: AutonomousTaskEntity) {
    db.autonomousTaskDao().upsert(task.copy(updatedAtMs = System.currentTimeMillis()))
  }

  suspend fun getTask(id: String): AutonomousTaskEntity? = db.autonomousTaskDao().findById(id)

  suspend fun listPendingTasks(): List<AutonomousTaskEntity> = db.autonomousTaskDao().listPendingSnapshot()

  suspend fun deleteTask(id: String) = db.autonomousTaskDao().deleteById(id)

  suspend fun logAudit(
    eventType: String,
    actorAgent: String,
    summary: String,
    success: Boolean = true,
    latencyMs: Long = 0L,
  ) {
    db.auditLogDao().insert(
      BrainAuditLogEntity(
        eventType = eventType,
        actorAgent = actorAgent,
        summary = summary.take(500),
        success = success,
        latencyMs = latencyMs,
        timestampMs = System.currentTimeMillis(),
      ),
    )
  }

  suspend fun recordFeedback(
    sessionId: String,
    messageId: String,
    promptText: String,
    responseText: String,
    modelId: String,
    reasoningLevel: String,
    positive: Boolean,
    notes: String = "",
  ): EvaluationSampleEntity {
    val sample = EvaluationSampleEntity(
      id = "eval_${messageId.ifBlank { sessionId }}_${System.currentTimeMillis() % 100000}",
      sessionId = sessionId,
      messageId = messageId,
      promptText = promptText.take(2000),
      responseText = responseText.take(4000),
      modelId = modelId,
      reasoningLevel = reasoningLevel,
      rating = if (positive) 1 else -1,
      notes = notes,
    )
    db.evaluationDao().upsertSample(sample)
    return sample
  }

  suspend fun listAllSamples(): List<EvaluationSampleEntity> = db.evaluationDao().listAllSamplesSnapshot()

  suspend fun saveCheckpoint(checkpoint: ModelCheckpointEntity) = db.evaluationDao().upsertCheckpoint(checkpoint)

  companion object {
    @Volatile
    private var INSTANCE: AstraBrainRepository? = null

    fun getInstance(context: Context): AstraBrainRepository {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: AstraBrainRepository(AstraBrainDatabase.getInstance(context)).also { INSTANCE = it }
      }
    }

    internal fun tokenize(text: String): Set<String> = text
      .lowercase(Locale.ROOT)
      .replace(Regex("[^a-z0-9\\u0900-\\u097f\\s]"), " ")
      .split(Regex("\\s+"))
      .filter { it.length >= 3 && it !in stopWords }
      .toSet()

    internal fun jaccardSimilarity(a: Set<String>, b: Set<String>): Double {
      if (a.isEmpty() || b.isEmpty()) return 0.0
      val intersection = a.count { it in b }
      val union = a.size + b.size - intersection
      return if (union <= 0) 0.0 else intersection.toDouble() / union.toDouble()
    }

    private fun mergeTags(existingCsv: String, newTags: List<String>): String {
      val set = linkedSetOf<String>()
      existingCsv.split(',').map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.forEach(set::add)
      newTags.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.forEach(set::add)
      return set.joinToString(",")
    }

    private val stopWords = setOf(
      "the", "and", "for", "with", "that", "this", "what", "who", "when", "where", "why", "how",
      "can", "you", "are", "from", "into", "about", "please", "tell", "explain", "kya", "hai",
      "hain", "karo", "batao", "mera", "mere", "mein", "aur", "nahi",
    )
  }
}
