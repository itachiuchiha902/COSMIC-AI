package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Webhook
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.connectors.PlatformCapabilityRegistry
import com.example.data.model.AccountJobStatus
import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialAuthMethod
import com.example.data.model.SocialPlatformType
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SocialAccountsScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val accounts by viewModel.socialAccounts.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val jobs by viewModel.accountJobs.collectAsStateWithLifecycle()
  val webhooks by viewModel.webhookEvents.collectAsStateWithLifecycle()
  val cloudRelay by viewModel.cloudRelayConfig.collectAsStateWithLifecycle()
  val busy by viewModel.accountBusy.collectAsStateWithLifecycle()

  var dialogPresetAccount by remember { mutableStateOf<SocialAccountProfile?>(null) }
  var publishDialogAccount by remember { mutableStateOf<SocialAccountProfile?>(null) }
  var editBioAccount by remember { mutableStateOf<SocialAccountProfile?>(null) }
  var webhookAccount by remember { mutableStateOf<SocialAccountProfile?>(null) }
  var showCloudRelayDialog by remember { mutableStateOf(false) }
  var showJobsDialog by remember { mutableStateOf(false) }

  val pendingJobsCount = jobs.count {
    val st = it.resolvedStatus()
    st == AccountJobStatus.PENDING || st == AccountJobStatus.RETRYING || st == AccountJobStatus.CLOUD_DELEGATED
  }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer, modifier = Modifier.testTag("accounts_menu_button")) {
            Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text)
          }
        },
        title = {
          Column {
            Text("Accounts & Pages", color = tokens.text, fontWeight = FontWeight.SemiBold)
            Text(
              text = "${accounts.count { it.connected && it.enabled }} verified API accounts • $pendingJobsCount queued",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          if (busy) {
            CircularProgressIndicator(
              modifier = Modifier.padding(end = 8.dp).size(18.dp),
              color = tokens.primary,
              strokeWidth = 2.dp,
            )
          }
          TextButton(
            onClick = { viewModel.openBrainHubTab(3) },
            modifier = Modifier.testTag("accounts_open_growth_btn"),
          ) {
            Text("Growth", maxLines = 1)
          }
          IconButton(
            onClick = { showCloudRelayDialog = true },
            modifier = Modifier.testTag("open_cloud_relay_btn"),
          ) {
            Icon(
              if (cloudRelay.enabled) Icons.Default.CloudDone else Icons.Default.CloudQueue,
              contentDescription = "24/7 Cloud Worker Settings",
              tint = if (cloudRelay.enabled) tokens.tertiary else tokens.icon,
            )
          }
          IconButton(
            onClick = { dialogPresetAccount = SocialAccountProfile() },
            modifier = Modifier.testTag("add_social_account_btn"),
          ) {
            Icon(Icons.Default.Add, contentDescription = "Connect Account", tint = tokens.primary)
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Universal API & 24/7 Cloud Automation Banner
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
              Text(
                "Universal AI Account & Cloud API Hub",
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              "All connected social accounts, messaging channels, websites, and stores execute exclusively via official OAuth 2.0, encrypted REST tokens, and signed webhooks — zero phone screen automation or app launching.",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = tokens.background,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = cloudRelay.lastHeartbeatStatus,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (cloudRelay.enabled) tokens.tertiary else tokens.text,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OutlinedButton(onClick = { showCloudRelayDialog = true }) {
                    Icon(Icons.Default.CloudQueue, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("24/7 Cloud Worker")
                  }
                  OutlinedButton(onClick = { showJobsDialog = true }, modifier = Modifier.testTag("view_jobs_btn")) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Jobs (${jobs.size})")
                  }
                  if (pendingJobsCount > 0) {
                    Button(
                      onClick = { viewModel.runPendingAccountJobsNow() },
                      enabled = !busy,
                      colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
                    ) {
                      Text("Run Due Now")
                    }
                  }
                }
              }
            }

            Text("Connect Official Platform API", style = MaterialTheme.typography.labelMedium, color = tokens.text)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(SocialPlatformType.entries) { plat ->
                val caps = PlatformCapabilityRegistry.getCapabilities(plat)
                FilterChip(
                  selected = false,
                  onClick = {
                    dialogPresetAccount = SocialAccountProfile(
                      platform = plat.name,
                      authMethod = if (caps.supportsOAuthPkce) SocialAuthMethod.OAUTH2_PKCE.name else SocialAuthMethod.OFFICIAL_API_TOKEN.name,
                      apiBaseUrl = plat.apiBaseUrl,
                      webUrl = plat.apiBaseUrl,
                      oauthScopes = plat.defaultScopes,
                      assignedAgentId = viewModel.activeAgent().id,
                    )
                  },
                  label = { Text("+ ${plat.displayName}") },
                  modifier = Modifier.testTag("quick_connect_${plat.name.lowercase()}"),
                )
              }
            }
          }
        }
      }

      if (accounts.isEmpty()) {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = tokens.surface),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(Icons.Default.Key, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(36.dp))
              Text("No Official API Accounts Connected", style = MaterialTheme.typography.titleMedium, color = tokens.text)
              Text(
                "Tap Instagram, Facebook Page, YouTube, X, WordPress, Shopify, Telegram Bot, or WhatsApp Business above to authorize OAuth 2.0 / API credentials and inspect platform capabilities.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.icon,
              )
              Button(
                onClick = { dialogPresetAccount = SocialAccountProfile() },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
                modifier = Modifier.testTag("empty_connect_account_btn"),
              ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Connect via OAuth / API")
              }
            }
          }
        }
      }

      items(accounts, key = { it.id }) { acc ->
        val plat = acc.resolvedPlatform()
        val caps = PlatformCapabilityRegistry.getCapabilities(plat)
        val assignedAgent = agents.firstOrNull { it.id == acc.assignedAgentId }
        val hasTok = viewModel.hasSavedAccountToken(acc.id)
        val accWebhooksCount = webhooks.count { it.accountId == acc.id }

        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(
              1.dp,
              if (acc.connected && acc.enabled) tokens.primary.copy(alpha = 0.6f) else tokens.border,
              RoundedCornerShape(18.dp),
            )
            .testTag("social_account_card_${acc.id}"),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier = Modifier
                  .size(42.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(tokens.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(Icons.Default.AccountCircle, contentDescription = null, tint = tokens.primary)
              }
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    acc.displayTitle(),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.text,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (acc.oauthVerified && hasTok) tokens.tertiary.copy(alpha = 0.16f) else tokens.background,
                  ) {
                    Text(
                      if (acc.oauthVerified && hasTok) "API Verified" else if (acc.connected) "Saved" else "Setup Needed",
                      style = MaterialTheme.typography.labelSmall,
                      color = if (acc.oauthVerified && hasTok) tokens.tertiary else tokens.icon,
                      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                  }
                }
                Text(
                  text = buildString {
                    append(acc.accountHandle.ifBlank { acc.externalAccountId.ifBlank { plat.displayName } })
                    if (acc.followersCount >= 0L) append(" • ${acc.followersCount} followers")
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.icon,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Switch(
                checked = acc.enabled,
                onCheckedChange = { viewModel.toggleSocialAccountFlag(acc.id, "enabled") },
                modifier = Modifier.testTag("account_enable_switch_${acc.id}"),
              )
            }

            // Encrypted Token & Status Bar
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = tokens.background,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  Icons.Default.Lock,
                  contentDescription = null,
                  tint = if (hasTok) tokens.tertiary else tokens.icon,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  acc.statusMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.text,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = { viewModel.refreshAccountProfileFromApi(acc.id) },
                  enabled = !busy,
                  modifier = Modifier.size(36.dp).testTag("refresh_account_btn_${acc.id}"),
                ) {
                  Icon(Icons.Default.Refresh, contentDescription = "Verify & Refresh Profile", tint = tokens.primary, modifier = Modifier.size(18.dp))
                }
              }
            }

            // Platform Official Capability Registry Badges
            Text("Verified Official API Capabilities", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              caps.supportedLabels().forEach { capLabel ->
                Surface(shape = RoundedCornerShape(8.dp), color = tokens.background) {
                  Text(
                    capLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.text,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }

            // Managing Agent Selector
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Default.SmartToy, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(16.dp))
              Text(
                "Managed by: ${assignedAgent?.name ?: "All Agents"}",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.text,
              )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FilterChip(
                selected = acc.assignedAgentId.isBlank(),
                onClick = { viewModel.assignSocialAccountAgent(acc.id, "") },
                label = { Text("All Agents", style = MaterialTheme.typography.labelSmall) },
              )
              agents.forEach { ag ->
                FilterChip(
                  selected = acc.assignedAgentId == ag.id,
                  onClick = { viewModel.assignSocialAccountAgent(acc.id, ag.id) },
                  label = { Text(ag.name, style = MaterialTheme.typography.labelSmall) },
                )
              }
            }

            // Granular API Permissions
            Text("Authorized Account Permissions", style = MaterialTheme.typography.labelMedium, color = tokens.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              FilterChip(
                selected = acc.allowCreatePosts,
                onClick = { viewModel.toggleSocialAccountFlag(acc.id, "allowCreatePosts") },
                label = { Text("Publish Content", style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = tokens.primary.copy(alpha = 0.18f)),
                modifier = Modifier.testTag("cap_posts_${acc.id}"),
              )
              FilterChip(
                selected = acc.allowSchedulePosts,
                onClick = { viewModel.toggleSocialAccountFlag(acc.id, "allowSchedulePosts") },
                label = { Text("Schedule", style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = tokens.primary.copy(alpha = 0.18f)),
              )
              FilterChip(
                selected = acc.allowChatDm,
                onClick = { viewModel.toggleSocialAccountFlag(acc.id, "allowChatDm") },
                label = { Text("Messaging API", style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = tokens.primary.copy(alpha = 0.18f)),
                modifier = Modifier.testTag("cap_chat_${acc.id}"),
              )
              FilterChip(
                selected = acc.autoReplyActive && acc.allowAutoReply,
                onClick = { viewModel.toggleSocialAccountFlag(acc.id, "autoReplyActive") },
                label = { Text("AI Webhook Reply", style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = tokens.tertiary.copy(alpha = 0.22f)),
                modifier = Modifier.testTag("cap_autoreply_${acc.id}"),
              )
              if (caps.canUpdateProfile) {
                FilterChip(
                  selected = acc.allowProfileManage,
                  onClick = { viewModel.toggleSocialAccountFlag(acc.id, "allowProfileManage") },
                  label = { Text("Profile Edit", style = MaterialTheme.typography.labelSmall) },
                  colors = FilterChipDefaults.filterChipColors(selectedContainerColor = tokens.primary.copy(alpha = 0.18f)),
                )
              }
            }

            // Recent Audit Logs
            if (acc.recentLogs.isNotEmpty()) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = tokens.background,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text("API Audit History", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
                  acc.recentLogs.take(3).forEach { log ->
                    val statusTag = if (log.httpStatus > 0) " • HTTP ${log.httpStatus}" else ""
                    val extTag = if (log.externalId.isNotBlank()) " • ID ${log.externalId.take(12)}" else ""
                    Text(
                      "• [${log.actionType}$statusTag$extTag] ${log.summary}",
                      style = MaterialTheme.typography.bodySmall,
                      color = if (log.success) tokens.icon else tokens.primary,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }

            // Action Buttons
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Button(
                onClick = { publishDialogAccount = acc },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
                enabled = !busy,
                modifier = Modifier.testTag("account_post_btn_${acc.id}"),
              ) {
                Icon(Icons.Default.Create, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Publish / Schedule")
              }
              if (caps.canReceiveWebhooks || caps.canSendReplies) {
                OutlinedButton(
                  onClick = { webhookAccount = acc },
                  enabled = !busy,
                  modifier = Modifier.testTag("account_webhook_btn_${acc.id}"),
                ) {
                  Icon(Icons.Default.Webhook, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Webhooks ($accWebhooksCount)")
                }
              }
              if (caps.canUpdateProfile) {
                OutlinedButton(onClick = { editBioAccount = acc }) {
                  Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Profile")
                }
              }
              if (caps.supportsOAuthPkce) {
                OutlinedButton(
                  onClick = { viewModel.openOAuthModalForAccount(acc) },
                  modifier = Modifier.testTag("account_oauth_btn_${acc.id}"),
                ) {
                  Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("OAuth 2.0")
                }
              }
              TextButton(onClick = { dialogPresetAccount = acc }) {
                Text("Configure")
              }
              IconButton(onClick = { viewModel.deleteSocialAccount(acc.id) }) {
                Icon(Icons.Default.Delete, contentDescription = "Remove account", tint = tokens.primary)
              }
            }
          }
        }
      }
    }
  }

  dialogPresetAccount?.let { preset ->
    ConnectOfficialAccountDialog(
      initial = preset,
      agents = agents,
      hasSavedToken = viewModel.hasSavedAccountToken(preset.id),
      hasSavedWebhookSecret = viewModel.hasSavedWebhookSecret(preset.id),
      onDismiss = { dialogPresetAccount = null },
      onSaveAndVerifyApi = { updated, accessTok, refreshTok, clientSec, webhookSec ->
        dialogPresetAccount = null
        viewModel.connectAccountWithApiToken(updated, accessTok, refreshTok, clientSec, webhookSec)
      },
      onSaveAndLaunchOAuth = { updated, clientSec, webhookSec ->
        dialogPresetAccount = null
        viewModel.connectAccountWithApiToken(updated, null, null, clientSec, webhookSec)
        viewModel.openOAuthModalForAccount(updated)
      },
    )
  }

  publishDialogAccount?.let { acc ->
    PublishScheduleDialog(
      account = acc,
      onDismiss = { publishDialogAccount = null },
      onSubmit = { title, body, mediaUrl, localPath, isBlog, delayMin, useAi ->
        publishDialogAccount = null
        viewModel.publishOrScheduleContent(acc.id, title, body, mediaUrl, localPath, isBlog, delayMin, useAi)
      },
    )
  }

  editBioAccount?.let { acc ->
    EditProfileBioDialog(
      account = acc,
      onDismiss = { editBioAccount = null },
      onSave = { newBio, newName ->
        editBioAccount = null
        viewModel.updateAccountProfileViaApi(acc.id, newBio, newName)
      },
    )
  }

  webhookAccount?.let { acc ->
    WebhookManagerDialog(
      account = acc,
      events = webhooks.filter { it.accountId == acc.id },
      cloudRelayBaseUrl = cloudRelay.relayBaseUrl,
      onDismiss = { webhookAccount = null },
      onReplyEvent = { evId, text -> viewModel.replyToWebhookEvent(evId, text) },
      onSendTestWebhook = { senderId, senderName, msg, sigHeaderName, sigVal, rawBytes ->
        viewModel.processIncomingWebhookEvent(
          accountId = acc.id,
          senderId = senderId,
          senderName = senderName,
          messageText = msg,
          headers = if (sigHeaderName.isNotBlank()) mapOf(sigHeaderName to sigVal) else emptyMap(),
          rawBody = rawBytes,
          requireSignatureVerification = viewModel.hasSavedWebhookSecret(acc.id),
        )
      },
    )
  }

  if (showCloudRelayDialog) {
    CloudRelayConfigDialog(
      config = cloudRelay,
      hasSavedSecret = viewModel.hasSavedCloudRelaySecret(),
      onDismiss = { showCloudRelayDialog = false },
      onSaveAndSync = { url, secret, syncJobs, syncWebhooks ->
        showCloudRelayDialog = false
        viewModel.saveAndSyncCloudRelay(url, secret, syncJobs, syncWebhooks)
      },
    )
  }

  if (showJobsDialog) {
    ScheduledJobsDialog(
      jobs = jobs,
      onDismiss = { showJobsDialog = false },
      onRunNow = { viewModel.runPendingAccountJobsNow() },
      onDeleteJob = { id -> viewModel.deleteAccountJob(id) },
    )
  }
}
