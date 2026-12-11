package com.example.brain.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "memories")
data class MemoryEntity(
  @PrimaryKey val id: String = "mem_${UUID.randomUUID().toString().replace("-", "").take(12)}",
  val category: String = "USER_FACT", // USER_FACT, EPISODIC, TOOL_OUTCOME, PREFERENCE, CORRECTION, WORKFLOW, PROJECT_FACT, CROSS_AGENT_HANDOFF
  val scope: String = "PERSONAL", // PERSONAL, PROJECT, CROSS_AGENT_HANDOFF, WORKFLOW, CORRECTION, STYLE
  val projectId: String = "", // empty = cross-project/global; non-empty = strictly isolated to that project
  val sourceSessionId: String = "",
  val sourceAgentId: String = "",
  val sourceAgentName: String = "Legend",
  val sourceProviderId: String = "",
  val summary: String,
  val detail: String = "",
  val tagsCsv: String = "",
  val embeddingBlob: String = "",
  val confirmedByUser: Boolean = true,
  val supersededById: String = "",
  val importance: Int = 3, // 1..5
  val createdAtMs: Long = System.currentTimeMillis(),
  val lastAccessedAtMs: Long = System.currentTimeMillis(),
  val accessCount: Int = 1,
)

@Entity(tableName = "conversation_memories")
data class ConversationMemoryEntity(
  @PrimaryKey val sessionId: String,
  val sessionTitle: String = "Chat",
  val projectId: String = "",
  val lastAgentId: String = "",
  val lastAgentName: String = "Legend",
  val lastProviderId: String = "",
  val rollingSummary: String = "",
  val keyDecisions: String = "",
  val pendingTasks: String = "",
  val styleNotes: String = "",
  val messageCountIndexed: Int = 0,
  val embeddingBlob: String = "",
  val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "project_memories")
data class ProjectMemoryEntity(
  @PrimaryKey val projectId: String,
  val projectName: String,
  val objective: String = "",
  val requirements: String = "",
  val techStack: String = "",
  val implementationStatus: String = "PLANNING",
  val completedFeatures: String = "",
  val pendingFeatures: String = "",
  val knownBugs: String = "",
  val previousDecisions: String = "",
  val filesAndConfigs: String = "",
  val nextSteps: String = "",
  val lastAgentName: String = "Legend",
  val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "adaptive_user_profiles")
data class AdaptiveUserProfileEntity(
  @PrimaryKey val profileId: String = "default_user",
  val preferredLanguage: String = "Auto", // Auto, English, Hinglish, Hindi
  val preferredTone: String = "Clear & Direct",
  val detailLevel: String = "Balanced", // Concise, Balanced, Detailed
  val workingHabitsJson: String = "[]",
  val repeatedTaskCountsJson: String = "{}",
  val correctionRulesJson: String = "[]",
  val temporaryInstruction: String = "",
  val adaptiveLearningEnabled: Boolean = true,
  val memorySystemEnabled: Boolean = true,
  val crossAgentMemorySharingEnabled: Boolean = true,
  val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "business_projects")
data class BusinessProjectEntity(
  @PrimaryKey val id: String = "biz_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val name: String,
  val industry: String = "Digital & Technology",
  val stage: String = "GROWTH", // IDEA, MVP, GROWTH, SCALE
  val goalSummary: String = "",
  val targetRevenueMonthly: Double = 0.0,
  val currency: String = "USD",
  val dailyPlan: String = "",
  val weeklyPlan: String = "",
  val monthlyPlan: String = "",
  val competitorNotes: String = "",
  val marketingStrategy: String = "",
  val bottlenecksAndSolutions: String = "",
  val lastReportSummary: String = "",
  val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "business_ledger_entries")
data class BusinessLedgerEntryEntity(
  @PrimaryKey val id: String = "led_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val businessId: String,
  val entryType: String = "REVENUE", // REVENUE, EXPENSE, GOAL_PROGRESS
  val amount: Double = 0.0,
  val currency: String = "USD",
  val note: String = "",
  val sourceLabel: String = "Manual Entry",
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "social_calendar_items")
data class SocialCalendarItemEntity(
  @PrimaryKey val id: String = "scal_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val accountId: String,
  val platformName: String,
  val scheduledDateIso: String,
  val recommendedTimeWindow: String = "18:00 - 20:00",
  val contentFormat: String = "POST", // POST, REEL, SHORT, CAROUSEL, THREAD, BLOG
  val title: String,
  val captionDraft: String = "",
  val hashtagsCsv: String = "",
  val scriptOrOutline: String = "",
  val status: String = "IDEA", // IDEA, SCHEDULED, AWAITING_APPROVAL, PUBLISHED
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "pending_approvals")
data class PendingApprovalEntity(
  @PrimaryKey val id: String = "appr_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val domain: String, // BUSINESS_AUTOPILOT, SOCIAL_GROWTH
  val actionTitle: String,
  val actionDetail: String,
  val targetAccountOrEntity: String = "",
  val riskReason: String = "Requires explicit user confirmation before external/irreversible execution.",
  val payloadJson: String = "{}",
  val status: String = "PENDING", // PENDING, APPROVED, REJECTED
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "autonomous_tasks")
data class AutonomousTaskEntity(
  @PrimaryKey val id: String = "btask_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val title: String,
  val goalPrompt: String,
  val reasoningLevel: String = "HIGH",
  val status: String = "QUEUED", // QUEUED, RUNNING, COMPLETED, FAILED, PAUSED
  val currentStepIndex: Int = 0,
  val totalSteps: Int = 1,
  val planJson: String = "[]",
  val resultSummary: String = "",
  val lastError: String = "",
  val retryCount: Int = 0,
  val maxRetries: Int = 2,
  val scheduledAtMs: Long = System.currentTimeMillis(),
  val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "brain_audit_logs")
data class BrainAuditLogEntity(
  @PrimaryKey val id: String = "baud_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val eventType: String,
  val actorAgent: String,
  val summary: String,
  val success: Boolean = true,
  val latencyMs: Long = 0L,
  val timestampMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "evaluation_samples")
data class EvaluationSampleEntity(
  @PrimaryKey val id: String = "eval_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val sessionId: String = "",
  val messageId: String = "",
  val promptText: String,
  val responseText: String,
  val modelId: String,
  val reasoningLevel: String,
  val rating: Int = 1,
  val notes: String = "",
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "model_checkpoints")
data class ModelCheckpointEntity(
  @PrimaryKey val id: String = "ckpt_${UUID.randomUUID().toString().replace("-", "").take(10)}",
  val modelName: String,
  val providerType: String,
  val sourcePathOrEndpoint: String = "",
  val sampleCount: Int = 0,
  val status: String = "EXPORTED_LOCAL",
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface MemoryDao {
  @Query("SELECT * FROM memories WHERE supersededById = '' ORDER BY importance DESC, lastAccessedAtMs DESC LIMIT 300")
  fun observeAll(): Flow<List<MemoryEntity>>

  @Query("SELECT * FROM memories WHERE supersededById = '' ORDER BY lastAccessedAtMs DESC LIMIT :limit OFFSET :offset")
  suspend fun listPaged(limit: Int, offset: Int): List<MemoryEntity>

  @Query("SELECT * FROM memories WHERE supersededById = '' ORDER BY lastAccessedAtMs DESC LIMIT 350")
  suspend fun listRecentSnapshot(): List<MemoryEntity>

  @Query("SELECT * FROM memories WHERE scope = 'CROSS_AGENT_HANDOFF' AND supersededById = '' ORDER BY lastAccessedAtMs DESC LIMIT 12")
  suspend fun listRecentCrossAgentHandoffs(): List<MemoryEntity>

  @Query("SELECT * FROM memories WHERE sourceSessionId = :sessionId AND supersededById = '' ORDER BY lastAccessedAtMs DESC")
  suspend fun listBySession(sessionId: String): List<MemoryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: MemoryEntity)

  @Query("DELETE FROM memories WHERE id = :id")
  suspend fun deleteById(id: String): Int

  @Query("DELETE FROM memories WHERE sourceSessionId = :sessionId")
  suspend fun deleteBySessionId(sessionId: String): Int

  @Query("DELETE FROM memories WHERE projectId = :projectId")
  suspend fun deleteByProjectId(projectId: String): Int

  @Query("DELETE FROM memories WHERE projectId = ''")
  suspend fun clearGlobalMemories(): Int

  @Query("DELETE FROM memories")
  suspend fun clearAll(): Int
}

@Dao
interface ConversationMemoryDao {
  @Query("SELECT * FROM conversation_memories ORDER BY updatedAtMs DESC LIMIT 100")
  fun observeAll(): Flow<List<ConversationMemoryEntity>>

  @Query("SELECT * FROM conversation_memories WHERE sessionId = :sessionId LIMIT 1")
  suspend fun findBySessionId(sessionId: String): ConversationMemoryEntity?

  @Query("SELECT * FROM conversation_memories ORDER BY updatedAtMs DESC LIMIT :limit OFFSET :offset")
  suspend fun listPaged(limit: Int, offset: Int): List<ConversationMemoryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: ConversationMemoryEntity)

  @Query("DELETE FROM conversation_memories WHERE sessionId = :sessionId")
  suspend fun deleteBySessionId(sessionId: String): Int

  @Query("DELETE FROM conversation_memories")
  suspend fun clearAll(): Int
}

@Dao
interface ProjectMemoryDao {
  @Query("SELECT * FROM project_memories ORDER BY updatedAtMs DESC")
  fun observeAll(): Flow<List<ProjectMemoryEntity>>

  @Query("SELECT * FROM project_memories WHERE projectId = :projectId LIMIT 1")
  suspend fun findByProjectId(projectId: String): ProjectMemoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: ProjectMemoryEntity)

  @Query("DELETE FROM project_memories WHERE projectId = :projectId")
  suspend fun deleteByProjectId(projectId: String): Int
}

@Dao
interface AdaptiveUserProfileDao {
  @Query("SELECT * FROM adaptive_user_profiles WHERE profileId = 'default_user' LIMIT 1")
  fun observeDefault(): Flow<AdaptiveUserProfileEntity?>

  @Query("SELECT * FROM adaptive_user_profiles WHERE profileId = 'default_user' LIMIT 1")
  suspend fun getDefault(): AdaptiveUserProfileEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(profile: AdaptiveUserProfileEntity)
}

@Dao
interface BusinessAutopilotDao {
  @Query("SELECT * FROM business_projects ORDER BY updatedAtMs DESC")
  fun observeProjects(): Flow<List<BusinessProjectEntity>>

  @Query("SELECT * FROM business_projects WHERE id = :id LIMIT 1")
  suspend fun findProject(id: String): BusinessProjectEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertProject(project: BusinessProjectEntity)

  @Query("DELETE FROM business_projects WHERE id = :id")
  suspend fun deleteProject(id: String): Int

  @Query("SELECT * FROM business_ledger_entries ORDER BY createdAtMs DESC LIMIT 200")
  fun observeAllLedgerEntries(): Flow<List<BusinessLedgerEntryEntity>>

  @Query("SELECT * FROM business_ledger_entries WHERE businessId = :businessId ORDER BY createdAtMs DESC")
  suspend fun listLedgerForBusiness(businessId: String): List<BusinessLedgerEntryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertLedgerEntry(entry: BusinessLedgerEntryEntity)

  @Query("DELETE FROM business_ledger_entries WHERE id = :id")
  suspend fun deleteLedgerEntry(id: String): Int
}

@Dao
interface SocialGrowthDao {
  @Query("SELECT * FROM social_calendar_items ORDER BY createdAtMs DESC LIMIT 150")
  fun observeCalendar(): Flow<List<SocialCalendarItemEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCalendarItem(item: SocialCalendarItemEntity)

  @Query("DELETE FROM social_calendar_items WHERE id = :id")
  suspend fun deleteCalendarItem(id: String): Int
}

@Dao
interface PendingApprovalDao {
  @Query("SELECT * FROM pending_approvals ORDER BY createdAtMs DESC LIMIT 100")
  fun observeAll(): Flow<List<PendingApprovalEntity>>

  @Query("SELECT * FROM pending_approvals WHERE id = :id LIMIT 1")
  suspend fun findById(id: String): PendingApprovalEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: PendingApprovalEntity)

  @Query("DELETE FROM pending_approvals WHERE id = :id")
  suspend fun deleteById(id: String): Int
}

@Dao
interface AutonomousTaskDao {
  @Query("SELECT * FROM autonomous_tasks ORDER BY updatedAtMs DESC LIMIT 80")
  fun observeAll(): Flow<List<AutonomousTaskEntity>>

  @Query("SELECT * FROM autonomous_tasks WHERE status IN ('QUEUED', 'RUNNING') ORDER BY scheduledAtMs ASC")
  suspend fun listPendingSnapshot(): List<AutonomousTaskEntity>

  @Query("SELECT * FROM autonomous_tasks WHERE id = :id LIMIT 1")
  suspend fun findById(id: String): AutonomousTaskEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(task: AutonomousTaskEntity)

  @Query("DELETE FROM autonomous_tasks WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Dao
interface BrainAuditLogDao {
  @Query("SELECT * FROM brain_audit_logs ORDER BY timestampMs DESC LIMIT 120")
  fun observeRecent(): Flow<List<BrainAuditLogEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entry: BrainAuditLogEntity)

  @Query("DELETE FROM brain_audit_logs WHERE timestampMs < :olderThanMs")
  suspend fun pruneOlderThan(olderThanMs: Long)
}

@Dao
interface EvaluationDao {
  @Query("SELECT * FROM evaluation_samples ORDER BY createdAtMs DESC LIMIT 200")
  fun observeAllSamples(): Flow<List<EvaluationSampleEntity>>

  @Query("SELECT * FROM evaluation_samples ORDER BY createdAtMs DESC")
  suspend fun listAllSamplesSnapshot(): List<EvaluationSampleEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSample(sample: EvaluationSampleEntity)

  @Query("SELECT * FROM model_checkpoints ORDER BY createdAtMs DESC LIMIT 40")
  fun observeCheckpoints(): Flow<List<ModelCheckpointEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCheckpoint(ckpt: ModelCheckpointEntity)
}
