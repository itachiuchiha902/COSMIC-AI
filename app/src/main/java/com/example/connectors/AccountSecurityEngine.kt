package com.example.connectors

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialPlatformType
import com.example.data.security.SecureKeyVault
import java.net.InetAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class PkceSession(
  val accountId: String,
  val platform: String,
  val state: String,
  val codeVerifier: String,
  val codeChallenge: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

data class OAuthTokenResponse(
  val accessToken: String,
  val refreshToken: String = "",
  val expiresAtMs: Long = 0L,
  val scope: String = "",
  val rawTokenType: String = "Bearer",
)

class AccountSecurityEngine(
  context: Context,
  private val keyVault: SecureKeyVault,
) {
  private val pkcePrefs = context.applicationContext.getSharedPreferences(PKCE_PREFS, Context.MODE_PRIVATE)
  private val http = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(25, TimeUnit.SECONDS)
    .writeTimeout(25, TimeUnit.SECONDS)
    .build()

  // --- Encrypted Token & Secret Management (AES-256-GCM via SecureKeyVault) ---

  fun saveOAuthTokens(
    accountId: String,
    accessToken: String?,
    refreshToken: String? = null,
    clientSecret: String? = null,
    webhookSecret: String? = null,
  ) {
    if (!accessToken.isNullOrBlank()) keyVault.saveSecret(accessSlot(accountId), accessToken.trim())
    if (!refreshToken.isNullOrBlank()) keyVault.saveSecret(refreshSlot(accountId), refreshToken.trim())
    if (!clientSecret.isNullOrBlank()) keyVault.saveSecret(clientSecretSlot(accountId), clientSecret.trim())
    if (!webhookSecret.isNullOrBlank()) keyVault.saveSecret(webhookSecretSlot(accountId), webhookSecret.trim())
  }

  fun getAccessToken(accountId: String): String = keyVault.getSecret(accessSlot(accountId))
  fun getRefreshToken(accountId: String): String = keyVault.getSecret(refreshSlot(accountId))
  fun getClientSecret(accountId: String): String = keyVault.getSecret(clientSecretSlot(accountId))
  fun getWebhookSecret(accountId: String): String = keyVault.getSecret(webhookSecretSlot(accountId))

  fun hasAccessToken(accountId: String): Boolean = keyVault.hasSecret(accessSlot(accountId))
  fun hasRefreshToken(accountId: String): Boolean = keyVault.hasSecret(refreshSlot(accountId))
  fun hasWebhookSecret(accountId: String): Boolean = keyVault.hasSecret(webhookSecretSlot(accountId))

  fun saveCloudRelaySecret(secret: String) {
    keyVault.saveSecret(CLOUD_RELAY_SECRET_SLOT, secret)
  }

  fun getCloudRelaySecret(): String {
    return keyVault.getSecret(CLOUD_RELAY_SECRET_SLOT).trim()
  }

  fun hasCloudRelaySecret(): Boolean = getCloudRelaySecret().isNotBlank()

  fun removeAccountSecrets(accountId: String) {
    keyVault.removeSecret(accessSlot(accountId))
    keyVault.removeSecret(refreshSlot(accountId))
    keyVault.removeSecret(clientSecretSlot(accountId))
    keyVault.removeSecret(webhookSecretSlot(accountId))
    keyVault.removeSecret("social_pass_$accountId")
    keyVault.removeSecret("social_tok_$accountId")
  }

  // --- OAuth 2.0 PKCE Flow ---

  fun createPkceSession(accountId: String, platform: SocialPlatformType): PkceSession {
    val bytes = ByteArray(32)
    SecureRandom().nextBytes(bytes)
    val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    val stateBytes = ByteArray(18)
    SecureRandom().nextBytes(stateBytes)
    val state = Base64.encodeToString(stateBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    val challengeBytes = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
    val challenge = Base64.encodeToString(challengeBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    val session = PkceSession(
      accountId = accountId,
      platform = platform.name,
      state = state,
      codeVerifier = verifier,
      codeChallenge = challenge,
    )
    pkcePrefs.edit()
      .putString("state_$state", JSONObject().apply {
        put("accountId", session.accountId)
        put("platform", session.platform)
        put("verifier", session.codeVerifier)
        put("challenge", session.codeChallenge)
        put("createdAtMs", session.createdAtMs)
      }.toString())
      .putString("latest_state", state)
      .apply()
    return session
  }

  fun findPendingPkceByState(state: String): PkceSession? {
    val raw = pkcePrefs.getString("state_$state", null) ?: return null
    val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val created = o.optLong("createdAtMs", 0L)
    if (System.currentTimeMillis() - created > 30 * 60_000L) return null
    return PkceSession(
      accountId = o.optString("accountId"),
      platform = o.optString("platform"),
      state = state,
      codeVerifier = o.optString("verifier"),
      codeChallenge = o.optString("challenge"),
      createdAtMs = created,
    )
  }

  fun consumePkceState(state: String) {
    pkcePrefs.edit().remove("state_$state").apply()
  }

  fun buildOAuthAuthorizeUri(
    account: SocialAccountProfile,
    pkce: PkceSession,
    authEndpointOverride: String = "",
  ): Result<Uri> = runCatching {
    val plat = account.resolvedPlatform()
    val caps = PlatformCapabilityRegistry.getCapabilities(plat)
    if (!caps.supportsOAuthPkce) {
      throw IllegalStateException("${plat.displayName} uses Official API / Bot Tokens rather than browser OAuth PKCE. Enter your verified token directly.")
    }
    val clientId = account.oauthClientId.trim()
    if (clientId.isBlank()) {
      throw IllegalStateException("Developer OAuth Client ID is required before launching ${plat.displayName} OAuth. Set it up in: ${plat.developerPortalUrl}")
    }
    val baseAuth = authEndpointOverride.trim().ifBlank { plat.oauthAuthUrl }
    if (!isAllowedApiEndpointUrl(baseAuth)) {
      throw IllegalArgumentException("Invalid or insecure OAuth authorize URL ($baseAuth). Only public HTTPS endpoints are permitted.")
    }
    val scopes = account.oauthScopes.ifEmpty { plat.defaultScopes }.joinToString(
      if (plat == SocialPlatformType.INSTAGRAM || plat == SocialPlatformType.FACEBOOK || plat == SocialPlatformType.TIKTOK) "," else " ",
    )

    val b = Uri.parse(baseAuth).buildUpon()
      .appendQueryParameter("response_type", "code")
      .appendQueryParameter("redirect_uri", OAUTH_REDIRECT_URI)
      .appendQueryParameter("state", pkce.state)
      .appendQueryParameter("code_challenge", pkce.codeChallenge)
      .appendQueryParameter("code_challenge_method", "S256")

    if (plat == SocialPlatformType.TIKTOK) {
      b.appendQueryParameter("client_key", clientId)
    } else {
      b.appendQueryParameter("client_id", clientId)
    }
    if (scopes.isNotBlank()) b.appendQueryParameter("scope", scopes)
    if (plat == SocialPlatformType.YOUTUBE || plat == SocialPlatformType.BLOGGER) {
      b.appendQueryParameter("access_type", "offline")
      b.appendQueryParameter("prompt", "consent")
    }
    if (plat == SocialPlatformType.REDDIT) {
      b.appendQueryParameter("duration", "permanent")
    }
    b.build()
  }

  fun exchangeOAuthCode(
    account: SocialAccountProfile,
    code: String,
    state: String,
    tokenEndpointOverride: String = "",
    clientSecretOverride: String? = null,
  ): Result<OAuthTokenResponse> = runCatching {
    val cleanCode = code.trim()
    if (cleanCode.isBlank()) throw IllegalArgumentException("Authorization code is empty.")

    val pkce = findPendingPkceByState(state.trim())
      ?: throw IllegalStateException("OAuth state validation failed or expired. Please start OAuth authorization again.")
    if (pkce.accountId != account.id && account.id.isNotBlank()) {
      throw IllegalStateException("OAuth state belongs to a different account session (CSRF protection).")
    }

    val plat = account.resolvedPlatform()
    val tokenUrl = tokenEndpointOverride.trim().ifBlank { plat.oauthTokenUrl }
    if (!isAllowedApiEndpointUrl(tokenUrl)) {
      throw IllegalArgumentException("Invalid or insecure OAuth token endpoint URL.")
    }

    val clientId = account.oauthClientId.trim()
    if (clientId.isBlank()) throw IllegalStateException("OAuth Client ID is missing.")
    val clientSecret = clientSecretOverride?.trim()?.takeIf { it.isNotBlank() } ?: getClientSecret(account.id)

    val formBuilder = FormBody.Builder()
      .add("grant_type", "authorization_code")
      .add("code", cleanCode)
      .add("redirect_uri", OAUTH_REDIRECT_URI)
      .add("code_verifier", pkce.codeVerifier)

    if (plat == SocialPlatformType.TIKTOK) {
      formBuilder.add("client_key", clientId)
    } else {
      formBuilder.add("client_id", clientId)
    }
    if (clientSecret.isNotBlank() && plat != SocialPlatformType.REDDIT) {
      formBuilder.add("client_secret", clientSecret)
    }

    val reqBuilder = Request.Builder()
      .url(tokenUrl)
      .header("Accept", "application/json")
      .post(formBuilder.build())

    if (plat == SocialPlatformType.REDDIT || plat == SocialPlatformType.PINTEREST) {
      reqBuilder.header("Authorization", Credentials.basic(clientId, clientSecret))
    }

    val parsed = http.newCall(reqBuilder.build()).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        val msg = runCatching { JSONObject(body).optString("error_description").ifBlank { JSONObject(body).optString("error") } }.getOrDefault("")
        throw IllegalStateException("OAuth token exchange failed (HTTP ${resp.code}): ${msg.ifBlank { body.take(180) }}")
      }
      parseTokenJson(body)
    }

    consumePkceState(pkce.state)
    saveOAuthTokens(
      accountId = account.id,
      accessToken = parsed.accessToken,
      refreshToken = parsed.refreshToken,
      clientSecret = clientSecret.takeIf { it.isNotBlank() },
    )
    parsed
  }

  fun refreshOAuthTokenIfNeeded(
    account: SocialAccountProfile,
    tokenEndpointOverride: String = "",
  ): Result<OAuthTokenResponse?> = runCatching {
    val existing = getAccessToken(account.id)
    val expiresAt = account.tokenExpiresAtMs
    val needsRefresh = existing.isBlank() || (expiresAt > 0L && System.currentTimeMillis() >= expiresAt - 120_000L)
    if (!needsRefresh) return@runCatching null

    val refreshTok = getRefreshToken(account.id)
    if (refreshTok.isBlank()) {
      if (existing.isNotBlank() && (expiresAt == 0L || System.currentTimeMillis() < expiresAt)) {
        return@runCatching null
      }
      throw IllegalStateException("Access token expired and no refresh token is stored. Re-authorize via OAuth.")
    }

    val plat = account.resolvedPlatform()
    val tokenUrl = tokenEndpointOverride.trim().ifBlank { plat.oauthTokenUrl }
    if (!isAllowedApiEndpointUrl(tokenUrl)) {
      throw IllegalStateException("Cannot refresh token: no HTTPS token endpoint configured for ${plat.displayName}.")
    }

    val clientId = account.oauthClientId.trim()
    val clientSecret = getClientSecret(account.id)
    val formBuilder = FormBody.Builder()
      .add("grant_type", "refresh_token")
      .add("refresh_token", refreshTok)
    if (clientId.isNotBlank()) formBuilder.add("client_id", clientId)
    if (clientSecret.isNotBlank() && plat != SocialPlatformType.REDDIT) {
      formBuilder.add("client_secret", clientSecret)
    }

    val reqBuilder = Request.Builder()
      .url(tokenUrl)
      .header("Accept", "application/json")
      .post(formBuilder.build())
    if (plat == SocialPlatformType.REDDIT) {
      reqBuilder.header("Authorization", Credentials.basic(clientId, clientSecret))
    }

    val refreshed = http.newCall(reqBuilder.build()).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IllegalStateException("OAuth refresh failed (HTTP ${resp.code}): ${body.take(180)}")
      }
      parseTokenJson(body)
    }

    saveOAuthTokens(
      accountId = account.id,
      accessToken = refreshed.accessToken,
      refreshToken = refreshed.refreshToken.ifBlank { refreshTok },
    )
    refreshed
  }

  private fun parseTokenJson(body: String): OAuthTokenResponse {
    val json = JSONObject(body)
    val access = json.optString("access_token").ifBlank {
      json.optJSONObject("data")?.optString("access_token").orEmpty()
    }.trim()
    if (access.isBlank()) {
      throw IllegalStateException("Token endpoint response did not contain access_token.")
    }
    val refresh = json.optString("refresh_token").ifBlank {
      json.optJSONObject("data")?.optString("refresh_token").orEmpty()
    }.trim()
    val expiresInSec = json.optLong("expires_in", 0L).let {
      if (it > 0L) it else json.optJSONObject("data")?.optLong("expires_in", 0L) ?: 0L
    }
    val expiresAtMs = if (expiresInSec > 0L) System.currentTimeMillis() + expiresInSec * 1000L else 0L
    val scope = json.optString("scope").ifBlank { json.optJSONObject("data")?.optString("scope").orEmpty() }
    val tokenType = json.optString("token_type", "Bearer")
    return OAuthTokenResponse(access, refresh, expiresAtMs, scope, tokenType)
  }

  companion object {
    private const val PKCE_PREFS = "cosmic_oauth_pkce_state"
    private const val CLOUD_RELAY_SECRET_SLOT = "account_cloud_relay_secret"
    const val OAUTH_REDIRECT_URI = "legendai://oauth/callback"

    private fun accessSlot(accountId: String) = "oauth_access_$accountId"
    private fun refreshSlot(accountId: String) = "oauth_refresh_$accountId"
    private fun clientSecretSlot(accountId: String) = "oauth_client_secret_$accountId"
    private fun webhookSecretSlot(accountId: String) = "webhook_secret_$accountId"

    fun computeHmacSha256Hex(secret: String, payload: ByteArray): String {
      val mac = Mac.getInstance("HmacSHA256")
      mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
      return mac.doFinal(payload).joinToString("") { "%02x".format(it) }
    }

    fun computeHmacSha256Base64(secret: String, payload: ByteArray): String {
      val mac = Mac.getInstance("HmacSHA256")
      mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
      return Base64.encodeToString(mac.doFinal(payload), Base64.NO_WRAP)
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
      if (a.isEmpty() || b.isEmpty()) return false
      return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    fun verifyWebhookSignature(
      platform: SocialPlatformType,
      secret: String,
      rawBody: ByteArray,
      headers: Map<String, String>,
    ): Boolean {
      if (secret.isBlank()) return false
      val lowerHeaders = headers.entries.associate { (k, v) -> k.lowercase(Locale.ROOT) to v.trim() }

      if (platform == SocialPlatformType.TELEGRAM) {
        val headerTok = lowerHeaders["x-telegram-bot-api-secret-token"] ?: return false
        return constantTimeEquals(secret, headerTok)
      }

      if (platform == SocialPlatformType.SHOPIFY) {
        val sig = lowerHeaders["x-shopify-hmac-sha256"] ?: return false
        val expected = computeHmacSha256Base64(secret, rawBody)
        return constantTimeEquals(expected, sig)
      }

      if (platform == SocialPlatformType.X_TWITTER) {
        val sig = lowerHeaders["x-twitter-webhooks-signature"]?.removePrefix("sha256=") ?: return false
        val expected = computeHmacSha256Base64(secret, rawBody)
        return constantTimeEquals(expected, sig)
      }

      // Meta (X-Hub-Signature-256) or Universal Legend Cloud signature (X-Legend-Signature-256)
      val sigHeader = lowerHeaders["x-hub-signature-256"]
        ?: lowerHeaders["x-legend-signature-256"]
        ?: lowerHeaders["x-webhook-signature"]
        ?: return false
      val cleanSig = sigHeader.removePrefix("sha256=").lowercase(Locale.ROOT)
      val expectedHex = computeHmacSha256Hex(secret, rawBody).lowercase(Locale.ROOT)
      return constantTimeEquals(expectedHex, cleanSig)
    }

    fun isAllowedApiEndpointUrl(url: String): Boolean {
      val clean = url.trim()
      if (!clean.startsWith("https://", ignoreCase = true)) return false
      val parsed = runCatching { Uri.parse(clean) }.getOrNull() ?: return false
      val host = parsed.host?.lowercase(Locale.ROOT)?.trim().orEmpty()
      if (host.isBlank()) return false
      if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return false
      if (host == "127.0.0.1" || host == "::1" || host == "0.0.0.0") return false
      if (isPrivateOrReservedIpLiteral(host)) return false
      // Optional DNS check when literal or resolvable
      runCatching {
        val addr = InetAddress.getByName(host)
        if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress) {
          return false
        }
      }
      return true
    }

    private fun isPrivateOrReservedIpLiteral(host: String): Boolean {
      val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(host) ?: return false
      val a = ipv4.groupValues[1].toIntOrNull() ?: return false
      val b = ipv4.groupValues[2].toIntOrNull() ?: return false
      return a == 10 ||
        a == 127 ||
        a == 0 ||
        (a == 192 && b == 168) ||
        (a == 172 && b in 16..31) ||
        (a == 169 && b == 254)
    }
  }
}
