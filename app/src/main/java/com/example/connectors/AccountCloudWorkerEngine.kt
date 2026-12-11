package com.example.connectors

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.AccountJobStatus
import com.example.data.model.AccountScheduledJob
import com.example.data.model.AgentProfile
import com.example.data.model.CloudRelayConfig
import com.example.data.model.ProviderConfig
import com.example.data.model.SocialAccountActionLog
import com.example.data.model.SocialAccountProfile
import com.example.data.model.WebhookEventRecord
import com.example.services.AccountBackgroundJobService
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class JobBatchRunReport(
  val processedCount: Int = 0,
  val succeededCount: Int = 0,
  val failedCount: Int = 0,
  val rescheduledCount: Int = 0,
  val details: List<String> = emptyList(),
)

class AccountCloudWorkerEngine(
  private val context: Context,
  private val security: AccountSecurityEngine,
  private val apiClient: PlatformApiClient,
  private val publishApi: PlatformPublishApi,
) {
  private val appContext = context.applicationContext
  private val http = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  fun schedulePersistedBackgroundWorker(earliestLatencyMs: Long = 15_000L): Boolean {
    return runCatching {
      val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return false
      val component = ComponentName(appContext, AccountBackgroundJobService::class.java)
      val info = JobInfo.Builder(JOB_ID_ACCOUNT_AUTOMATION, component)
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        .setPersisted(true)
        .setMinimumLatency(earliestLatencyMs.coerceAtLeast(1_000L))
        .setOverrideDeadline((earliestLatencyMs + 5 * 60_000L).coerceAtLeast(60_000L))
        .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
        .build()
      scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS
    }.getOrDefault(false)
  }

  fun cancelBackgroundWorkerIfIdle(jobs: List<AccountScheduledJob>, relay: CloudRelayConfig) {
    val hasActiveWork = jobs.any {
      val st = it.resolvedStatus()
      st == AccountJobStatus.PENDING || st == AccountJobStatus.RETRYING
    }
    if (!hasActiveWork && !relay.enabled) {
      runCatching {
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
        scheduler?.cancel(JOB_ID_ACCOUNT_AUTOMATION)
      }
    }
  }

  suspend fun processDueJobs(
    repo: LocalCosmicRepository,
    aiClient: AiProviderClient,
    activeProvider: ProviderConfig,
    agents: List<AgentProfile>,
    nowMs: Long = System.currentTimeMillis(),
  ): JobBatchRunReport {
    val jobs = repo.accountJobs.value
    val accounts = repo.socialAccounts.value
    val dueJobs = jobs.filter { job ->
      val st = job.resolvedStatus()
      (st == AccountJobStatus.PENDING || st == AccountJobStatus.RETRYING) && job.scheduledAtMs <= nowMs
    }
    if (dueJobs.isEmpty()) return JobBatchRunReport()

    var succeeded = 0
    var failed = 0
    var rescheduled = 0
    val details = mutableListOf<String>()

    for (job in dueJobs) {
      val acc = accounts.firstOrNull { it.id == job.accountId }
      if (acc == null) {
        repo.saveAccountJob(
          job.copy(
            status = AccountJobStatus.FAILED.name,
            lastAttemptMs = nowMs,
            lastError = "Account was removed before scheduled execution.",
          ),
        )
        failed++
        details.add("Skipped orphaned job ${job.id} (account missing).")
        continue
      }

      // Attempt automatic OAuth refresh if token is nearing expiry
      runCatching {
        security.refreshOAuthTokenIfNeeded(acc).onSuccess { refreshed ->
          if (refreshed != null && refreshed.expiresAtMs > 0L) {
            repo.saveSocialAccount(acc.copy(tokenExpiresAtMs = refreshed.expiresAtMs))
          }
        }
      }

      val token = security.getAccessToken(acc.id)
      val requiredAction = when (job.actionType) {
        "PUBLISH_BLOG" -> PlatformActionType.PUBLISH_BLOG
        "UPLOAD_VIDEO" -> PlatformActionType.PUBLISH_VIDEO
        "REPLY_WEBHOOK" -> PlatformActionType.SEND_REPLY
        "UPDATE_PROFILE" -> PlatformActionType.UPDATE_PROFILE
        else -> if (AccountSecurityEngine.isAllowedApiEndpointUrl(job.mediaUrl)) {
          PlatformActionType.PUBLISH_IMAGE
        } else {
          PlatformActionType.PUBLISH_TEXT
        }
      }

      val capCheck = PlatformCapabilityRegistry.checkCapability(
        account = acc,
        hasAccessToken = token.isNotBlank(),
        action = requiredAction,
      )
      if (!capCheck.allowed) {
        repo.saveAccountJob(
          job.copy(
            status = AccountJobStatus.FAILED.name,
            lastAttemptMs = nowMs,
            lastError = capCheck.reason,
          ),
        )
        repo.appendSocialAccountLog(
          acc.id,
          SocialAccountActionLog(
            actionType = "Job Blocked",
            summary = capCheck.reason,
            success = false,
            actorAgentName = agents.firstOrNull { it.id == acc.assignedAgentId }?.name ?: "Worker",
          ),
        )
        failed++
        details.add("${acc.displayTitle()}: ${capCheck.reason}")
        continue
      }

      val res = when (job.actionType) {
        "UPDATE_PROFILE" -> apiClient.updateProfile(acc, token, newBio = job.contentText, newDisplayName = job.title)
        "REPLY_WEBHOOK" -> apiClient.sendOfficialReply(acc, token, recipientId = job.recipientId, replyText = job.contentText)
        else -> publishApi.publishContent(
          account = acc,
          accessToken = token,
          title = job.title,
          bodyText = job.contentText,
          mediaUrl = job.mediaUrl,
          localFilePath = if (!job.mediaUrl.startsWith("http")) job.mediaUrl else "",
          isBlog = job.actionType == "PUBLISH_BLOG",
        )
      }

      val actor = agents.firstOrNull { it.id == acc.assignedAgentId }?.name ?: "Cloud Worker"
      if (res.success) {
        repo.saveAccountJob(
          job.copy(
            status = AccountJobStatus.COMPLETED.name,
            lastAttemptMs = nowMs,
            lastError = "",
            externalConfirmationId = res.externalId,
          ),
        )
        repo.appendSocialAccountLog(
          acc.id,
          SocialAccountActionLog(
            actionType = "Scheduled Confirmed",
            summary = "${res.message} • ${job.contentText.take(90)}",
            success = true,
            externalId = res.externalId,
            httpStatus = res.httpStatus,
            actorAgentName = actor,
          ),
        )
        succeeded++
        details.add("${acc.displayTitle()}: ${res.message}")
      } else {
        val nextRetry = job.retryCount + 1
        if (res.retryable && nextRetry <= job.maxRetries) {
          val backoffMs = (1L shl (nextRetry - 1)) * 120_000L
          repo.saveAccountJob(
            job.copy(
              status = AccountJobStatus.RETRYING.name,
              retryCount = nextRetry,
              scheduledAtMs = nowMs + backoffMs,
              lastAttemptMs = nowMs,
              lastError = res.message,
            ),
          )
          rescheduled++
          schedulePersistedBackgroundWorker(backoffMs)
          details.add("${acc.displayTitle()}: Retry #$nextRetry scheduled (${res.message})")
        } else {
          repo.saveAccountJob(
            job.copy(
              status = AccountJobStatus.FAILED.name,
              retryCount = nextRetry,
              lastAttemptMs = nowMs,
              lastError = res.message,
            ),
          )
          repo.appendSocialAccountLog(
            acc.id,
            SocialAccountActionLog(
              actionType = "Scheduled Failed",
              summary = res.message,
              success = false,
              httpStatus = res.httpStatus,
              actorAgentName = actor,
            ),
          )
          failed++
          details.add("${acc.displayTitle()}: Failed (${res.message})")
        }
      }
    }

    // Re-schedule next pending job if any
    val nextFuture = repo.accountJobs.value
      .filter { it.resolvedStatus() == AccountJobStatus.PENDING || it.resolvedStatus() == AccountJobStatus.RETRYING }
      .minByOrNull { it.scheduledAtMs }
    if (nextFuture != null) {
      val delay = (nextFuture.scheduledAtMs - System.currentTimeMillis()).coerceAtLeast(15_000L)
      schedulePersistedBackgroundWorker(delay)
    }

    // Check incoming Telegram/webhook messages when auto-reply accounts are active
    if (OfflineAssistantEngine.isOnlineActive(appContext)) {
      pullRelayAndExecutePendingWebhooks(repo, aiClient, activeProvider, agents)
    }

    return JobBatchRunReport(dueJobs.size, succeeded, failed, rescheduled, details)
  }

  fun syncWithCloudRelay(
    relay: CloudRelayConfig,
    accounts: List<SocialAccountProfile>,
    jobs: List<AccountScheduledJob>,
  ): Result<CloudRelayConfig> = runCatching {
    val base = relay.relayBaseUrl.trim().trimEnd('/')
    if (!AccountSecurityEngine.isAllowedApiEndpointUrl(base)) {
      throw IllegalArgumentException("Cloud Worker Relay URL must be a valid public https:// URL.")
    }
    val secret = security.getCloudRelaySecret()
    if (secret.isBlank()) {
      throw IllegalStateException("Enter your Cloud Relay Bearer Secret (matching CLOUD_RELAY_SECRET on your deployed Worker).")
    }

    val payload = JSONObject().apply {
      put("syncedAtMs", System.currentTimeMillis())
      put(
        "accounts",
        JSONArray().apply {
          accounts.filter { it.connected && it.enabled }.forEach { acc ->
            val tok = security.getAccessToken(acc.id)
            val refresh = security.getRefreshToken(acc.id)
            val webhookSec = security.getWebhookSecret(acc.id)
            put(JSONObject().apply {
              put("id", acc.id)
              put("platform", acc.platform)
              put("handle", acc.accountHandle)
              put("externalAccountId", acc.externalAccountId)
              put("apiBaseUrl", acc.effectiveApiBaseUrl())
              put("allowAutoReply", acc.allowAutoReply && acc.autoReplyActive)
              put("brandVoicePrompt", acc.brandVoicePrompt)
              put("tokenExpiresAtMs", acc.tokenExpiresAtMs)
              if (tok.isNotBlank()) put("accessToken", tok)
              if (refresh.isNotBlank()) put("refreshToken", refresh)
              if (webhookSec.isNotBlank()) put("webhookSecret", webhookSec)
            })
          }
        },
      )
      put(
        "jobs",
        JSONArray().apply {
          jobs.filter {
            val st = it.resolvedStatus()
            st == AccountJobStatus.PENDING || st == AccountJobStatus.RETRYING || st == AccountJobStatus.CLOUD_DELEGATED
          }.forEach { j ->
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
              put("maxRetries", j.maxRetries)
            })
          }
        },
      )
    }.toString()

    val req = Request.Builder()
      .url("$base/api/sync")
      .header("Authorization", "Bearer $secret")
      .header("Accept", "application/json")
      .post(payload.toRequestBody(apiClient.jsonMime))
      .build()

    http.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IllegalStateException("Cloud Worker returned HTTP ${resp.code}: ${apiClient.extractApiError(body)}")
      }
      val parsed = runCatching { JSONObject(body) }.getOrNull()
      val acceptedJobs = parsed?.optInt("queuedJobs", 0) ?: 0
      val acceptedAccs = parsed?.optInt("syncedAccounts", 0) ?: 0
      relay.copy(
        enabled = true,
        lastSyncedMs = System.currentTimeMillis(),
        lastHeartbeatStatus = "24/7 Cloud Worker Live • $acceptedAccs account(s), $acceptedJobs queued job(s)",
      )
    }
  }

  suspend fun pullRelayAndExecutePendingWebhooks(
    repo: LocalCosmicRepository,
    aiClient: AiProviderClient,
    activeProvider: ProviderConfig,
    agents: List<AgentProfile>,
  ): Int {
    val relay = repo.cloudRelayConfig.value
    val effectiveUrl = relay.relayBaseUrl.trim().trimEnd('/')
    if (!relay.enabled || !AccountSecurityEngine.isAllowedApiEndpointUrl(effectiveUrl)) return 0
    val secret = security.getCloudRelaySecret()
    if (secret.isBlank()) return 0

    val req = Request.Builder()
      .url("$effectiveUrl/api/webhooks/pending")
      .header("Authorization", "Bearer $secret")
      .get()
      .build()

    val pulled = runCatching {
      http.newCall(req).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) return@use emptyList<WebhookEventRecord>()
        val arr = JSONObject(raw).optJSONArray("events") ?: return@use emptyList<WebhookEventRecord>()
        (0 until arr.length()).mapNotNull { i ->
          val o = arr.optJSONObject(i) ?: return@mapNotNull null
          WebhookEventRecord(
            id = o.optString("id"),
            accountId = o.optString("accountId"),
            platform = o.optString("platform"),
            senderId = o.optString("senderId"),
            senderName = o.optString("senderName"),
            conversationId = o.optString("conversationId"),
            messageText = o.optString("messageText"),
            signatureVerified = o.optBoolean("signatureVerified", true),
            aiReplyText = o.optString("aiReplyText"),
            replyExternalId = o.optString("replyExternalId"),
            status = o.optString("status", "RECEIVED"),
            receivedAtMs = o.optLong("receivedAtMs", System.currentTimeMillis()),
          )
        }
      }
    }.getOrDefault(emptyList())

    var handled = 0
    for (ev in pulled) {
      if (repo.webhookEvents.value.none { it.id == ev.id }) {
        repo.saveWebhookEvent(ev)
        handled++
      }
    }
    return handled
  }

  companion object {
    const val JOB_ID_ACCOUNT_AUTOMATION = 77042
  }
}
