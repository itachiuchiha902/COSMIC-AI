package com.example.connectors

import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialPlatformType

enum class PlatformActionType(val label: String) {
  READ_PROFILE("Inspect Profile"),
  UPDATE_PROFILE("Update Profile Info"),
  PUBLISH_TEXT("Publish Text Post"),
  PUBLISH_IMAGE("Publish Image Post"),
  PUBLISH_VIDEO("Upload / Publish Video"),
  PUBLISH_BLOG("Publish Blog Article"),
  SCHEDULE_CONTENT("Schedule Publishing"),
  RECEIVE_WEBHOOKS("Receive Incoming Webhooks"),
  SEND_REPLY("Send Official Reply / DM"),
  READ_ACTIVITY("Inspect Recent Activity"),
}

data class PlatformCapabilities(
  val platform: SocialPlatformType,
  val supportsOAuthPkce: Boolean,
  val supportsApiToken: Boolean,
  val canReadProfile: Boolean,
  val canUpdateProfile: Boolean,
  val canPublishText: Boolean,
  val canPublishImage: Boolean,
  val canPublishVideo: Boolean,
  val canPublishBlog: Boolean,
  val canScheduleNativeOrCloud: Boolean,
  val canReceiveWebhooks: Boolean,
  val canSendReplies: Boolean,
  val canReadActivity: Boolean,
  val webhookSignatureHeader: String,
  val apiVersionNote: String,
  val requiredCredentialsGuide: String,
  val profileUpdateLimitationNote: String = "",
) {
  fun supports(action: PlatformActionType): Boolean = when (action) {
    PlatformActionType.READ_PROFILE -> canReadProfile
    PlatformActionType.UPDATE_PROFILE -> canUpdateProfile
    PlatformActionType.PUBLISH_TEXT -> canPublishText
    PlatformActionType.PUBLISH_IMAGE -> canPublishImage
    PlatformActionType.PUBLISH_VIDEO -> canPublishVideo
    PlatformActionType.PUBLISH_BLOG -> canPublishBlog
    PlatformActionType.SCHEDULE_CONTENT -> canScheduleNativeOrCloud
    PlatformActionType.RECEIVE_WEBHOOKS -> canReceiveWebhooks
    PlatformActionType.SEND_REPLY -> canSendReplies
    PlatformActionType.READ_ACTIVITY -> canReadActivity
  }

  fun supportedLabels(): List<String> = buildList {
    if (canReadProfile) add("Profile Read")
    if (canUpdateProfile) add("Profile Edit")
    if (canPublishText) add("Text Posts")
    if (canPublishImage) add("Images")
    if (canPublishVideo) add("Videos")
    if (canPublishBlog) add("Blogs")
    if (canSendReplies) add("Replies/DMs")
    if (canReceiveWebhooks) add("Webhooks")
    if (canScheduleNativeOrCloud) add("24/7 Schedule")
  }
}

data class CapabilityCheckResult(
  val allowed: Boolean,
  val reason: String,
  val missingConfigHint: String = "",
)

object PlatformCapabilityRegistry {
  fun getCapabilities(platform: SocialPlatformType): PlatformCapabilities = when (platform) {
    SocialPlatformType.INSTAGRAM -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = false,
      canPublishImage = true,
      canPublishVideo = true,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "X-Hub-Signature-256",
      apiVersionNote = "Instagram Graph API v21.0 (Professional/Creator/Business account required; text-only posts without media are not supported by Instagram Graph API).",
      requiredCredentialsGuide = "Meta Developer App ID (OAuth Client ID) + Instagram Business Login or Page Access Token + Instagram Account ID (IG User ID).",
      profileUpdateLimitationNote = "Meta's Instagram Graph API is read-only for profile bio, display name, and avatar.",
    )
    SocialPlatformType.FACEBOOK -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = true,
      canPublishText = true,
      canPublishImage = true,
      canPublishVideo = true,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "X-Hub-Signature-256",
      apiVersionNote = "Meta Graph API v21.0 (Facebook Page ID + Page Access Token with pages_manage_posts & pages_messaging).",
      requiredCredentialsGuide = "Meta App ID + Page Access Token + Numeric Facebook Page ID (or Page-scoped OAuth).",
      profileUpdateLimitationNote = "Supports updating Page 'about' bio/description via POST /{page-id}.",
    )
    SocialPlatformType.YOUTUBE -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = true,
      canPublishText = false,
      canPublishImage = false,
      canPublishVideo = true,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "X-Hub-Signature",
      apiVersionNote = "YouTube Data API v3 (resumable video upload & channel branding description update).",
      requiredCredentialsGuide = "Google Cloud OAuth 2.0 Android/Web Client ID with youtube & youtube.upload scopes (+ Google App Verification for public uploads).",
      profileUpdateLimitationNote = "Supports updating channel description via channels.update (brandingSettings.channel.description).",
    )
    SocialPlatformType.X_TWITTER -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = true,
      canPublishImage = false,
      canPublishVideo = false,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "x-twitter-webhooks-signature",
      apiVersionNote = "X API v2 (OAuth 2.0 User Context PKCE with tweet.read, tweet.write, users.read, dm.write, offline.access).",
      requiredCredentialsGuide = "X Developer Portal OAuth 2.0 Client ID (Callback URI: legendai://oauth/callback) + Paid/Pro tier for DMs/Webhooks.",
      profileUpdateLimitationNote = "X API v2 does not expose public endpoints to overwrite user bio or avatar.",
    )
    SocialPlatformType.TIKTOK -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = false,
      canPublishImage = true,
      canPublishVideo = true,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = false,
      canReadActivity = true,
      webhookSignatureHeader = "TikTok-Signature",
      apiVersionNote = "TikTok Content Posting API v2 (video/photo init + pull/upload from verified domain or direct chunk).",
      requiredCredentialsGuide = "TikTok Developer Client Key & Secret + approved Content Posting API (video.publish) scope.",
      profileUpdateLimitationNote = "TikTok Display API provides read-only user info and does not allow profile modifications.",
    )
    SocialPlatformType.LINKEDIN -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = true,
      canPublishImage = true,
      canPublishVideo = false,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = false,
      canReadActivity = true,
      webhookSignatureHeader = "X-LI-Signature",
      apiVersionNote = "LinkedIn REST API (/rest/posts with X-Restli-Protocol-Version: 2.0.0 and person/org URN).",
      requiredCredentialsGuide = "LinkedIn Developer App Client ID & Secret with 'Share on LinkedIn' (w_member_social) & OpenID profile scopes.",
      profileUpdateLimitationNote = "LinkedIn API does not permit editing member headline or summary via standard scopes.",
    )
    SocialPlatformType.PINTEREST -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = false,
      canPublishImage = true,
      canPublishVideo = false,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = false,
      canSendReplies = false,
      canReadActivity = true,
      webhookSignatureHeader = "",
      apiVersionNote = "Pinterest API v5 (/v5/pins requires target Board ID & public HTTPS image URL).",
      requiredCredentialsGuide = "Pinterest Developer App ID + OAuth token (pins:write, boards:read) + Board ID in External ID.",
      profileUpdateLimitationNote = "Pinterest API v5 /user_account is read-only.",
    )
    SocialPlatformType.REDDIT -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = true,
      canPublishImage = false,
      canPublishVideo = false,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = false,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "",
      apiVersionNote = "Reddit OAuth API (/api/submit, /api/comment; set subreddit name in External ID or Account Handle).",
      requiredCredentialsGuide = "Reddit Installed App Client ID + OAuth scopes (identity, submit, read, privatemessages).",
      profileUpdateLimitationNote = "Reddit public API does not modify account display profile bio via standard mobile OAuth.",
    )
    SocialPlatformType.TELEGRAM -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = false,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = true,
      canPublishText = true,
      canPublishImage = true,
      canPublishVideo = true,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "X-Telegram-Bot-Api-Secret-Token",
      apiVersionNote = "Telegram Bot API (getMe, sendMessage, sendPhoto, sendVideo, getUpdates, setMyDescription, setWebhook).",
      requiredCredentialsGuide = "BotFather API Token + Target Channel/Chat ID (e.g. @mychannel or numeric chat_id in External Account ID).",
      profileUpdateLimitationNote = "Updates Bot short/full description via setMyDescription.",
    )
    SocialPlatformType.WHATSAPP_BUSINESS -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = true,
      canPublishText = false,
      canPublishImage = false,
      canPublishVideo = false,
      canPublishBlog = false,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "X-Hub-Signature-256",
      apiVersionNote = "WhatsApp Cloud API v21.0 (Phone Number ID + System User Token; supports messaging webhooks & business profile about).",
      requiredCredentialsGuide = "Meta WhatsApp Business Phone Number ID (External ID) + Permanent Token + Webhook Verify/App Secret.",
      profileUpdateLimitationNote = "Updates WhatsApp Business Profile 'about' & description via /{phone-number-id}/whatsapp_business_profile.",
    )
    SocialPlatformType.WORDPRESS -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = true,
      canPublishText = true,
      canPublishImage = true,
      canPublishVideo = false,
      canPublishBlog = true,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "X-Legend-Signature-256",
      apiVersionNote = "WordPress REST API v2 (/wp/v2/posts, /wp/v2/settings, /wp/v2/comments; works with WordPress.com OAuth OR self-hosted HTTPS site URL + Application Password/JWT).",
      requiredCredentialsGuide = "Site REST URL (e.g. https://mysite.com/wp-json/wp/v2) + OAuth Bearer Token or Application Password token.",
      profileUpdateLimitationNote = "Updates site title/tagline or current user bio where administrator/author role permits.",
    )
    SocialPlatformType.BLOGGER -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = true,
      canPublishImage = false,
      canPublishVideo = false,
      canPublishBlog = true,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = false,
      canSendReplies = false,
      canReadActivity = true,
      webhookSignatureHeader = "",
      apiVersionNote = "Google Blogger API v3 (/blogs/{blogId}/posts; set Blog ID in External Account ID).",
      requiredCredentialsGuide = "Google OAuth 2.0 Client ID (blogger scope) + numeric Blogger Blog ID.",
      profileUpdateLimitationNote = "Blogger API v3 blog metadata is read-only.",
    )
    SocialPlatformType.SHOPIFY -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = false,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = false,
      canPublishText = true,
      canPublishImage = false,
      canPublishVideo = false,
      canPublishBlog = true,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = false,
      canReadActivity = true,
      webhookSignatureHeader = "X-Shopify-Hmac-Sha256",
      apiVersionNote = "Shopify Admin REST API (set store base URL https://{shop}.myshopify.com/admin/api/2024-10 + Blog ID in External ID).",
      requiredCredentialsGuide = "Shopify Custom App Admin API Access Token (X-Shopify-Access-Token) with write_content & read_products scopes.",
      profileUpdateLimitationNote = "Shop core billing/identity profile fields cannot be altered via Admin REST.",
    )
    SocialPlatformType.CUSTOM_OAUTH_API -> PlatformCapabilities(
      platform = platform,
      supportsOAuthPkce = true,
      supportsApiToken = true,
      canReadProfile = true,
      canUpdateProfile = true,
      canPublishText = true,
      canPublishImage = true,
      canPublishVideo = true,
      canPublishBlog = true,
      canScheduleNativeOrCloud = true,
      canReceiveWebhooks = true,
      canSendReplies = true,
      canReadActivity = true,
      webhookSignatureHeader = "X-Legend-Signature-256",
      apiVersionNote = "Custom OAuth 2.0 / HTTPS REST Endpoint (Bearer auth + JSON payloads).",
      requiredCredentialsGuide = "HTTPS API Base URL + Bearer API Token (or OAuth Client ID + Authorize/Token URLs).",
    )
  }

  fun checkCapability(
    account: SocialAccountProfile,
    hasAccessToken: Boolean,
    action: PlatformActionType,
    allowCloudDelegatedWithoutLocalToken: Boolean = false,
  ): CapabilityCheckResult {
    val plat = account.resolvedPlatform()
    val caps = getCapabilities(plat)

    if (!caps.supports(action)) {
      val extra = if (action == PlatformActionType.UPDATE_PROFILE && caps.profileUpdateLimitationNote.isNotBlank()) {
        " ${caps.profileUpdateLimitationNote}"
      } else {
        " ${caps.apiVersionNote}"
      }
      return CapabilityCheckResult(
        allowed = false,
        reason = "${plat.displayName} official API does not support '${action.label}'.$extra Phone UI automation will NOT be used as a fallback.",
      )
    }

    if (!account.connected || !account.enabled) {
      return CapabilityCheckResult(
        allowed = false,
        reason = "${account.displayTitle()} is disconnected or paused. Connect and enable it in Accounts & Pages.",
        missingConfigHint = caps.requiredCredentialsGuide,
      )
    }

    if (!hasAccessToken && !allowCloudDelegatedWithoutLocalToken) {
      return CapabilityCheckResult(
        allowed = false,
        reason = "No verified OAuth access token or official API token found in encrypted vault for ${account.displayTitle()}. Complete OAuth or save an official API token first.",
        missingConfigHint = caps.requiredCredentialsGuide,
      )
    }

    if (account.tokenExpiresAtMs > 0L && System.currentTimeMillis() > account.tokenExpiresAtMs && !account.oauthVerified && !hasAccessToken) {
      return CapabilityCheckResult(
        allowed = false,
        reason = "OAuth token expired for ${account.displayTitle()}. Refresh or re-authorize via OAuth.",
        missingConfigHint = caps.requiredCredentialsGuide,
      )
    }

    val permOk = when (action) {
      PlatformActionType.PUBLISH_TEXT,
      PlatformActionType.PUBLISH_IMAGE,
      PlatformActionType.PUBLISH_VIDEO,
      PlatformActionType.PUBLISH_BLOG -> account.allowCreatePosts
      PlatformActionType.SCHEDULE_CONTENT -> account.allowSchedulePosts && account.allowCreatePosts
      PlatformActionType.SEND_REPLY -> account.allowChatDm
      PlatformActionType.UPDATE_PROFILE -> account.allowProfileManage
      PlatformActionType.READ_PROFILE,
      PlatformActionType.READ_ACTIVITY,
      PlatformActionType.RECEIVE_WEBHOOKS -> true
    }

    if (!permOk) {
      return CapabilityCheckResult(
        allowed = false,
        reason = "Permission '${action.label}' is turned OFF for ${account.displayTitle()} in Accounts & Pages.",
      )
    }

    if (action == PlatformActionType.SEND_REPLY || action == PlatformActionType.PUBLISH_TEXT || action == PlatformActionType.PUBLISH_IMAGE) {
      val scopes = account.oauthScopes.map { it.lowercase() }
      if (plat == SocialPlatformType.INSTAGRAM && scopes.isNotEmpty() && action == PlatformActionType.PUBLISH_IMAGE &&
        scopes.none { it.contains("publish") || it.contains("global") }
      ) {
        return CapabilityCheckResult(
          allowed = false,
          reason = "Connected Instagram OAuth token lacks 'instagram_business_content_publish' permission.",
          missingConfigHint = caps.requiredCredentialsGuide,
        )
      }
    }

    return CapabilityCheckResult(allowed = true, reason = "Verified (${caps.apiVersionNote})")
  }
}
