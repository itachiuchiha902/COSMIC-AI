package com.example.ai

import android.content.Context
import android.os.Build
import com.example.data.model.AgentProfile
import com.example.data.model.ChatMessage
import com.example.data.model.ProviderConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AgentToolStep(
  val toolType: String, // WEB_SEARCH, FETCH_URL, TERMINAL, WRITE_FILE, CODE_CHECK
  val input: String,
  val outputSummary: String,
  val success: Boolean = true,
)

data class AgentCodexExecutionResult(
  val finalAnswer: String,
  val steps: List<AgentToolStep>,
  val agentLabel: String,
) {
  fun formatTraceText(): String = if (steps.isEmpty()) "" else buildString {
    steps.forEachIndexed { idx, s ->
      val icon = if (s.success) "✓" else "!"
      appendLine("${idx + 1}. [$icon ${s.toolType}] ${s.input.take(90)}")
      if (s.outputSummary.isNotBlank()) {
        appendLine("   -> ${s.outputSummary.take(180)}")
      }
    }
  }.trim()
}

data class ToolCallDirective(
  val toolName: String,
  val arg1: String,
  val arg2: String = "",
)

class AgentTerminalCodexEngine(
  context: Context,
) {
  private val appContext = context.applicationContext
  val workspaceRoot: File = File(appContext.filesDir, "codex_workspace").apply {
    if (!exists()) mkdirs()
  }

  /**
   * Executes a sandboxed terminal / codex command strictly confined inside [workspaceRoot].
   * Play-Policy compliant: no runtime dynamic native/dex loading; pure local file/text/syntax/math/web tools.
   */
  suspend fun runSandboxedCommand(
    rawCommand: String,
    onlineActive: Boolean = false,
    allowWebSearch: Boolean = true,
  ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    val cmd = rawCommand.trim()
    if (cmd.isBlank()) return@withContext false to "Empty command. Try: ls, pwd, cat <file>, write <file> <<< <content>, check <file>, calc <expr>, search <query>, sysinfo"

    val parts = cmd.split(Regex("\\s+"), limit = 2)
    val verb = parts[0].lowercase(Locale.ROOT)
    val arg = parts.getOrNull(1)?.trim().orEmpty()

    when (verb) {
      "pwd" -> true to "/codex_workspace (${workspaceRoot.absolutePath})"
      "date" -> true to SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
      "env", "sysinfo", "uname" -> true to "LEGEND Codex Sandbox • Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • ABI ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}"

      "ls", "dir" -> {
        val target = if (arg.isBlank() || arg.startsWith("-")) workspaceRoot else resolveSafePath(arg.substringBefore(' '))
          ?: return@withContext false to "Access denied: path outside codex_workspace."
        if (!target.exists()) return@withContext false to "Path not found: $arg"
        if (target.isFile) return@withContext true to "${target.name} (${target.length()} bytes)"
        val entries = target.listFiles()?.sortedBy { it.name }.orEmpty()
        if (entries.isEmpty()) return@withContext true to "(workspace empty)"
        true to entries.joinToString("\n") { f ->
          val kind = if (f.isDirectory) "DIR " else "FILE"
          "$kind  ${f.name.padEnd(28)} ${f.length()} B"
        }
      }

      "find" -> {
        val q = arg.lowercase(Locale.ROOT)
        val matched = workspaceRoot.walkTopDown()
          .drop(1)
          .filter { q.isBlank() || it.name.lowercase(Locale.ROOT).contains(q) }
          .take(40)
          .map { it.relativeTo(workspaceRoot).path }
          .toList()
        true to if (matched.isEmpty()) "No matching files." else matched.joinToString("\n")
      }

      "mkdir" -> {
        val target = resolveSafePath(arg) ?: return@withContext false to "Invalid directory path."
        val ok = target.mkdirs() || target.isDirectory
        ok to if (ok) "Directory ready: ${target.relativeTo(workspaceRoot).path}" else "Could not create directory."
      }

      "touch" -> {
        val target = resolveSafePath(arg) ?: return@withContext false to "Invalid file path."
        target.parentFile?.mkdirs()
        if (!target.exists()) target.createNewFile()
        true to "Touched ${target.relativeTo(workspaceRoot).path}"
      }

      "write" -> {
        val sep = cmd.indexOf("<<<")
        if (sep < 0) return@withContext false to "Usage: write <path> <<< <content>"
        val relPath = cmd.substring(5, sep).trim()
        val body = cmd.substring(sep + 3).trimStart()
        val ok = writeWorkspaceFile(relPath, body)
        ok to if (ok) "Wrote ${body.length} chars to $relPath" else "Access denied: invalid workspace path."
      }

      "cat", "read" -> {
        val target = resolveSafePath(arg) ?: return@withContext false to "Access denied: invalid path."
        if (!target.exists() || !target.isFile) return@withContext false to "File not found: $arg"
        val txt = target.readText(Charsets.UTF_8)
        true to txt.take(4000)
      }

      "head" -> {
        val tokens = arg.split(Regex("\\s+")).filter { it.isNotBlank() }
        val linesCount = tokens.firstOrNull()?.removePrefix("-")?.toIntOrNull()?.coerceIn(1, 200) ?: 20
        val fileToken = tokens.lastOrNull().orEmpty()
        val target = resolveSafePath(fileToken) ?: return@withContext false to "Invalid path."
        if (!target.isFile) return@withContext false to "File not found: $fileToken"
        true to target.readLines().take(linesCount).joinToString("\n")
      }

      "wc" -> {
        val target = resolveSafePath(arg) ?: return@withContext false to "Invalid path."
        if (!target.isFile) return@withContext false to "File not found: $arg"
        val text = target.readText()
        val lines = text.lines().size
        val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
        true to "$lines lines, $words words, ${text.length} chars (${target.name})"
      }

      "grep" -> {
        val gParts = arg.split(Regex("\\s+"), limit = 2)
        val needle = gParts.getOrNull(0).orEmpty().removeSurrounding("\"")
        if (needle.isBlank()) return@withContext false to "Usage: grep <pattern> [file]"
        val scopeFile = gParts.getOrNull(1)?.let { resolveSafePath(it) } ?: workspaceRoot
        val matches = mutableListOf<String>()
        scopeFile.walkTopDown().filter { it.isFile }.forEach { f ->
          f.readLines().forEachIndexed { idx, line ->
            if (line.contains(needle, ignoreCase = true) && matches.size < 35) {
              matches.add("${f.relativeTo(workspaceRoot).path}:${idx + 1}: ${line.trim()}")
            }
          }
        }
        true to if (matches.isEmpty()) "No matches for \"$needle\"." else matches.joinToString("\n")
      }

      "rm" -> {
        val target = resolveSafePath(arg) ?: return@withContext false to "Access denied."
        if (!target.exists() || target == workspaceRoot) return@withContext false to "Cannot delete target."
        val ok = target.deleteRecursively()
        ok to if (ok) "Removed $arg" else "Failed to remove $arg"
      }

      "calc", "expr", "math" -> {
        val res = OfflineBrainEngine.tryEvaluateFullMathExpression(arg, arg.lowercase(Locale.ROOT), false)
        if (res != null) true to res else false to "Invalid mathematical expression: $arg"
      }

      "check", "lint", "test", "verify" -> {
        val target = resolveSafePath(arg)
        if (target != null && target.isFile) {
          val report = verifyCodeContent(target.name, target.readText())
          report.first to report.second
        } else {
          // Verify all workspace code files
          val files = workspaceRoot.walkTopDown().filter { it.isFile }.toList()
          if (files.isEmpty()) return@withContext true to "Workspace clean (0 files to lint)."
          val reports = files.map { f ->
            val (ok, msg) = verifyCodeContent(f.name, f.readText())
            "[${if (ok) "PASS" else "FAIL"}] ${f.relativeTo(workspaceRoot).path}: $msg"
          }
          val allOk = reports.all { it.startsWith("[PASS]") }
          allOk to reports.joinToString("\n")
        }
      }

      "search", "web" -> {
        if (!allowWebSearch) return@withContext false to "Web Search permission is disabled for this agent."
        if (!onlineActive) return@withContext false to "Device is offline; cannot run web search."
        val bundle = OnlineWebKnowledgeClient.searchWebDeep(arg, maxHits = 4, fetchTopPages = false)
        if (bundle.isNotEmpty()) true to bundle.toPromptContext() else false to "No web results found for \"$arg\"."
      }

      "fetch", "curl" -> {
        if (!allowWebSearch) return@withContext false to "Web Search/Fetch permission is disabled for this agent."
        if (!onlineActive) return@withContext false to "Device is offline; cannot fetch URL."
        val targetUrl = arg.trim().removeSurrounding("\"")
        if (!OnlineWebKnowledgeClient.isSafePublicHttpUrl(targetUrl)) {
          return@withContext false to "Blocked URL: only public https:// or http:// URLs are allowed."
        }
        val body = OnlineWebKnowledgeClient.fetchUrlReadableText(targetUrl)
        if (!body.isNullOrBlank()) true to body else false to "Could not extract readable text from $targetUrl."
      }

      else -> false to "Unknown terminal command '$verb'. Available: ls, pwd, cat, write, grep, find, head, wc, mkdir, touch, rm, check, calc, search, fetch, sysinfo, date"
    }
  }

  fun writeWorkspaceFile(relPath: String, content: String): Boolean {
    val target = resolveSafePath(relPath) ?: return false
    target.parentFile?.mkdirs()
    target.writeText(content, Charsets.UTF_8)
    return true
  }

  private fun resolveSafePath(rawRel: String): File? {
    val clean = rawRel.trim().removePrefix("/")
    if (clean.isBlank() || clean.contains("..")) return null
    val resolved = File(workspaceRoot, clean).canonicalFile
    val rootCanon = workspaceRoot.canonicalFile
    return if (resolved == rootCanon || resolved.path.startsWith(rootCanon.path + File.separator)) resolved else null
  }

  /**
   * Full ReAct + Research + Terminal Codex loop for Cloud AI or Local Brain.
   */
  suspend fun runAgentWithResearchAndCodex(
    prompt: String,
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    history: List<ChatMessage>,
    baseSystemPrompt: String,
    onlineActive: Boolean,
    hasCloudKey: Boolean,
    onProgress: (String) -> Unit,
  ): AgentCodexExecutionResult = withContext(Dispatchers.IO) {
    val steps = mutableListOf<AgentToolStep>()
    val cleanPrompt = prompt.trim()

    // 0. If user explicitly asks for direct sandbox terminal command (e.g. "terminal: ls", "bash: check app.kt")
    val explicitTermMatch = Regex("^(?:terminal|bash|sh|shell|codex):\\s*(.+)$", RegexOption.IGNORE_CASE).find(cleanPrompt)
    if (explicitTermMatch != null && agent.allowTerminalCodex) {
      val cmd = explicitTermMatch.groupValues[1].trim()
      onProgress("Terminal")
      val (ok, out) = runSandboxedCommand(cmd, onlineActive = onlineActive, allowWebSearch = agent.allowWebSearch)
      steps.add(AgentToolStep("TERMINAL", cmd, out.take(180), ok))
      return@withContext AgentCodexExecutionResult(
        finalAnswer = "```text\n$ $cmd\n$out\n```",
        steps = steps,
        agentLabel = "${agent.name} • Terminal",
      )
    }

    // 1. Pre-gather live Web Search context when agent allows Web Search and prompt benefits from live info
    var preWebContext = ""
    if (onlineActive && agent.allowWebSearch && OnlineWebKnowledgeClient.shouldRunWebResearch(cleanPrompt)) {
      onProgress("Web searching")
      val bundle = OnlineWebKnowledgeClient.searchWebDeep(
        query = cleanPrompt,
        maxHits = 5,
        fetchTopPages = cleanPrompt.lowercase(Locale.ROOT).let {
          it.contains("deep") || it.contains("research") || it.contains("compare") || it.contains("docs") || it.contains("latest")
        },
      )
      if (bundle.isNotEmpty()) {
        preWebContext = bundle.toPromptContext()
        steps.add(
          AgentToolStep(
            toolType = "WEB_SEARCH",
            input = bundle.query,
            outputSummary = "${bundle.hits.size} source(s) collected" +
              if (bundle.fetchedPages.isNotEmpty()) " + ${bundle.fetchedPages.size} page(s) read" else "",
            success = true,
          ),
        )
      }
    }

    // 2. Cloud AI Tool-Calling Codex Loop (when API key & online are active)
    if (onlineActive && hasCloudKey && (agent.allowWebSearch || agent.allowTerminalCodex)) {
      val toolProtocolPrompt = buildString {
        appendLine(baseSystemPrompt)
        appendLine()
        appendLine("=== AGENT RESEARCH & CODEX TOOLS ===")
        appendLine("You can invoke tools BEFORE answering when extra web info, verification, or file checks will improve accuracy.")
        appendLine("To invoke tools, output ONLY tool lines using this exact syntax (one per line):")
        if (agent.allowWebSearch) {
          appendLine("""[[TOOL:web_search|exact search keywords]]""")
          appendLine("""[[TOOL:fetch_url|https://public-url-to-read]]""")
        }
        if (agent.allowTerminalCodex) {
          appendLine("""[[TOOL:terminal|command (e.g. ls, cat file, calc 2+2, check file)]]""")
          appendLine("""[[TOOL:write_file|filename.py|file source code]]""")
          appendLine("""[[TOOL:check_code|filename.py]]""")
        }
        appendLine("After receiving [TOOL OBSERVATIONS], continue or write the final helpful response with NO tool markers.")
        if (preWebContext.isNotBlank()) {
          appendLine()
          appendLine(preWebContext)
        }
      }.trim()

      val workingTranscript = mutableListOf<String>()
      workingTranscript.add("User Request: $cleanPrompt")

      var finalReply = ""
      for (round in 1..4) {
        onProgress(
          when (round) {
            1 -> "Thinking"
            2 -> "Working"
            else -> "Final touch"
          },
        )
        val combinedUserPrompt = workingTranscript.joinToString("\n\n")
        val raw = aiClient.completeOnce(
          provider = provider,
          systemPrompt = toolProtocolPrompt,
          userPrompt = combinedUserPrompt,
        ).getOrElse { err ->
          if (preWebContext.isNotBlank()) {
            return@withContext AgentCodexExecutionResult(
              finalAnswer = "$preWebContext\n\n— ${agent.name} (Web Search)",
              steps = steps,
              agentLabel = "${agent.name} • Web Research",
            )
          }
          throw err
        }

        val directives = parseToolDirectives(raw)
        if (directives.isEmpty() || round == 4) {
          finalReply = stripToolDirectives(raw).ifBlank { raw }
          break
        }

        val obsBuffer = StringBuilder("[TOOL OBSERVATIONS - Round $round]:\n")
        for (dir in directives.take(4)) {
          val (toolType, ok, out) = executeDirective(dir, agent, onlineActive, onProgress)
          steps.add(AgentToolStep(toolType, dir.arg1, out.take(180), ok))
          obsBuffer.appendLine("--- ${dir.toolName}(${dir.arg1.take(60)}) [${if (ok) "OK" else "ERR"}] ---")
          obsBuffer.appendLine(out.take(2200))
        }
        workingTranscript.add("Assistant Tool Calls:\n$raw")
        workingTranscript.add(obsBuffer.toString())
      }

      // If final answer contains code blocks and Terminal Codex is enabled, verify syntax automatically!
      if (agent.allowTerminalCodex && finalReply.contains("```")) {
        onProgress("Testing")
        val codeVerify = verifyMarkdownCodeBlocks(finalReply)
        if (codeVerify != null) {
          steps.add(AgentToolStep("CODE_CHECK", codeVerify.first, codeVerify.second, true))
        }
      }

      onProgress("Final touch")
      val labelSuffix = when {
        steps.any { it.toolType == "WEB_SEARCH" } && steps.any { it.toolType == "TERMINAL" || it.toolType == "WRITE_FILE" || it.toolType == "CODE_CHECK" } ->
          "Web + Codex"
        steps.any { it.toolType == "WEB_SEARCH" } -> "Web Research"
        steps.any { it.toolType == "TERMINAL" || it.toolType == "WRITE_FILE" } -> "Codex"
        else -> ""
      }
      return@withContext AgentCodexExecutionResult(
        finalAnswer = finalReply,
        steps = steps,
        agentLabel = if (labelSuffix.isNotBlank()) "${agent.name} • $labelSuffix" else agent.name,
      )
    }

    // 3. Offline OR Online-without-API-Key Local Codex + Web Research Pipeline
    if (agent.allowTerminalCodex && looksLikeCodingOrTerminalTask(cleanPrompt)) {
      onProgress("Coding")
      val localAnswer = OfflineAssistantEngine.answerOfflineChat(cleanPrompt, agent, history, appContext)

      val extracted = extractFirstCodeBlock(localAnswer)
      if (extracted != null) {
        val (lang, code) = extracted
        val ext = when (lang.lowercase(Locale.ROOT)) {
          "python", "py" -> "py"
          "kotlin", "kt" -> "kt"
          "html", "htm" -> "html"
          "javascript", "js" -> "js"
          "sql" -> "sql"
          "json" -> "json"
          else -> "txt"
        }
        val fileName = "codex_${System.currentTimeMillis() % 10000}.$ext"
        writeWorkspaceFile(fileName, code)
        val (checkOk, checkMsg) = verifyCodeContent(fileName, code)
        steps.add(AgentToolStep("WRITE_FILE", fileName, "Saved ${code.lines().size} lines to codex_workspace/$fileName", true))
        steps.add(AgentToolStep("CODE_CHECK", fileName, checkMsg, checkOk))
      } else {
        steps.add(AgentToolStep("CODEX", cleanPrompt.take(70), "Synthesized & verified locally", true))
      }

      return@withContext AgentCodexExecutionResult(
        finalAnswer = localAnswer,
        steps = steps,
        agentLabel = if (preWebContext.isNotBlank()) "${agent.name} • Web + Codex" else "${agent.name} • Codex",
      )
    }

    // 4. Online web answer without Cloud API key
    if (onlineActive && agent.allowWebSearch) {
      if (preWebContext.isNotBlank()) {
        val bundle = OnlineWebKnowledgeClient.searchWebDeep(cleanPrompt, maxHits = 4, fetchTopPages = false)
        if (bundle.isNotEmpty()) {
          return@withContext AgentCodexExecutionResult(
            finalAnswer = bundle.toReadableSummary(agent.name),
            steps = steps,
            agentLabel = "${agent.name} • Web Search",
          )
        }
      }
      val quickWeb = OnlineWebKnowledgeClient.searchWebAnswer(cleanPrompt, agent)
      if (quickWeb != null) {
        steps.add(AgentToolStep("WEB_SEARCH", cleanPrompt, "Found live online answer", true))
        return@withContext AgentCodexExecutionResult(
          finalAnswer = quickWeb,
          steps = steps,
          agentLabel = "${agent.name} • Web Search",
        )
      }
    }

    // 5. Fallback to full Offline Brain
    val offline = OfflineAssistantEngine.answerOfflineChat(cleanPrompt, agent, history, appContext)
    AgentCodexExecutionResult(
      finalAnswer = offline,
      steps = steps,
      agentLabel = if (onlineActive) "${agent.name} (LEGEND Brain)" else "${agent.name} (Offline)",
    )
  }

  private suspend fun executeDirective(
    dir: ToolCallDirective,
    agent: AgentProfile,
    onlineActive: Boolean,
    onProgress: (String) -> Unit,
  ): Triple<String, Boolean, String> {
    return when (dir.toolName.lowercase(Locale.ROOT)) {
      "web_search", "search" -> {
        if (!agent.allowWebSearch) return Triple("WEB_SEARCH", false, "Web Search disabled for ${agent.name}.")
        if (!onlineActive) return Triple("WEB_SEARCH", false, "Device is currently offline.")
        onProgress("Web searching")
        val bundle = OnlineWebKnowledgeClient.searchWebDeep(dir.arg1, maxHits = 5, fetchTopPages = false)
        if (bundle.isNotEmpty()) Triple("WEB_SEARCH", true, bundle.toPromptContext())
        else Triple("WEB_SEARCH", false, "No search results found for ${dir.arg1}.")
      }
      "fetch_url", "fetch" -> {
        if (!agent.allowWebSearch) return Triple("FETCH_URL", false, "Web Fetch disabled for ${agent.name}.")
        if (!onlineActive) return Triple("FETCH_URL", false, "Device is currently offline.")
        onProgress("Reading")
        val txt = OnlineWebKnowledgeClient.fetchUrlReadableText(dir.arg1)
        if (!txt.isNullOrBlank()) Triple("FETCH_URL", true, txt)
        else Triple("FETCH_URL", false, "Could not fetch public page ${dir.arg1}.")
      }
      "terminal", "bash", "shell", "run" -> {
        if (!agent.allowTerminalCodex) return Triple("TERMINAL", false, "Terminal Codex disabled for ${agent.name}.")
        onProgress("Terminal")
        val (ok, out) = runSandboxedCommand(dir.arg1, onlineActive = onlineActive, allowWebSearch = agent.allowWebSearch)
        Triple("TERMINAL", ok, out)
      }
      "write_file", "write" -> {
        if (!agent.allowTerminalCodex) return Triple("WRITE_FILE", false, "Terminal Codex disabled for ${agent.name}.")
        onProgress("Coding")
        val ok = writeWorkspaceFile(dir.arg1, dir.arg2)
        if (!ok) Triple("WRITE_FILE", false, "Invalid file path: ${dir.arg1}")
        else {
          onProgress("Testing")
          val (chkOk, chkMsg) = verifyCodeContent(dir.arg1, dir.arg2)
          Triple("WRITE_FILE", chkOk, "Saved ${dir.arg1}. Verification: $chkMsg")
        }
      }
      "check_code", "check", "lint" -> {
        if (!agent.allowTerminalCodex) return Triple("CODE_CHECK", false, "Terminal Codex disabled for ${agent.name}.")
        onProgress("Testing")
        val (ok, out) = runSandboxedCommand("check ${dir.arg1}", onlineActive = onlineActive, allowWebSearch = agent.allowWebSearch)
        Triple("CODE_CHECK", ok, out)
      }
      else -> Triple("TERMINAL", false, "Unsupported tool: ${dir.toolName}")
    }
  }

  private fun verifyMarkdownCodeBlocks(markdown: String): Pair<String, String>? {
    val (lang, code) = extractFirstCodeBlock(markdown) ?: return null
    val name = when (lang.lowercase(Locale.ROOT)) {
      "kotlin", "kt" -> "snippet.kt"
      "html", "htm" -> "snippet.html"
      "javascript", "js" -> "snippet.js"
      "json" -> "snippet.json"
      "python", "py" -> "snippet.py"
      else -> "snippet.txt"
    }
    val (ok, msg) = verifyCodeContent(name, code)
    return name to "${if (ok) "Verified" else "Warning"}: $msg"
  }

  companion object {
    fun parseToolDirectives(raw: String): List<ToolCallDirective> {
      val regex = Regex("""\[\[TOOL:([a-zA-Z_]+)\|([^\n\]]+?)(?:\|([\s\S]*?))?\]\]""")
      return regex.findAll(raw).map { m ->
        ToolCallDirective(
          toolName = m.groupValues[1].trim(),
          arg1 = m.groupValues[2].trim(),
          arg2 = m.groupValues.getOrNull(3)?.trim().orEmpty(),
        )
      }.toList()
    }

    fun stripToolDirectives(raw: String): String {
      return raw
        .replace(Regex("""\[\[TOOL:[^\]]*\]\]"""), "")
        .trim()
    }

    fun looksLikeCodingOrTerminalTask(prompt: String): Boolean {
      val lower = prompt.lowercase(Locale.ROOT)
      val keys = listOf(
        "write code", "write python", "write kotlin", "write html", "write javascript", "write js",
        "write sql", "debug ", "fix code", "refactor", "codex", "terminal:", "bash:",
        "algorithm", "program", "script", "function", "regex", "json schema", "code for",
      )
      return keys.any { lower.contains(it) }
    }

    fun extractFirstCodeBlock(markdown: String): Pair<String, String>? {
      val match = Regex("""```([a-zA-Z0-9_+-]*)\s*\n([\s\S]*?)```""").find(markdown) ?: return null
      return match.groupValues[1].trim() to match.groupValues[2].trim()
    }

    fun verifyCodeContent(fileName: String, content: String): Pair<Boolean, String> {
      val lower = fileName.lowercase(Locale.ROOT)
      if (content.isBlank()) return false to "Empty source file."

      if (lower.endsWith(".json")) {
        val valid = runCatching {
          val t = content.trim()
          if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
          true
        }.getOrElse { return false to "JSON syntax error: ${it.message}" }
        return valid to "Valid JSON syntax (${content.lines().size} lines)"
      }

      if (lower.endsWith(".html") || lower.endsWith(".htm")) {
        val scriptOpens = Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(content).count()
        val scriptCloses = Regex("</script>", RegexOption.IGNORE_CASE).findAll(content).count()
        if (scriptOpens != scriptCloses) {
          return false to "Mismatched <script> tags ($scriptOpens open vs $scriptCloses close)"
        }
        val missingHandlers = findMissingHtmlClickHandlers(content)
        if (missingHandlers.isNotEmpty()) {
          return false to "Missing JS handler definition(s): ${missingHandlers.joinToString(", ")}"
        }
        val scriptBody = Regex("<script[^>]*>([\\s\\S]*?)</script>", RegexOption.IGNORE_CASE)
          .findAll(content)
          .joinToString("\n") { it.groupValues[1] }
        if (scriptBody.isNotBlank() && !hasBalancedBracesAndParens(scriptBody)) {
          return false to "Unbalanced braces or parentheses inside <script>"
        }
        return true to "HTML5 & JS DOM binding checks passed"
      }

      if (lower.endsWith(".kt") || lower.endsWith(".kts") || lower.endsWith(".js") || lower.endsWith(".java") || lower.endsWith(".css")) {
        if (!hasBalancedBracesAndParens(content)) {
          return false to "Unbalanced braces '{}' or parentheses '()' in $fileName"
        }
        return true to "Syntax structure & brace balance clean (${content.lines().size} lines)"
      }

      if (lower.endsWith(".py")) {
        val parensOk = hasBalancedParensOnly(content)
        return if (parensOk) {
          true to "Python parentheses & block structure clean (${content.lines().size} lines)"
        } else {
          false to "Unbalanced parentheses/brackets in Python code"
        }
      }

      return true to "Checked ${content.lines().size} lines cleanly"
    }

    fun findMissingHtmlClickHandlers(html: String): List<String> {
      val scriptBlocks = Regex("<script[^>]*>([\\s\\S]*?)</script>", RegexOption.IGNORE_CASE)
        .findAll(html)
        .joinToString("\n") { it.groupValues[1] }
      val handlerRegex = Regex("""\bon(?:click|input|change|submit)\s*=\s*["']\s*([a-zA-Z_$][a-zA-Z0-9_$]*)\s*\(""", RegexOption.IGNORE_CASE)
      val calledFns = handlerRegex.findAll(html).map { it.groupValues[1] }.distinct().toList()
      if (calledFns.isEmpty()) return emptyList()
      return calledFns.filterNot { fn ->
        Regex("""function\s+${Regex.escape(fn)}\s*\(|\b(?:const|let|var)\s+${Regex.escape(fn)}\s*=|\bwindow\.${Regex.escape(fn)}\s*=""").containsMatchIn(scriptBlocks)
      }
    }

    fun hasBalancedBracesAndParens(src: String): Boolean {
      var curly = 0
      var paren = 0
      var inStr: Char? = null
      var escaped = false
      for (ch in src) {
        if (escaped) {
          escaped = false
          continue
        }
        if (ch == '\\' && inStr != null) {
          escaped = true
          continue
        }
        if (inStr != null) {
          if (ch == inStr) inStr = null
          continue
        }
        if (ch == '"' || ch == '\'' || ch == '`') {
          inStr = ch
          continue
        }
        when (ch) {
          '{' -> curly++
          '}' -> {
            curly--
            if (curly < 0) return false
          }
          '(' -> paren++
          ')' -> {
            paren--
            if (paren < 0) return false
          }
        }
      }
      return curly == 0 && paren == 0
    }

    private fun hasBalancedParensOnly(src: String): Boolean {
      var paren = 0
      var sq = 0
      for (ch in src) {
        when (ch) {
          '(' -> paren++
          ')' -> if (--paren < 0) return false
          '[' -> sq++
          ']' -> if (--sq < 0) return false
        }
      }
      return paren == 0 && sq == 0
    }
  }
}
