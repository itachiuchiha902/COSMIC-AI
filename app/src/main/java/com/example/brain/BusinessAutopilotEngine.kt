package com.example.brain

import android.content.Context
import com.example.ai.OfflineAssistantEngine
import com.example.ai.OnlineWebKnowledgeClient
import com.example.brain.db.AstraBrainRepository
import com.example.brain.db.BusinessLedgerEntryEntity
import com.example.brain.db.BusinessProjectEntity
import com.example.brain.db.PendingApprovalEntity
import com.example.data.model.AgentProfile
import com.example.data.model.GeneratedFileRecord
import com.example.data.model.ProviderConfig
import com.example.data.model.ReasoningLevel
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import java.util.Locale
import org.json.JSONObject

data class BusinessLedgerMetrics(
  val totalRevenue: Double,
  val totalExpenses: Double,
  val netProfit: Double,
  val revenueCount: Int,
  val expenseCount: Int,
  val goalProgressPercent: Int,
  val hasLoggedData: Boolean,
)

/**
 * System 2: AI Business Autopilot Engine
 * Multi-business project planning, live web competitor research, truthful user-logged / connected-source
 * ledger analytics (never fabricating numbers), bottleneck diagnosis, report export, and explicit
 * approval gating before payments, purchases, or irreversible actions.
 */
class BusinessAutopilotEngine(
  private val context: Context,
  private val repository: AstraBrainRepository,
  private val documentEngine: DocumentEngine,
) {

  fun computeLedgerMetrics(
    entries: List<BusinessLedgerEntryEntity>,
    monthlyTarget: Double,
  ): BusinessLedgerMetrics {
    val revEntries = entries.filter { it.entryType == "REVENUE" }
    val expEntries = entries.filter { it.entryType == "EXPENSE" }
    val totalRev = revEntries.sumOf { it.amount }
    val totalExp = expEntries.sumOf { it.amount }
    val net = totalRev - totalExp
    val pct = if (monthlyTarget > 0.0) {
      ((totalRev / monthlyTarget) * 100.0).toInt().coerceIn(0, 999)
    } else 0
    return BusinessLedgerMetrics(
      totalRevenue = totalRev,
      totalExpenses = totalExp,
      netProfit = net,
      revenueCount = revEntries.size,
      expenseCount = expEntries.size,
      goalProgressPercent = pct,
      hasLoggedData = entries.isNotEmpty(),
    )
  }

  suspend fun createBusinessProject(
    name: String,
    industry: String,
    stage: String,
    goalSummary: String,
    monthlyTarget: Double,
    currency: String = "USD",
  ): BusinessProjectEntity {
    val project = BusinessProjectEntity(
      name = name.trim().ifBlank { "New Business Venture" },
      industry = industry.trim().ifBlank { "Digital & Technology" },
      stage = stage.ifBlank { "GROWTH" },
      goalSummary = goalSummary.trim(),
      targetRevenueMonthly = monthlyTarget.coerceAtLeast(0.0),
      currency = currency.trim().ifBlank { "USD" },
    )
    repository.upsertBusinessProject(project)
    repository.remember(
      summary = "Business Autopilot project created: ${project.name} (${project.industry}, Stage: ${project.stage})",
      category = "PROJECT_FACT",
      scope = "PERSONAL",
      tags = listOf("business_autopilot", project.industry.lowercase(Locale.ROOT)),
      importance = 4,
    )
    return project
  }

  suspend fun generateStrategyResearchAndPlans(
    project: BusinessProjectEntity,
    agent: AgentProfile,
    providers: List<ProviderConfig>,
    brain: AstraAiBrain,
  ): BusinessProjectEntity {
    val online = OfflineAssistantEngine.isOnlineActive(context)
    val ledger = repository.listLedgerForBusiness(project.id)
    val metrics = computeLedgerMetrics(ledger, project.targetRevenueMonthly)

    // Real web competitor/market research when online
    val webNotes = if (online) {
      val q = "${project.industry} ${project.name} competitors market strategy trends"
      val bundle = OnlineWebKnowledgeClient.searchWebDeep(q, maxHits = 4, fetchTopPages = false)
      if (bundle.isNotEmpty()) bundle.toReadableSummary(agent.name).take(1200)
      else "No public web hits returned for '$q'."
    } else {
      "Device is currently offline — connect to the internet for live competitor & market research."
    }

    val planPrompt = buildString {
      appendLine("Build an actionable Business Autopilot plan (NO markdown # or * symbols) for:")
      appendLine("Business: ${project.name} | Industry: ${project.industry} | Stage: ${project.stage}")
      appendLine("Goal: ${project.goalSummary.ifBlank { "Sustainable customer growth" }} | Target Monthly Revenue: ${project.currency} ${project.targetRevenueMonthly}")
      if (metrics.hasLoggedData) {
        appendLine("Verified Logged Financials: Revenue=${metrics.totalRevenue}, Expenses=${metrics.totalExpenses}, Net=${metrics.netProfit}")
      } else {
        appendLine("Verified Logged Financials: None recorded yet (do not invent revenue numbers).")
      }
      if (online) appendLine("Market Context:\n$webNotes")
      appendLine("Provide crisp sections titled: Daily Plan, Weekly Plan, Monthly Plan, Marketing Strategy.")
    }

    val aiDraft = runCatching {
      brain.process(
        request = BrainProcessRequest(
          userPrompt = planPrompt,
          agent = agent,
          reasoningLevel = ReasoningLevel.HIGH,
          mode = BrainExecutionMode.CHAT,
          allowWebSearch = online,
        ),
        providers = providers,
      ).replyText
    }.getOrNull().orEmpty()

    val fallbackDaily = "1. Follow up on warm customer leads & support DMs within 30 min.\n2. Publish 1 value-driven post/offer highlighting ${project.name}'s core benefit.\n3. Log daily sales and expenses accurately in the Business Ledger."
    val fallbackWeekly = "1. Audit top 2 acquisition channels and double down on highest-converting CTA.\n2. Ship 1 product/service improvement based on real customer feedback.\n3. Review weekly net cashflow & goal progress (${metrics.goalProgressPercent}% of target)."
    val fallbackMonthly = "1. Validate unit economics & pricing tiers against competitors in ${project.industry}.\n2. Run 1 targeted partnership or referral campaign.\n3. Export monthly Business Autopilot PDF/CSV review."

    val hasRichAi = aiDraft.length > 80 && !aiDraft.contains("zero API needed", ignoreCase = true)
    val bottlenecks = diagnoseBottlenecks(project, metrics)

    val updated = project.copy(
      competitorNotes = webNotes,
      dailyPlan = if (hasRichAi) extractSection(aiDraft, "Daily Plan", fallbackDaily) else fallbackDaily,
      weeklyPlan = if (hasRichAi) extractSection(aiDraft, "Weekly Plan", fallbackWeekly) else fallbackWeekly,
      monthlyPlan = if (hasRichAi) extractSection(aiDraft, "Monthly Plan", fallbackMonthly) else fallbackMonthly,
      marketingStrategy = if (hasRichAi) extractSection(aiDraft, "Marketing Strategy", aiDraft.take(650)) else "Position ${project.name} around clear ROI in ${project.industry}, pair organic content with referral loops, and track real conversion sources.",
      bottlenecksAndSolutions = bottlenecks,
      lastReportSummary = if (hasRichAi) aiDraft.take(900) else "Generated structured Daily/Weekly/Monthly strategy & bottleneck diagnosis for ${project.name}.",
    )
    repository.upsertBusinessProject(updated)
    repository.logAudit("BUSINESS_AUTOPILOT", agent.name, "Updated strategy & plans for ${project.name}")
    return updated
  }

  fun diagnoseBottlenecks(project: BusinessProjectEntity, metrics: BusinessLedgerMetrics): String {
    val lines = mutableListOf<String>()
    if (!metrics.hasLoggedData) {
      lines.add("• Missing Financial Telemetry: No real revenue or expense entries are logged yet. Log transactions or connect Shopify Admin API so cashflow analysis uses verified numbers.")
    } else {
      if (metrics.netProfit < 0.0) {
        lines.add("• Negative Cashflow Alert: Expenses (${metrics.totalExpenses}) exceed Revenue (${metrics.totalRevenue}). Pause low-ROI spend and prioritize high-margin offers.")
      }
      if (project.targetRevenueMonthly > 0.0 && metrics.goalProgressPercent < 40) {
        lines.add("• Goal Pace Gap: At ${metrics.goalProgressPercent}% of ${project.currency} ${project.targetRevenueMonthly} target. Focus on repeat buyers and direct outreach.")
      }
    }
    if (project.goalSummary.isBlank()) {
      lines.add("• Unclear Target Objective: Define a measurable 90-day acquisition/revenue goal for tighter Autopilot prioritization.")
    }
    if (lines.isEmpty()) {
      lines.add("• Healthy Operating Baseline: Net Profit ${project.currency} ${String.format(Locale.US, "%.2f", metrics.netProfit)} (${metrics.goalProgressPercent}% of target). Scale top acquisition channel with controlled budget.")
    }
    return lines.joinToString("\n")
  }

  suspend fun requestSensitiveBusinessAction(
    project: BusinessProjectEntity,
    actionTitle: String,
    actionDetail: String,
    amountNote: String = "",
  ): PendingApprovalEntity {
    val payload = JSONObject().apply {
      put("businessId", project.id)
      put("businessName", project.name)
      put("amountNote", amountNote)
      put("detail", actionDetail)
    }.toString()
    val pending = repository.enqueueApproval(
      PendingApprovalEntity(
        domain = "BUSINESS_AUTOPILOT",
        actionTitle = actionTitle.trim(),
        actionDetail = actionDetail.trim(),
        targetAccountOrEntity = project.name,
        riskReason = "Sensitive or financial business action requires explicit user confirmation before execution.",
        payloadJson = payload,
      ),
    )
    repository.logAudit("APPROVAL_QUEUED", "BusinessAutopilot", "Queued '${pending.actionTitle}' for ${project.name}")
    return pending
  }

  suspend fun executeApprovedAction(approval: PendingApprovalEntity): String {
    if (approval.status != "APPROVED") {
      return "Blocked: Action '${approval.actionTitle}' has not been approved by the user yet."
    }
    repository.logAudit(
      eventType = "BUSINESS_APPROVED_EXEC",
      actorAgent = "BusinessAutopilot",
      summary = "User approved '${approval.actionTitle}' for ${approval.targetAccountOrEntity}",
      success = true,
    )
    return "Confirmed by user: '${approval.actionTitle}' for ${approval.targetAccountOrEntity}. Note: Direct bank/payment gateway transfers are never auto-debited by the app; execute payment securely in your billing portal and log the entry in the Ledger."
  }

  suspend fun exportBusinessReport(
    project: BusinessProjectEntity,
    format: ExportFileFormat = ExportFileFormat.MARKDOWN,
  ): GeneratedFileRecord {
    val entries = repository.listLedgerForBusiness(project.id)
    val metrics = computeLedgerMetrics(entries, project.targetRevenueMonthly)
    val body = buildString {
      appendLine("Business Autopilot Report: ${project.name}")
      appendLine("Industry: ${project.industry} • Stage: ${project.stage}")
      appendLine("Goal: ${project.goalSummary.ifBlank { "Not specified" }}")
      appendLine()
      appendLine("VERIFIED FINANCIAL TELEMETRY (No Fabricated Estimates)")
      if (metrics.hasLoggedData) {
        appendLine("Total Logged Revenue: ${project.currency} ${String.format(Locale.US, "%.2f", metrics.totalRevenue)} (${metrics.revenueCount} entries)")
        appendLine("Total Logged Expenses: ${project.currency} ${String.format(Locale.US, "%.2f", metrics.totalExpenses)} (${metrics.expenseCount} entries)")
        appendLine("Net Profit: ${project.currency} ${String.format(Locale.US, "%.2f", metrics.netProfit)}")
        appendLine("Monthly Target Progress: ${metrics.goalProgressPercent}%")
      } else {
        appendLine("No revenue or expense entries have been logged or synced yet.")
      }
      appendLine()
      appendLine("COMPETITOR & MARKET NOTES")
      appendLine(project.competitorNotes.ifBlank { "Not researched yet." })
      appendLine()
      appendLine("DAILY PLAN")
      appendLine(project.dailyPlan.ifBlank { "Generate plans from Business Autopilot." })
      appendLine()
      appendLine("WEEKLY PLAN")
      appendLine(project.weeklyPlan.ifBlank { "Generate plans from Business Autopilot." })
      appendLine()
      appendLine("MONTHLY PLAN")
      appendLine(project.monthlyPlan.ifBlank { "Generate plans from Business Autopilot." })
      appendLine()
      appendLine("BOTTLENECKS & RECOMMENDED SOLUTIONS")
      appendLine(project.bottlenecksAndSolutions.ifBlank { diagnoseBottlenecks(project, metrics) })
    }
    return documentEngine.saveExport(
      title = "business_report_${project.name}",
      body = body,
      format = format,
      authorLabel = "LEGEND Business Autopilot",
    )
  }

  private fun extractSection(text: String, heading: String, fallback: String): String {
    val idx = text.indexOf(heading, ignoreCase = true)
    if (idx < 0) return fallback
    val after = text.substring(idx + heading.length).trimStart(':', ' ', '\n', '\r', '-')
    val nextHeaders = listOf("Daily Plan", "Weekly Plan", "Monthly Plan", "Marketing Strategy")
      .filter { !it.equals(heading, ignoreCase = true) }
    val endIdx = nextHeaders.mapNotNull { h ->
      val p = after.indexOf(h, ignoreCase = true)
      if (p > 12) p else null
    }.minOrNull() ?: after.length
    return after.substring(0, endIdx).trim().ifBlank { fallback }
  }
}
