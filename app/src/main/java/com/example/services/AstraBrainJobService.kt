package com.example.services

import android.app.job.JobParameters
import android.app.job.JobService
import com.example.brain.AstraAiBrain
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.AgentProfile
import com.example.data.model.ProviderConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AstraBrainJobService : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var activeRun: Job? = null

  override fun onStartJob(params: JobParameters?): Boolean {
    activeRun?.cancel()
    activeRun = scope.launch {
      var needsReschedule = false
      runCatching {
        val ctx = applicationContext
        val repo = LocalCosmicRepository(ctx)
        val brain = AstraAiBrain.getInstance(ctx)
        val pending = brain.brainRepository.listPendingTasks()
        val agent = repo.agents.value.firstOrNull { it.active } ?: AgentProfile()
        val providers = repo.providers.value.ifEmpty { listOf(ProviderConfig()) }

        for (task in pending.take(3)) {
          val updated = brain.taskEngine.executeTaskById(task.id, agent, providers, brain)
          if (updated?.status == "QUEUED") needsReschedule = true
        }
      }
      jobFinished(params, needsReschedule)
    }
    return true
  }

  override fun onStopJob(params: JobParameters?): Boolean {
    activeRun?.cancel()
    return true
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }
}
