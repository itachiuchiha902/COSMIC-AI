package com.example.connectors

import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialPlatformType
import com.example.data.model.WebhookEventRecord
import java.util.concurrent.TimeUnit
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class VerifiedProfileResult(
  val externalId: String,
  val handle: String,
  val bio: String = "",
  val followersCount: Long = -1L,
  val httpStatus: Int = 200,
  val summary: String = "",
)

data class ApiPublishResult(
  val success: Boolean,
  val externalId: String = "",
  val httpStatus: Int = 0,
  val message: String = "",
  val retryable: Boolean = false,
)

data class ApiActivityResult(
  val success: Boolean,
  val httpStatus: Int = 0,
  val summary: String = "",
  val incomingMessages: List<WebhookEventRecord> = emptyList(),
)

class PlatformApiClient {
  internal val http = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .build()

  internal val jsonMime = "application/json; charset=utf-8".toMediaType()

  fun fetchProfile(
    account: SocialAccountProfile,
    accessToken: String,
  ): Result<VerifiedProfileResult> = runCatching {
    val plat = account.resolvedPlatform()
    val base = account.effectiveApiBaseUrl().trimEnd('/')
    if (accessToken.isBlank()) throw IllegalStateException("Missing OAuth / API token.")
    if (plat == SocialPlatformType.CUSTOM_OAUTH_API && !AccountSecurityEngine.isAllowedApiEndpointUrl(base)) {
      throw IllegalArgumentException("Custom API Base URL must be a valid public https:// URL.")
    }

    val url = when (plat) {
      SocialPlatformType.INSTAGRAM -> "$base/me?fields=id,username,account_type,followers_count,media_count"
      SocialPlatformType.FACEBOOK -> {
        val target = account.externalAccountId.trim().ifBlank { "me" }
        "$base/$target?fields=id,name,about,fan_count,followers_count"
      }
      SocialPlatformType.YOUTUBE -> "$base/channels?part=snippet,statistics&mine=true"
      SocialPlatformType.X_TWITTER -> "$base/users/me?user.fields=description,public_metrics"
      SocialPlatformType.TIKTOK -> "$base/user/info/?fields=open_id,union_id,display_name,bio_description,follower_count"
      SocialPlatformType.LINKEDIN -> "https://api.linkedin.com/v2/userinfo"
      SocialPlatformType.PINTEREST -> "$base/user_account"
      SocialPlatformType.REDDIT -> "$base/api/v1/me"
      SocialPlatformType.TELEGRAM -> "$base/bot$accessToken/getMe"
      SocialPlatformType.WHATSAPP_BUSINESS -> {
        val phoneId = account.externalAccountId.trim().ifBlank {
          throw IllegalArgumentException("WhatsApp Business Phone Number ID is required in External ID.")
        }
        "$base/$phoneId?fields=id,display_phone_number,verified_name"
      }
      SocialPlatformType.WORDPRESS -> {
        if (base.contains("/wp-json")) "$base/users/me" else "https://public-api.wordpress.com/rest/v1.1/me"
      }
      SocialPlatformType.BLOGGER -> "$base/users/self/blogs"
      SocialPlatformType.SHOPIFY -> {
        if (!AccountSecurityEngine.isAllowedApiEndpointUrl(base)) {
          throw IllegalArgumentException("Set your Shopify Admin HTTPS URL (e.g. https://yourstore.myshopify.com/admin/api/2024-10).")
        }
        "$base/shop.json"
      }
      SocialPlatformType.CUSTOM_OAUTH_API -> base
    }

    val req = Request.Builder().url(url).get().applyPlatformHeaders(plat, accessToken).build()
    http.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IllegalStateException("${plat.displayName} API rejected credentials (HTTP ${resp.code}): ${extractApiError(body)}")
      }
      parseProfileJson(plat, account, body, resp.code)
    }
  }

  fun updateProfile(
    account: SocialAccountProfile,
    accessToken: String,
    newBio: String,
    newDisplayName: String = "",
  ): ApiPublishResult {
    val plat = account.resolvedPlatform()
    val caps = PlatformCapabilityRegistry.getCapabilities(plat)
    if (!caps.canUpdateProfile) {
      return ApiPublishResult(
        success = false,
        message = "${plat.displayName} does not allow profile updates via official API. ${caps.profileUpdateLimitationNote}",
      )
    }
    val base = account.effectiveApiBaseUrl().trimEnd('/')
    return runCatching {
      when (plat) {
        SocialPlatformType.FACEBOOK -> {
          val target = account.externalAccountId.trim().ifBlank { "me" }
          val form = FormBody.Builder().add("about", newBio.take(255)).build()
          val req = Request.Builder().url("$base/$target").post(form).applyPlatformHeaders(plat, accessToken).build()
          executeSimpleConfirm(req, "Page About updated via Facebook Graph API.")
        }
        SocialPlatformType.YOUTUBE -> {
          val getReq = Request.Builder()
            .url("$base/channels?part=id,brandingSettings&mine=true")
            .get()
            .applyPlatformHeaders(plat, accessToken)
            .build()
          val channelId = http.newCall(getReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${extractApiError(raw)}")
            JSONObject(raw).optJSONArray("items")?.optJSONObject(0)?.optString("id").orEmpty()
          }
          if (channelId.isBlank()) throw IllegalStateException("No YouTube channel found on authorized OAuth account.")
          val payload = JSONObject().put("id", channelId).put(
            "brandingSettings",
            JSONObject().put("channel", JSONObject().put("description", newBio.take(1000))),
          ).toString()
          val putReq = Request.Builder()
            .url("$base/channels?part=brandingSettings")
            .put(payload.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken)
            .build()
          executeSimpleConfirm(putReq, "YouTube channel description updated via YouTube Data API v3.")
        }
        SocialPlatformType.TELEGRAM -> {
          val payload = JSONObject().put("description", newBio.take(512)).toString()
          val req = Request.Builder()
            .url("$base/bot$accessToken/setMyDescription")
            .post(payload.toRequestBody(jsonMime))
            .build()
          val out = executeSimpleConfirm(req, "Telegram bot description updated.")
          if (out.success && newDisplayName.isNotBlank()) {
            val nameReq = Request.Builder()
              .url("$base/bot$accessToken/setMyName")
              .post(JSONObject().put("name", newDisplayName.take(64)).toString().toRequestBody(jsonMime))
              .build()
            http.newCall(nameReq).execute().close()
          }
          out
        }
        SocialPlatformType.WHATSAPP_BUSINESS -> {
          val phoneId = account.externalAccountId.trim().ifBlank {
            throw IllegalStateException("Phone Number ID required for WhatsApp Business profile update.")
          }
          val payload = JSONObject()
            .put("messaging_product", "whatsapp")
            .put("about", newBio.take(139))
            .put("description", newBio.take(512))
            .toString()
          val req = Request.Builder()
            .url("$base/$phoneId/whatsapp_business_profile")
            .post(payload.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken)
            .build()
          executeSimpleConfirm(req, "WhatsApp Business profile updated via Cloud API.")
        }
        SocialPlatformType.WORDPRESS -> {
          val payload = JSONObject().put("description", newBio.take(500)).apply {
            if (newDisplayName.isNotBlank()) put("title", newDisplayName.take(120))
          }.toString()
          val endpoint = if (base.contains("/wp-json")) "$base/settings" else "https://public-api.wordpress.com/wp/v2/users/me"
          val req = Request.Builder()
            .url(endpoint)
            .post(payload.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken)
            .build()
          executeSimpleConfirm(req, "WordPress profile/site tagline updated via REST API v2.")
        }
        SocialPlatformType.CUSTOM_OAUTH_API -> {
          if (!AccountSecurityEngine.isAllowedApiEndpointUrl(base)) {
            throw IllegalArgumentException("Custom API URL must be valid HTTPS.")
          }
          val payload = JSONObject().put("bio", newBio).put("description", newBio).apply {
            if (newDisplayName.isNotBlank()) put("name", newDisplayName)
          }.toString()
          val req = Request.Builder()
            .url(base)
            .patch(payload.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken)
            .build()
          executeSimpleConfirm(req, "Custom API profile updated.")
        }
        else -> ApiPublishResult(false, message = "${plat.displayName} API does not support profile editing.")
      }
    }.getOrElse { err ->
      ApiPublishResult(success = false, message = err.message ?: "Profile update error", retryable = true)
    }
  }

  fun sendOfficialReply(
    account: SocialAccountProfile,
    accessToken: String,
    recipientId: String,
    replyText: String,
    conversationId: String = "",
  ): ApiPublishResult {
    val plat = account.resolvedPlatform()
    val base = account.effectiveApiBaseUrl().trimEnd('/')
    val cleanTarget = recipientId.trim()
    if (cleanTarget.isBlank() && plat != SocialPlatformType.CUSTOM_OAUTH_API) {
      return ApiPublishResult(false, message = "Recipient / conversation / chat ID is required to send an official reply.")
    }

    return runCatching {
      val req: Request = when (plat) {
        SocialPlatformType.INSTAGRAM, SocialPlatformType.FACEBOOK -> {
          val ownerId = account.externalAccountId.trim().ifBlank { "me" }
          val body = JSONObject()
            .put("recipient", JSONObject().put("id", cleanTarget))
            .put("message", JSONObject().put("text", replyText))
            .toString()
          Request.Builder().url("$base/$ownerId/messages").post(body.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken).build()
        }
        SocialPlatformType.WHATSAPP_BUSINESS -> {
          val phoneId = account.externalAccountId.trim().ifBlank {
            throw IllegalStateException("WhatsApp Phone Number ID is missing in External ID.")
          }
          val body = JSONObject()
            .put("messaging_product", "whatsapp")
            .put("recipient_type", "individual")
            .put("to", cleanTarget)
            .put("type", "text")
            .put("text", JSONObject().put("body", replyText))
            .toString()
          Request.Builder().url("$base/$phoneId/messages").post(body.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken).build()
        }
        SocialPlatformType.TELEGRAM -> {
          val body = JSONObject().put("chat_id", cleanTarget).put("text", replyText).toString()
          Request.Builder().url("$base/bot$accessToken/sendMessage").post(body.toRequestBody(jsonMime)).build()
        }
        SocialPlatformType.X_TWITTER -> {
          val url = if (conversationId.isNotBlank()) {
            "$base/dm_conversations/$conversationId/messages"
          } else {
            "$base/dm_conversations/with/$cleanTarget/messages"
          }
          val body = JSONObject().put("text", replyText).toString()
          Request.Builder().url(url).post(body.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken).build()
        }
        SocialPlatformType.REDDIT -> {
          val form = FormBody.Builder()
            .add("thing_id", cleanTarget)
            .add("text", replyText)
            .build()
          Request.Builder().url("$base/api/comment").post(form)
            .applyPlatformHeaders(plat, accessToken).build()
        }
        SocialPlatformType.YOUTUBE -> {
          val body = JSONObject().put(
            "snippet",
            JSONObject().put("parentId", cleanTarget).put("textOriginal", replyText),
          ).toString()
          Request.Builder().url("$base/comments?part=snippet").post(body.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken).build()
        }
        SocialPlatformType.WORDPRESS -> {
          val postId = conversationId.trim().toLongOrNull() ?: cleanTarget.toLongOrNull() ?: 0L
          val body = JSONObject().put("content", replyText).apply {
            if (postId > 0L) put("post", postId)
          }.toString()
          Request.Builder().url("$base/comments").post(body.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken).build()
        }
        SocialPlatformType.CUSTOM_OAUTH_API -> {
          if (!AccountSecurityEngine.isAllowedApiEndpointUrl(base)) {
            throw IllegalArgumentException("Custom API Base URL must be valid HTTPS.")
          }
          val body = JSONObject()
            .put("recipientId", cleanTarget)
            .put("conversationId", conversationId)
            .put("text", replyText)
            .toString()
          Request.Builder().url("$base/messages").post(body.toRequestBody(jsonMime))
            .applyPlatformHeaders(plat, accessToken).build()
        }
        else -> throw IllegalStateException("${plat.displayName} API does not support outbound replies.")
      }
      executeSimpleConfirm(req, "Reply sent via ${plat.displayName} official API.")
    }.getOrElse { err ->
      ApiPublishResult(success = false, message = err.message ?: "Reply failed", retryable = true)
    }
  }

  fun fetchRecentActivity(
    account: SocialAccountProfile,
    accessToken: String,
  ): ApiActivityResult {
    val plat = account.resolvedPlatform()
    val base = account.effectiveApiBaseUrl().trimEnd('/')
    if (accessToken.isBlank()) return ApiActivityResult(false, summary = "Missing API token.")

    return runCatching {
      val url = when (plat) {
        SocialPlatformType.INSTAGRAM -> "$base/${account.externalAccountId.ifBlank { "me" }}/media?fields=id,caption,timestamp,media_type&limit=5"
        SocialPlatformType.FACEBOOK -> "$base/${account.externalAccountId.ifBlank { "me" }}/feed?fields=id,message,created_time&limit=5"
        SocialPlatformType.YOUTUBE -> "$base/activities?part=snippet&mine=true&maxResults=5"
        SocialPlatformType.X_TWITTER -> "$base/users/${account.externalAccountId.ifBlank { "me" }}/tweets?max_results=5"
        SocialPlatformType.TIKTOK -> "$base/video/list/?fields=id,title,create_time"
        SocialPlatformType.LINKEDIN -> "https://api.linkedin.com/v2/userinfo"
        SocialPlatformType.PINTEREST -> "$base/pins?page_size=5"
        SocialPlatformType.REDDIT -> "$base/message/inbox?limit=5"
        SocialPlatformType.TELEGRAM -> "$base/bot$accessToken/getUpdates?limit=10"
        SocialPlatformType.WORDPRESS -> "$base/posts?per_page=5"
        SocialPlatformType.BLOGGER -> "$base/blogs/${account.externalAccountId}/posts?maxResults=5"
        SocialPlatformType.SHOPIFY -> "$base/articles.json?limit=5"
        else -> {
          val prof = fetchProfile(account, accessToken)
          return prof.fold(
            onSuccess = { p -> ApiActivityResult(true, p.httpStatus, p.summary) },
            onFailure = { e -> ApiActivityResult(false, summary = e.message ?: "Activity error") },
          )
        }
      }

      val req = if (plat == SocialPlatformType.TIKTOK) {
        Request.Builder().url(url).post("{}".toRequestBody(jsonMime)).applyPlatformHeaders(plat, accessToken).build()
      } else {
        Request.Builder().url(url).get().applyPlatformHeaders(plat, accessToken).build()
      }

      http.newCall(req).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          return@use ApiActivityResult(
            success = false,
            httpStatus = resp.code,
            summary = "${plat.displayName} activity check returned HTTP ${resp.code}: ${extractApiError(body)}",
          )
        }
        val incoming = if (plat == SocialPlatformType.TELEGRAM) {
          parseTelegramUpdates(account, body)
        } else emptyList()
        val parsedSummary = summarizeActivityJson(plat, body, incoming)
        ApiActivityResult(success = true, httpStatus = resp.code, summary = parsedSummary, incomingMessages = incoming)
      }
    }.getOrElse { err ->
      ApiActivityResult(false, summary = err.message ?: "Activity request error")
    }
  }

  internal fun executeSimpleConfirm(req: Request, okPrefix: String): ApiPublishResult {
    return http.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        return@use ApiPublishResult(
          success = false,
          httpStatus = resp.code,
          message = "Platform returned HTTP ${resp.code}: ${extractApiError(body)}",
          retryable = resp.code == 429 || resp.code >= 500,
        )
      }
      val extId = extractExternalId(body)
      ApiPublishResult(
        success = true,
        externalId = extId,
        httpStatus = resp.code,
        message = if (extId.isNotBlank()) "$okPrefix (ID: $extId)" else okPrefix,
      )
    }
  }

  internal fun Request.Builder.applyPlatformHeaders(
    plat: SocialPlatformType,
    accessToken: String,
  ): Request.Builder {
    if (plat == SocialPlatformType.SHOPIFY) {
      header("X-Shopify-Access-Token", accessToken)
    } else if (plat != SocialPlatformType.TELEGRAM) {
      header("Authorization", if (accessToken.startsWith("Bearer ", true)) accessToken else "Bearer $accessToken")
    }
    if (plat == SocialPlatformType.REDDIT) {
      header("User-Agent", "android:com.aistudio.cosmicai.qvnxzt:v1.0 (by /u/legend_agent)")
    }
    if (plat == SocialPlatformType.LINKEDIN) {
      header("X-Restli-Protocol-Version", "2.0.0")
      header("LinkedIn-Version", "202409")
    }
    header("Accept", "application/json")
    return this
  }

  internal fun extractExternalId(body: String): String {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return ""
    return root.optString("id").ifBlank {
      root.optJSONObject("data")?.optString("id").orEmpty()
    }.ifBlank {
      root.optJSONObject("result")?.optString("message_id").orEmpty()
    }.ifBlank {
      root.optJSONObject("article")?.optString("id").orEmpty()
    }.ifBlank {
      root.optJSONArray("messages")?.optJSONObject(0)?.optString("id").orEmpty()
    }
  }

  internal fun extractApiError(body: String): String {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return body.take(180)
    return root.optJSONObject("error")?.optString("message")?.ifBlank { null }
      ?: root.optString("description").ifBlank { null }
      ?: root.optString("error_description").ifBlank { null }
      ?: root.optString("message").ifBlank { null }
      ?: root.optString("detail").ifBlank { null }
      ?: body.take(180)
  }

  private fun parseProfileJson(
    plat: SocialPlatformType,
    account: SocialAccountProfile,
    body: String,
    httpStatus: Int,
  ): VerifiedProfileResult {
    val json = runCatching { JSONObject(body) }.getOrNull() ?: return VerifiedProfileResult(
      externalId = account.externalAccountId,
      handle = account.accountHandle,
      httpStatus = httpStatus,
      summary = "Connected (HTTP $httpStatus)",
    )
    return when (plat) {
      SocialPlatformType.INSTAGRAM -> VerifiedProfileResult(
        externalId = json.optString("id", account.externalAccountId),
        handle = json.optString("username", account.accountHandle).let { if (it.isBlank()) "" else "@${it.removePrefix("@")}" },
        followersCount = json.optLong("followers_count", -1L),
        httpStatus = httpStatus,
        summary = "Instagram verified (@${json.optString("username", account.accountHandle)})",
      )
      SocialPlatformType.FACEBOOK -> VerifiedProfileResult(
        externalId = json.optString("id", account.externalAccountId),
        handle = json.optString("name", account.accountHandle),
        bio = json.optString("about", ""),
        followersCount = json.optLong("followers_count", json.optLong("fan_count", -1L)),
        httpStatus = httpStatus,
        summary = "Facebook Page verified (${json.optString("name", account.displayTitle())})",
      )
      SocialPlatformType.YOUTUBE -> {
        val ch = json.optJSONArray("items")?.optJSONObject(0)
        val snippet = ch?.optJSONObject("snippet")
        val stats = ch?.optJSONObject("statistics")
        VerifiedProfileResult(
          externalId = ch?.optString("id") ?: account.externalAccountId,
          handle = snippet?.optString("title") ?: account.accountHandle,
          bio = snippet?.optString("description").orEmpty(),
          followersCount = stats?.optString("subscriberCount")?.toLongOrNull() ?: -1L,
          httpStatus = httpStatus,
          summary = "YouTube Channel verified (${snippet?.optString("title").orEmpty()})",
        )
      }
      SocialPlatformType.X_TWITTER -> {
        val data = json.optJSONObject("data")
        val uname = data?.optString("username").orEmpty()
        VerifiedProfileResult(
          externalId = data?.optString("id") ?: account.externalAccountId,
          handle = if (uname.isNotBlank()) "@$uname" else account.accountHandle,
          bio = data?.optString("description").orEmpty(),
          followersCount = data?.optJSONObject("public_metrics")?.optLong("followers_count", -1L) ?: -1L,
          httpStatus = httpStatus,
          summary = "X account verified (@$uname)",
        )
      }
      SocialPlatformType.TELEGRAM -> {
        val res = json.optJSONObject("result")
        val uname = res?.optString("username").orEmpty()
        VerifiedProfileResult(
          externalId = account.externalAccountId.ifBlank { res?.optLong("id", 0L)?.takeIf { it > 0 }?.toString().orEmpty() },
          handle = if (uname.isNotBlank()) "@$uname" else account.accountHandle,
          httpStatus = httpStatus,
          summary = "Telegram Bot verified (@$uname)",
        )
      }
      SocialPlatformType.TIKTOK -> {
        val u = json.optJSONObject("data")?.optJSONObject("user")
        VerifiedProfileResult(
          externalId = u?.optString("open_id") ?: account.externalAccountId,
          handle = u?.optString("display_name") ?: account.accountHandle,
          bio = u?.optString("bio_description").orEmpty(),
          followersCount = u?.optLong("follower_count", -1L) ?: -1L,
          httpStatus = httpStatus,
          summary = "TikTok verified (${u?.optString("display_name").orEmpty()})",
        )
      }
      SocialPlatformType.LINKEDIN -> VerifiedProfileResult(
        externalId = json.optString("sub", account.externalAccountId),
        handle = json.optString("name", account.accountHandle),
        httpStatus = httpStatus,
        summary = "LinkedIn verified (${json.optString("name", account.accountHandle)})",
      )
      SocialPlatformType.REDDIT -> VerifiedProfileResult(
        externalId = json.optString("id", account.externalAccountId),
        handle = json.optString("name", account.accountHandle),
        followersCount = json.optLong("total_karma", -1L),
        httpStatus = httpStatus,
        summary = "Reddit verified (u/${json.optString("name", account.accountHandle)})",
      )
      else -> VerifiedProfileResult(
        externalId = json.optString("id", json.optJSONObject("shop")?.optString("id") ?: account.externalAccountId),
        handle = json.optString("username", json.optString("name", json.optJSONObject("shop")?.optString("name") ?: account.accountHandle)),
        httpStatus = httpStatus,
        summary = "${plat.displayName} API verified (HTTP $httpStatus)",
      )
    }
  }

  private fun parseTelegramUpdates(account: SocialAccountProfile, raw: String): List<WebhookEventRecord> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    val results = root.optJSONArray("result") ?: return emptyList()
    val list = mutableListOf<WebhookEventRecord>()
    for (i in 0 until results.length()) {
      val upd = results.optJSONObject(i) ?: continue
      val msg = upd.optJSONObject("message") ?: continue
      val text = msg.optString("text").trim()
      if (text.isBlank()) continue
      val from = msg.optJSONObject("from")
      val chat = msg.optJSONObject("chat")
      val chatId = chat?.optLong("id", 0L)?.toString().orEmpty()
      val senderName = from?.optString("first_name").orEmpty().ifBlank { from?.optString("username").orEmpty() }
      list.add(
        WebhookEventRecord(
          id = "tg_${upd.optLong("update_id")}",
          accountId = account.id,
          platform = SocialPlatformType.TELEGRAM.name,
          senderId = chatId,
          senderName = senderName.ifBlank { "Telegram User" },
          conversationId = chatId,
          messageText = text,
          signatureVerified = true,
          status = "RECEIVED",
        ),
      )
    }
    return list
  }

  private fun summarizeActivityJson(
    plat: SocialPlatformType,
    body: String,
    incoming: List<WebhookEventRecord>,
  ): String {
    if (plat == SocialPlatformType.TELEGRAM) {
      return if (incoming.isEmpty()) "Telegram Bot online • 0 pending updates."
      else "Telegram updates (${incoming.size}): " + incoming.takeLast(3).joinToString(" | ") { "${it.senderName}: ${it.messageText.take(60)}" }
    }
    val rootObj = runCatching { JSONObject(body) }.getOrNull()
    val arr: JSONArray? = rootObj?.optJSONArray("data")
      ?: rootObj?.optJSONArray("items")
      ?: rootObj?.optJSONArray("articles")
      ?: runCatching { JSONArray(body) }.getOrNull()
    val count = arr?.length() ?: if (rootObj != null) 1 else 0
    return "${plat.displayName} live API reachable • Retrieved $count recent item(s)."
  }
}
