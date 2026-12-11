package com.example.services

import android.app.job.JobParameters
import android.app.job.JobService
import com.example.ai.OfflineAssistantEngine
import com.example.connectors.AccountCloudWorkerEngine
import com.example.connectors.AccountSecurityEngine
import com.example.connectors.PlatformApiClient
import com.example.connectors.PlatformPublishApi
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.ProviderConfig
import com.example.data.security.SecureKeyVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AccountBackgroundJobService : JobService() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var activeRun: Job? = null

  override fun onStartJob(params: JobParameters?): Boolean {
    activeRun?.cancel()
    activeRun = serviceScope.launch {
      var needsReschedule = false
      runCatching {
        val ctx = applicationContext
        val vault = SecureKeyVault(ctx)
        val repo = LocalCosmicRepository(ctx)
        val security = AccountSecurityEngine(ctx, vault)
        val apiClient = PlatformApiClient()
        val publishApi = PlatformPublishApi(apiClient)
        val worker = AccountCloudWorkerEngine(ctx, security, apiClient, publishApi)
        val aiClient = CosmicAppRuntime.getAiClient(ctx)

        if (!OfflineAssistantEngine.isNetworkAvailable(ctx)) {
          needsReschedule = true
          return@runCatching
        }

        val activeProv = repo.providers.value.firstOrNull { it.active }
          ?: repo.providers.value.firstOrNull()
          ?: ProviderConfig()
        val report = worker.processDueJobs(
          repo = repo,
          aiClient = aiClient,
          activeProvider = activeProv,
          agents = repo.agents.value,
        )
        needsReschedule = report.rescheduledCount > 0 || repo.accountJobs.value.any {
          it.status == "PENDING" || it.status == "RETRYING"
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
    serviceScope.cancel()
    super.onDestroy()
  }
}
