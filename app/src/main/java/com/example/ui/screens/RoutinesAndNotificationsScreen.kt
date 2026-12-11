package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AutomationRoutine
import com.example.data.model.RoutineTriggerType
import com.example.services.CapturedNotification
import com.example.services.NotificationReaderBridge
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoutinesWorkspaceScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val routines by viewModel.routines.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val activeAgent = viewModel.activeAgent()

  var name by remember { mutableStateOf("") }
  var triggerType by remember { mutableStateOf(RoutineTriggerType.TIME_DAILY) }
  var triggerValue by remember { mutableStateOf("08:00") }
  var taskPrompt by remember { mutableStateOf("") }
  var chosenAgentId by remember(activeAgent.id) { mutableStateOf(activeAgent.id) }
  var showNotifDialog by remember { mutableStateOf(false) }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text)
          }
        },
        title = {
          Column {
            Text("Scheduled & Auto Routines", color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Time • Battery • App-open triggers", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
          }
        },
        actions = {
          TextButton(onClick = { viewModel.navigateWorkspace(com.example.data.model.WorkspaceDrawerDest.SKILLS) }) {
            Text("Skills")
          }
          IconButton(onClick = { showNotifDialog = true }, modifier = Modifier.testTag("open_notif_inbox_from_routines")) {
            Icon(Icons.Default.NotificationsActive, contentDescription = "Notifications inbox", tint = tokens.tertiary)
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
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Create Auto-Pilot Routine", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            OutlinedTextField(
              value = name,
              onValueChange = { name = it },
              label = { Text("Routine Name (e.g. Morning Brief)") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("routine_name_input"),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              RoutineTriggerType.entries.forEach { t ->
                val icon = when (t) {
                  RoutineTriggerType.TIME_DAILY -> Icons.Default.Schedule
                  RoutineTriggerType.BATTERY_LOW -> Icons.Default.BatteryAlert
                  RoutineTriggerType.APP_OPENED -> Icons.Default.Apps
                }
                FilterChip(
                  selected = triggerType == t,
                  onClick = {
                    triggerType = t
                    triggerValue = when (t) {
                      RoutineTriggerType.TIME_DAILY -> "08:30"
                      RoutineTriggerType.BATTERY_LOW -> "20"
                      RoutineTriggerType.APP_OPENED -> "youtube"
                    }
                  },
                  leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                  label = { Text(t.label, maxLines = 1) },
                )
              }
            }
            OutlinedTextField(
              value = triggerValue,
              onValueChange = { triggerValue = it },
              label = {
                Text(
                  when (triggerType) {
                    RoutineTriggerType.TIME_DAILY -> "Daily Time (24h HH:mm, e.g. 08:30)"
                    RoutineTriggerType.BATTERY_LOW -> "Battery % Threshold (e.g. 20)"
                    RoutineTriggerType.APP_OPENED -> "App Package or Name (e.g. youtube)"
                  },
                )
              },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(agents, key = { it.id }) { ag ->
                FilterChip(
                  selected = chosenAgentId == ag.id,
                  onClick = { chosenAgentId = ag.id },
                  label = { Text(ag.name, maxLines = 1) },
                )
              }
            }
            OutlinedTextField(
              value = taskPrompt,
              onValueChange = { taskPrompt = it },
              label = { Text("AI Prompt or Phone Task to Run Automatically") },
              minLines = 2,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("routine_prompt_input"),
            )
            Button(
              onClick = {
                val cleanName = name.trim()
                val cleanPrompt = taskPrompt.trim()
                if (cleanName.isNotBlank() && cleanPrompt.isNotBlank()) {
                  viewModel.saveRoutine(
                    AutomationRoutine(
                      name = cleanName,
                      triggerType = triggerType.name,
                      triggerValue = triggerValue.trim(),
                      taskPrompt = cleanPrompt,
                      agentId = chosenAgentId,
                      enabled = true,
                    ),
                  )
                  name = ""
                  taskPrompt = ""
                }
              },
              enabled = name.isNotBlank() && taskPrompt.isNotBlank(),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("save_routine_button"),
            ) {
              Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Save & Enable Routine")
            }
          }
        }
      }

      items(routines, key = { it.id }) { rtn ->
        val agentName = agents.firstOrNull { it.id == rtn.agentId }?.name ?: "Cosmic"
        val triggerText = when (rtn.resolvedTriggerType()) {
          RoutineTriggerType.TIME_DAILY -> "Daily at ${rtn.triggerValue}"
          RoutineTriggerType.BATTERY_LOW -> "Battery <= ${rtn.triggerValue}%"
          RoutineTriggerType.APP_OPENED -> "When opening '${rtn.triggerValue}'"
        }
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (rtn.enabled) tokens.primary.copy(alpha = 0.6f) else tokens.border, RoundedCornerShape(14.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(rtn.name, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$triggerText • $agentName", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
              }
              IconButton(onClick = { viewModel.runRoutineNow(rtn) }) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Run routine now", tint = tokens.tertiary)
              }
              IconButton(onClick = { viewModel.deleteRoutine(rtn.id) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete routine", tint = tokens.quaternary)
              }
              Switch(checked = rtn.enabled, onCheckedChange = { viewModel.toggleRoutine(rtn.id) })
            }
            Text(rtn.taskPrompt, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
          }
        }
      }
    }
  }

  if (showNotifDialog) {
    NotificationsInboxDialog(viewModel = viewModel, onDismiss = { showNotifDialog = false })
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsInboxDialog(
  viewModel: CosmicViewModel,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val notifications by viewModel.notifications.collectAsStateWithLifecycle()
  val listenerEnabled = remember(notifications.size) {
    NotificationReaderBridge.isListenerEnabledInSystem(context)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Notifications & Smart Reply") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!listenerEnabled) {
          OutlinedButton(
            onClick = {
              context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Enable Notification Access")
          }
        }
        if (notifications.isEmpty()) {
          Text(
            if (listenerEnabled) "No unread notifications captured yet." else "Grant Notification Access so Cosmic can read messages and send quick replies.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
        } else {
          OutlinedButton(
            onClick = {
              viewModel.voiceEngine.speakForAgent(NotificationReaderBridge.formatSummaryForSpeech(), viewModel.activeAgent())
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Read All Aloud")
          }
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(notifications, key = { it.key }) { item ->
              NotificationInboxItemCard(item = item, viewModel = viewModel)
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotificationInboxItemCard(
  item: CapturedNotification,
  viewModel: CosmicViewModel,
) {
  val tokens = LocalCosmicTheme.current
  var suggestions by remember(item.key) { mutableStateOf(NotificationReaderBridge.suggestOfflineReplies(item)) }
  var customReply by remember(item.key) { mutableStateOf("") }

  LaunchedEffect(item.key) {
    suggestions = viewModel.suggestRepliesForNotification(item)
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = tokens.surface),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          "${item.appName} • ${item.sender}",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = {
            viewModel.voiceEngine.speakForAgent("${item.appName} from ${item.sender}: ${item.message}", viewModel.activeAgent())
          },
          modifier = Modifier.size(28.dp),
        ) {
          Icon(Icons.Default.VolumeUp, contentDescription = "Read notification", tint = tokens.icon, modifier = Modifier.size(15.dp))
        }
      }
      Text(item.message, style = MaterialTheme.typography.bodySmall, color = tokens.text)
      if (item.canDirectReply) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          suggestions.forEach { reply ->
            AssistChip(
              onClick = { viewModel.sendNotificationQuickReply(item.key, reply) },
              label = { Text(reply, maxLines = 1) },
            )
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          OutlinedTextField(
            value = customReply,
            onValueChange = { customReply = it },
            placeholder = { Text("Quick reply...", maxLines = 1) },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val clean = customReply.trim()
              if (clean.isNotBlank()) {
                customReply = ""
                viewModel.sendNotificationQuickReply(item.key, clean)
              }
            },
          ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send quick reply", tint = tokens.primary)
          }
        }
      }
    }
  }
}
