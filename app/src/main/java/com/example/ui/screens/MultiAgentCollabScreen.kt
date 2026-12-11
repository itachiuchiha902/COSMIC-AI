package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.CosmicViewModel
import com.example.ui.components.GeneratedMediaAttachmentCard
import com.example.ui.components.RichResponseFormatter
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MultiAgentCollabScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val collabSessions by viewModel.collabSessions.collectAsStateWithLifecycle()
  val messages by viewModel.currentCollabMessages.collectAsStateWithLifecycle()
  val busy by viewModel.collabBusy.collectAsStateWithLifecycle()
  val activeSpeaker by viewModel.activeCollabSpeaker.collectAsStateWithLifecycle()
  val voiceEnabled by viewModel.collabVoiceEnabled.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()

  val activeSession = remember(collabSessions, prefs.activeCollabSessionId) {
    collabSessions.firstOrNull { it.id == prefs.activeCollabSessionId } ?: collabSessions.firstOrNull()
  }

  var selectedIds by remember(activeSession?.id, agents) {
    val savedIds = activeSession?.participantAgentIds.orEmpty().filter { id -> agents.any { it.id == id } }
    mutableStateOf(
      if (savedIds.isNotEmpty()) savedIds.toSet()
      else agents.take(2).map { it.id }.toSet(),
    )
  }
  var maxRounds by remember(activeSession?.id) {
    mutableStateOf((activeSession?.maxRounds ?: 3).coerceIn(1, 5))
  }
  var showParticipantsPanel by remember(messages.isEmpty()) { mutableStateOf(messages.isEmpty()) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var inputText by remember { mutableStateOf("") }

  val listState = rememberLazyListState()

  val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) {
      viewModel.toggleCollabVoiceSession(selectedIds.toList(), maxRounds)
    } else {
      viewModel.showError("Microphone permission is needed for Voice interruption in Agent Collab.")
    }
  }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty() && !listState.isScrollInProgress) {
      listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
    }
  }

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
            Text(
              activeSession?.title ?: "Agent Collab Chat",
              style = MaterialTheme.typography.titleMedium,
              color = tokens.text,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              activeSpeaker?.let { "$it • conversing..." }
                ?: "${selectedIds.size.coerceAtLeast(1)} agents • $maxRounds rounds",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          IconButton(
            onClick = { showParticipantsPanel = !showParticipantsPanel },
            modifier = Modifier.testTag("collab_config_toggle"),
          ) {
            Icon(
              Icons.Default.Tune,
              contentDescription = "Choose agents & rounds",
              tint = if (showParticipantsPanel) tokens.primary else tokens.icon,
            )
          }
          IconButton(
            onClick = { showHistoryDialog = true },
            modifier = Modifier.testTag("collab_history_button"),
          ) {
            Icon(Icons.Default.History, contentDescription = "Collab chat history", tint = tokens.icon)
          }
          IconButton(
            onClick = {
              val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
              if (hasMic) {
                viewModel.toggleCollabVoiceSession(selectedIds.toList(), maxRounds)
              } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
              }
            },
            modifier = Modifier.testTag("collab_voice_toggle"),
          ) {
            Icon(
              Icons.Default.GraphicEq,
              contentDescription = "Voice mode & interrupt",
              tint = if (voiceState.active || voiceEnabled) tokens.tertiary else tokens.primary,
            )
          }
        },
      )
    },
    bottomBar = {
      Surface(
        color = tokens.surface.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        modifier = Modifier
          .fillMaxWidth()
          .imePadding(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          if (voiceState.active && voiceState.partialTranscript.isNotBlank()) {
            Text(
              "Listening: \"${voiceState.partialTranscript}\"",
              style = MaterialTheme.typography.labelMedium,
              color = tokens.tertiary,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedTextField(
              value = inputText,
              onValueChange = { inputText = it },
              placeholder = {
                Text(
                  if (busy) "Interrupt & redirect agents..."
                  else if (messages.isEmpty()) "Give topic to start agent chat..."
                  else "Reply or interrupt discussion...",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              maxLines = 4,
              modifier = Modifier
                .weight(1f)
                .testTag("collab_chat_input"),
            )
            if (busy) {
              IconButton(
                onClick = { viewModel.stopCollabDiscussion() },
                modifier = Modifier.testTag("collab_stop_button"),
              ) {
                Icon(Icons.Default.Stop, contentDescription = "Stop discussion", tint = tokens.quaternary)
              }
            }
            IconButton(
              onClick = {
                val prompt = inputText
                inputText = ""
                if (prompt.isNotBlank()) {
                  viewModel.startOrResumeCollabDiscussion(
                    rawText = prompt,
                    selectedAgentIds = selectedIds.toList(),
                    maxRounds = maxRounds,
                  )
                }
              },
              modifier = Modifier.testTag("collab_send_button"),
            ) {
              Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send to roundtable", tint = tokens.primary)
            }
          }
        }
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      if (showParticipantsPanel) {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Group, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(18.dp))
                Text("Select Agents & Count (${selectedIds.size}/${agents.size})", style = MaterialTheme.typography.titleSmall, color = tokens.text)
              }
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(2, 3, agents.size).distinct().filter { it > 0 }.forEach { count ->
                  AssistChip(
                    onClick = {
                      val next = agents.take(count).map { it.id }.toSet()
                      selectedIds = next
                      viewModel.updateActiveCollabConfig(next.toList(), maxRounds)
                    },
                    label = { Text(if (count == agents.size) "All ($count)" else "$count") },
                  )
                }
              }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              agents.forEach { ag ->
                val picked = ag.id in selectedIds
                FilterChip(
                  selected = picked,
                  onClick = {
                    val next = if (picked && selectedIds.size > 1) selectedIds - ag.id else selectedIds + ag.id
                    selectedIds = next
                    viewModel.updateActiveCollabConfig(next.toList(), maxRounds)
                  },
                  label = { Text("${ag.name} (${ag.voiceName})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Discussion Rounds: $maxRounds", style = MaterialTheme.typography.labelMedium, color = tokens.text)
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..4).forEach { r ->
                  FilterChip(
                    selected = maxRounds == r,
                    onClick = {
                      maxRounds = r
                      viewModel.updateActiveCollabConfig(selectedIds.toList(), r)
                    },
                    label = { Text("$r") },
                  )
                }
              }
            }
          }
        }
      }

      LazyColumn(
        state = listState,
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (messages.isEmpty()) {
          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = tokens.surface),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Live Multi-Agent Roundtable", style = MaterialTheme.typography.titleMedium, color = tokens.primary)
                Text(
                  "Enter any topic below or tap the Voice icon to talk live. Selected agents will discuss and respond to each other automatically — type or speak anytime to interrupt and steer the chat!",
                  style = MaterialTheme.typography.bodyMedium,
                  color = tokens.icon,
                )
              }
            }
          }
        }

        items(messages, key = { it.id }) { msg ->
          val accent = when {
            msg.isUser -> tokens.primary
            msg.senderAgentId.hashCode() % 3 == 0 -> tokens.tertiary
            msg.senderAgentId.hashCode() % 3 == 1 -> tokens.secondary
            else -> tokens.primary
          }
          val linkedAgent = remember(agents, msg.senderAgentId) {
            agents.firstOrNull { it.id == msg.senderAgentId } ?: viewModel.activeAgent()
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
          ) {
            val collabClipboard = LocalClipboardManager.current
            Card(
              colors = CardDefaults.cardColors(
                containerColor = if (msg.isUser) tokens.primary.copy(alpha = if (tokens.isDark) 0.18f else 0.10f) else tokens.surface,
              ),
              shape = RoundedCornerShape(18.dp),
              modifier = Modifier
                .widthIn(max = if (msg.isUser) 300.dp else 540.dp)
                .then(if (!msg.isUser) Modifier.fillMaxWidth(0.96f) else Modifier)
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
            ) {
              Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(accent.copy(alpha = if (tokens.isDark) 0.12f else 0.07f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    if (msg.isUser) "You" else "${msg.senderName} • ${msg.modelId}",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  if (!msg.isUser) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      IconButton(
                        onClick = { collabClipboard.setText(AnnotatedString(msg.text)) },
                        modifier = Modifier.size(28.dp),
                      ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy reply", tint = tokens.icon, modifier = Modifier.size(14.dp))
                      }
                      IconButton(
                        onClick = { viewModel.voiceEngine.speakForAgent(msg.text, linkedAgent) },
                        modifier = Modifier.size(28.dp),
                      ) {
                        Icon(Icons.Default.VolumeUp, contentDescription = "Speak reply", tint = tokens.icon, modifier = Modifier.size(15.dp))
                      }
                    }
                  }
                }
                HorizontalDivider(color = tokens.border, thickness = 0.7.dp)
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  RichResponseFormatter(
                    text = msg.text,
                    tokens = tokens,
                  )
                  if (msg.generatedFilePath.isNotBlank()) {
                    GeneratedMediaAttachmentCard(
                      fileName = msg.generatedFileName.ifBlank { "team_output" },
                      mimeType = msg.generatedMediaMime,
                      onOpenOrPlay = {
                        viewModel.openOrPlayFilePath(
                          path = msg.generatedFilePath,
                          fileName = msg.generatedFileName,
                          mimeType = msg.generatedMediaMime,
                        )
                      },
                      onShare = {
                        viewModel.shareFileByPath(
                          path = msg.generatedFilePath,
                          fileName = msg.generatedFileName,
                        )
                      },
                    )
                  }
                }
              }
            }
          }
        }

        if (activeSpeaker != null) {
          item(key = "collab_typing_indicator") {
            Card(
              colors = CardDefaults.cardColors(containerColor = tokens.surface),
              modifier = Modifier
                .widthIn(max = 280.dp)
                .border(1.dp, tokens.primary, RoundedCornerShape(14.dp)),
            ) {
              Text(
                "$activeSpeaker is responding...",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              )
            }
          }
        }
      }
    }
  }

  if (showHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showHistoryDialog = false },
      title = { Text("Collab Chat History") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = {
              viewModel.createNewCollabSession(agentIds = selectedIds.toList(), maxRounds = maxRounds)
              showHistoryDialog = false
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("New Roundtable Chat")
          }
          LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(collabSessions, key = { it.id }) { cs ->
              val current = cs.id == prefs.activeCollabSessionId
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .border(
                    1.dp,
                    if (current) tokens.primary else tokens.border,
                    RoundedCornerShape(10.dp),
                  )
                  .clickable {
                    viewModel.selectCollabSession(cs.id)
                    showHistoryDialog = false
                  }
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(cs.title, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(
                    "${cs.participantAgentIds.size} agents • ${cs.maxRounds} rounds",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.primary,
                  )
                }
                if (collabSessions.size > 1) {
                  IconButton(
                    onClick = { viewModel.deleteCollabSession(cs.id) },
                    modifier = Modifier.size(30.dp),
                  ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete collab session", tint = tokens.quaternary, modifier = Modifier.size(16.dp))
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showHistoryDialog = false }) { Text("Close") }
      },
    )
  }
}
