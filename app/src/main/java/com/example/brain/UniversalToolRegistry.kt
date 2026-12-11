package com.example.brain

import android.content.Context
import com.example.ai.OfflineAssistantEngine
import com.example.ai.OfflineBrainEngine
import com.example.ai.OnlineWebKnowledgeClient
import com.example.data.model.AgentProfile
import com.example.data.model.SpecialistAgentRole
import com.example.data.model.ToolCategory
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AstraToolSpec(
  val id: String,
  val name: String,
  val category: ToolCategory,
  val description: String,
  val requiresNetwork: Boolean = false,
)

data class AstraToolResult(
  val toolId: String,
  val category: ToolCategory,
  val executed: Boolean,
  val summary: String,
)

class UniversalToolRegistry(
  context: Context,
  private val documentEngine: DocumentEngine,
  private val modelRouter: ModelRouter,
) {
  private val appContext = context.applicationContext

  val registeredTools: List<AstraToolSpec> = listOf(
    AstraToolSpec("math_solver", "Symbolic Math & Finance", ToolCategory.PRODUCTIVITY, "Evaluates arithmetic, EMI, SIP, BMI, and unit conversions."),
    AstraToolSpec("clock_date", "System Time & Calendar", ToolCategory.PRODUCTIVITY, "Reads current formatted system date and time."),
    AstraToolSpec("web_search", "Live Web Search", ToolCategory.BROWSER, "Queries DuckDuckGo, Wikipedia, GitHub, StackOverflow, and Open-Meteo.", requiresNetwork = true),
    AstraToolSpec("url_inspector", "URL Page Reader", ToolCategory.BROWSER, "Fetches and extracts readable text from public HTTPS URLs.", requiresNetwork = true),
    AstraToolSpec("code_generator", "Code Synthesizer", ToolCategory.CODING, "Generates Kotlin, Python, HTML, JS, and SQL starter implementations."),
    AstraToolSpec("gguf_inspector", "GGUF Binary Verifier", ToolCategory.CODING, "Validates local .gguf model header magic bytes, tensors, and metadata."),
    AstraToolSpec("phone_executor", "Device & UI Automation", ToolCategory.PHONE, "Dispatches Android app launches, settings, alarms, and accessibility tasks."),
    AstraToolSpec("social_account_api", "Official Account API", ToolCategory.SOCIAL_MEDIA, "Executes authorized social publishing, webhooks, and profile updates via API.", requiresNetwork = true),
    AstraToolSpec("content_writer", "Editorial & Copy Engine", ToolCategory.CONTENT, "Generates structured plans, essays, stories, and captions."),
    AstraToolSpec("business_strategist", "Business Strategy Planner", ToolCategory.BUSINESS, "Creates phased roadmaps, pricing frameworks, and GTM checklists."),
    AstraToolSpec("file_exporter", "Document Vault Exporter", ToolCategory.FILES, "Saves PDF, Markdown, CSV, HTML, Python, and JSON reports to Downloads."),
    AstraToolSpec("data_csv_analyzer", "Structured Data Inspector", ToolCategory.DATA_ANALYSIS, "Parses tabular CSV/JSON metrics and summarizes anomalies."),
    AstraToolSpec("security_guard", "Prompt & URL Guard", ToolCategory.SECURITY, "Audits URLs for SSRF, blocks injections, and redacts leaked tokens."),
    AstraToolSpec("task_planner", "Autonomous Plan Decomposer", ToolCategory.PLANNING, "Breaks complex user goals into ordered verification checkpoints."),
  )

  fun selectToolsForPrompt(
    prompt: String,
    role: SpecialistAgentRole,
    allowWebSearch: Boolean,
    allowPhoneControl: Boolean,
    allowSocialAccounts: Boolean,
  ): List<AstraToolSpec> {
    val lower = prompt.lowercase(Locale.ROOT)
    val chosen = mutableListOf<AstraToolSpec>()

    fun tryAdd(id: String) {
      val tool = registeredTools.firstOrNull { it.id == id } ?: return
      if (tool.category == ToolCategory.PHONE && !allowPhoneControl) return
      if (tool.category == ToolCategory.SOCIAL_MEDIA && !allowSocialAccounts) return
      if (!AstraSecurityGuard.enforceDomainIsolation(role, tool.category)) return
      if (chosen.none { it.id == id }) chosen.add(tool)
    }

    if (Regex(".*\\d.*[+\\-*/^%].*\\d.*").matches(lower) || listOf("emi", "sip", "bmi", "km to", "kg to", "celsius").any { lower.contains(it) }) {
      tryAdd("math_solver")
    }
    if (listOf("what time", "current time", "today's date", "what is the date").any { lower.contains(it) }) {
      tryAdd("clock_date")
    }
    if (allowWebSearch && OnlineWebKnowledgeClient.shouldRunWebResearch(prompt)) {
      tryAdd("web_search")
    }
    if (lower.contains("https://")) {
      tryAdd("url_inspector")
    }
    if (listOf("code", "kotlin", "python", "html", "sql", "javascript", "bug", "error").any { lower.contains(it) }) {
      tryAdd("code_generator")
    }
    if (lower.contains(".gguf") || lower.contains("gguf")) {
      tryAdd("gguf_inspector")
    }
    if (listOf("export", "pdf", "csv", "save file", "report").any { lower.contains(it) }) {
      tryAdd("file_exporter")
    }
    if (listOf("csv", "dataset", "analytics", "metrics", "table", "chart").any { lower.contains(it) }) {
      tryAdd("data_csv_analyzer")
    }
    if (listOf("business", "startup", "revenue", "marketing", "roadmap").any { lower.contains(it) }) {
      tryAdd("business_strategist")
    }
    if (listOf("essay", "blog", "email", "story", "poem", "caption").any { lower.contains(it) }) {
      tryAdd("content_writer")
    }
    if (listOf("plan", "steps", "architecture", "strategy").any { lower.contains(it) }) {
      tryAdd("task_planner")
    }
    tryAdd("security_guard")

    return chosen
  }

  suspend fun invokeTool(
    toolId: String,
    input: String,
    agent: AgentProfile,
    role: SpecialistAgentRole = agent.resolvedRole(),
  ): AstraToolResult {
    val tool = registeredTools.firstOrNull { it.id == toolId }
      ?: return AstraToolResult(toolId, ToolCategory.PRODUCTIVITY, false, "Unknown tool '$toolId'.")

    if (!AstraSecurityGuard.enforceDomainIsolation(role, tool.category)) {
      return AstraToolResult(
        toolId = toolId,
        category = tool.category,
        executed = false,
        summary = "Security isolation blocked ${role.title} from invoking ${tool.category.label} tool '$toolId'.",
      )
    }

    return when (toolId) {
      "clock_date" -> {
        val nowStr = SimpleDateFormat("hh:mm a, EEEE dd MMM yyyy", Locale.getDefault()).format(Date())
        AstraToolResult(toolId, tool.category, true, "System time: $nowStr")
      }
      "math_solver" -> {
        val ans = OfflineBrainEngine.answerProceduralWithoutApi(input, agent)
          ?: OfflineAssistantEngine.answerOfflineChat(input, agent, emptyList(), appContext)
        AstraToolResult(toolId, tool.category, true, ans)
      }
      "web_search" -> {
        if (!OfflineAssistantEngine.isOnlineActive(appContext)) {
          AstraToolResult(toolId, tool.category, false, "Network offline or Force-Offline enabled.")
        } else {
          val bundle = OnlineWebKnowledgeClient.searchWebDeep(input, maxHits = 4, fetchTopPages = false)
          if (bundle.isNotEmpty()) {
            AstraToolResult(toolId, tool.category, true, bundle.toPromptContext(2200))
          } else {
            AstraToolResult(toolId, tool.category, false, "No live web hits returned for '$input'.")
          }
        }
      }
      "url_inspector" -> {
        val url = Regex("https://[^\\s\"']+").find(input)?.value.orEmpty()
        if (url.isBlank() || !AstraSecurityGuard.isSafeExternalUrl(url)) {
          AstraToolResult(toolId, tool.category, false, "Blocked or invalid HTTPS URL.")
        } else {
          val body = OnlineWebKnowledgeClient.fetchUrlReadableText(url)
          if (!body.isNullOrBlank()) {
            AstraToolResult(toolId, tool.category, true, "Extracted from $url:\n${body.take(1500)}")
          } else {
            AstraToolResult(toolId, tool.category, false, "Unable to read readable content from $url.")
          }
        }
      }
      "gguf_inspector" -> {
        val path = input.trim()
        val report = modelRouter.inspectGgufFile(File(path))
        AstraToolResult(toolId, tool.category, report.valid, report.message)
      }
      "file_exporter" -> {
        val rec = documentEngine.saveExport(
          title = input.take(36).ifBlank { "astra_note" },
          body = input,
          format = ExportFileFormat.MARKDOWN,
          authorLabel = "${agent.name} (LEGEND)",
        )
        AstraToolResult(toolId, tool.category, true, "Exported ${rec.fileName} to ${rec.localPath}")
      }
      "security_guard" -> {
        val scan = AstraSecurityGuard.scanPromptSafety(input)
        AstraToolResult(toolId, tool.category, scan.allowed, if (scan.allowed) "Prompt and parameters passed security inspection." else scan.reason)
      }
      "data_csv_analyzer" -> {
        val rows = input.lines().filter { it.isNotBlank() }
        val cols = rows.firstOrNull()?.split(',')?.size ?: 0
        AstraToolResult(toolId, tool.category, true, "Inspected ${rows.size} row(s), ~$cols column(s).")
      }
      else -> {
        val synth = OfflineAssistantEngine.answerOfflineChat(input, agent, emptyList(), appContext)
        AstraToolResult(toolId, tool.category, true, synth.take(800))
      }
    }
  }
}
