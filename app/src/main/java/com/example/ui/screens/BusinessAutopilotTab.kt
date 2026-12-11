package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BusinessAutopilotTab(viewModel: CosmicViewModel) {
  val tokens = LocalCosmicTheme.current
  val businesses by viewModel.businessProjects.collectAsStateWithLifecycle()
  val selectedId by viewModel.selectedBusinessId.collectAsStateWithLifecycle()
  val allLedger by viewModel.businessLedger.collectAsStateWithLifecycle()
  val busy by viewModel.businessBusy.collectAsStateWithLifecycle()
  val approvals by viewModel.pendingApprovals.collectAsStateWithLifecycle()

  val activeBusiness = remember(businesses, selectedId) {
    businesses.firstOrNull { it.id == selectedId } ?: businesses.firstOrNull()
  }
  val activeLedger = remember(allLedger, activeBusiness) {
    if (activeBusiness == null) emptyList() else allLedger.filter { it.businessId == activeBusiness.id }
  }
  val metrics = remember(activeLedger, activeBusiness) {
    viewModel.astraBrain.businessEngine.computeLedgerMetrics(
      activeLedger,
      activeBusiness?.targetRevenueMonthly ?: 0.0,
    )
  }
  val bizApprovals = remember(approvals) {
    approvals.filter { it.domain == "BUSINESS_AUTOPILOT" && it.status == "PENDING" }
  }

  var bizName by remember { mutableStateOf("") }
  var bizIndustry by remember { mutableStateOf("") }
  var bizGoal by remember { mutableStateOf("") }
  var bizTarget by remember { mutableStateOf("5000") }
  var bizStage by remember { mutableStateOf("GROWTH") }

  var ledgerType by remember { mutableStateOf("REVENUE") }
  var ledgerAmount by remember { mutableStateOf("") }
  var ledgerNote by remember { mutableStateOf("") }

  var approvalActionTitle by remember { mutableStateOf("") }
  var approvalActionDetail by remember { mutableStateOf("") }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .navigationBarsPadding(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Multi-Business Workspace Creator & Switcher
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.BusinessCenter, contentDescription = null, tint = tokens.primary)
            Text("AI Business Autopilot (${businesses.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          if (businesses.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              businesses.forEach { b ->
                FilterChip(
                  selected = b.id == activeBusiness?.id,
                  onClick = { viewModel.selectBusinessProject(b.id) },
                  label = { Text("${b.name} (${b.stage})") },
                )
              }
            }
          }
          OutlinedTextField(
            value = bizName,
            onValueChange = { bizName = it },
            label = { Text("Business / Venture Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("biz_name_input"),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = bizIndustry,
              onValueChange = { bizIndustry = it },
              label = { Text("Industry / Niche") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = bizTarget,
              onValueChange = { bizTarget = it },
              label = { Text("Monthly Goal") },
              singleLine = true,
              modifier = Modifier.weight(0.75f),
            )
          }
          OutlinedTextField(
            value = bizGoal,
            onValueChange = { bizGoal = it },
            label = { Text("90-Day Objective") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("IDEA", "MVP", "GROWTH", "SCALE").forEach { st ->
              FilterChip(selected = bizStage == st, onClick = { bizStage = st }, label = { Text(st) })
            }
          }
          Button(
            onClick = {
              viewModel.createBusinessProject(
                name = bizName,
                industry = bizIndustry,
                stage = bizStage,
                goalSummary = bizGoal,
                monthlyTarget = bizTarget.toDoubleOrNull() ?: 0.0,
              )
              bizName = ""
              bizIndustry = ""
              bizGoal = ""
            },
            enabled = bizName.isNotBlank(),
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("biz_create_btn"),
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Create Business Project")
          }
        }
      }
    }

    if (activeBusiness != null) {
      // 2. Verified Financial Ledger (Zero Fabrication Guarantee)
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Assessment, contentDescription = null, tint = tokens.tertiary)
              Text("Verified Financial Ledger • ${activeBusiness.name}", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }
            if (metrics.hasLoggedData) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BizMetricPill("Revenue", "${activeBusiness.currency} ${String.format(Locale.US, "%.0f", metrics.totalRevenue)}", Modifier.weight(1f))
                BizMetricPill("Expenses", "${activeBusiness.currency} ${String.format(Locale.US, "%.0f", metrics.totalExpenses)}", Modifier.weight(1f))
                BizMetricPill("Net", "${activeBusiness.currency} ${String.format(Locale.US, "%.0f", metrics.netProfit)}", Modifier.weight(1f))
                BizMetricPill("Goal", "${metrics.goalProgressPercent}%", Modifier.weight(0.8f))
              }
            } else {
              Text(
                "No verified revenue or expense entries logged yet. Log transactions below to calculate real cashflow & goal progress.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.icon,
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(selected = ledgerType == "REVENUE", onClick = { ledgerType = "REVENUE" }, label = { Text("+ Revenue") })
              FilterChip(selected = ledgerType == "EXPENSE", onClick = { ledgerType = "EXPENSE" }, label = { Text("- Expense") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = ledgerAmount,
                onValueChange = { ledgerAmount = it },
                label = { Text("Amount") },
                singleLine = true,
                modifier = Modifier.weight(0.75f).testTag("biz_ledger_amount"),
              )
              OutlinedTextField(
                value = ledgerNote,
                onValueChange = { ledgerNote = it },
                label = { Text("Note / Source") },
                singleLine = true,
                modifier = Modifier.weight(1.25f),
              )
              Button(
                onClick = {
                  val amt = ledgerAmount.toDoubleOrNull() ?: 0.0
                  if (amt > 0.0) {
                    viewModel.logBusinessEntry(activeBusiness.id, ledgerType, amt, activeBusiness.currency, ledgerNote)
                    ledgerAmount = ""
                    ledgerNote = ""
                  }
                },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("biz_ledger_add_btn"),
              ) { Text("Log") }
            }
          }
        }
      }

      // 3. Strategy, Competitor Research, D/W/M Plans & Export
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
              Text("Strategy, Market & D/W/M Plans", style = MaterialTheme.typography.titleMedium, color = tokens.text)
              OutlinedButton(onClick = { viewModel.exportBusinessReport(activeBusiness.id, ExportFileFormat.PDF) }) {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Export PDF")
              }
            }
            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Button(
              onClick = { viewModel.runBusinessPlanAndResearch(activeBusiness.id) },
              enabled = !busy,
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("biz_generate_plan_btn"),
            ) {
              Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("Run Competitor Research & Update Plans")
            }

            if (activeBusiness.competitorNotes.isNotBlank()) {
              Text("Market & Competitor Findings", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
              Text(activeBusiness.competitorNotes, style = MaterialTheme.typography.bodySmall, color = tokens.text)
            }
            if (activeBusiness.bottlenecksAndSolutions.isNotBlank()) {
              Text("Diagnosed Bottlenecks & Solutions", style = MaterialTheme.typography.labelLarge, color = tokens.tertiary)
              Text(activeBusiness.bottlenecksAndSolutions, style = MaterialTheme.typography.bodySmall, color = tokens.text)
            }
            if (activeBusiness.dailyPlan.isNotBlank()) {
              HorizontalDivider(color = tokens.border)
              Text("Daily Plan", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
              Text(activeBusiness.dailyPlan, style = MaterialTheme.typography.bodySmall, color = tokens.text)
              Text("Weekly Plan", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
              Text(activeBusiness.weeklyPlan, style = MaterialTheme.typography.bodySmall, color = tokens.text)
              Text("Monthly Plan", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
              Text(activeBusiness.monthlyPlan, style = MaterialTheme.typography.bodySmall, color = tokens.text)
            }
          }
        }
      }

      // 4. Sensitive Action Confirmation Queue
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Warning, contentDescription = null, tint = tokens.quaternary)
              Text("Sensitive Action Approval Gate (${bizApprovals.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }
            Text(
              "Payments, purchases, and irreversible external business actions strictly require your approval before proceeding.",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = approvalActionTitle,
                onValueChange = { approvalActionTitle = it },
                label = { Text("Action Title (e.g. Launch Ad Budget)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedButton(
                onClick = {
                  viewModel.requestSensitiveBusinessAction(
                    activeBusiness.id,
                    approvalActionTitle,
                    approvalActionDetail.ifBlank { approvalActionTitle },
                  )
                  approvalActionTitle = ""
                  approvalActionDetail = ""
                },
                enabled = approvalActionTitle.isNotBlank(),
              ) { Text("Queue") }
            }
          }
        }
      }

      items(bizApprovals, key = { it.id }) { appr ->
        Surface(
          color = tokens.surface,
          shape = RoundedCornerShape(14.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, tokens.quaternary.copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(appr.actionTitle, style = MaterialTheme.typography.titleSmall, color = tokens.text)
              Text(appr.riskReason, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
            }
            IconButton(onClick = { viewModel.approvePendingAction(appr.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(Icons.Default.Check, contentDescription = "Approve action", tint = tokens.tertiary)
            }
            IconButton(onClick = { viewModel.rejectPendingAction(appr.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
              Icon(Icons.Default.Close, contentDescription = "Reject action", tint = tokens.quaternary)
            }
          }
        }
      }

      items(activeLedger.take(10), key = { it.id }) { entry ->
        Surface(
          color = tokens.surface,
          shape = RoundedCornerShape(12.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
              Text("${entry.entryType}: ${entry.currency} ${entry.amount}", style = MaterialTheme.typography.titleSmall, color = if (entry.entryType == "REVENUE") tokens.tertiary else tokens.quaternary)
              if (entry.note.isNotBlank()) {
                Text(entry.note, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
              }
            }
            IconButton(onClick = { viewModel.deleteBusinessLedgerEntry(entry.id) }) {
              Icon(Icons.Default.Delete, contentDescription = "Delete ledger entry", tint = tokens.icon)
            }
          }
        }
      }
    }

    item { Spacer(Modifier.height(16.dp)) }
  }
}

@Composable
private fun BizMetricPill(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  Surface(
    color = tokens.background,
    shape = RoundedCornerShape(10.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(value, style = MaterialTheme.typography.titleSmall, color = tokens.primary, fontWeight = FontWeight.Bold)
      Text(label, style = MaterialTheme.typography.labelSmall, color = tokens.icon)
    }
  }
}
