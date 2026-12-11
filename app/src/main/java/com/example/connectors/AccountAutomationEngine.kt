package com.example.connectors

import android.content.Context
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.data.model.AccountJobStatus
import com.example.data.model.AccountScheduledJob
import com.example.data.model.AgentProfile
import com.example.data.model.ProviderConfig
import com.example.data.model.SocialAccountActionLog
import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialAuthMethod
import com.example.data.model.SocialPlatformType
import com.example.data.model.WebhookEventRecord
import com.example.data.security.SecureKeyVault
import com.example.files.VideoGenerationEngine
import com.example.files.VideoGenerationSpec
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AccountActionIntent {
  CREATE_POST,
  PUBLISH_BLOG,
  UPLOAD_VIDEO,
  SCHEDULE_POST,
  CHAT_OR_REPLY,
  UPDATE_PROFILE,
  CHECK_ACTIVITY,
  CHECK_ALL_ACTIVITY,
}

data class AccountExecutionResult(
  val accountId: String,
  val accountLabel: String,
  val summary: String,
  val logEntry: SocialAccountActionLog? = null,
  val scheduledJob: AccountScheduledJob? = null,
  val newWebhooks: List<WebhookEventRecord> = emptyList(),
  val updatedProfile: SocialAccountProfile? = null,
  val permissionDenied: Boolean = false,
  val openOAuthAccountId: String? = null,
)

class AccountAutomationEngine(
  context: Context,
  private val keyVault: SecureKeyVault,
) {
  private val appContext = context.applicationContext
  val security = AccountSecurityEngine(appContext, keyVault)
  val apiClient = PlatformApiClient()
  val publishApi = PlatformPublishApi(apiClient)
  val cloudWorker = AccountCloudWorkerEngine(appContext, security, apiClient, publishApi)

  fun hasAccessToken(accountId: String): Boolean = security.hasAccessToken(accountId)
  fun hasRefreshToken(accountId: String): Boolean = security.hasRefreshToken(accountId)
  fun hasWebhookSecret(accountId: String): Boolean = security.hasWebhookSecret(accountId)

  fun removeSecrets(accountId: String) = security.removeAccountSecrets(accountId)

  suspend fun connectWithVerifiedToken(
    profile: SocialAccountProfile,
    accessTokenInput: String?,
    refreshTokenInput: String?,
    clientSecretInput: String?,
    webhookSecretInput: String?,
    onlineActive: Boolean,
  ): SocialAccountProfile = withContext(Dispatchers.IO) {
    val cleanAccess = accessTokenInput?.trim().orEmpty()
    val cleanRefresh = refreshTokenInput?.trim().orEmpty()
    val cleanClientSecret = clientSecretInput?.trim().orEmpty()
    val cleanWebhookSecret = webhookSecretInput?.trim().orEmpty()

    security.saveOAuthTokens(
      accountId = profile.id,
      accessToken = cleanAccess.takeIf { it.isNotBlank() },
      refreshToken = cleanRefresh.takeIf { it.isNotBlank() },
      clientSecret = cleanClientSecret.takeIf { it.isNotBlank() },
      webhookSecret = cleanWebhookSecret.takeIf { it.isNotBlank() },
    )

    val plat = profile.resolvedPlatform()
    val effectiveToken = security.getAccessToken(profile.id)
    val base = profile.apiBaseUrl.trim().ifBlank { plat.apiBaseUrl }
    if (effectiveToken.isBlank()) {
      return@withContext profile.copy(
        apiBaseUrl = base,
        webUrl = base,
        connected = false,
        oauthVerified = false,
        statusMessage = "Not connected: Complete OAuth 2.0 PKCE or save a verified ${plat.displayName} API token.",
      )
    }

    if (!onlineActive) {
      return@withContext profile.copy(
        apiBaseUrl = base,
        webUrl = base,
        connected = true,
        oauthVerified = false,
        enabled = true,
        statusMessage = "Encrypted token saved offline. Connect to internet & tap Inspect/Verify Profile to confirm with ${plat.displayName}.",
      )
    }

    val verified = apiClient.fetchProfile(profile.copy(apiBaseUrl = base, webUrl = base), effectiveToken)
    verified.fold(
      onSuccess = { p ->
        val log = SocialAccountActionLog(
          actionType = "API Verified",
          summary = p.summary,
          success = true,
          externalId = p.externalId,
          httpStatus = p.httpStatus,
          actorAgentName = "Security Engine",
        )
        profile.copy(
          apiBaseUrl = base,
          webUrl = base,
          externalAccountId = p.externalId.ifBlank { profile.externalAccountId },
          accountHandle = p.handle.ifBlank { profile.accountHandle },
          profileBio = p.bio.ifBlank { profile.profileBio },
          followersCount = if (p.followersCount >= 0L) p.followersCount else profile.followersCount,
          connected = true,
          oauthVerified = true,
          enabled = true,
          statusMessage = "${p.summary} • Encrypted OAuth/API active",
          recentLogs = (listOf(log) + profile.recentLogs).take(30),
        )
      },
      onFailure = { err ->
        val log = SocialAccountActionLog(
          actionType = "Auth Failed",
          summary = err.message ?: "Verification failed",
          success = false,
          actorAgentName = "Security Engine",
        )
        profile.copy(
          apiBaseUrl = base,
          webUrl = base,
          connected = false,
          oauthVerified = false,
          statusMessage = err.message ?: "${plat.displayName} API verification failed.",
          recentLogs = (listOf(log) + profile.recentLogs).take(30),
        )
      },
    )
  }

  suspend fun executeAccountPrompt(
    prompt: String,
    agent: AgentProfile,
    accounts: List<SocialAccountProfile>,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    videoEngine: VideoGenerationEngine?,
    onlineActive: Boolean,
    pendingWebhooks: List<WebhookEventRecord> = emptyList(),
  ): AccountExecutionResult? = withContext(Dispatchers.IO) {
    val intent = detectAccountIntent(prompt)
    if (intent == AccountActionIntent.CHECK_ALL_ACTIVITY) {
      return@withContext handleCheckAllAccounts(accounts, agent, onlineActive)
    }

    val matched = matchAccountForPrompt(prompt, accounts) ?: return@withContext null

    if (!matched.enabled || !matched.connected) {
      return@withContext AccountExecutionResult(
        accountId = matched.id,
        accountLabel = matched.displayTitle(),
        summary = "${matched.displayTitle()} is disconnected or paused. Connect via OAuth 2.0 / API Token in Accounts & Pages.",
        permissionDenied = true,
        openOAuthAccountId = if (matched.resolvedAuthMethod() == SocialAuthMethod.OAUTH2_PKCE && matched.oauthClientId.isNotBlank()) matched.id else null,
      )
    }

    if (!matched.isAgentAuthorized(agent.id)) {
      return@withContext AccountExecutionResult(
        accountId = matched.id,
        accountLabel = matched.displayTitle(),
        summary = "${agent.name} is not authorized to manage ${matched.displayTitle()}. Assign ${agent.name} (or All Agents) in Accounts & Pages.",
        permissionDenied = true,
      )
    }

    if (!matched.allowPromptControl) {
      return@withContext AccountExecutionResult(
        accountId = matched.id,
        accountLabel = matched.displayTitle(),
        summary = "Prompt control is disabled on ${matched.displayTitle()} in Accounts & Pages.",
        permissionDenied = true,
      )
    }

    // Attempt proactive token refresh when online
    if (onlineActive) {
      security.refreshOAuthTokenIfNeeded(matched)
    }
    val accessToken = security.getAccessToken(matched.id)

    return@withContext when (intent) {
      AccountActionIntent.CHECK_ACTIVITY,
      AccountActionIntent.CHECK_ALL_ACTIVITY -> handleInspectAccount(matched, accessToken, agent, onlineActive)
      AccountActionIntent.UPDATE_PROFILE -> handleProfileUpdate(matched, accessToken, prompt, agent, provider, aiClient, onlineActive)
      AccountActionIntent.CHAT_OR_REPLY -> handleWebhookOrApiReply(matched, accessToken, prompt, agent, provider, aiClient, onlineActive, pendingWebhooks)
      AccountActionIntent.SCHEDULE_POST -> handleScheduleContent(matched, accessToken, prompt, agent, provider, aiClient, onlineActive)
      AccountActionIntent.UPLOAD_VIDEO -> handlePublishVideo(matched, accessToken, prompt, agent, provider, aiClient, videoEngine, onlineActive)
      AccountActionIntent.PUBLISH_BLOG -> handlePublishBlogOrPost(matched, accessToken, prompt, agent, provider, aiClient, onlineActive, isBlog = true)
      AccountActionIntent.CREATE_POST -> handlePublishBlogOrPost(matched, accessToken, prompt, agent, provider, aiClient, onlineActive, isBlog = false)
    }
  }

  private fun handleCheckAllAccounts(
    accounts: List<SocialAccountProfile>,
    agent: AgentProfile,
    onlineActive: Boolean,
  ): AccountExecutionResult {
    if (accounts.isEmpty()) {
      return AccountExecutionResult(
        accountId = "all_accounts",
        accountLabel = "Universal Accounts",
        summary = "No official accounts are connected yet. Open Accounts & Pages to connect via OAuth 2.0 or official API tokens.",
      )
    }
    val lines = accounts.map { acc ->
      val caps = PlatformCapabilityRegistry.getCapabilities(acc.resolvedPlatform())
      val tok = security.getAccessToken(acc.id)
      val permCheck = PlatformCapabilityRegistry.checkCapability(acc, tok.isNotBlank(), PlatformActionType.READ_ACTIVITY)
      val liveSummary = if (onlineActive && permCheck.allowed) {
        val r = apiClient.fetchRecentActivity(acc, tok)
        r.summary
      } else {
        acc.statusMessage
      }
      val latestLog = acc.recentLogs.firstOrNull()?.let { " • Last: [${it.actionType}] ${it.summary.take(70)}" }.orEmpty()
      "${acc.displayTitle()} (${acc.accountHandle.ifBlank { acc.externalAccountId.ifBlank { "Account" } }}): $liveSummary$latestLog [Capabilities: ${caps.supportedLabels().joinToString(", ")}]"
    }
    return AccountExecutionResult(
      accountId = accounts.first().id,
      accountLabel = "${agent.name} • Universal Accounts",
      summary = "Connected Account Activity (${accounts.size}):\n\n" + lines.joinToString("\n\n"),
    )
  }

  private fun handleInspectAccount(
    account: SocialAccountProfile,
    accessToken: String,
    agent: AgentProfile,
    onlineActive: Boolean,
  ): AccountExecutionResult {
    val cap = PlatformCapabilityRegistry.checkCapability(account, accessToken.isNotBlank(), PlatformActionType.READ_ACTIVITY)
    if (!cap.allowed) {
      return AccountExecutionResult(account.id, account.displayTitle(), cap.reason, permissionDenied = true)
    }
    if (!onlineActive) {
      val cached = account.recentLogs.take(4).joinToString("\n") { "• [${it.actionType}] ${it.summary}" }
      return AccountExecutionResult(
        accountId = account.id,
        accountLabel = account.displayTitle(),
        summary = "${account.displayTitle()} (Offline cached state): ${account.statusMessage}" + if (cached.isNotBlank()) "\n\nRecent Logs:\n$cached" else "",
      )
    }
    val prof = apiClient.fetchProfile(account, accessToken)
    val act = apiClient.fetchRecentActivity(account, accessToken)
    val updatedAcc = prof.getOrNull()?.let { p ->
      account.copy(
        externalAccountId = p.externalId.ifBlank { account.externalAccountId },
        accountHandle = p.handle.ifBlank { account.accountHandle },
        profileBio = p.bio.ifBlank { account.profileBio },
        followersCount = if (p.followersCount >= 0L) p.followersCount else account.followersCount,
        oauthVerified = true,
        statusMessage = p.summary,
      )
    }
    val log = SocialAccountActionLog(
      actionType = "Activity Check",
      summary = act.summary.take(140),
      success = act.success,
      httpStatus = act.httpStatus,
      actorAgentName = agent.name,
    )
    return AccountExecutionResult(
      accountId = account.id,
      accountLabel = account.displayTitle(),
      summary = buildString {
        appendLine(prof.getOrNull()?.summary ?: account.displayTitle())
        if (account.followersCount >= 0L || (updatedAcc?.followersCount ?: -1L) >= 0L) {
          appendLine("Followers/Subscribers: ${updatedAcc?.followersCount ?: account.followersCount}")
        }
        append(act.summary)
      },
      logEntry = log,
      newWebhooks = act.incomingMessages,
      updatedProfile = updatedAcc,
    )
  }

  private suspend fun handleProfileUpdate(
    account: SocialAccountProfile,
    accessToken: String,
    prompt: String,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    onlineActive: Boolean,
  ): AccountExecutionResult {
    val cap = PlatformCapabilityRegistry.checkCapability(account, accessToken.isNotBlank(), PlatformActionType.UPDATE_PROFILE)
    if (!cap.allowed) {
      val log = SocialAccountActionLog(actionType = "Profile Update Rejected", summary = cap.reason.take(150), success = false, actorAgentName = agent.name)
      return AccountExecutionResult(account.id, account.displayTitle(), cap.reason, logEntry = log, permissionDenied = true)
    }
    if (!onlineActive) {
      return AccountExecutionResult(account.id, account.displayTitle(), "Device is offline. Connect to internet to update ${account.displayTitle()} profile via official API.")
    }

    val extractedBio = extractCleanTopic(prompt)
    val finalBio = if (aiClient.hasSavedKey(provider.id)) {
      aiClient.completeOnce(
        provider = provider,
        systemPrompt = "Extract or craft ONLY the new concise profile bio/description requested for ${account.displayTitle()}. Output ONLY the bio text.",
        userPrompt = prompt,
      ).getOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: extractedBio
    } else extractedBio

    val res = apiClient.updateProfile(account, accessToken, newBio = finalBio)
    val log = SocialAccountActionLog(
      actionType = if (res.success) "Profile Updated" else "Profile Update Failed",
      summary = res.message,
      success = res.success,
      externalId = res.externalId,
      httpStatus = res.httpStatus,
      actorAgentName = agent.name,
    )
    val updated = if (res.success) account.copy(profileBio = finalBio) else null
    return AccountExecutionResult(
      accountId = account.id,
      accountLabel = account.displayTitle(),
      summary = if (res.success) "${res.message}\n\nNew Bio: $finalBio" else "Profile update not completed: ${res.message}",
      logEntry = log,
      updatedProfile = updated,
    )
  }

  private suspend fun handleWebhookOrApiReply(
    account: SocialAccountProfile,
    accessToken: String,
    prompt: String,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    onlineActive: Boolean,
    pendingWebhooks: List<WebhookEventRecord>,
  ): AccountExecutionResult {
    val cap = PlatformCapabilityRegistry.checkCapability(account, accessToken.isNotBlank(), PlatformActionType.SEND_REPLY)
    if (!cap.allowed) {
      return AccountExecutionResult(account.id, account.displayTitle(), cap.reason, permissionDenied = true)
    }
    if (!onlineActive) {
      return AccountExecutionResult(account.id, account.displayTitle(), "Offline: replies require network connectivity to call ${account.displayTitle()} official messaging API.")
    }

    // If Telegram, pull live updates first
    val liveIncoming = if (account.resolvedPlatform() == SocialPlatformType.TELEGRAM) {
      apiClient.fetchRecentActivity(account, accessToken).incomingMessages
    } else emptyList()

    val targets = (liveIncoming + pendingWebhooks.filter { it.accountId == account.id && it.status == "RECEIVED" })
      .distinctBy { it.id }

    if (targets.isEmpty()) {
      return AccountExecutionResult(
        accountId = account.id,
        accountLabel = account.displayTitle(),
        summary = "No unread verified webhook messages are pending for ${account.displayTitle()}. Configure ${account.displayTitle()} webhook URL toward your Cloud Worker to receive real-time incoming DMs 24/7.",
        newWebhooks = liveIncoming,
      )
    }

    val lines = mutableListOf<String>()
    var successCount = 0
    for (ev in targets.take(5)) {
      val replyText = generateAiReply(account, agent, ev.senderName, ev.messageText, provider, aiClient)
      val sent = apiClient.sendOfficialReply(account, accessToken, ev.senderId, replyText, ev.conversationId)
      if (sent.success) {
        successCount++
        lines.add("• Replied to ${ev.senderName} (HTTP ${sent.httpStatus}): \"$replyText\"")
      } else {
        lines.add("• Failed replying to ${ev.senderName}: ${sent.message}")
      }
    }
    val log = SocialAccountActionLog(
      actionType = "Webhook Replies",
      summary = "Sent $successCount/${targets.take(5).size} replies via ${account.displayTitle()} API",
      success = successCount > 0,
      actorAgentName = agent.name,
    )
    return AccountExecutionResult(
      accountId = account.id,
      accountLabel = account.displayTitle(),
      summary = "${account.displayTitle()} AI Messaging:\n" + lines.joinToString("\n"),
      logEntry = log,
      newWebhooks = liveIncoming,
    )
  }

  private suspend fun handleScheduleContent(
    account: SocialAccountProfile,
    accessToken: String,
    prompt: String,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    onlineActive: Boolean,
  ): AccountExecutionResult {
    val cap = PlatformCapabilityRegistry.checkCapability(account, accessToken.isNotBlank(), PlatformActionType.SCHEDULE_CONTENT)
    if (!cap.allowed) {
      return AccountExecutionResult(account.id, account.displayTitle(), cap.reason, permissionDenied = true)
    }
    val isBlog = prompt.lowercase(Locale.ROOT).contains("blog") || account.resolvedPlatform() in setOf(SocialPlatformType.WORDPRESS, SocialPlatformType.BLOGGER, SocialPlatformType.SHOPIFY)
    val content = generateContent(prompt, account, agent, provider, aiClient, onlineActive, isBlog)
    val delayMs = parseScheduleDelayMs(prompt)
    val scheduledAt = System.currentTimeMillis() + delayMs
    val job = AccountScheduledJob(
      accountId = account.id,
      platform = account.platform,
      actionType = if (isBlog) "PUBLISH_BLOG" else "PUBLISH_POST",
      title = extractCleanTopic(prompt).take(80),
      contentText = content,
      scheduledAtMs = scheduledAt,
      status = AccountJobStatus.PENDING.name,
    )
    cloudWorker.schedulePersistedBackgroundWorker(delayMs.coerceAtLeast(15_000L))
    val log = SocialAccountActionLog(
      actionType = "Scheduled Job",
      summary = "Queued for ${formatDelayLabel(delayMs)}: ${content.take(90)}",
      success = true,
      externalId = job.id,
      actorAgentName = agent.name,
    )
    return AccountExecutionResult(
      accountId = account.id,
      accountLabel = account.displayTitle(),
      summary = "Scheduled ${account.displayTitle()} post in ${formatDelayLabel(delayMs)} (Job ID: ${job.id}). Sync with your 24/7 Cloud Worker to ensure execution even if your phone is powered off.\n\nContent:\n$content",
      logEntry = log,
      scheduledJob = job,
    )
  }

  private suspend fun handlePublishVideo(
    account: SocialAccountProfile,
    accessToken: String,
    prompt: String,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    videoEngine: VideoGenerationEngine?,
    onlineActive: Boolean,
  ): AccountExecutionResult {
    val cap = PlatformCapabilityRegistry.checkCapability(account, accessToken.isNotBlank(), PlatformActionType.PUBLISH_VIDEO)
    if (!cap.allowed) {
      return AccountExecutionResult(account.id, account.displayTitle(), cap.reason, permissionDenied = true)
    }
    val topic = extractCleanTopic(prompt)
    val desc = generateContent(prompt, account, agent, provider, aiClient, onlineActive, isBlog = false)
    val generatedVideo = if (videoEngine != null) {
      videoEngine.generateVideoForAgent(
        agent = agent,
        provider = provider,
        aiClient = aiClient,
        spec = VideoGenerationSpec(topic = topic.ifBlank { "AI Highlight" }, durationSeconds = 6, landscape = account.resolvedPlatform() == SocialPlatformType.YOUTUBE),
        hasApiKey = aiClient.hasSavedKey(provider.id),
      ).getOrNull()?.record?.localPath.orEmpty()
    } else ""

    if (!onlineActive) {
      return AccountExecutionResult(
        accountId = account.id,
        accountLabel = account.displayTitle(),
        summary = "Offline: video created locally (${generatedVideo.ifBlank { "none" }}). Connect to internet to upload via ${account.displayTitle()} official API.",
      )
    }

    val pub = publishApi.publishContent(
      account = account,
      accessToken = accessToken,
      title = topic.ifBlank { "New Video" },
      bodyText = desc,
      localFilePath = generatedVideo,
      isBlog = false,
    )
    val log = SocialAccountActionLog(
      actionType = if (pub.success) "Video Uploaded" else "Upload Failed",
      summary = pub.message,
      success = pub.success,
      externalId = pub.externalId,
      httpStatus = pub.httpStatus,
      actorAgentName = agent.name,
    )
    return AccountExecutionResult(
      accountId = account.id,
      accountLabel = account.displayTitle(),
      summary = if (pub.success) "${pub.message}\n\nDescription:\n$desc" else "Official upload did not succeed: ${pub.message}",
      logEntry = log,
    )
  }

  private suspend fun handlePublishBlogOrPost(
    account: SocialAccountProfile,
    accessToken: String,
    prompt: String,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    onlineActive: Boolean,
    isBlog: Boolean,
  ): AccountExecutionResult {
    val requestedUrl = extractHttpsUrlFromPrompt(prompt)
    val action = when {
      isBlog -> PlatformActionType.PUBLISH_BLOG
      requestedUrl.isNotBlank() || account.resolvedPlatform() == SocialPlatformType.INSTAGRAM || account.resolvedPlatform() == SocialPlatformType.PINTEREST ->
        PlatformActionType.PUBLISH_IMAGE
      else -> PlatformActionType.PUBLISH_TEXT
    }
    val cap = PlatformCapabilityRegistry.checkCapability(account, accessToken.isNotBlank(), action)
    if (!cap.allowed) {
      val log = SocialAccountActionLog(actionType = "Blocked", summary = cap.reason.take(150), success = false, actorAgentName = agent.name)
      return AccountExecutionResult(account.id, account.displayTitle(), cap.reason, logEntry = log, permissionDenied = true)
    }

    val title = extractCleanTopic(prompt).take(85)
    val content = generateContent(prompt, account, agent, provider, aiClient, onlineActive, isBlog)
    if (!onlineActive) {
      val queued = AccountScheduledJob(
        accountId = account.id,
        platform = account.platform,
        actionType = if (isBlog) "PUBLISH_BLOG" else "PUBLISH_POST",
        title = title,
        contentText = content,
        mediaUrl = requestedUrl,
        scheduledAtMs = System.currentTimeMillis() + 15_000L,
      )
      cloudWorker.schedulePersistedBackgroundWorker(15_000L)
      val log = SocialAccountActionLog(actionType = "Queued Offline", summary = "Queued for API publish once online", success = false, externalId = queued.id, actorAgentName = agent.name)
      return AccountExecutionResult(
        accountId = account.id,
        accountLabel = account.displayTitle(),
        summary = "Device is offline — queued for official ${account.displayTitle()} API publish as soon as network returns (Job ${queued.id}).\n\n$content",
        logEntry = log,
        scheduledJob = queued,
      )
    }

    val pub = publishApi.publishContent(
      account = account,
      accessToken = accessToken,
      title = title,
      bodyText = content,
      mediaUrl = requestedUrl,
      isBlog = isBlog,
    )
    val log = SocialAccountActionLog(
      actionType = if (pub.success) (if (isBlog) "Blog Published" else "Post Published") else "Publish Failed",
      summary = pub.message,
      success = pub.success,
      externalId = pub.externalId,
      httpStatus = pub.httpStatus,
      actorAgentName = agent.name,
    )
    return AccountExecutionResult(
      accountId = account.id,
      accountLabel = account.displayTitle(),
      summary = if (pub.success) "${pub.message}\n\n$content" else "Official API did not publish: ${pub.message}\n\nPrepared Draft:\n$content",
      logEntry = log,
    )
  }

  suspend fun processVerifiedWebhookPayload(
    account: SocialAccountProfile,
    senderId: String,
    senderName: String,
    conversationId: String,
    messageText: String,
    rawBody: ByteArray,
    headers: Map<String, String>,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    requireSignatureVerification: Boolean = true,
  ): Pair<WebhookEventRecord, SocialAccountActionLog> = withContext(Dispatchers.IO) {
    val plat = account.resolvedPlatform()
    val secret = security.getWebhookSecret(account.id)
    val sigOk = if (requireSignatureVerification) {
      AccountSecurityEngine.verifyWebhookSignature(plat, secret, rawBody, headers)
    } else true

    if (!sigOk) {
      val rejected = WebhookEventRecord(
        accountId = account.id,
        platform = account.platform,
        senderId = senderId,
        senderName = senderName,
        conversationId = conversationId,
        messageText = messageText,
        signatureVerified = false,
        status = "UNVERIFIED_REJECTED",
      )
      val log = SocialAccountActionLog(
        actionType = "Webhook Rejected",
        summary = "Invalid cryptographic webhook signature for ${account.displayTitle()}",
        success = false,
        actorAgentName = "Security Engine",
      )
      return@withContext rejected to log
    }

    val accessToken = security.getAccessToken(account.id)
    val canReply = account.allowChatDm && account.allowAutoReply && account.autoReplyActive &&
      PlatformCapabilityRegistry.checkCapability(account, accessToken.isNotBlank(), PlatformActionType.SEND_REPLY).allowed

    if (!canReply) {
      val rec = WebhookEventRecord(
        accountId = account.id,
        platform = account.platform,
        senderId = senderId,
        senderName = senderName,
        conversationId = conversationId,
        messageText = messageText,
        signatureVerified = true,
        status = "RECEIVED",
      )
      val log = SocialAccountActionLog(
        actionType = "Webhook Logged",
        summary = "Verified message from $senderName (Auto-Reply paused)",
        success = true,
        actorAgentName = agent.name,
      )
      return@withContext rec to log
    }

    val reply = generateAiReply(account, agent, senderName, messageText, provider, aiClient)
    val sent = apiClient.sendOfficialReply(account, accessToken, senderId, reply, conversationId)
    val rec = WebhookEventRecord(
      accountId = account.id,
      platform = account.platform,
      senderId = senderId,
      senderName = senderName,
      conversationId = conversationId,
      messageText = messageText,
      signatureVerified = true,
      aiReplyText = reply,
      replyExternalId = sent.externalId,
      status = if (sent.success) "REPLIED" else "FAILED",
    )
    val log = SocialAccountActionLog(
      actionType = if (sent.success) "AI Webhook Reply" else "Webhook Reply Failed",
      summary = if (sent.success) "Replied to $senderName: \"$reply\"" else sent.message,
      success = sent.success,
      externalId = sent.externalId,
      httpStatus = sent.httpStatus,
      actorAgentName = agent.name,
    )
    rec to log
  }

  suspend fun generateContent(
    prompt: String,
    account: SocialAccountProfile,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    onlineActive: Boolean,
    isBlog: Boolean,
  ): String {
    if (onlineActive && aiClient.hasSavedKey(provider.id)) {
      val sys = buildString {
        appendLine("You are ${agent.name} managing ${account.displayTitle()} (${account.accountHandle.ifBlank { "official account" }}).")
        if (account.brandVoicePrompt.isNotBlank()) appendLine("Brand voice: ${account.brandVoicePrompt}")
        if (isBlog) {
          append("Write a clean, engaging blog post body in plain readable paragraphs without raw markdown # headings or ** bold syntax.")
        } else {
          append("Write ONLY the ready-to-publish social caption/post with natural emojis and 3-5 relevant hashtags in the user's language.")
        }
      }
      val res = aiClient.completeOnce(provider = provider, systemPrompt = sys, userPrompt = prompt).getOrNull()?.trim()
      if (!res.isNullOrBlank()) return res
    }
    return buildOfflineContentDraft(prompt, account.resolvedPlatform(), agent.name, isBlog)
  }

  private suspend fun generateAiReply(
    account: SocialAccountProfile,
    agent: AgentProfile,
    sender: String,
    incoming: String,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
  ): String {
    if (OfflineAssistantEngine.isOnlineActive(appContext) && aiClient.hasSavedKey(provider.id)) {
      val sys = buildString {
        appendLine("You are ${agent.name} managing incoming official messages on ${account.displayTitle()} (${account.accountHandle}).")
        if (account.brandVoicePrompt.isNotBlank()) appendLine("Voice & Rules: ${account.brandVoicePrompt}")
        append("Write a concise, polite 1-2 sentence reply in the sender's language. Output ONLY the reply text.")
      }
      val reply = aiClient.completeOnce(provider, sys, "Message from $sender: \"$incoming\"").getOrNull()?.trim()
      if (!reply.isNullOrBlank()) return reply
    }
    return OfflineAssistantEngine.answerOfflineChat(
      prompt = "Write a brief helpful customer reply to: $incoming",
      agent = agent,
      context = appContext,
    )
  }

  companion object {
    fun isAccountManagementPrompt(prompt: String, accounts: List<SocialAccountProfile>): Boolean {
      val lower = prompt.lowercase(Locale.ROOT).trim()
      if (detectAccountIntent(lower) == AccountActionIntent.CHECK_ALL_ACTIVITY) return true
      val hasTarget = matchAccountForPrompt(prompt, accounts) != null ||
        SocialPlatformType.entries.any { plat -> platformAliases(plat).any { lower.contains(it) } }
      if (!hasTarget) return false
      val accountVerb = listOf(
        "post", "publish", "upload", "blog", "article", "schedule", "tweet", "pin",
        "reply", "message", "messages", "dm", "inbox", "comment",
        "bio", "profile", "account", "activity", "analytics", "webhook",
      ).any { lower.contains(it) }
      return accountVerb
    }

    fun matchAccountForPrompt(
      prompt: String,
      accounts: List<SocialAccountProfile>,
    ): SocialAccountProfile? {
      if (accounts.isEmpty()) return null
      val lower = prompt.lowercase(Locale.ROOT)
      val active = accounts.filter { it.enabled && it.connected }
      if (active.isEmpty()) return null

      active.firstOrNull { acc ->
        val h = acc.accountHandle.trim().removePrefix("@").lowercase(Locale.ROOT)
        h.length >= 3 && (lower.contains("@$h") || Regex("\\b${Regex.escape(h)}\\b").containsMatchIn(lower))
      }?.let { return it }

      active.firstOrNull { acc ->
        val custom = acc.customName.trim().lowercase(Locale.ROOT)
        custom.length >= 3 && lower.contains(custom)
      }?.let { return it }

      return active.firstOrNull { acc ->
        platformAliases(acc.resolvedPlatform()).any { it.isNotBlank() && lower.contains(it) }
      }
    }

    private fun platformAliases(plat: SocialPlatformType): List<String> = when (plat) {
      SocialPlatformType.INSTAGRAM -> listOf("instagram", "insta", "ig account", "ig page")
      SocialPlatformType.FACEBOOK -> listOf("facebook", "fb page", "fb account")
      SocialPlatformType.YOUTUBE -> listOf("youtube", "yt channel")
      SocialPlatformType.X_TWITTER -> listOf("twitter", "tweet", "x account", "post on x", "on x")
      SocialPlatformType.TIKTOK -> listOf("tiktok", "tik tok")
      SocialPlatformType.LINKEDIN -> listOf("linkedin")
      SocialPlatformType.PINTEREST -> listOf("pinterest")
      SocialPlatformType.REDDIT -> listOf("reddit", "subreddit")
      SocialPlatformType.TELEGRAM -> listOf("telegram")
      SocialPlatformType.WHATSAPP_BUSINESS -> listOf("whatsapp", "wa business")
      SocialPlatformType.WORDPRESS -> listOf("wordpress", "wp blog", "wp site")
      SocialPlatformType.BLOGGER -> listOf("blogger")
      SocialPlatformType.SHOPIFY -> listOf("shopify")
      SocialPlatformType.CUSTOM_OAUTH_API -> listOf("custom api")
    }

    fun detectAccountIntent(prompt: String): AccountActionIntent {
      val lower = prompt.lowercase(Locale.ROOT)
      if ((lower.contains("all connected") || lower.contains("all account")) &&
        (lower.contains("activity") || lower.contains("activities") || lower.contains("status") || lower.contains("check"))
      ) {
        return AccountActionIntent.CHECK_ALL_ACTIVITY
      }
      if (listOf("schedule", "tomorrow", "kal ", "in 1 hour", "in 30", "later", "auto post at").any { lower.contains(it) }) {
        return AccountActionIntent.SCHEDULE_POST
      }
      if (listOf("change my", "update profile", "edit profile", "change bio", "update bio", "channel description").any { lower.contains(it) }) {
        return AccountActionIntent.UPDATE_PROFILE
      }
      if (listOf("upload a video", "upload video", "publish video", "youtube video").any { lower.contains(it) }) {
        return AccountActionIntent.UPLOAD_VIDEO
      }
      if (listOf("blog", "article", "wordpress", "blogger").any { lower.contains(it) } &&
        listOf("publish", "write", "post", "create").any { lower.contains(it) }
      ) {
        return AccountActionIntent.PUBLISH_BLOG
      }
      if (listOf("reply", "dm", "message", "messages", "inbox", "jawab", "comment").any { lower.contains(it) }) {
        return AccountActionIntent.CHAT_OR_REPLY
      }
      if (listOf("activity", "activities", "analytics", "inspect profile", "check account", "status").any { lower.contains(it) }) {
        return AccountActionIntent.CHECK_ACTIVITY
      }
      return AccountActionIntent.CREATE_POST
    }

    fun buildOfflineContentDraft(
      prompt: String,
      platform: SocialPlatformType,
      agentName: String,
      isBlog: Boolean = false,
    ): String {
      val cleanTopic = extractCleanTopic(prompt).ifBlank { "Fresh updates & insights" }
      if (isBlog) {
        return "$cleanTopic\n\nShared via ${platform.displayName} official publishing API.\n\nCrafted by $agentName for your audience with clear takeaways and actionable next steps."
      }
      val tagWord = cleanTopic.split(' ').firstOrNull()?.replace(Regex("[^A-Za-z0-9]"), "").orEmpty().ifBlank { "Update" }
      return "$cleanTopic ✨\n\nPublished via $agentName (${platform.displayName} API)\n\n#$tagWord #LEGEND"
    }

    fun buildAgentAccountsPromptBlock(
      agent: AgentProfile,
      accounts: List<SocialAccountProfile>,
    ): String {
      val managed = accounts.filter { it.isAgentAuthorized(agent.id) }
      if (managed.isEmpty()) return ""
      return buildString {
        appendLine("Authorized Official Accounts managed via API by ${agent.name} (never use phone UI control):")
        managed.forEach { a ->
          val caps = PlatformCapabilityRegistry.getCapabilities(a.resolvedPlatform()).supportedLabels().joinToString(", ")
          appendLine("- ${a.displayTitle()} (${a.accountHandle.ifBlank { a.externalAccountId }}) • Capabilities: [$caps]")
        }
      }.trim()
    }

    private fun extractCleanTopic(prompt: String): String = prompt
      .replace(Regex("(?i)\\b(instagram|facebook|youtube|twitter|tiktok|linkedin|pinterest|reddit|telegram|whatsapp|wordpress|blogger|shopify|publish|post|upload|video|blog|schedule|change|update|profile|bio|on|my|to|a|the)\\b"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()

    private fun extractHttpsUrlFromPrompt(prompt: String): String {
      return Regex("https://[^\\s\"']+").find(prompt)?.value.orEmpty()
    }

    private fun parseScheduleDelayMs(prompt: String): Long {
      val lower = prompt.lowercase(Locale.ROOT)
      val minMatch = Regex("(\\d+)\\s*(min|minute|minutes)").find(lower)?.groupValues?.getOrNull(1)?.toLongOrNull()
      if (minMatch != null) return (minMatch * 60_000L).coerceAtLeast(60_000L)
      val hrMatch = Regex("(\\d+)\\s*(hr|hour|hours)").find(lower)?.groupValues?.getOrNull(1)?.toLongOrNull()
      if (hrMatch != null) return (hrMatch * 3_600_000L).coerceAtLeast(60_000L)
      if (lower.contains("tomorrow") || lower.contains("kal")) return 24 * 3_600_000L
      return 30 * 60_000L
    }

    private fun formatDelayLabel(delayMs: Long): String {
      val mins = delayMs / 60_000L
      return if (mins >= 60) "${mins / 60} hour(s)" else "$mins minute(s)"
    }
  }
}
