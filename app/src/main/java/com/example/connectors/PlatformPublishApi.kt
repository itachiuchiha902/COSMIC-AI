package com.example.connectors

import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialPlatformType
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class PlatformPublishApi(private val api: PlatformApiClient) {

  fun publishContent(
    account: SocialAccountProfile,
    accessToken: String,
    title: String,
    bodyText: String,
    mediaUrl: String = "",
    localFilePath: String = "",
    isBlog: Boolean = false,
  ): ApiPublishResult {
    val plat = account.resolvedPlatform()
    val base = account.effectiveApiBaseUrl().trimEnd('/')
    if (accessToken.isBlank()) {
      return ApiPublishResult(false, message = "Missing OAuth / API access token.")
    }

    return runCatching {
      when (plat) {
        SocialPlatformType.INSTAGRAM -> publishInstagram(account, base, accessToken, bodyText, mediaUrl)
        SocialPlatformType.FACEBOOK -> publishFacebook(account, base, accessToken, bodyText, mediaUrl)
        SocialPlatformType.YOUTUBE -> uploadYouTubeResumable(base, accessToken, title, bodyText, localFilePath)
        SocialPlatformType.X_TWITTER -> {
          val payload = JSONObject().put("text", bodyText.take(280)).toString()
          val req = Request.Builder().url("$base/tweets").post(payload.toRequestBody(api.jsonMime))
            .apply { with(api) { applyPlatformHeaders(plat, accessToken) } }.build()
          api.executeSimpleConfirm(req, "Published post on X.")
        }
        SocialPlatformType.TIKTOK -> publishTikTok(base, accessToken, title, bodyText, mediaUrl, localFilePath)
        SocialPlatformType.LINKEDIN -> publishLinkedIn(account, base, accessToken, bodyText)
        SocialPlatformType.PINTEREST -> publishPinterest(account, base, accessToken, title, bodyText, mediaUrl)
        SocialPlatformType.REDDIT -> publishReddit(account, base, accessToken, title, bodyText)
        SocialPlatformType.TELEGRAM -> publishTelegram(account, base, accessToken, bodyText, mediaUrl, localFilePath)
        SocialPlatformType.WORDPRESS -> publishWordPress(base, accessToken, title, bodyText, isBlog)
        SocialPlatformType.BLOGGER -> publishBlogger(account, base, accessToken, title, bodyText)
        SocialPlatformType.SHOPIFY -> publishShopify(account, base, accessToken, title, bodyText)
        SocialPlatformType.CUSTOM_OAUTH_API -> {
          if (!AccountSecurityEngine.isAllowedApiEndpointUrl(base)) {
            throw IllegalArgumentException("Custom API Base URL must be a valid HTTPS endpoint.")
          }
          val payload = JSONObject()
            .put("title", title)
            .put("text", bodyText)
            .put("mediaUrl", mediaUrl)
            .toString()
          val req = Request.Builder().url(base).post(payload.toRequestBody(api.jsonMime))
            .apply { with(api) { applyPlatformHeaders(plat, accessToken) } }.build()
          api.executeSimpleConfirm(req, "Published via Custom API.")
        }
        SocialPlatformType.WHATSAPP_BUSINESS -> ApiPublishResult(
          success = false,
          message = "WhatsApp Business Cloud API only sends directed/template messages rather than public feed posts.",
        )
      }
    }.getOrElse { err ->
      ApiPublishResult(false, message = err.message ?: "Publish failed", retryable = true)
    }
  }

  private fun publishInstagram(
    account: SocialAccountProfile,
    base: String,
    accessToken: String,
    caption: String,
    mediaUrl: String,
  ): ApiPublishResult {
    val cleanMedia = mediaUrl.trim()
    if (!AccountSecurityEngine.isAllowedApiEndpointUrl(cleanMedia)) {
      return ApiPublishResult(
        success = false,
        message = "Instagram Graph API requires a publicly reachable HTTPS image_url or video_url (it does not support text-only feed posts or local-only URIs). Attach a hosted HTTPS media URL or delegate to Cloud Worker.",
      )
    }
    val igId = account.externalAccountId.trim().ifBlank { "me" }
    val isVideo = cleanMedia.endsWith(".mp4", true) || cleanMedia.contains("video", true)
    val createJson = JSONObject().put("caption", caption).apply {
      if (isVideo) {
        put("media_type", "REELS")
        put("video_url", cleanMedia)
      } else {
        put("image_url", cleanMedia)
      }
    }.toString()
    val containerReq = Request.Builder()
      .url("$base/$igId/media")
      .post(createJson.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.INSTAGRAM, accessToken) } }
      .build()
    val creationId = api.http.newCall(containerReq).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        return ApiPublishResult(false, httpStatus = resp.code, message = "Instagram container failed (HTTP ${resp.code}): ${api.extractApiError(raw)}")
      }
      JSONObject(raw).optString("id")
    }
    if (creationId.isBlank()) return ApiPublishResult(false, message = "Instagram did not return a creation_id.")

    val pubReq = Request.Builder()
      .url("$base/$igId/media_publish")
      .post(JSONObject().put("creation_id", creationId).toString().toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.INSTAGRAM, accessToken) } }
      .build()
    return api.executeSimpleConfirm(pubReq, "Published on Instagram via Graph API.")
  }

  private fun publishFacebook(
    account: SocialAccountProfile,
    base: String,
    accessToken: String,
    message: String,
    mediaUrl: String,
  ): ApiPublishResult {
    val pageId = account.externalAccountId.trim().ifBlank { "me" }
    val hasMedia = AccountSecurityEngine.isAllowedApiEndpointUrl(mediaUrl)
    val endpoint = if (hasMedia) "$base/$pageId/photos" else "$base/$pageId/feed"
    val body = JSONObject().apply {
      if (hasMedia) {
        put("url", mediaUrl.trim())
        put("caption", message)
      } else {
        put("message", message)
      }
    }.toString()
    val req = Request.Builder().url(endpoint).post(body.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.FACEBOOK, accessToken) } }.build()
    return api.executeSimpleConfirm(req, "Published to Facebook Page.")
  }

  private fun uploadYouTubeResumable(
    base: String,
    accessToken: String,
    title: String,
    description: String,
    localFilePath: String,
  ): ApiPublishResult {
    val videoFile = File(localFilePath)
    if (localFilePath.isBlank() || !videoFile.exists() || !videoFile.isFile) {
      return ApiPublishResult(
        success = false,
        message = "YouTube upload requires a real local MP4 video file. Select a video with Photo Picker or ask the agent to generate an MP4 video first.",
      )
    }
    val meta = JSONObject()
      .put("snippet", JSONObject().put("title", title.ifBlank { "New Video" }.take(95)).put("description", description.take(4800)))
      .put("status", JSONObject().put("privacyStatus", "private"))
      .toString()

    val initReq = Request.Builder()
      .url("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
      .header("X-Upload-Content-Length", videoFile.length().toString())
      .header("X-Upload-Content-Type", "video/mp4")
      .post(meta.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.YOUTUBE, accessToken) } }
      .build()

    val uploadSessionUrl = api.http.newCall(initReq).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        return ApiPublishResult(false, httpStatus = resp.code, message = "YouTube upload init failed (HTTP ${resp.code}): ${api.extractApiError(body)}")
      }
      resp.header("Location").orEmpty()
    }
    if (!AccountSecurityEngine.isAllowedApiEndpointUrl(uploadSessionUrl)) {
      return ApiPublishResult(false, message = "YouTube did not return a valid resumable upload URL.")
    }

    val putReq = Request.Builder()
      .url(uploadSessionUrl)
      .put(videoFile.asRequestBody("video/mp4".toMediaType()))
      .build()
    return api.executeSimpleConfirm(putReq, "Uploaded video to YouTube (Private draft).")
  }

  private fun publishTikTok(
    base: String,
    accessToken: String,
    title: String,
    bodyText: String,
    mediaUrl: String,
    localFilePath: String,
  ): ApiPublishResult {
    val hasUrl = AccountSecurityEngine.isAllowedApiEndpointUrl(mediaUrl)
    val localFile = if (localFilePath.isNotBlank()) File(localFilePath).takeIf { it.exists() } else null
    if (!hasUrl && localFile == null) {
      return ApiPublishResult(false, message = "TikTok API requires either an HTTPS video URL or a local MP4 video file.")
    }
    val payload = JSONObject()
      .put("post_info", JSONObject().put("title", (title.ifBlank { bodyText }).take(150)).put("privacy_level", "SELF_ONLY"))
      .put(
        "source_info",
        if (hasUrl) {
          JSONObject().put("source", "PULL_FROM_URL").put("video_url", mediaUrl.trim())
        } else {
          val size = localFile!!.length()
          JSONObject().put("source", "FILE_UPLOAD").put("video_size", size).put("chunk_size", size).put("total_chunk_count", 1)
        },
      )
      .toString()

    val initReq = Request.Builder().url("$base/post/publish/video/init/")
      .post(payload.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.TIKTOK, accessToken) } }
      .build()
    return api.http.newCall(initReq).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        return@use ApiPublishResult(false, httpStatus = resp.code, message = "TikTok publish init failed (HTTP ${resp.code}): ${api.extractApiError(raw)}")
      }
      val data = runCatching { JSONObject(raw).optJSONObject("data") }.getOrNull()
      val uploadUrl = data?.optString("upload_url").orEmpty()
      val pubId = data?.optString("publish_id").orEmpty()
      if (!hasUrl && localFile != null && AccountSecurityEngine.isAllowedApiEndpointUrl(uploadUrl)) {
        val len = localFile.length()
        val putReq = Request.Builder()
          .url(uploadUrl)
          .header("Content-Range", "bytes 0-${len - 1}/$len")
          .put(localFile.asRequestBody("video/mp4".toMediaType()))
          .build()
        return@use api.executeSimpleConfirm(putReq, "Uploaded video to TikTok (publish_id: $pubId).")
      }
      ApiPublishResult(true, externalId = pubId, httpStatus = resp.code, message = "Submitted video to TikTok (publish_id: $pubId).")
    }
  }

  private fun publishLinkedIn(
    account: SocialAccountProfile,
    base: String,
    accessToken: String,
    text: String,
  ): ApiPublishResult {
    val sub = account.externalAccountId.trim().ifBlank {
      return ApiPublishResult(false, message = "LinkedIn Member ID ('sub') missing. Refresh Profile first via OAuth.")
    }
    val authorUrn = if (sub.startsWith("urn:li:")) sub else "urn:li:person:$sub"
    val body = JSONObject()
      .put("author", authorUrn)
      .put("commentary", text)
      .put("visibility", "PUBLIC")
      .put("distribution", JSONObject().put("feedDistribution", "MAIN_FEED"))
      .put("lifecycleState", "PUBLISHED")
      .toString()
    val req = Request.Builder().url("$base/posts").post(body.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.LINKEDIN, accessToken) } }.build()
    return api.executeSimpleConfirm(req, "Published post on LinkedIn.")
  }

  private fun publishPinterest(
    account: SocialAccountProfile,
    base: String,
    accessToken: String,
    title: String,
    description: String,
    mediaUrl: String,
  ): ApiPublishResult {
    val boardId = account.externalAccountId.trim().ifBlank {
      return ApiPublishResult(false, message = "Set target Pinterest Board ID in External Account ID before publishing pins.")
    }
    if (!AccountSecurityEngine.isAllowedApiEndpointUrl(mediaUrl)) {
      return ApiPublishResult(false, message = "Pinterest API v5 requires a public HTTPS image URL.")
    }
    val body = JSONObject()
      .put("board_id", boardId)
      .put("title", title.ifBlank { description.take(60) }.take(100))
      .put("description", description.take(500))
      .put("media_source", JSONObject().put("source_type", "image_url").put("url", mediaUrl.trim()))
      .toString()
    val req = Request.Builder().url("$base/pins").post(body.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.PINTEREST, accessToken) } }.build()
    return api.executeSimpleConfirm(req, "Created Pin on Pinterest.")
  }

  private fun publishReddit(
    account: SocialAccountProfile,
    base: String,
    accessToken: String,
    title: String,
    text: String,
  ): ApiPublishResult {
    val sub = account.externalAccountId.trim().removePrefix("r/").ifBlank {
      account.accountHandle.trim().removePrefix("r/").takeIf { it.isNotBlank() && !it.startsWith("@") } ?: "test"
    }
    val form = okhttp3.FormBody.Builder()
      .add("api_type", "json")
      .add("sr", sub)
      .add("kind", "self")
      .add("title", title.ifBlank { text.take(80) }.take(280))
      .add("text", text)
      .build()
    val req = Request.Builder().url("$base/api/submit").post(form)
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.REDDIT, accessToken) } }.build()
    return api.executeSimpleConfirm(req, "Submitted post to Reddit r/$sub.")
  }

  private fun publishTelegram(
    account: SocialAccountProfile,
    base: String,
    botToken: String,
    text: String,
    mediaUrl: String,
    localFilePath: String,
  ): ApiPublishResult {
    val chatId = account.externalAccountId.trim().ifBlank {
      account.accountHandle.trim().takeIf { it.startsWith("@") }.orEmpty()
    }
    if (chatId.isBlank()) {
      return ApiPublishResult(false, message = "Set Target Channel (@channel) or numeric Chat ID in External Account ID for Telegram.")
    }
    val localFile = if (localFilePath.isNotBlank()) File(localFilePath).takeIf { it.exists() } else null
    if (localFile != null) {
      val isVideo = localFile.extension.equals("mp4", true)
      val field = if (isVideo) "video" else "photo"
      val endpoint = if (isVideo) "$base/bot$botToken/sendVideo" else "$base/bot$botToken/sendPhoto"
      val mp = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("chat_id", chatId)
        .addFormDataPart("caption", text.take(1024))
        .addFormDataPart(field, localFile.name, localFile.asRequestBody((if (isVideo) "video/mp4" else "image/*").toMediaType()))
        .build()
      return api.executeSimpleConfirm(Request.Builder().url(endpoint).post(mp).build(), "Sent $field to Telegram $chatId.")
    }
    if (AccountSecurityEngine.isAllowedApiEndpointUrl(mediaUrl)) {
      val body = JSONObject().put("chat_id", chatId).put("photo", mediaUrl.trim()).put("caption", text.take(1024)).toString()
      return api.executeSimpleConfirm(
        Request.Builder().url("$base/bot$botToken/sendPhoto").post(body.toRequestBody(api.jsonMime)).build(),
        "Published media to Telegram $chatId.",
      )
    }
    val body = JSONObject().put("chat_id", chatId).put("text", text).toString()
    return api.executeSimpleConfirm(
      Request.Builder().url("$base/bot$botToken/sendMessage").post(body.toRequestBody(api.jsonMime)).build(),
      "Sent message to Telegram $chatId.",
    )
  }

  private fun publishWordPress(
    base: String,
    accessToken: String,
    title: String,
    content: String,
    isBlog: Boolean,
  ): ApiPublishResult {
    val payload = JSONObject()
      .put("title", title.ifBlank { content.lines().firstOrNull()?.take(70) ?: "New Post" })
      .put("content", if (isBlog && !content.contains("<")) "<p>${content.replace("\n\n", "</p><p>")}</p>" else content)
      .put("status", "publish")
      .toString()
    val req = Request.Builder().url("$base/posts").post(payload.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.WORDPRESS, accessToken) } }.build()
    return api.executeSimpleConfirm(req, "Published blog post on WordPress.")
  }

  private fun publishBlogger(
    account: SocialAccountProfile,
    base: String,
    accessToken: String,
    title: String,
    content: String,
  ): ApiPublishResult {
    val blogId = account.externalAccountId.trim().ifBlank {
      return ApiPublishResult(false, message = "Set Blogger Blog ID in External Account ID before publishing.")
    }
    val payload = JSONObject()
      .put("kind", "blogger#post")
      .put("title", title.ifBlank { content.lines().firstOrNull()?.take(70) ?: "New Blog Post" })
      .put("content", "<p>${content.replace("\n", "<br/>")}</p>")
      .toString()
    val req = Request.Builder().url("$base/blogs/$blogId/posts/").post(payload.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.BLOGGER, accessToken) } }.build()
    return api.executeSimpleConfirm(req, "Published article on Blogger.")
  }

  private fun publishShopify(
    account: SocialAccountProfile,
    base: String,
    accessToken: String,
    title: String,
    content: String,
  ): ApiPublishResult {
    val blogId = account.externalAccountId.trim().ifBlank {
      return ApiPublishResult(false, message = "Set Shopify Blog ID in External Account ID before publishing.")
    }
    val payload = JSONObject().put(
      "article",
      JSONObject()
        .put("title", title.ifBlank { content.lines().firstOrNull()?.take(70) ?: "Store Update" })
        .put("body_html", "<p>${content.replace("\n", "<br/>")}</p>")
        .put("published", true),
    ).toString()
    val req = Request.Builder().url("$base/blogs/$blogId/articles.json").post(payload.toRequestBody(api.jsonMime))
      .apply { with(api) { applyPlatformHeaders(SocialPlatformType.SHOPIFY, accessToken) } }.build()
    return api.executeSimpleConfirm(req, "Published Shopify blog article.")
  }
}
