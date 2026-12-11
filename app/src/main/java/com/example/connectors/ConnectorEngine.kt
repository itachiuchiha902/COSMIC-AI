package com.example.connectors

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.AgentProfile
import com.example.data.model.ConnectorKind
import com.example.data.model.ConnectorPermission
import com.example.data.model.ConnectorProfile
import com.example.data.model.McpToolInfo
import com.example.data.security.SecureKeyVault
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class ConnectorExecutionOutput(
  val connectorName: String,
  val summaryText: String,
  val permissionDenied: Boolean = false,
)

class ConnectorEngine(
  private val context: Context,
  private val keyVault: SecureKeyVault,
) {
  private val appContext = context.applicationContext

  private val client = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .writeTimeout(15, TimeUnit.SECONDS)
    .build()

  fun saveToken(connectorId: String, token: String) {
    keyVault.saveSecret(secretSlot(connectorId), token)
  }

  fun getToken(connectorId: String): String =
    keyVault.getSecret(secretSlot(connectorId))

  fun hasToken(connectorId: String): Boolean =
    keyVault.hasSecret(secretSlot(connectorId))

  fun removeToken(connectorId: String) {
    keyVault.removeSecret(secretSlot(connectorId))
  }

  suspend fun testAndConnect(
    connector: ConnectorProfile,
    tokenOverride: String? = null,
  ): ConnectorProfile = withContext(Dispatchers.IO) {
    val token = tokenOverride?.trim().takeIf { !it.isNullOrBlank() } ?: getToken(connector.id)
    if (!tokenOverride.isNullOrBlank()) {
      saveToken(connector.id, tokenOverride)
    }

    val now = System.currentTimeMillis()
    return@withContext when {
      connector.resolvedKind() == ConnectorKind.MCP_URL -> {
        connectMcpServer(connector, token, now)
      }
      connector.builtinKey == "github" -> {
        connectGitHub(connector, token, now)
      }
      connector.builtinKey == "gmail" -> {
        connector.copy(
          connected = true,
          enabled = true,
          lastStatusMessage = "Connected • Email compose bridge ready",
          cachedSnapshotSummary = "Email bridge active via mailto: (${connector.accountHandle.ifBlank { "default mail client" }})",
          lastSyncedMs = now,
        )
      }
      connector.packageName.isNotBlank() && connector.serverOrAppUrl.isBlank() -> {
        val installed = appContext.packageManager.getLaunchIntentForPackage(connector.packageName) != null
        connector.copy(
          connected = installed,
          enabled = true,
          lastStatusMessage = if (installed) {
            "Connected • App installed (${connector.packageName})"
          } else {
            "App not installed on device (${connector.packageName}) — control ready once installed"
          },
          cachedSnapshotSummary = "Android App package: ${connector.packageName} (installed=$installed)",
          lastSyncedMs = now,
        )
      }
      connector.builtinKey == "slack" -> {
        val url = connector.serverOrAppUrl.trim()
        val okUrl = url.startsWith("https://") || url.startsWith("http://")
        connector.copy(
          connected = okUrl,
          enabled = true,
          lastStatusMessage = if (okUrl) "Connected • Slack Webhook URL saved & ready" else "Enter valid https:// webhook URL",
          cachedSnapshotSummary = if (okUrl) "Slack incoming webhook configured." else "",
          lastSyncedMs = now,
        )
      }
      else -> {
        connectDirectUrl(connector, token, now)
      }
    }
  }

  private fun connectMcpServer(
    connector: ConnectorProfile,
    token: String,
    now: Long,
  ): ConnectorProfile {
    val url = connector.serverOrAppUrl.trim()
    if (!url.startsWith("http://") && !url.startsWith("https://")) {
      return connector.copy(
        connected = false,
        lastStatusMessage = "Invalid MCP URL (must start with http:// or https://)",
      )
    }

    return runCatching {
      val initPayload = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", 1)
        put("method", "initialize")
        put("params", JSONObject().apply {
          put("protocolVersion", "2024-11-05")
          put("capabilities", JSONObject())
          put("clientInfo", JSONObject().apply {
            put("name", "LEGEND-Android")
            put("version", "1.0")
          })
        })
      }

      var mcpSessionId: String? = null
      val initReq = buildHttpRequest(
        url = url,
        method = "POST",
        bodyJson = initPayload.toString(),
        headerName = connector.customHeaderName,
        token = token,
        acceptHeader = "application/json, text/event-stream",
      )
      client.newCall(initReq).execute().use { resp ->
        if (!resp.isSuccessful) {
          throw IllegalStateException("MCP initialize HTTP ${resp.code}")
        }
        mcpSessionId = resp.header("Mcp-Session-Id") ?: resp.header("mcp-session-id")
      }

      // Send tools/list discovery
      val listPayload = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", 2)
        put("method", "tools/list")
        put("params", JSONObject())
      }
      val listReq = buildHttpRequest(
        url = url,
        method = "POST",
        bodyJson = listPayload.toString(),
        headerName = connector.customHeaderName,
        token = token,
        acceptHeader = "application/json, text/event-stream",
        mcpSessionId = mcpSessionId,
      )
      val tools = client.newCall(listReq).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("MCP tools/list HTTP ${resp.code}")
        }
        parseMcpToolsList(raw)
      }

      val toolSummary = if (tools.isEmpty()) {
        "MCP Connected (0 tools listed yet)"
      } else {
        "MCP Connected • ${tools.size} tool(s): " + tools.joinToString(", ") { it.name }
      }
      connector.copy(
        connected = true,
        enabled = true,
        mcpTools = tools,
        lastStatusMessage = toolSummary,
        cachedSnapshotSummary = buildString {
          append("MCP Server: $url\nTools (${tools.size}):\n")
          tools.take(15).forEach { t ->
            append("- ${t.name}: ${t.description.ifBlank { t.inputSchemaSummary }}\n")
          }
        }.trim(),
        lastSyncedMs = now,
      )
    }.getOrElse { err ->
      connector.copy(
        connected = false,
        lastStatusMessage = "MCP connection failed: ${err.message ?: "network/server error"}",
      )
    }
  }

  private fun connectGitHub(
    connector: ConnectorProfile,
    token: String,
    now: Long,
  ): ConnectorProfile {
    val handle = connector.accountHandle.trim().removePrefix("@")
    if (token.isBlank() && handle.isBlank()) {
      return connector.copy(
        connected = false,
        lastStatusMessage = "Enter GitHub Personal Access Token or public GitHub username.",
      )
    }

    return runCatching {
      val reposUrl = if (token.isNotBlank()) {
        "https://api.github.com/user/repos?sort=updated&per_page=10"
      } else {
        "https://api.github.com/users/${URLEncoder.encode(handle, "UTF-8")}/repos?sort=updated&per_page=10"
      }
      val req = Request.Builder()
        .url(reposUrl)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "LEGEND-Android-Connector")
        .apply {
          if (token.isNotBlank()) header("Authorization", formatAuthValue("Authorization", token))
        }
        .build()

      val reposSummary = client.newCall(req).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) throw IllegalStateException("GitHub HTTP ${resp.code}")
        val arr = JSONArray(raw)
        if (arr.length() == 0) {
          "No public/accessible repositories found."
        } else {
          buildString {
            for (i in 0 until arr.length()) {
              val r = arr.getJSONObject(i)
              val fullName = r.optString("full_name")
              val lang = r.optString("language").ifBlank { "Text" }
              val stars = r.optInt("stargazers_count", 0)
              val desc = r.optString("description").take(64)
              append("${i + 1}. $fullName [$lang • ★$stars]")
              if (desc.isNotBlank()) append(" — $desc")
              append('\n')
            }
          }.trim()
        }
      }

      connector.copy(
        connected = true,
        enabled = true,
        accountHandle = handle,
        lastStatusMessage = "GitHub Connected (${if (token.isNotBlank()) "PAT Auth" else "@$handle Public"})",
        cachedSnapshotSummary = reposSummary,
        lastSyncedMs = now,
      )
    }.getOrElse { err ->
      connector.copy(
        connected = false,
        lastStatusMessage = "GitHub connection error: ${err.message ?: "check token/username"}",
      )
    }
  }

  private fun connectDirectUrl(
    connector: ConnectorProfile,
    token: String,
    now: Long,
  ): ConnectorProfile {
    val url = connector.serverOrAppUrl.trim()
    if (!url.startsWith("http://") && !url.startsWith("https://")) {
      return connector.copy(
        connected = false,
        lastStatusMessage = "Enter valid URL starting with http:// or https://",
      )
    }
    return runCatching {
      val method = if (connector.httpMethod.equals("POST", true)) "POST" else "GET"
      val req = buildHttpRequest(
        url = url,
        method = method,
        bodyJson = if (method == "POST") """{"ping":"legend_connector"}""" else null,
        headerName = connector.customHeaderName,
        token = token,
      )
      client.newCall(req).execute().use { resp ->
        val bodySnippet = resp.body?.string().orEmpty().replace(Regex("\\s+"), " ").take(450)
        if (resp.code >= 500) throw IllegalStateException("HTTP ${resp.code}")
        connector.copy(
          connected = true,
          enabled = true,
          lastStatusMessage = "Connected • HTTP ${resp.code} ($url)",
          cachedSnapshotSummary = if (bodySnippet.isNotBlank()) "HTTP ${resp.code} Response:\n$bodySnippet" else "Endpoint reachable (HTTP ${resp.code})",
          lastSyncedMs = now,
        )
      }
    }.getOrElse { err ->
      connector.copy(
        connected = false,
        lastStatusMessage = "URL check failed: ${err.message ?: "unreachable"}",
      )
    }
  }

  suspend fun executeForPrompt(
    prompt: String,
    agent: AgentProfile,
    connectors: List<ConnectorProfile>,
    onlineActive: Boolean,
    allowPackageLaunch: Boolean = true,
  ): ConnectorExecutionOutput? = withContext(Dispatchers.IO) {
    val authorized = connectors.filter { it.isAuthorizedForAgent(agent.id) }
    if (authorized.isEmpty()) return@withContext null

    val lower = prompt.lowercase(Locale.ROOT)

    // 1. Match explicit MCP tool call by name or server name
    for (conn in authorized.filter { it.resolvedKind() == ConnectorKind.MCP_URL }) {
      val matchedTool = conn.mcpTools.firstOrNull { tool ->
        lower.contains(tool.name.lowercase(Locale.ROOT).replace('_', ' ')) ||
          lower.contains(tool.name.lowercase(Locale.ROOT))
      }
      val mentionsServer = lower.contains(conn.name.lowercase(Locale.ROOT)) || lower.contains("mcp")
      if (matchedTool != null || (mentionsServer && conn.mcpTools.isNotEmpty())) {
        if (!conn.hasPermission(ConnectorPermission.EXECUTE_TOOLS)) {
          return@withContext ConnectorExecutionOutput(
            connectorName = conn.name,
            summaryText = "${agent.name} needs 'Execute MCP Tools' permission enabled on ${conn.name}.",
            permissionDenied = true,
          )
        }
        if (!onlineActive) {
          return@withContext ConnectorExecutionOutput(
            connectorName = conn.name,
            summaryText = if (conn.hasPermission(ConnectorPermission.OFFLINE_CACHE) && conn.cachedSnapshotSummary.isNotBlank()) {
              "[${conn.name} • Offline Cache]\n${conn.cachedSnapshotSummary}"
            } else {
              "${conn.name} is an online MCP Server. Connect to internet to invoke live MCP tools."
            },
          )
        }
        val toolToCall = matchedTool ?: conn.mcpTools.first()
        val argsJson = JSONObject().apply {
          put("query", prompt)
          put("input", prompt)
        }
        val res = invokeMcpTool(conn, toolToCall.name, argsJson, getToken(conn.id))
        return@withContext ConnectorExecutionOutput(
          connectorName = conn.name,
          summaryText = res.fold(
            onSuccess = { out -> "[MCP ${conn.name} -> ${toolToCall.name}]\n$out" },
            onFailure = { err -> "[MCP ${conn.name}] Tool call error: ${err.message}" },
          ),
        )
      }
    }

    // 2. Match GitHub prompt ("github", "repo", "repository", "git issue")
    val githubConn = authorized.firstOrNull { it.builtinKey == "github" }
    if (githubConn != null && listOf("github", "repository", "repositories", "repo", "repos", "pull request", "github issue").any { lower.contains(it) }) {
      return@withContext executeGitHubPrompt(prompt, lower, agent, githubConn, onlineActive)
    }

    // 3. Match Slack webhook ("post to slack", "send slack", "slack par")
    val slackConn = authorized.firstOrNull { it.builtinKey == "slack" }
    if (slackConn != null && (lower.contains("slack") || lower.contains(slackConn.name.lowercase(Locale.ROOT)))) {
      if (!slackConn.hasPermission(ConnectorPermission.WRITE_ACTIONS)) {
        return@withContext ConnectorExecutionOutput(slackConn.name, "Grant 'Write Actions' permission to ${slackConn.name}.", true)
      }
      if (!onlineActive || slackConn.serverOrAppUrl.isBlank()) {
        return@withContext ConnectorExecutionOutput(slackConn.name, "Slack webhook requires internet + saved webhook URL.")
      }
      val msgText = prompt.replace(Regex("(?i)(send to slack|post on slack|post to slack|slack par|bhejo)"), "").trim().ifBlank { prompt }
      val postRes = runCatching {
        val body = JSONObject().put("text", "[${agent.name}] $msgText").toString()
        val req = buildHttpRequest(slackConn.serverOrAppUrl, "POST", body, slackConn.customHeaderName, getToken(slackConn.id))
        client.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
          "Posted to Slack (${slackConn.name}): \"$msgText\""
        }
      }.getOrElse { "Slack webhook error: ${it.message}" }
      return@withContext ConnectorExecutionOutput(slackConn.name, postRes)
    }

    // 4. Match Direct URL / Web App / Installed App / Built-in Connector mentioned by name
    val namedConn = authorized.firstOrNull { conn ->
      val n = conn.name.lowercase(Locale.ROOT)
      n.length >= 3 && (lower.contains(n) || (conn.builtinKey.length >= 4 && lower.contains(conn.builtinKey)))
    }
    if (namedConn != null) {
      if (allowPackageLaunch && namedConn.packageName.isNotBlank() && (lower.contains("open ") || lower.contains("kholo") || lower.contains("launch "))) {
        if (!namedConn.hasPermission(ConnectorPermission.APP_CONTROL)) {
          return@withContext ConnectorExecutionOutput(namedConn.name, "Grant 'App Control' permission to ${namedConn.name}.", true)
        }
        val launch = appContext.packageManager.getLaunchIntentForPackage(namedConn.packageName)
        if (launch != null) {
          launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          runCatching { appContext.startActivity(launch) }
          return@withContext ConnectorExecutionOutput(namedConn.name, "Launched connected app ${namedConn.name}.")
        }
      }

      if (namedConn.serverOrAppUrl.startsWith("mailto:", ignoreCase = true)) {
        if (!namedConn.hasPermission(ConnectorPermission.WRITE_ACTIONS)) {
          return@withContext ConnectorExecutionOutput(namedConn.name, "Grant 'Write Actions' permission to ${namedConn.name}.", true)
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
          putExtra(Intent.EXTRA_SUBJECT, prompt.take(60))
          putExtra(Intent.EXTRA_TEXT, prompt)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
        return@withContext ConnectorExecutionOutput(namedConn.name, "Opened email composer via ${namedConn.name}.")
      }

      if (namedConn.serverOrAppUrl.startsWith("http")) {
        if (!onlineActive) {
          return@withContext ConnectorExecutionOutput(
            namedConn.name,
            if (namedConn.hasPermission(ConnectorPermission.OFFLINE_CACHE) && namedConn.cachedSnapshotSummary.isNotBlank()) {
              "[${namedConn.name} • Offline Cache]\n${namedConn.cachedSnapshotSummary}"
            } else {
              "${namedConn.name} is offline. Cached data not available yet."
            },
          )
        }
        val isWrite = namedConn.httpMethod.equals("POST", true) || listOf("create", "post", "send", "update").any { lower.contains(it) }
        val needed = if (isWrite) ConnectorPermission.WRITE_ACTIONS else ConnectorPermission.READ_DATA
        if (!namedConn.hasPermission(needed)) {
          return@withContext ConnectorExecutionOutput(namedConn.name, "Grant '${needed.label}' permission to ${namedConn.name}.", true)
        }
        val method = if (namedConn.httpMethod.equals("POST", true)) "POST" else "GET"
        val resText = runCatching {
          val req = buildHttpRequest(
            url = namedConn.serverOrAppUrl,
            method = method,
            bodyJson = if (method == "POST") JSONObject().put("query", prompt).put("agent", agent.name).toString() else null,
            headerName = namedConn.customHeaderName,
            token = getToken(namedConn.id),
          )
          client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty().trim()
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            "[${namedConn.name} Live Response (${resp.code})]\n${raw.take(1800)}"
          }
        }.getOrElse { err -> "[${namedConn.name}] Request error: ${err.message}" }
        return@withContext ConnectorExecutionOutput(namedConn.name, resText)
      }
    }

    null
  }

  private fun executeGitHubPrompt(
    prompt: String,
    lower: String,
    agent: AgentProfile,
    conn: ConnectorProfile,
    onlineActive: Boolean,
  ): ConnectorExecutionOutput {
    val token = getToken(conn.id)
    val handle = conn.accountHandle.trim().removePrefix("@")

    // Check Create Issue intent: e.g. "create issue in owner/repo titled Fix login bug"
    val issueMatch = Regex("(?:create|open|add)\\s+(?:an?\\s+)?issue\\s+(?:in|on)\\s+([\\w.-]+/[\\w.-]+)(?:\\s+(?:titled|title|about|:)\\s+(.+))?", RegexOption.IGNORE_CASE)
      .find(prompt)
    if (issueMatch != null) {
      if (!conn.hasPermission(ConnectorPermission.WRITE_ACTIONS)) {
        return ConnectorExecutionOutput(conn.name, "${agent.name} needs 'Write Actions' permission enabled on GitHub connector.", true)
      }
      if (!onlineActive || token.isBlank()) {
        return ConnectorExecutionOutput(conn.name, "Creating a GitHub issue requires internet + a GitHub Personal Access Token saved in Connectors -> GitHub.")
      }
      val repoSlug = issueMatch.groupValues[1]
      val title = issueMatch.groupValues[2].trim().ifBlank { "Issue reported via LEGEND (${agent.name})" }
      val body = JSONObject().put("title", title).put("body", "Created by ${agent.name} inside LEGEND.").toString()
      val out = runCatching {
        val req = Request.Builder()
          .url("https://api.github.com/repos/$repoSlug/issues")
          .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
          .header("Accept", "application/vnd.github+json")
          .header("Authorization", formatAuthValue("Authorization", token))
          .header("User-Agent", "LEGEND-Android-Connector")
          .build()
        client.newCall(req).execute().use { resp ->
          val raw = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) throw IllegalStateException("GitHub HTTP ${resp.code}")
          val obj = JSONObject(raw)
          "Created GitHub Issue #${obj.optInt("number")} in $repoSlug: \"${obj.optString("title")}\"\n${obj.optString("html_url")}"
        }
      }.getOrElse { "GitHub issue error: ${it.message}" }
      return ConnectorExecutionOutput(conn.name, out)
    }

    if (!conn.hasPermission(ConnectorPermission.READ_DATA)) {
      return ConnectorExecutionOutput(conn.name, "${agent.name} needs 'Read Data' permission enabled on GitHub connector.", true)
    }

    if (!onlineActive) {
      val cached = if (conn.hasPermission(ConnectorPermission.OFFLINE_CACHE) && conn.cachedSnapshotSummary.isNotBlank()) {
        "[GitHub • Offline Cached Repositories]\n${conn.cachedSnapshotSummary}"
      } else {
        "GitHub connector is offline. Sync once while online or turn on Offline Cache."
      }
      return ConnectorExecutionOutput(conn.name, cached)
    }

    val url = if (token.isNotBlank()) {
      "https://api.github.com/user/repos?sort=updated&per_page=10"
    } else if (handle.isNotBlank()) {
      "https://api.github.com/users/${URLEncoder.encode(handle, "UTF-8")}/repos?sort=updated&per_page=10"
    } else {
      return ConnectorExecutionOutput(conn.name, "Open Connectors -> GitHub and enter your username or token to fetch repositories.")
    }

    val liveOut = runCatching {
      val req = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "LEGEND-Android-Connector")
        .apply { if (token.isNotBlank()) header("Authorization", formatAuthValue("Authorization", token)) }
        .build()
      client.newCall(req).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) throw IllegalStateException("GitHub HTTP ${resp.code}")
        val arr = JSONArray(raw)
        if (arr.length() == 0) "No GitHub repositories found."
        else buildString {
          appendLine("Live GitHub Repositories (${arr.length()}):")
          for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            appendLine("• ${r.optString("full_name")} (${r.optString("language").ifBlank { "Repo" }} • ★${r.optInt("stargazers_count", 0)})")
          }
        }.trim()
      }
    }.getOrElse {
      conn.cachedSnapshotSummary.takeIf { it.isNotBlank() }?.let { "[GitHub Cached]\n$it" }
        ?: "Could not fetch GitHub repos: ${it.message}"
    }
    return ConnectorExecutionOutput(conn.name, liveOut)
  }

  suspend fun invokeMcpTool(
    connector: ConnectorProfile,
    toolName: String,
    argumentsJson: JSONObject,
    token: String = getToken(connector.id),
  ): Result<String> = withContext(Dispatchers.IO) {
    if (!connector.hasPermission(ConnectorPermission.EXECUTE_TOOLS)) {
      return@withContext Result.failure(SecurityException("Execute Tools permission not granted on ${connector.name}"))
    }
    runCatching {
      val payload = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", (System.currentTimeMillis() % 10000).toInt())
        put("method", "tools/call")
        put("params", JSONObject().apply {
          put("name", toolName)
          put("arguments", argumentsJson)
        })
      }
      val req = buildHttpRequest(
        url = connector.serverOrAppUrl.trim(),
        method = "POST",
        bodyJson = payload.toString(),
        headerName = connector.customHeaderName,
        token = token,
        acceptHeader = "application/json, text/event-stream",
      )
      client.newCall(req).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) throw IllegalStateException("MCP HTTP ${resp.code}: ${raw.take(180)}")
        extractMcpToolResultText(raw)
      }
    }
  }

  private fun buildHttpRequest(
    url: String,
    method: String,
    bodyJson: String? = null,
    headerName: String = "Authorization",
    token: String = "",
    acceptHeader: String = "application/json",
    mcpSessionId: String? = null,
  ): Request {
    val builder = Request.Builder()
      .url(url)
      .header("Accept", acceptHeader)
      .header("User-Agent", "LEGEND-Android-Connector/1.0")
    if (token.isNotBlank()) {
      val cleanHeader = headerName.trim().ifBlank { "Authorization" }
      builder.header(cleanHeader, formatAuthValue(cleanHeader, token))
    }
    if (!mcpSessionId.isNullOrBlank()) {
      builder.header("Mcp-Session-Id", mcpSessionId)
    }
    if (method.equals("POST", true)) {
      val media = "application/json; charset=utf-8".toMediaType()
      builder.post((bodyJson ?: "{}").toRequestBody(media))
    } else {
      builder.get()
    }
    return builder.build()
  }

  private fun secretSlot(connectorId: String): String = "connector_$connectorId"

  companion object {
    fun formatAuthValue(headerName: String, token: String): String {
      val clean = token.trim()
      if (!headerName.equals("Authorization", ignoreCase = true)) return clean
      return if (clean.startsWith("Bearer ", ignoreCase = true) ||
        clean.startsWith("Basic ", ignoreCase = true) ||
        clean.startsWith("token ", ignoreCase = true)
      ) {
        clean
      } else {
        "Bearer $clean"
      }
    }

    fun parseMcpJsonRpcPayload(rawBody: String): JSONObject? {
      val trimmed = rawBody.trim()
      if (trimmed.isBlank()) return null
      if (trimmed.startsWith("{")) {
        return runCatching { JSONObject(trimmed) }.getOrNull()
      }
      // Handle SSE (`text/event-stream`) lines: pick the last JSON `data:` payload with result or error
      val dataLines = trimmed.lines()
        .map { it.trim() }
        .filter { it.startsWith("data:") }
        .map { it.removePrefix("data:").trim() }
        .filter { it.startsWith("{") }
      for (line in dataLines.asReversed()) {
        val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
        if (obj.has("result") || obj.has("error")) return obj
      }
      return dataLines.lastOrNull()?.let { runCatching { JSONObject(it) }.getOrNull() }
    }

    fun parseMcpToolsList(rawBody: String): List<McpToolInfo> {
      val rpc = parseMcpJsonRpcPayload(rawBody) ?: return emptyList()
      val toolsArr = rpc.optJSONObject("result")?.optJSONArray("tools") ?: return emptyList()
      return (0 until toolsArr.length()).mapNotNull { i ->
        val obj = toolsArr.optJSONObject(i) ?: return@mapNotNull null
        val name = obj.optString("name").trim()
        if (name.isBlank()) return@mapNotNull null
        val desc = obj.optString("description").trim()
        val props = obj.optJSONObject("inputSchema")?.optJSONObject("properties")
        val propNames = buildList {
          props?.keys()?.forEach { k -> add(k) }
        }.joinToString(", ")
        McpToolInfo(
          name = name,
          description = desc,
          inputSchemaSummary = if (propNames.isNotBlank()) "params: $propNames" else "",
        )
      }
    }

    fun extractMcpToolResultText(rawBody: String): String {
      val rpc = parseMcpJsonRpcPayload(rawBody) ?: return rawBody.take(1500)
      val err = rpc.optJSONObject("error")
      if (err != null) {
        return "MCP Error ${err.optInt("code")}: ${err.optString("message")}"
      }
      val result = rpc.optJSONObject("result") ?: return rawBody.take(1500)
      val contentArr = result.optJSONArray("content")
      if (contentArr != null && contentArr.length() > 0) {
        val parts = (0 until contentArr.length()).mapNotNull { i ->
          val item = contentArr.optJSONObject(i) ?: return@mapNotNull null
          item.optString("text").ifBlank { item.toString() }
        }
        if (parts.isNotEmpty()) return parts.joinToString("\n\n")
      }
      return result.toString(2).take(1800)
    }

    fun buildAgentConnectorsPromptBlock(
      agent: AgentProfile,
      connectors: List<ConnectorProfile>,
    ): String {
      val active = connectors.filter { it.isAuthorizedForAgent(agent.id) }
      if (active.isEmpty()) return ""
      return buildString {
        appendLine("Connected Plugins, Apps & MCP Servers authorized for ${agent.name}:")
        active.forEach { c ->
          val perms = c.grantedPermissions.mapNotNull { ConnectorPermission.safeValueOf(it)?.label }.joinToString(", ")
          append("- ${c.name} [${c.resolvedKind().label}] (Permissions: $perms)")
          if (c.serverOrAppUrl.isNotBlank()) append(" • Endpoint: ${c.serverOrAppUrl}")
          if (c.packageName.isNotBlank()) append(" • Package: ${c.packageName}")
          appendLine()
          if (c.mcpTools.isNotEmpty()) {
            appendLine("  MCP Tools: " + c.mcpTools.joinToString("; ") { t ->
              "${t.name}${if (t.inputSchemaSummary.isNotBlank()) " (${t.inputSchemaSummary})" else ""}"
            })
          }
          if (c.cachedSnapshotSummary.isNotBlank()) {
            appendLine("  Cached Data: ${c.cachedSnapshotSummary.replace("\n", " | ").take(420)}")
          }
        }
        appendLine("You have explicit user permission to use these connectors cleanly when relevant.")
      }.trim()
    }
  }
}
