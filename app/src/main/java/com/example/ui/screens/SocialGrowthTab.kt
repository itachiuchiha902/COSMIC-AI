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
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.WorkspaceDrawerDest
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SocialGrowthTab(viewModel: CosmicViewModel) {
  val tokens = LocalCosmicTheme.current
  val accounts by viewModel.socialAccounts.collectAsStateWithLifecycle()
  val audits by viewModel.socialAudits.collectAsStateWithLifecycle()
  val trendsSummary by viewModel.socialTrendsSummary.collectAsStateWithLifecycle()
  val calendarItems by viewModel.socialCalendar.collectAsStateWithLifecycle()
  val approvals by viewModel.pendingApprovals.collectAsStateWithLifecycle()
  val busy by viewModel.socialGrowthBusy.collectAsStateWithLifecycle()

  val socialApprovals = remember(approvals) {
    approvals.filter { it.domain == "SOCIAL_GROWTH" && it.status == "PENDING" }
  }

  var nicheDraft by remember { mutableStateOf("") }
  var selectedAccountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id.orEmpty()) }
  var topicDraft by remember { mutableStateOf("") }
  var formatDraft by remember { mutableStateOf("POST") }
  var mediaUrlDraft by remember { mutableStateOf("") }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .navigationBarsPadding(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Official APIs Guarantee & Account Analyzer
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = tokens.primary)
            Text("Social Growth Agent (Official APIs Only)", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          Text(
            "All publishing, audits, webhooks, and metrics use official OAuth 2.0 & platform REST APIs — never phone screen automation. Every external publish requires explicit approval.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
              onClick = { viewModel.analyzeConnectedSocialAccounts() },
              enabled = !busy,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("social_audit_btn"),
            ) {
              Icon(Icons.Default.Analytics, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Audit (${accounts.size})")
            }
            OutlinedButton(
              onClick = { viewModel.exportSocialGrowthReport(ExportFileFormat.PDF) },
              enabled = !busy,
              modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Export Report")
            }
          }
          if (accounts.isEmpty()) {
            OutlinedButton(
              onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.SOCIAL_ACCOUNTS) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Connect OAuth / API Accounts in Accounts & Pages")
            }
          }
        }
      }
    }

    // Account Audits & Limitation Notices
    items(audits, key = { it.accountId }) { audit ->
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("${audit.displayTitle} (${audit.platform.displayName})", style = MaterialTheme.typography.titleSmall, color = tokens.text)
          Text("Followers: ${audit.followersText} • Success Logs: ${audit.recentSuccessActions} • Failed: ${audit.recentFailedActions}", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
          Text("Cadence: ${audit.recommendedCadence}", style = MaterialTheme.typography.bodySmall, color = tokens.text)
          if (audit.apiLimitationsAndWorkarounds.isNotEmpty()) {
            Surface(color = tokens.background, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Official API Limitations & Workarounds", style = MaterialTheme.typography.labelSmall, color = tokens.quaternary)
                audit.apiLimitationsAndWorkarounds.forEach { lim ->
                  Text("• $lim", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                }
              }
            }
          }
        }
      }
    }

    // 2. Live Trend Research
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.TrendingUp, contentDescription = null, tint = tokens.tertiary)
            Text("Niche & Trend Research", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
              value = nicheDraft,
              onValueChange = { nicheDraft = it },
              label = { Text("Niche / Topic (e.g. AI productivity)") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            Button(
              onClick = { viewModel.researchSocialTrends(nicheDraft) },
              enabled = !busy,
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) { Text("Research") }
          }
          if (trendsSummary.isNotBlank()) {
            Text(trendsSummary, style = MaterialTheme.typography.bodySmall, color = tokens.text)
          }
        }
      }
    }

    // 3. Content & Calendar Generator
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = tokens.secondary)
            Text("Content & Calendar Planner (${calendarItems.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          if (accounts.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              accounts.forEach { acc ->
                FilterChip(
                  selected = acc.id == selectedAccountId,
                  onClick = { selectedAccountId = acc.id },
                  label = { Text(acc.displayTitle()) },
                )
              }
            }
          }
          OutlinedTextField(
            value = topicDraft,
            onValueChange = { topicDraft = it },
            label = { Text("Content Topic / Campaign Idea") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("social_topic_input"),
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("POST", "REEL", "SHORT", "CAROUSEL", "THREAD", "BLOG").forEach { fmt ->
              FilterChip(selected = formatDraft == fmt, onClick = { formatDraft = fmt }, label = { Text(fmt) })
            }
          }
          OutlinedTextField(
            value = mediaUrlDraft,
            onValueChange = { mediaUrlDraft = it },
            label = { Text("Optional Public HTTPS Media URL (for IG/Pinterest)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Button(
            onClick = {
              viewModel.generateSocialCalendarPost(selectedAccountId, topicDraft, formatDraft)
              topicDraft = ""
            },
            enabled = !busy && topicDraft.isNotBlank(),
            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("social_generate_btn"),
          ) {
            Text("Generate Hook, Caption, Hashtags & Script")
          }
        }
      }
    }

    // Pending Social Publish Approvals
    items(socialApprovals, key = { it.id }) { appr ->
      Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, tokens.quaternary.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Awaiting Approval: ${appr.actionTitle}", style = MaterialTheme.typography.titleSmall, color = tokens.text)
            Text(appr.riskReason, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
          }
          IconButton(onClick = { viewModel.approvePendingAction(appr.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Default.Check, contentDescription = "Approve publish", tint = tokens.tertiary)
          }
          IconButton(onClick = { viewModel.rejectPendingAction(appr.id) }, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Default.Close, contentDescription = "Reject publish", tint = tokens.quaternary)
          }
        }
      }
    }

    // Drafted Calendar Cards
    items(calendarItems, key = { it.id }) { item ->
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("${item.platformName} • ${item.contentFormat} • ${item.scheduledDateIso}", style = MaterialTheme.typography.labelMedium, color = tokens.primary)
            IconButton(onClick = { viewModel.deleteSocialCalendarItem(item.id) }) {
              Icon(Icons.Default.Delete, contentDescription = "Delete draft", tint = tokens.quaternary)
            }
          }
          Text(item.title, style = MaterialTheme.typography.titleSmall, color = tokens.text)
          Text(item.captionDraft, style = MaterialTheme.typography.bodySmall, color = tokens.text)
          Text(item.hashtagsCsv, style = MaterialTheme.typography.labelSmall, color = tokens.tertiary)
          OutlinedButton(
            onClick = { viewModel.requestPublishCalendarApproval(item, mediaUrlDraft) },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Request User Approval to Publish via API")
          }
        }
      }
    }

    item { Spacer(Modifier.height(16.dp)) }
  }
}
