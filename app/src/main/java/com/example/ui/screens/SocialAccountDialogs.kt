package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.connectors.AccountSecurityEngine
import com.example.connectors.PlatformCapabilityRegistry
import com.example.data.model.AccountScheduledJob
import com.example.data.model.AgentProfile
import com.example.data.model.CloudRelayConfig
import com.example.data.model.SocialAccountProfile
import com.example.data.model.SocialAuthMethod
import com.example.data.model.SocialPlatformType
import com.example.data.model.WebhookEventRecord
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectOfficialAccountDialog(
  initial: SocialAccountProfile,
  agents: List<AgentProfile>,
  hasSavedToken: Boolean,
  hasSavedWebhookSecret: Boolean,
  onDismiss: () -> Unit,
  onSaveAndVerifyApi: (SocialAccountProfile, String?, String?, String?, String?) -> Unit,
  onSaveAndLaunchOAuth: (SocialAccountProfile, String?, String?) -> Unit,
) {
  var platform by remember { mutableStateOf(initial.resolvedPlatform()) }
  var customName by remember { mutableStateOf(initial.customName) }
  var handle by remember { mutableStateOf(initial.accountHandle) }
  var externalId by remember { mutableStateOf(initial.externalAccountId) }
  var authMethod by remember { mutableStateOf(initial.resolvedAuthMethod()) }
  var apiBaseUrl by remember { mutableStateOf(initial.apiBaseUrl.ifBlank { platform.apiBaseUrl }) }
  var oauthClientId by remember { mutableStateOf(initial.oauthClientId) }
  var clientSecret by remember { mutableStateOf("") }
  var accessToken by remember { mutableStateOf("") }
  var refreshToken by remember { mutableStateOf("") }
  var webhookSecret by remember { mutableStateOf("") }
  var assignedAgentId by remember { mutableStateOf(initial.assignedAgentId) }
  var brandVoice by remember { mutableStateOf(initial.brandVoicePrompt) }
  var allowPosts by remember { mutableStateOf(initial.allowCreatePosts) }
  var allowSchedule by remember { mutableStateOf(initial.allowSchedulePosts) }
  var allowChat by remember { mutableStateOf(initial.allowChatDm) }
  var allowAutoReply by remember { mutableStateOf(initial.allowAutoReply) }
  var allowProfile by remember { mutableStateOf(initial.allowProfileManage) }

  val caps = PlatformCapabilityRegistry.getCapabilities(platform)

  fun buildProfile(): SocialAccountProfile = initial.copy(
    platform = platform.name,
    customName = customName.trim(),
    accountHandle = handle.trim(),
    externalAccountId = externalId.trim(),
    authMethod = authMethod.name,
    apiBaseUrl = apiBaseUrl.trim(),
    webUrl = apiBaseUrl.trim(),
    oauthClientId = oauthClientId.trim(),
    oauthScopes = if (initial.resolvedPlatform() == platform && initial.oauthScopes.isNotEmpty()) initial.oauthScopes else platform.defaultScopes,
    assignedAgentId = assignedAgentId,
    brandVoicePrompt = brandVoice.trim().ifBlank { "Manage posts and official replies in a warm, helpful voice." },
    allowCreatePosts = allowPosts,
    allowSchedulePosts = allowSchedule,
    allowChatDm = allowChat,
    allowAutoReply = allowAutoReply,
    autoReplyActive = allowAutoReply,
    allowProfileManage = allowProfile,
    allowPromptControl = true,
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Connect Official Platform API") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 470.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("1. Platform", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SocialPlatformType.entries.forEach { p ->
            FilterChip(
              selected = platform == p,
              onClick = {
                platform = p
                apiBaseUrl = p.apiBaseUrl
                val pCaps = PlatformCapabilityRegistry.getCapabilities(p)
                authMethod = if (pCaps.supportsOAuthPkce) SocialAuthMethod.OAUTH2_PKCE else SocialAuthMethod.OFFICIAL_API_TOKEN
              },
              label = { Text(p.displayName, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }

        Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Required Official Setup (${platform.displayName})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(caps.requiredCredentialsGuide, style = MaterialTheme.typography.bodySmall)
            Text("Capabilities: ${caps.supportedLabels().joinToString(", ")}", style = MaterialTheme.typography.labelSmall)
          }
        }

        if (platform == SocialPlatformType.CUSTOM_OAUTH_API) {
          OutlinedTextField(
            value = customName,
            onValueChange = { customName = it },
            label = { Text("Integration Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        OutlinedTextField(
          value = handle,
          onValueChange = { handle = it },
          label = { Text("Account Handle / Display Label") },
          placeholder = { Text("@brand_page or Store Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("social_handle_input"),
        )

        OutlinedTextField(
          value = externalId,
          onValueChange = { externalId = it },
          label = { Text("Platform External ID (Page/Phone/Blog/Board/Chat ID)") },
          placeholder = { Text("Numeric ID, @channel, or subreddit") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("social_external_id_input"),
        )

        OutlinedTextField(
          value = apiBaseUrl,
          onValueChange = { apiBaseUrl = it },
          label = { Text("Official HTTPS API Base URL") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Text("2. OAuth 2.0 / API Authentication", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SocialAuthMethod.entries.forEach { m ->
            if (m == SocialAuthMethod.OAUTH2_PKCE && !caps.supportsOAuthPkce) return@forEach
            FilterChip(
              selected = authMethod == m,
              onClick = { authMethod = m },
              label = { Text(m.label, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }

        if (authMethod == SocialAuthMethod.OAUTH2_PKCE) {
          OutlinedTextField(
            value = oauthClientId,
            onValueChange = { oauthClientId = it },
            label = { Text("OAuth 2.0 Client ID (Redirect: legendai://oauth/callback)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("oauth_client_id_input"),
          )
          OutlinedTextField(
            value = clientSecret,
            onValueChange = { clientSecret = it },
            label = { Text("OAuth Client Secret (optional for public PKCE, encrypted)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        OutlinedTextField(
          value = accessToken,
          onValueChange = { accessToken = it },
          label = { Text(if (hasSavedToken) "Access / Bot Token (AES-GCM encrypted — blank to keep)" else "Official API / Access / Bot Token") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("social_token_input"),
        )

        OutlinedTextField(
          value = refreshToken,
          onValueChange = { refreshToken = it },
          label = { Text("OAuth Refresh Token (optional, encrypted)") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = webhookSecret,
          onValueChange = { webhookSecret = it },
          label = { Text(if (hasSavedWebhookSecret) "Webhook Secret (saved — blank to keep)" else "Webhook App/Signing Secret (HMAC verification)") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider()
        Text("3. Managing AI Agent & Rules", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(selected = assignedAgentId.isBlank(), onClick = { assignedAgentId = "" }, label = { Text("All Agents") })
          agents.forEach { ag ->
            FilterChip(selected = assignedAgentId == ag.id, onClick = { assignedAgentId = ag.id }, label = { Text(ag.name) })
          }
        }

        OutlinedTextField(
          value = brandVoice,
          onValueChange = { brandVoice = it },
          label = { Text("Brand Voice & Auto-Reply Policy") },
          minLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowPosts = !allowPosts }) {
          Checkbox(checked = allowPosts, onCheckedChange = { allowPosts = it })
          Text("Publish posts, videos & blogs via API", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowSchedule = !allowSchedule }) {
          Checkbox(checked = allowSchedule, onCheckedChange = { allowSchedule = it })
          Text("Schedule background & 24/7 Cloud jobs", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowChat = !allowChat }) {
          Checkbox(checked = allowChat, onCheckedChange = { allowChat = it })
          Text("Reply to messages & comments via API", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowAutoReply = !allowAutoReply }) {
          Checkbox(checked = allowAutoReply, onCheckedChange = { allowAutoReply = it })
          Text("AI automatic reply on verified webhooks", style = MaterialTheme.typography.bodySmall)
        }
        if (caps.canUpdateProfile) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { allowProfile = !allowProfile }) {
            Checkbox(checked = allowProfile, onCheckedChange = { allowProfile = it })
            Text("Allow official profile bio updates", style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (caps.supportsOAuthPkce && oauthClientId.isNotBlank()) {
          OutlinedButton(
            onClick = { onSaveAndLaunchOAuth(buildProfile(), clientSecret.takeIf { it.isNotBlank() }, webhookSecret.takeIf { it.isNotBlank() }) },
          ) { Text("Launch OAuth") }
        }
        Button(
          onClick = {
            onSaveAndVerifyApi(
              buildProfile(),
              accessToken.takeIf { it.isNotBlank() },
              refreshToken.takeIf { it.isNotBlank() },
              clientSecret.takeIf { it.isNotBlank() },
              webhookSecret.takeIf { it.isNotBlank() },
            )
          },
          modifier = Modifier.testTag("social_connect_confirm_btn"),
        ) { Text("Save & Verify API") }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
fun AccountOAuthConsentModal(
  account: SocialAccountProfile,
  viewModel: CosmicViewModel,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  var authCode by remember { mutableStateOf("") }
  var pendingState by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf("") }
  val plat = account.resolvedPlatform()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("OAuth 2.0 PKCE: ${account.displayTitle()}") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          "Authorize via ${plat.displayName}'s official OAuth screen in your system browser (no WebView password capture). Redirect URI: ${AccountSecurityEngine.OAUTH_REDIRECT_URI}",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.icon,
        )
        Text(
          "Requested Scopes: ${account.oauthScopes.joinToString(", ").ifBlank { plat.defaultScopes.joinToString(", ") }}",
          style = MaterialTheme.typography.labelSmall,
          color = tokens.text,
        )
        Button(
          onClick = {
            val res = viewModel.buildOAuthPkceAuthorizeUri(account)
            res.onSuccess { uri ->
              pendingState = uri.getQueryParameter("state").orEmpty()
              errorText = ""
              runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
              }.onFailure {
                errorText = "No browser app found to open OAuth consent URL."
              }
            }.onFailure { err ->
              errorText = err.message ?: "Cannot build OAuth URL."
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("launch_oauth_browser_btn"),
        ) { Text("Authorize in System Browser") }

        if (errorText.isNotBlank()) {
          Text(errorText, style = MaterialTheme.typography.bodySmall, color = tokens.primary)
        }

        HorizontalDivider()
        Text("Manual Code Exchange (if callback did not auto-redirect):", style = MaterialTheme.typography.labelSmall)
        OutlinedTextField(
          value = authCode,
          onValueChange = { authCode = it },
          label = { Text("Authorization Code") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = pendingState,
          onValueChange = { pendingState = it },
          label = { Text("State Token") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        enabled = authCode.isNotBlank() && pendingState.isNotBlank(),
        onClick = { viewModel.completeOAuthCodeExchange(account.id, authCode, pendingState) },
      ) { Text("Exchange Token") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PublishScheduleDialog(
  account: SocialAccountProfile,
  onDismiss: () -> Unit,
  onSubmit: (title: String, body: String, mediaUrl: String, localPath: String, isBlog: Boolean, delayMin: Int, useAi: Boolean) -> Unit,
) {
  val context = LocalContext.current
  val plat = account.resolvedPlatform()
  val caps = PlatformCapabilityRegistry.getCapabilities(plat)
  var title by remember { mutableStateOf("") }
  var promptOrCopy by remember { mutableStateOf("") }
  var mediaUrl by remember { mutableStateOf("") }
  var pickedLocalPath by remember { mutableStateOf("") }
  var pickedLabel by remember { mutableStateOf("") }
  var isBlog by remember { mutableStateOf(plat == SocialPlatformType.WORDPRESS || plat == SocialPlatformType.BLOGGER || plat == SocialPlatformType.SHOPIFY) }
  var useAi by remember { mutableStateOf(true) }
  var delayMinutes by remember { mutableIntStateOf(0) }

  val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      val copied = copyPickerUriToCache(context, uri)
      if (copied != null) {
        pickedLocalPath = copied.first
        pickedLabel = copied.second
      }
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Publish / Schedule on ${account.displayTitle()}") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 430.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (caps.canPublishBlog || plat == SocialPlatformType.YOUTUBE || plat == SocialPlatformType.REDDIT || plat == SocialPlatformType.PINTEREST) {
          OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title / Headline") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        OutlinedTextField(
          value = promptOrCopy,
          onValueChange = { promptOrCopy = it },
          label = { Text(if (useAi) "AI Topic / Instructions" else "Exact Post / Article Content") },
          minLines = 3,
          modifier = Modifier.fillMaxWidth().testTag("quick_post_topic_input"),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { useAi = !useAi }) {
          Checkbox(checked = useAi, onCheckedChange = { useAi = it })
          Text("Generate polished platform copy with AI", style = MaterialTheme.typography.bodySmall)
        }
        if (caps.canPublishBlog) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { isBlog = !isBlog }) {
            Checkbox(checked = isBlog, onCheckedChange = { isBlog = it })
            Text("Format as full Blog Article", style = MaterialTheme.typography.bodySmall)
          }
        }
        if (caps.canPublishImage || caps.canPublishVideo) {
          OutlinedTextField(
            value = mediaUrl,
            onValueChange = { mediaUrl = it },
            label = { Text("Public HTTPS Media URL (required for IG/Pinterest)") },
            placeholder = { Text("https://...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedButton(
            onClick = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(if (pickedLabel.isBlank()) "Attach Photo/Video via Photo Picker" else "Attached: $pickedLabel")
          }
        }
        Text("Schedule Execution", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(0 to "Now", 15 to "In 15m", 60 to "In 1h", 1440 to "Tomorrow").forEach { (mins, label) ->
            FilterChip(
              selected = delayMinutes == mins,
              onClick = { delayMinutes = mins },
              label = { Text(label) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = promptOrCopy.isNotBlank() || pickedLocalPath.isNotBlank(),
        onClick = { onSubmit(title, promptOrCopy, mediaUrl, pickedLocalPath, isBlog, delayMinutes, useAi) },
        modifier = Modifier.testTag("quick_post_confirm_btn"),
      ) { Text(if (delayMinutes > 0) "Queue Scheduled Job" else "Publish via API") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun EditProfileBioDialog(
  account: SocialAccountProfile,
  onDismiss: () -> Unit,
  onSave: (String, String) -> Unit,
) {
  var bio by remember { mutableStateOf(account.profileBio) }
  var displayName by remember { mutableStateOf(account.customName) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Edit ${account.displayTitle()} Profile") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = displayName,
          onValueChange = { displayName = it },
          label = { Text("Display Name / Site Title (where supported)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = bio,
          onValueChange = { bio = it },
          label = { Text("Official Bio / About / Description") },
          minLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(enabled = bio.isNotBlank(), onClick = { onSave(bio.trim(), displayName.trim()) }) {
        Text("Update via API")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun WebhookManagerDialog(
  account: SocialAccountProfile,
  events: List<WebhookEventRecord>,
  cloudRelayBaseUrl: String,
  onDismiss: () -> Unit,
  onReplyEvent: (String, String) -> Unit,
  onSendTestWebhook: (String, String, String, String, String, ByteArray) -> Unit,
) {
  val plat = account.resolvedPlatform()
  val caps = PlatformCapabilityRegistry.getCapabilities(plat)
  val endpointPreview = if (cloudRelayBaseUrl.isNotBlank()) {
    "${cloudRelayBaseUrl.trimEnd('/')}/webhooks/${plat.name.lowercase()}/${account.id}"
  } else {
    "Deploy /cloud_backend/universal_account_worker.js -> /webhooks/${plat.name.lowercase()}/${account.id}"
  }
  var senderId by remember { mutableStateOf("") }
  var senderName by remember { mutableStateOf("Customer") }
  var messageText by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Webhooks & AI Messaging: ${account.displayTitle()}") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text("Webhook Endpoint: $endpointPreview", style = MaterialTheme.typography.labelSmall)
        Text("Required Signature Header: ${caps.webhookSignatureHeader.ifBlank { "Secret verification" }}", style = MaterialTheme.typography.labelSmall)
        HorizontalDivider()
        Text("Verified Incoming Events (${events.size})", style = MaterialTheme.typography.titleSmall)
        if (events.isEmpty()) {
          Text("No webhook messages recorded yet.", style = MaterialTheme.typography.bodySmall)
        } else {
          events.take(8).forEach { ev ->
            Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${ev.senderName} • ${ev.status} • Sig=${ev.signatureVerified}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                Text(ev.messageText, style = MaterialTheme.typography.bodySmall)
                if (ev.aiReplyText.isNotBlank()) {
                  Text("AI Reply: ${ev.aiReplyText}", style = MaterialTheme.typography.bodySmall)
                }
                if (ev.status != "REPLIED" && ev.status != "UNVERIFIED_REJECTED") {
                  TextButton(onClick = { onReplyEvent(ev.id, "") }) {
                    Text("Send AI Official Reply")
                  }
                }
              }
            }
          }
        }
        HorizontalDivider()
        Text("Send Outbound / Signed Dispatch Test", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(value = senderId, onValueChange = { senderId = it }, label = { Text("Recipient / Sender ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = senderName, onValueChange = { senderName = it }, label = { Text("Sender Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = messageText, onValueChange = { messageText = it }, label = { Text("Incoming / Test Message") }, modifier = Modifier.fillMaxWidth())
      }
    },
    confirmButton = {
      if (senderId.isNotBlank() && messageText.isNotBlank()) {
        Button(onClick = {
          onSendTestWebhook(senderId, senderName, messageText, "", "", messageText.toByteArray())
          messageText = ""
        }) { Text("Process Webhook") }
      } else {
        TextButton(onClick = onDismiss) { Text("Done") }
      }
    },
    dismissButton = {
      if (senderId.isNotBlank() && messageText.isNotBlank()) {
        TextButton(onClick = onDismiss) { Text("Close") }
      }
    },
  )
}

@Composable
fun CloudRelayConfigDialog(
  config: CloudRelayConfig,
  hasSavedSecret: Boolean,
  onDismiss: () -> Unit,
  onSaveAndSync: (String, String?, Boolean, Boolean) -> Unit,
) {
  var url by remember { mutableStateOf(config.relayBaseUrl) }
  var secret by remember { mutableStateOf("") }
  var autoSync by remember { mutableStateOf(config.autoSyncJobs) }
  var autoWebhooks by remember { mutableStateOf(config.autoProcessWebhooks) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("24/7 Cloud Automation Worker") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          "Connect your deployed serverless worker (cloud_backend/universal_account_worker.js) so scheduled posts & AI webhook replies continue 24/7 when your phone is offline.",
          style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("Cloud Worker HTTPS URL") },
          placeholder = { Text("https://legend-worker.yourname.workers.dev") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("cloud_relay_url_input"),
        )
        OutlinedTextField(
          value = secret,
          onValueChange = { secret = it },
          label = { Text(if (hasSavedSecret) "Cloud Relay Bearer Secret (saved)" else "CLOUD_RELAY_SECRET Bearer Token") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("cloud_relay_secret_input"),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { autoSync = !autoSync }) {
          Checkbox(checked = autoSync, onCheckedChange = { autoSync = it })
          Text("Delegate scheduled jobs to 24/7 Cloud Cron", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { autoWebhooks = !autoWebhooks }) {
          Checkbox(checked = autoWebhooks, onCheckedChange = { autoWebhooks = it })
          Text("Process webhooks server-side when phone is offline", style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSaveAndSync(url, secret.takeIf { it.isNotBlank() }, autoSync, autoWebhooks) },
        modifier = Modifier.testTag("save_cloud_relay_btn"),
      ) { Text("Save & Sync Cloud") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun ScheduledJobsDialog(
  jobs: List<AccountScheduledJob>,
  onDismiss: () -> Unit,
  onRunNow: () -> Unit,
  onDeleteJob: (String) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Scheduled & Retry Jobs (${jobs.size})") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (jobs.isEmpty()) {
          Text("No scheduled publishing or webhook jobs in queue.", style = MaterialTheme.typography.bodySmall)
        } else {
          jobs.forEach { job ->
            Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${job.platform} • ${job.actionType} • ${job.resolvedStatus().label} (Retry ${job.retryCount}/${job.maxRetries})", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                Text(job.contentText, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                if (job.externalConfirmationId.isNotBlank()) {
                  Text("Confirmed ID: ${job.externalConfirmationId}", style = MaterialTheme.typography.labelSmall)
                }
                if (job.lastError.isNotBlank()) {
                  Text("Last Error: ${job.lastError}", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { onDeleteJob(job.id) }) { Text("Remove Job") }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onRunNow) { Text("Execute Due Jobs") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

private fun copyPickerUriToCache(context: android.content.Context, uri: Uri): Pair<String, String>? = runCatching {
  val cr = context.contentResolver
  var name = "media_${System.currentTimeMillis()}"
  cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
    if (c.moveToFirst()) name = c.getString(0)?.takeIf { it.isNotBlank() } ?: name
  }
  val dest = File(context.cacheDir, name)
  cr.openInputStream(uri)?.use { input ->
    FileOutputStream(dest).use { output -> input.copyTo(output) }
  } ?: return null
  dest.absolutePath to name
}.getOrNull()
