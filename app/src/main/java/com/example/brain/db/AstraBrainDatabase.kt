package com.example.brain.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    MemoryEntity::class,
    ConversationMemoryEntity::class,
    ProjectMemoryEntity::class,
    AdaptiveUserProfileEntity::class,
    BusinessProjectEntity::class,
    BusinessLedgerEntryEntity::class,
    SocialCalendarItemEntity::class,
    PendingApprovalEntity::class,
    AutonomousTaskEntity::class,
    BrainAuditLogEntity::class,
    EvaluationSampleEntity::class,
    ModelCheckpointEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
abstract class AstraBrainDatabase : RoomDatabase() {
  abstract fun memoryDao(): MemoryDao
  abstract fun conversationMemoryDao(): ConversationMemoryDao
  abstract fun projectMemoryDao(): ProjectMemoryDao
  abstract fun adaptiveUserProfileDao(): AdaptiveUserProfileDao
  abstract fun businessAutopilotDao(): BusinessAutopilotDao
  abstract fun socialGrowthDao(): SocialGrowthDao
  abstract fun pendingApprovalDao(): PendingApprovalDao
  abstract fun autonomousTaskDao(): AutonomousTaskDao
  abstract fun auditLogDao(): BrainAuditLogDao
  abstract fun evaluationDao(): EvaluationDao

  companion object {
    @Volatile
    private var INSTANCE: AstraBrainDatabase? = null

    fun getInstance(context: Context): AstraBrainDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          AstraBrainDatabase::class.java,
          "astra_brain_memory.db",
        )
          .fallbackToDestructiveMigration(true)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
