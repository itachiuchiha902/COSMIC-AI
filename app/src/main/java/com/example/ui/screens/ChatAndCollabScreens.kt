package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.GroupWork
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.OfflineAssistantEngine
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.model.VoiceListeningMode
import com.example.data.model.WorkspaceDrawerDest
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import kotlinx.coroutines.launch

@Composable
fun ChatRootWorkspace(viewModel: CosmicViewModel) {
  val tokens = LocalCosmicTheme.current
  val drawerDest by viewModel.activeDrawerDest.collectAsStateWithLifecycle()
  val sessions by viewModel.sessions.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val drawerState = rememberDrawerState(DrawerValue.Closed)
  val scope = rememberCoroutineScope()

  BackHandler(enabled = drawerDest != WorkspaceDrawerDest.CHAT) {
    viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT)
  }

  ModalNavigationDrawer(
    drawerState = drawerState,
    drawerContent = {
      ModalDrawerSheet(drawerContainerColor = tokens.surface) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("COSMIC Workspace", style = MaterialTheme.typography.titleLarge, color = tokens.text)
          Spacer(Modifier.height(4.dp))

          NavigationDrawerItem(
            label = { Text("Normal Chat & Tasks") },
            selected = drawerDest == WorkspaceDrawerDest.CHAT,
            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT)
              scope.launch { drawerState.close() }
            },
          )
          NavigationDrawerItem(
            label = { Text("Agents (${viewModel.agents.collectAsStateWithLifecycle().value.size})") },
            selected = drawerDest == WorkspaceDrawerDest.AGENTS,
            icon = { Icon(Icons.Default.SmartToy, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.AGENTS)
              scope.launch { drawerState.close() }
            },
          )
          NavigationDrawerItem(
            label = { Text("Project Workspaces") },
            selected = drawerDest == WorkspaceDrawerDest.PROJECTS,
            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.PROJECTS)
              scope.launch { drawerState.close() }
            },
          )
          NavigationDrawerItem(
            label = { Text("Skills") },
            selected = drawerDest == WorkspaceDrawerDest.SKILLS,
            icon = { Icon(Icons.Default.Build, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.SKILLS)
              scope.launch { drawerState.close() }
            },
          )
          NavigationDrawerItem(
            label = { Text("Auto-Pilot Routines (${viewModel.routines.collectAsStateWithLifecycle().value.count { it.enabled }})") },
            selected = drawerDest == WorkspaceDrawerDest.ROUTINES,
            icon = { Icon(Icons.Default.Schedule, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.ROUTINES)
              scope.launch { drawerState.close() }
            },
          )
          NavigationDrawerItem(
            label = { Text("Auto-Pilot Routines (${viewModel.routines.collectAsStateWithLifecycle().value.count { it.enabled }})") },
            selected = drawerDest == WorkspaceDrawerDest.ROUTINES,
            icon = { Icon(Icons.Default.Schedule, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.ROUTINES)
              scope.launch { drawerState.close() }
            },
          )
          NavigationDrawerItem(
            label = { Text("Files & Exports") },
            selected = drawerDest == WorkspaceDrawerDest.FILES,
            icon = { Icon(Icons.Default.Description, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.FILES)
              scope.launch { drawerState.close() }
            },
          )
          NavigationDrawerItem(
            label = { Text("Multi-Agent Collab") },
            selected = drawerDest == WorkspaceDrawerDest.COLLAB,
            icon = { Icon(Icons.Default.GroupWork, contentDescription = null) },
            onClick = {
              viewModel.navigateWorkspace(WorkspaceDrawerDest.COLLAB)
              scope.launch { drawerState.close() }
            },
          )

          HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = tokens.border)

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Chat History", style = MaterialTheme.typography.labelLarge, color = tokens.icon)
            IconButton(onClick = {
              viewModel.createNewSession()
              scope.launch { drawerState.close() }
            }) {
              Icon(Icons.Default.Add, contentDescription = "New Chat", tint = tokens.primary)
            }
          }

          LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(sessions, key = { it.id }) { s ->
              val isCurrent = s.id == prefs.activeSessionId
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .background(
                    if (isCurrent) tokens.primary.copy(alpha = 0.14f) else Color.Transparent,
                    RoundedCornerShape(10.dp),
                  )
                  .clickable {
                    viewModel.selectSession(s.id)
                    scope.launch { drawerState.close() }
                  }
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  s.title,
                  color = tokens.text,
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                if (sessions.size > 1) {
                  IconButton(
                    onClick = { viewModel.deleteSession(s.id) },
                    modifier = Modifier.size(30.dp),
                  ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete chat", tint = tokens.icon, modifier = Modifier.size(16.dp))
                  }
                }
              }
            }
          }
        }
      }
    },
  ) {
    when (drawerDest) {
      WorkspaceDrawerDest.CHAT -> ChatConversationScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.AGENTS -> AgentsDirectoryScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.PROJECTS -> ProjectsDirectoryScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.SKILLS -> SkillsDirectoryScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.ROUTINES -> RoutinesWorkspaceScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.FILES -> FilesVaultScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.COLLAB -> MultiAgentCollabScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatConversationScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val projects by viewModel.projects.collectAsStateWithLifecycle()
  val messages by viewModel.currentMessages.collectAsStateWithLifecycle()
  val streaming by viewModel.streamingText.collectAsStateWithLifecycle()
  val attachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
  val thinkHarder by viewModel.thinkHarder.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()

  var inputText by remember { mutableStateOf("") }
  var showSearchBar by remember { mutableStateOf(false) }
  var inChatSearch by remember { mutableStateOf("") }
  var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
  var editingDraft by remember { mutableStateOf("") }
  var showVoiceSheet by remember { mutableStateOf(false) }
  var showNotificationsDialog by remember { mutableStateOf(false) }
  val notifications by viewModel.notifications.collectAsStateWithLifecycle()
  val isOnline = remember(messages.size) { OfflineAssistantEngine.isNetworkAvailable(context) }

  val activeAgent = remember(agents, prefs.activeAgentId) { viewModel.activeAgent() }
  val activeProject = remember(projects, prefs.activeProjectId) { projects.firstOrNull { it.id == prefs.activeProjectId } }
  val listState = rememberLazyListState()

  val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) viewModel.addAttachmentFromUri(uri)
  }
  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.addAttachmentFromUri(uri)
  }
  val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) {
      showVoiceSheet = true
      viewModel.startVoiceChat(continuous = true)
    } else {
      viewModel.showError("Microphone permission is required for voice chat.")
    }
  }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty() && !listState.isScrollInProgress) {
      listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
    }
  }

  val filteredMessages = remember(messages, inChatSearch) {
    if (inChatSearch.isBlank()) messages
    else messages.filter { it.text.contains(inChatSearch, ignoreCase = true) }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(tokens.background),
  ) {
    if (prefs.chatBackgroundUri.isNotBlank()) {
      AsyncImage(
        model = ImageRequest.Builder(context).data(prefs.chatBackgroundUri).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .alpha(0.24f),
      )
    }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = {
        TopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.92f)),
          navigationIcon = {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.testTag("chat_menu_button")) {
              Icon(Icons.Default.Menu, contentDescription = "Open workspace drawer", tint = tokens.text)
            }
          },
          title = {
            Column {
              Text(
                activeProject?.name ?: activeAgent.name,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                "${activeAgent.name} • ${
                  when {
                    thinkHarder -> "Think Harder ON"
                    !isOnline -> "Offline Chat + Tasks Ready"
                    else -> "Tasks + Chat Ready"
                  }
                }",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          actions = {
            IconButton(onClick = { showNotificationsDialog = true }, modifier = Modifier.testTag("chat_notifications_button")) {
              Icon(
                Icons.Default.Notifications,
                contentDescription = "Notifications inbox",
                tint = if (notifications.isNotEmpty()) tokens.tertiary else tokens.icon,
              )
            }
            IconButton(onClick = { showSearchBar = !showSearchBar }, modifier = Modifier.testTag("chat_search_toggle")) {
              Icon(Icons.Default.Search, contentDescription = "Search messages", tint = tokens.icon)
            }
            IconButton(onClick = { viewModel.toggleThinkHarder() }, modifier = Modifier.testTag("think_harder_toggle")) {
              Icon(
                Icons.Default.Psychology,
                contentDescription = "Toggle Think Harder",
                tint = if (thinkHarder) tokens.primary else tokens.icon,
              )
            }
            IconButton(
              onClick = {
                val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                  showVoiceSheet = true
                  if (!voiceState.active) {
                    viewModel.startVoiceWithMode(VoiceListeningMode.SINGLE)
                  }
                } else {
                  micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
              },
              modifier = Modifier.testTag("open_voice_chat_button"),
            ) {
              Icon(
                Icons.Default.GraphicEq,
                contentDescription = "Voice chat",
                tint = if (voiceState.active) tokens.tertiary else tokens.primary,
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
            if (attachments.isNotEmpty()) {
              FlowRow(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                attachments.forEach { att ->
                  AssistChip(
                    onClick = { viewModel.removePendingAttachment(att.id) },
                    label = { Text("${att.displayName.take(18)} ✕", maxLines = 1) },
                  )
                }
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              IconButton(
                onClick = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                modifier = Modifier.testTag("attach_media_button"),
              ) {
                Icon(Icons.Default.Image, contentDescription = "Attach image", tint = tokens.icon)
              }
              IconButton(
                onClick = { filePicker.launch(arrayOf("*/*")) },
                modifier = Modifier.testTag("attach_file_button"),
              ) {
                Icon(Icons.Default.AttachFile, contentDescription = "Attach file", tint = tokens.icon)
              }
              OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                  Text(
                    "Ask ${activeAgent.name} or run task...",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                maxLines = 4,
                modifier = Modifier
                  .weight(1f)
                  .testTag("chat_prompt_input"),
              )
              if (streaming != null) {
                IconButton(onClick = { viewModel.stopGeneration() }) {
                  Icon(Icons.Default.Stop, contentDescription = "Stop generating", tint = tokens.quaternary)
                }
              } else {
                IconButton(
                  onClick = {
                    val prompt = inputText
                    inputText = ""
                    viewModel.sendMessage(prompt)
                  },
                  modifier = Modifier.testTag("send_chat_button"),
                ) {
                  Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = tokens.primary)
                }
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
        if (showSearchBar) {
          OutlinedTextField(
            value = inChatSearch,
            onValueChange = { inChatSearch = it },
            placeholder = { Text("Search messages...") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }

        LazyColumn(
          state = listState,
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(filteredMessages, key = { it.id }) { msg ->
            val isUser = msg.role == MessageRole.USER
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            ) {
              Card(
                colors = CardDefaults.cardColors(
                  containerColor = when {
                    isUser -> tokens.primary.copy(alpha = 0.20f)
                    msg.isTaskLog -> tokens.secondary.copy(alpha = 0.18f)
                    else -> tokens.surface.copy(alpha = 0.94f)
                  },
                ),
                modifier = Modifier
                  .widthIn(max = 330.dp)
                  .border(
                    1.dp,
                    if (isUser) tokens.primary.copy(alpha = 0.55f) else tokens.border,
                    RoundedCornerShape(16.dp),
                  ),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      if (isUser) "You" else msg.agentName,
                      style = MaterialTheme.typography.labelMedium,
                      color = if (isUser) tokens.primary else tokens.tertiary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    if (isUser) {
                      IconButton(
                        onClick = {
                          editingMessage = msg
                          editingDraft = msg.text
                        },
                        modifier = Modifier.size(28.dp),
                      ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit prompt", tint = tokens.icon, modifier = Modifier.size(15.dp))
                      }
                    } else {
                      Row {
                        IconButton(
                          onClick = { viewModel.voiceEngine.speakForAgent(msg.text, activeAgent) },
                          modifier = Modifier.size(28.dp),
                        ) {
                          Icon(Icons.Default.VolumeUp, contentDescription = "Read aloud", tint = tokens.icon, modifier = Modifier.size(15.dp))
                        }
                        IconButton(
                          onClick = { viewModel.exportDocument("cosmic_reply", msg.text, ExportFileFormat.MARKDOWN) },
                          modifier = Modifier.size(28.dp),
                        ) {
                          Icon(Icons.Default.Description, contentDescription = "Save to Files", tint = tokens.icon, modifier = Modifier.size(15.dp))
                        }
                      }
                    }
                  }

                  Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.text,
                    softWrap = true,
                  )

                  if (msg.attachmentNames.isNotEmpty()) {
                    Text(
                      "Attached: ${msg.attachmentNames.joinToString(", ")}",
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.icon,
                    )
                  }
                }
              }
            }
          }

          if (streaming != null) {
            item(key = "streaming_bubble") {
              Card(
                colors = CardDefaults.cardColors(containerColor = tokens.surface),
                modifier = Modifier
                  .widthIn(max = 330.dp)
                  .border(1.dp, tokens.primary, RoundedCornerShape(16.dp)),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text("${activeAgent.name} • streaming", style = MaterialTheme.typography.labelMedium, color = tokens.primary)
                  Text(
                    streaming.orEmpty().ifBlank { "Thinking..." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.text,
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (editingMessage != null) {
    AlertDialog(
      onDismissRequest = { editingMessage = null },
      title = { Text("Edit Message & Resend") },
      text = {
        OutlinedTextField(
          value = editingDraft,
          onValueChange = { editingDraft = it },
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(onClick = {
          val target = editingMessage ?: return@Button
          editingMessage = null
          viewModel.editUserMessageAndResend(target, editingDraft)
        }) { Text("Update & Send") }
      },
      dismissButton = {
        TextButton(onClick = { editingMessage = null }) { Text("Cancel") }
      },
    )
  }

  if (showVoiceSheet) {
    var voiceFallbackDraft by remember { mutableStateOf("") }
    val latestAssistantReply = remember(messages, streaming) {
      streaming?.takeIf { it.isNotBlank() }
        ?: messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.text.orEmpty()
    }
    AlertDialog(
      onDismissRequest = {
        showVoiceSheet = false
        viewModel.voiceEngine.stopVoiceSession()
      },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Default.GraphicEq, contentDescription = null, tint = tokens.primary)
          Text("Cosmic Live Voice", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          val activeNick = activeAgent.wakeWord.ifBlank { activeAgent.name }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = voiceState.voiceMode == VoiceListeningMode.SINGLE,
              onClick = {
                viewModel.voiceEngine.stopVoiceSession()
                viewModel.startVoiceWithMode(VoiceListeningMode.SINGLE)
              },
              label = { Text("Single") },
            )
            FilterChip(
              selected = voiceState.voiceMode == VoiceListeningMode.ALWAYS,
              onClick = {
                viewModel.voiceEngine.stopVoiceSession()
                viewModel.startVoiceWithMode(VoiceListeningMode.ALWAYS)
              },
              label = { Text("Always") },
            )
          }
          Text(
            text = when {
              voiceState.taskRunning -> "${activeAgent.name} is thinking and preparing voice response..."
              voiceState.speaking -> "${activeAgent.name} is speaking (${activeAgent.voiceName}). Tap Interrupt to cut in."
              voiceState.voiceMode == VoiceListeningMode.ALWAYS && voiceState.listening ->
                "Always background active — say \"$activeNick\" to wake ${activeAgent.name}."
              voiceState.listening -> "Single mode listening... speak one command or question."
              else -> "Voice ready (Online & Offline)."
            },
            style = MaterialTheme.typography.bodyMedium,
          )
          if (voiceState.partialTranscript.isNotBlank()) {
            Text(
              "You: \"${voiceState.partialTranscript}\"",
              style = MaterialTheme.typography.titleMedium,
              color = tokens.primary,
            )
          }
          if (latestAssistantReply.isNotBlank()) {
            Card(
              colors = CardDefaults.cardColors(containerColor = tokens.surface),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
            ) {
              Text(
                latestAssistantReply.take(220),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text,
                modifier = Modifier.padding(10.dp),
              )
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = voiceFallbackDraft,
              onValueChange = { voiceFallbackDraft = it },
              placeholder = { Text("Type for voice reply...", maxLines = 1) },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = {
                val p = voiceFallbackDraft.trim()
                if (p.isNotBlank()) {
                  voiceFallbackDraft = ""
                  viewModel.sendMessage(p, speakResponse = true)
                }
              },
            ) {
              Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send & Speak", tint = tokens.primary)
            }
          }
          voiceState.detectedWakeWord?.let { wake ->
            Text("Detected wake word: $wake", style = MaterialTheme.typography.labelLarge, color = tokens.tertiary)
          }
          voiceState.lastError?.let { err ->
            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (voiceState.speaking || voiceState.taskRunning) {
              viewModel.voiceEngine.triggerBargeInInterrupt()
            } else {
              viewModel.voiceEngine.stopVoiceSession()
              viewModel.startVoiceChat(continuous = true)
            }
          },
        ) {
          Icon(Icons.Default.Mic, contentDescription = null)
          Spacer(Modifier.width(6.dp))
          Text(if (voiceState.speaking || voiceState.taskRunning) "Interrupt & Speak" else "Listen Now", maxLines = 1)
        }
      },
      dismissButton = {
        TextButton(onClick = {
          showVoiceSheet = false
          viewModel.voiceEngine.stopVoiceSession()
        }) {
          Icon(Icons.Default.MicOff, contentDescription = null)
          Spacer(Modifier.width(4.dp))
          Text("End Voice", maxLines = 1)
        }
      },
    )
  }

  if (showNotificationsDialog) {
    NotificationsInboxDialog(viewModel = viewModel, onDismiss = { showNotificationsDialog = false })
  }
}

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
            Card(
              colors = CardDefaults.cardColors(
                containerColor = if (msg.isUser) tokens.primary.copy(alpha = 0.20f) else tokens.surface,
              ),
              modifier = Modifier
                .widthIn(max = 330.dp)
                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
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
                    IconButton(
                      onClick = { viewModel.voiceEngine.speakForAgent(msg.text, linkedAgent) },
                      modifier = Modifier.size(28.dp),
                    ) {
                      Icon(Icons.Default.VolumeUp, contentDescription = "Speak reply", tint = tokens.icon, modifier = Modifier.size(15.dp))
                    }
                  }
                }
                Text(
                  msg.text,
                  style = MaterialTheme.typography.bodyMedium,
                  color = tokens.text,
                  softWrap = true,
                )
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
