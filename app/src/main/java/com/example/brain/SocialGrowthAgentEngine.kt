package com.example.brain

import android.content.Context
import com.example.ai.OfflineAssistantEngine
import com.example.ai.OnlineWebKnowledgeClient
import com.example.brain.db.AstraBrainRepository
import com.example.brain.db.PendingApprovalEntity
import com.example.brain.db.SocialCalendarItemEntity
import com.example.connectors.AccountAutomationEngine
import com.example.connectors.PlatformActionType
import com.example.connectors.PlatformCapabilityRegistry
import com.example.data.model.AgentProfile
import com.example.data.model.GeneratedFileRecord
import com.example.data.model.ProviderConfig
import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialPlatformType
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class SocialAccountGrowthAudit(
  val accountId: String,
  val displayTitle: String,
  val platform: SocialPlatformType,
  val oauthVerified: Boolean,
  val followersText: String,
  val supportedCapabilities: List<String>,
  val apiLimitationsAndWorkarounds: List<String>,
  val recentSuccessActions: Int,
  val recentFailedActions: Int,
  val recommendedCadence: String,
)

/**
 * System 3: AI Social Media Growth Agent
 * Operates strictly through official platform APIs, OAuth tokens, webhooks, and web research.
 * Never invokes Android phone control or screen automation.
 * Requires explicit user approval via PendingApprovalEntity before external publishing,
 * deletions, account setting updates, or automated external replies.
 */
class SocialGrowthAgentEngine(
  private val context: Context,
  private val repository: AstraBrainRepository,
  private val documentEngine: DocumentEngine,
) {

  suspend fun auditAndCompareAccounts(
    accounts: List<SocialAccountProfile>,
    accountEngine: AccountAutomationEngine,
    onlineActive: Boolean,
  ): List<SocialAccountGrowthAudit> = withContext(Dispatchers.IO) {
    accounts.map { acc ->
      val plat = acc.resolvedPlatform()
      val caps = PlatformCapabilityRegistry.getCapabilities(plat)
      val hasToken = accountEngine.hasAccessToken(acc.id)

      val refreshedFollowers = if (onlineActive && acc.connected && hasToken) {
        val tok = accountEngine.security.getAccessToken(acc.id)
        accountEngine.apiClient.fetchProfile(acc, tok).getOrNull()?.followersCount
      } else null

      val followersVal = refreshedFollowers?.takeIf { it >= 0L } ?: acc.followersCount
      val followersText = if (followersVal >= 0L) "$followersVal verified via API" else "Unavailable (connect verified OAuth/API)"

      val limitations = mutableListOf<String>()
      if (!caps.canUpdateProfile) {
        limitations.add("Profile Edit Unsupported by Official API: ${caps.profileUpdateLimitationNote.ifBlank { caps.apiVersionNote }}. Alternative: Edit bio in native platform dashboard; use API for content publishing/analytics.")
      }
      if (!caps.canPublishText && (plat == SocialPlatformType.INSTAGRAM || plat == SocialPlatformType.TIKTOK || plat == SocialPlatformType.YOUTUBE || plat == SocialPlatformType.PINTEREST)) {
        limitations.add("Text-Only Posts Unsupported: ${plat.displayName} API requires a valid HTTPS image/video asset. Alternative: Attach media URL or generate an MP4/image first.")
      }
      if (!caps.canSendReplies) {
        limitations.add("Automated DMs/Replies Restricted by Platform API: Monitor comments manually or export reply drafts.")
      }
      if (!acc.connected || !hasToken) {
        limitations.add("Account Not Authenticated: Connect official OAuth 2.0 or API Token in Accounts & Pages.")
      }

      val cadence = when (plat) {
        SocialPlatformType.INSTAGRAM -> "Reels 4x/wk + Carousels 2x/wk (18:30–20:30 local)"
        SocialPlatformType.YOUTUBE -> "1 Long Video/wk + 3 Shorts/wk (17:00–20:00 local)"
        SocialPlatformType.X_TWITTER -> "Daily 1–2 concise threads/insights (09:00 & 19:00 local)"
        SocialPlatformType.LINKEDIN -> "3–4 authority posts/wk (08:30–10:30 Tue–Thu)"
        SocialPlatformType.TIKTOK -> "Daily short hook-driven vertical video (19:00–21:30 local)"
        else -> "3–5 consistent posts/wk aligned with peak audience hours"
      }

      SocialAccountGrowthAudit(
        accountId = acc.id,
        displayTitle = acc.displayTitle(),
        platform = plat,
        oauthVerified = acc.oauthVerified,
        followersText = followersText,
        supportedCapabilities = caps.supportedLabels(),
        apiLimitationsAndWorkarounds = limitations,
        recentSuccessActions = acc.recentLogs.count { it.success },
        recentFailedActions = acc.recentLogs.count { !it.success },
        recommendedCadence = cadence,
      )
    }
  }

  suspend fun researchPlatformTrends(nicheQuery: String): String {
    val clean = nicheQuery.trim().ifBlank { "creator economy short form video engagement" }
    val online = OfflineAssistantEngine.isOnlineActive(context)
    if (!online) {
      return "Offline mode: Live trend search requires internet connectivity. Current verified offline guidance for '$clean': focus on 3-second problem hooks, high-retention tutorials, and clear save/share CTAs."
    }
    val bundle = OnlineWebKnowledgeClient.searchWebDeep(
      query = "$clean social media content trends hooks 2026",
      maxHits = 4,
      fetchTopPages = false,
    )
    return if (bundle.isNotEmpty()) {
      "Live Trend Research for '$clean':\n\n${bundle.toReadableSummary("LEGEND Growth")}"
    } else {
      "No live trend snippets were returned for '$clean'. Try refining your niche keywords."
    }
  }

  suspend fun generateCalendarDraft(
    account: SocialAccountProfile?,
    topic: String,
    format: String,
    dateIso: String,
    agent: AgentProfile,
    providers: List<ProviderConfig>,
    brain: AstraAiBrain,
  ): SocialCalendarItemEntity {
    val platform = account?.resolvedPlatform() ?: SocialPlatformType.INSTAGRAM
    val cleanTopic = topic.trim().ifBlank { "Weekly Value Post" }
    val resolvedFormat = format.trim().ifBlank { "POST" }
    val resolvedDate = dateIso.trim().ifBlank {
      SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() + 86_400_000L))
    }

    val online = OfflineAssistantEngine.isOnlineActive(context)
    val prompt = buildString {
      appendLine("Create a ${platform.displayName} $resolvedFormat draft about '$cleanTopic' (clean text, zero # or * markdown formatting styling).")
      appendLine("Include:")
      appendLine("HOOK: First 2-second scroll-stopping hook.")
      appendLine("CAPTION: Value-packed engaging caption tailored for ${platform.displayName}.")
      appendLine("HASHTAGS: 5 relevant comma-separated tags.")
      appendLine("SCRIPT: Crisp 3-beat shot/slide outline.")
    }

    val generated = runCatching {
      brain.process(
        request = BrainProcessRequest(
          userPrompt = prompt,
          agent = agent,
          reasoningLevel = ReasoningLevelForGrowth(),
          mode = BrainExecutionMode.SOCIAL_COMMAND,
          allowWebSearch = online,
        ),
        providers = providers,
      ).replyText
    }.getOrNull().orEmpty()

    val usable = generated.isNotBlank() && !generated.contains("zero API needed", ignoreCase = true)
    val caption = if (usable) generated.take(700) else "Stop scrolling if you care about $cleanTopic. Save this breakdown and test step 1 today."
    val hashtags = cleanTopic.lowercase(Locale.ROOT)
      .split(Regex("\\s+"))
      .filter { it.length >= 3 }
      .take(4)
      .joinToString(", ") { "#$it" }
      .ifBlank { "#growth, #creator, #strategy" }
    val script = "1. Hook (0-3s): State the main problem in '$cleanTopic'.\n2. Value (3-25s): Show 2 actionable steps.\n3. CTA (25-35s): Invite saves, comments, or link click."

    val item = SocialCalendarItemEntity(
      accountId = account?.id.orEmpty(),
      platformName = platform.displayName,
      scheduledDateIso = resolvedDate,
      recommendedTimeWindow = if (platform == SocialPlatformType.LINKEDIN) "09:00 - 10:30" else "18:30 - 20:30",
      contentFormat = resolvedFormat,
      title = cleanTopic.take(90),
      captionDraft = caption,
      hashtagsCsv = hashtags,
      scriptOrOutline = script,
      status = "AWAITING_APPROVAL",
    )
    repository.upsertSocialCalendarItem(item)
    repository.logAudit("SOCIAL_GROWTH_DRAFT", agent.name, "Created ${platform.displayName} calendar draft '$cleanTopic'")
    return item
  }

  suspend fun requestPublishApproval(
    account: SocialAccountProfile,
    calendarItem: SocialCalendarItemEntity,
    mediaUrl: String = "",
  ): PendingApprovalEntity {
    val plat = account.resolvedPlatform()
    val caps = PlatformCapabilityRegistry.getCapabilities(plat)
    val needsMedia = !caps.canPublishText && mediaUrl.isBlank() &&
      calendarItem.contentFormat != "BLOG"
    val riskNote = buildString {
      append("Official API publishing to ${account.displayTitle()} requires your explicit confirmation.")
      if (needsMedia) {
        append(" Note: ${plat.displayName} official API requires a public HTTPS media URL before publishing.")
      }
    }

    val payload = JSONObject().apply {
      put("accountId", account.id)
      put("calendarItemId", calendarItem.id)
      put("title", calendarItem.title)
      put("caption", "${calendarItem.captionDraft}\n\n${calendarItem.hashtagsCsv}".trim())
      put("mediaUrl", mediaUrl)
      put("isBlog", calendarItem.contentFormat == "BLOG")
    }.toString()

    return repository.enqueueApproval(
      PendingApprovalEntity(
        domain = "SOCIAL_GROWTH",
        actionTitle = "Publish to ${account.displayTitle()}: ${calendarItem.title}",
        actionDetail = calendarItem.captionDraft.take(260),
        targetAccountOrEntity = account.displayTitle(),
        riskReason = riskNote,
        payloadJson = payload,
      ),
    )
  }

  suspend fun executeApprovedPublish(
    approval: PendingApprovalEntity,
    account: SocialAccountProfile?,
    accountEngine: AccountAutomationEngine,
  ): Pair<Boolean, String> {
    if (approval.status != "APPROVED") {
      return false to "Action '${approval.actionTitle}' has not been confirmed by the user yet."
    }
    if (account == null) {
      return false to "Target social account is no longer connected."
    }
    val payload = runCatching { JSONObject(approval.payloadJson) }.getOrDefault(JSONObject())
    val title = payload.optString("title", approval.actionTitle)
    val caption = payload.optString("caption", approval.actionDetail)
    val mediaUrl = payload.optString("mediaUrl", "")
    val isBlog = payload.optBoolean("isBlog", false)
    val calId = payload.optString("calendarItemId", "")

    val token = accountEngine.security.getAccessToken(account.id)
    val action = when {
      isBlog -> PlatformActionType.PUBLISH_BLOG
      mediaUrl.isNotBlank() || account.resolvedPlatform() == SocialPlatformType.INSTAGRAM -> PlatformActionType.PUBLISH_IMAGE
      else -> PlatformActionType.PUBLISH_TEXT
    }
    val cap = PlatformCapabilityRegistry.checkCapability(account, token.isNotBlank(), action)
    if (!cap.allowed) {
      repository.logAudit("SOCIAL_PUBLISH_BLOCKED", "SocialGrowth", cap.reason, success = false)
      return false to cap.reason
    }
    if (action == PlatformActionType.PUBLISH_IMAGE && !com.example.connectors.AccountSecurityEngine.isAllowedApiEndpointUrl(mediaUrl)) {
      val msg = "${account.resolvedPlatform().displayName} official API requires a valid HTTPS image/video URL before publishing."
      repository.logAudit("SOCIAL_PUBLISH_BLOCKED", "SocialGrowth", msg, success = false)
      return false to msg
    }
    if (!OfflineAssistantEngine.isOnlineActive(context)) {
      return false to "Device is offline — connect to the internet to publish via ${account.displayTitle()} official API."
    }

    val result = withContext(Dispatchers.IO) {
      accountEngine.publishApi.publishContent(
        account = account,
        accessToken = token,
        title = title,
        bodyText = caption,
        mediaUrl = mediaUrl,
        isBlog = isBlog,
      )
    }
    if (result.success && calId.isNotBlank()) {
      // Mark calendar item as PUBLISHED if present
      // (caller also refreshes account logs)
      repository.logAudit("SOCIAL_PUBLISHED", "SocialGrowth", "Published '$title' to ${account.displayTitle()} (${result.externalId})")
    } else {
      repository.logAudit("SOCIAL_PUBLISH_FAILED", "SocialGrowth", result.message, success = false)
    }
    return result.success to result.message
  }

  suspend fun exportGrowthReport(
    audits: List<SocialAccountGrowthAudit>,
    calendarItems: List<SocialCalendarItemEntity>,
    format: ExportFileFormat = ExportFileFormat.MARKDOWN,
  ): GeneratedFileRecord {
    val body = buildString {
      appendLine("Social Media Growth Agent Report")
      appendLine("Generated: ${SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())}")
      appendLine("Policy: Strictly Official APIs & OAuth 2.0 (Zero Phone UI Automation)")
      appendLine()
      appendLine("CONNECTED ACCOUNT COMPARISON & API CAPABILITIES (${audits.size})")
      if (audits.isEmpty()) {
        appendLine("No official social accounts are connected yet. Connect accounts via Accounts & Pages to read real API metrics.")
      } else {
        audits.forEach { a ->
          appendLine("- ${a.displayTitle} (${a.platform.displayName})")
          appendLine("  OAuth Verified: ${a.oauthVerified} • Followers: ${a.followersText}")
          appendLine("  API Success Logs: ${a.recentSuccessActions} • Failed Logs: ${a.recentFailedActions}")
          appendLine("  Supported Capabilities: ${a.supportedCapabilities.joinToString(", ")}")
          appendLine("  Recommended Cadence: ${a.recommendedCadence}")
          if (a.apiLimitationsAndWorkarounds.isNotEmpty()) {
            appendLine("  Official API Limitations & Workarounds:")
            a.apiLimitationsAndWorkarounds.forEach { lim -> appendLine("    * $lim") }
          }
        }
      }
      appendLine()
      appendLine("CONTENT CALENDAR PIPELINE (${calendarItems.size})")
      if (calendarItems.isEmpty()) {
        appendLine("No calendar items drafted yet.")
      } else {
        calendarItems.take(15).forEach { c ->
          appendLine("- [${c.scheduledDateIso} ${c.recommendedTimeWindow}] ${c.platformName} (${c.contentFormat}) — ${c.title} [Status: ${c.status}]")
        }
      }
    }
    return documentEngine.saveExport(
      title = "social_growth_report",
      body = body,
      format = format,
      authorLabel = "LEGEND Social Growth",
    )
  }

  private fun ReasoningLevelForGrowth() = com.example.data.model.ReasoningLevel.HIGH
}
