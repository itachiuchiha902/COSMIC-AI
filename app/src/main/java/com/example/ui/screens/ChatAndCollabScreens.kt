package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.AiActivityState
import com.example.data.model.AnimationPreset
import com.example.data.model.ArtifactItem
import com.example.data.model.ArtifactType
import com.example.data.model.ChatMessage
import com.example.data.model.ChatMode
import com.example.data.model.MessageRole
import com.example.ui.CosmicViewModel
import com.example.ui.WorkspaceDrawerDest
import com.example.ui.components.JarvisWorkingHud
import com.example.ui.components.MarkdownRichContent
import com.example.ui.theme.LocalCosmicTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRootWorkspace(
  viewModel: CosmicViewModel,
  onOpenProviderSetup: () -> Unit,
) {
  val dest by viewModel.workspaceDest.collectAsStateWithLifecycle()
  val chats by viewModel.chats.collectAsStateWithLifecycle()
  val projects by viewModel.projects.collectAsStateWithLifecycle()
  val activeChatId by viewModel.activeChatId.collectAsStateWithLifecycle()
  val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
  val drawerState = rememberDrawerState(DrawerValue.Closed)
  val scope = rememberCoroutineScope()
  var chatSearchQuery by remember { mutableStateOf("") }

  BackHandler(enabled = drawerState.isOpen || dest != WorkspaceDrawerDest.CHAT) {
    if (drawerState.isOpen) {
      scope.launch { drawerState.close() }
    } else {
      viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT)
    }
  }

  ModalNavigationDrawer(
    drawerState = drawerState,
    drawerContent = {
      ModalDrawerSheet(
        modifier = Modifier.width(308.dp),
        drawerContainerColor = LocalCosmicTheme.current.surface,
        drawerContentColor = LocalCosmicTheme.current.text,
      ) {
        val tokens = LocalCosmicTheme.current
        Column(
          modifier = Modifier
            .fillMaxHeight()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Image(
                painter = painterResource(id = R.drawable.img_jarvis_core),
                contentDescription = null,
                modifier = Modifier
                  .size(34.dp)
                  .clip(CircleShape),
                contentScale = ContentScale.Crop,
              )
              Text("COSMIC WORKSPACE", style = MaterialTheme.typography.titleMedium, color = tokens.primary)
            }
            IconButton(onClick = { scope.launch { drawerState.close() } }) {
              Icon(Icons.Default.Close, contentDescription = "Close sidebar", tint = tokens.icon)
            }
          }

          Button(
            onClick = {
              viewModel.startNewChat(ChatMode.STANDARD)
              scope.launch { drawerState.close() }
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("sidebar_new_chat_button"),
          ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("New Chat")
          }

          OutlinedTextField(
            value = chatSearchQuery,
            onValueChange = { chatSearchQuery = it },
            placeholder = { Text("Search chats...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("sidebar_chat_search"),
          )

          LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            item {
              Text("TOOLS & MODES", style = MaterialTheme.typography.labelSmall, color = tokens.icon)
            }
            val menuItems = listOf(
              WorkspaceDrawerDest.CHAT to Icons.Default.AutoAwesome,
              WorkspaceDrawerDest.COLLAB to Icons.Default.Groups,
              WorkspaceDrawerDest.PROJECTS to Icons.Default.Folder,
              WorkspaceDrawerDest.AGENTS to Icons.Default.SmartToy,
              WorkspaceDrawerDest.SKILLS to Icons.Default.Bolt,
              WorkspaceDrawerDest.ARTIFACTS to Icons.Default.Code,
              WorkspaceDrawerDest.IMAGE_GEN to Icons.Default.Image,
              WorkspaceDrawerDest.FILES to Icons.Default.Description,
              WorkspaceDrawerDest.CONNECTORS to Icons.Default.Extension,
              WorkspaceDrawerDest.KNOWLEDGE to Icons.Default.LibraryBooks,
              WorkspaceDrawerDest.BROWSER to Icons.Default.Public,
            )
            items(menuItems) { (itemDest, icon) ->
              NavigationDrawerItem(
                selected = dest == itemDest,
                onClick = {
                  viewModel.navigateWorkspace(itemDest)
                  scope.launch { drawerState.close() }
                },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(itemDest.label) },
                modifier = Modifier.testTag("drawer_item_${itemDest.name.lowercase()}"),
              )
            }

            if (projects.isNotEmpty()) {
              item {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = tokens.border)
                Spacer(Modifier.height(6.dp))
                Text("PROJECT CHATS", style = MaterialTheme.typography.labelSmall, color = tokens.icon)
              }
              items(projects.take(6)) { proj ->
                NavigationDrawerItem(
                  selected = activeProjectId == proj.id && dest == WorkspaceDrawerDest.CHAT,
                  onClick = {
                    viewModel.openProjectChat(proj)
                    scope.launch { drawerState.close() }
                  },
                  icon = { Icon(Icons.Default.Folder, contentDescription = null, tint = tokens.secondary) },
                  label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
              }
            }

            val filteredChats = chats.filter {
              chatSearchQuery.isBlank() ||
                it.title.contains(chatSearchQuery, ignoreCase = true) ||
                it.lastMessagePreview.contains(chatSearchQuery, ignoreCase = true)
            }
            if (filteredChats.isNotEmpty()) {
              item {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = tokens.border)
                Spacer(Modifier.height(6.dp))
                Text("RECENT CHATS (${filteredChats.size})", style = MaterialTheme.typography.labelSmall, color = tokens.icon)
              }
              items(filteredChats, key = { it.id }) { session ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                      if (session.id == activeChatId) tokens.primary.copy(alpha = 0.16f)
                      else tokens.card.copy(alpha = 0.45f),
                    )
                    .clickable {
                      viewModel.selectChat(session.id)
                      scope.launch { drawerState.close() }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = session.title,
                      style = MaterialTheme.typography.bodyMedium,
                      color = tokens.text,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (session.lastMessagePreview.isNotBlank()) {
                      Text(
                        text = session.lastMessagePreview,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.icon,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                  IconButton(onClick = { viewModel.deleteChat(session.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete chat", tint = tokens.icon, modifier = Modifier.size(18.dp))
                  }
                }
              }
            }
          }
        }
      }
    },
  ) {
    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    when (dest) {
      WorkspaceDrawerDest.CHAT -> ChatConversationScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.COLLAB -> CollabChatScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.AGENTS -> AgentManagerScreen(viewModel = viewModel, onOpenDrawer = openDrawer, onOpenProviderSetup = onOpenProviderSetup)
      WorkspaceDrawerDest.PROJECTS -> ProjectsScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.SKILLS -> SkillsScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.ARTIFACTS -> ArtifactWorkspaceScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.IMAGE_GEN -> ImageStudioScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.FILES -> FileStudioScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.CONNECTORS -> ConnectorsScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.KNOWLEDGE -> KnowledgeBaseScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
      WorkspaceDrawerDest.BROWSER -> CosmicBrowserScreen(viewModel = viewModel, onOpenDrawer = openDrawer)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatConversationScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val messages by viewModel.activeMessages.collectAsStateWithLifecycle()
  val streaming by viewModel.streamingContent.collectAsStateWithLifecycle()
  val activity by viewModel.aiActivity.collectAsStateWithLifecycle()
  val thinkHarder by viewModel.thinkHarder.collectAsStateWithLifecycle()
  val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val projects by viewModel.projects.collectAsStateWithLifecycle()
  val activeProjectId by viewModel.activeProjectId.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()

  var inputText by remember { mutableStateOf("") }
  var showSearchBar by remember { mutableStateOf(false) }
  var inChatSearch by remember { mutableStateOf("") }
  var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
  var editingDraft by remember { mutableStateOf("") }
  var showVoiceSheet by remember { mutableStateOf(false) }

  val activeAgent = remember(agents, prefs) { viewModel.activeAgent() }
  val activeProject = remember(projects, activeProjectId) { projects.firstOrNull { it.id == activeProjectId } }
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

  LaunchedEffect(messages.size, streaming) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    val chatBg = prefs?.chatBackgroundUri.orEmpty()
    if (chatBg.isNotBlank()) {
      AsyncImage(
        model = ImageRequest.Builder(context).data(chatBg).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .alpha(0.28f),
      )
    }

    Scaffold(
      containerColor = androidx.compose.ui.graphics.Color.Transparent,
      topBar = {
        TopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
          navigationIcon = {
            IconButton(
              onClick = onOpenDrawer,
              modifier = Modifier.testTag("chat_menu_button"),
            ) {
              Icon(Icons.Default.Menu, contentDescription = "Open workspace sidebar", tint = tokens.text)
            }
          },
          title = {
            Column {
              Text(
                text = activeProject?.name ?: activeAgent.name,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${activeAgent.modelId} • ${if (thinkHarder) "Think Harder ON" else "Standard"}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.primary,
                maxLines = 1,
              )
            }
          },
          actions = {
            IconButton(
              onClick = { showSearchBar = !showSearchBar },
              modifier = Modifier.testTag("chat_search_toggle"),
            ) {
              Icon(Icons.Default.Search, contentDescription = "Search conversation", tint = tokens.icon)
            }
            IconButton(
              onClick = { viewModel.toggleThinkHarder() },
              modifier = Modifier.testTag("think_harder_toggle"),
            ) {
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
                  viewModel.startVoiceChat(continuous = true)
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
    ) { innerPadding ->
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .padding(horizontal = 12.dp),
      ) {
        AnimatedVisibility(visible = showSearchBar) {
          OutlinedTextField(
            value = inChatSearch,
            onValueChange = { inChatSearch = it },
            placeholder = { Text("Filter messages in this chat...") },
            singleLine = true,
            trailingIcon = {
              IconButton(onClick = { inChatSearch = ""; showSearchBar = false }) {
                Icon(Icons.Default.Close, contentDescription = "Clear search")
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 6.dp),
          )
        }

        // Agent selector chips (address or switch active agent instantly)
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(vertical = 6.dp),
        ) {
          items(agents, key = { it.id }) { agent ->
            FilterChip(
              selected = agent.id == activeAgent.id,
              onClick = { viewModel.selectAgent(agent.id) },
              label = { Text(agent.name) },
              leadingIcon = {
                Icon(Icons.Default.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp))
              },
              modifier = Modifier.testTag("agent_chip_${agent.id}"),
            )
          }
        }

        val preset = AnimationPreset.safeValueOf(prefs?.animationPreset ?: AnimationPreset.COSMIC.name)
        JarvisWorkingHud(
          activity = activity,
          preset = preset,
          speed = (prefs?.animationSpeed ?: 1.0).toFloat(),
          intensity = (prefs?.animationIntensity ?: 1.0).toFloat(),
          customMediaUri = prefs?.customAnimationUri.orEmpty(),
          statusDetail = "${activeAgent.name} (${activeAgent.modelId}) processing...",
          onStop = { viewModel.stopGeneration() },
          modifier = Modifier.padding(bottom = 6.dp),
        )

        val visibleMessages = remember(messages, inChatSearch) {
          if (inChatSearch.isBlank()) messages
          else messages.filter { it.content.contains(inChatSearch, ignoreCase = true) || it.senderName.contains(inChatSearch, ignoreCase = true) }
        }

        LazyColumn(
          state = listState,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(vertical = 8.dp),
        ) {
          if (visibleMessages.isEmpty() && streaming == null) {
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = tokens.card.copy(alpha = 0.85f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .border(1.dp, tokens.border, RoundedCornerShape(22.dp)),
              ) {
                Column(
                  modifier = Modifier.padding(20.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    text = "Speak or type to ${activeAgent.name}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = tokens.primary,
                  )
                  Text(
                    text = "Tip: Address any agent directly like '@Friday analyze this CSV' or '@Alfred design a React dashboard artifact'.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.text,
                  )
                  LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val starters = listOf(
                      "Build an interactive HTML cosmic solar-system simulator",
                      "Compare Kotlin Coroutines vs RxJava in a Markdown table",
                      "@Friday derive the quadratic formula with math steps",
                    )
                    items(starters) { starter ->
                      AssistChip(
                        onClick = { viewModel.sendMessage(starter) },
                        label = { Text(starter.take(36) + if (starter.length > 36) "..." else "") },
                      )
                    }
                  }
                }
              }
            }
          }

          items(visibleMessages, key = { it.id }) { msg ->
            val isUser = msg.resolvedRole() == MessageRole.USER
            Box(modifier = Modifier.fillMaxWidth()) {
              Card(
                colors = CardDefaults.cardColors(
                  containerColor = if (isUser) tokens.primary.copy(alpha = 0.18f) else tokens.card.copy(alpha = 0.92f),
                ),
                modifier = Modifier
                  .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
                  .widthIn(max = 560.dp)
                  .border(
                    1.dp,
                    if (isUser) tokens.primary.copy(alpha = 0.5f) else tokens.border,
                    RoundedCornerShape(18.dp),
                  ),
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = if (isUser) "You" else "${msg.senderName} ${if (msg.modelId.isNotBlank()) "• ${msg.modelId}" else ""}",
                      style = MaterialTheme.typography.labelLarge,
                      color = if (isUser) tokens.primary else tokens.secondary,
                    )
                    Row {
                      IconButton(
                        onClick = { clipboard.setText(AnnotatedString(msg.content)) },
                        modifier = Modifier.size(32.dp),
                      ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy message", tint = tokens.icon, modifier = Modifier.size(16.dp))
                      }
                      IconButton(
                        onClick = {
                          val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, msg.content)
                          }
                          context.startActivity(Intent.createChooser(shareIntent, "Share response"))
                        },
                        modifier = Modifier.size(32.dp),
                      ) {
                        Icon(Icons.Default.Share, contentDescription = "Share message", tint = tokens.icon, modifier = Modifier.size(16.dp))
                      }
                      if (isUser) {
                        IconButton(
                          onClick = {
                            editingMessage = msg
                            editingDraft = msg.content
                          },
                          modifier = Modifier.size(32.dp),
                        ) {
                          Icon(Icons.Default.Edit, contentDescription = "Edit message", tint = tokens.icon, modifier = Modifier.size(16.dp))
                        }
                      } else {
                        IconButton(
                          onClick = { viewModel.voiceEngine.speakForAgent(msg.content, activeAgent) },
                          modifier = Modifier.size(32.dp),
                        ) {
                          Icon(Icons.Default.VolumeUp, contentDescription = "Read aloud", tint = tokens.icon, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                          onClick = { viewModel.regenerateLastResponse() },
                          modifier = Modifier.size(32.dp),
                        ) {
                          Icon(Icons.Default.Refresh, contentDescription = "Regenerate response", tint = tokens.icon, modifier = Modifier.size(16.dp))
                        }
                      }
                    }
                  }

                  if (msg.attachmentLabels.isNotEmpty()) {
                    Text(
                      text = "Attachments: ${msg.attachmentLabels.joinToString(", ")}",
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.tertiary,
                    )
                  }
                  if (msg.reasoningSummary.isNotBlank()) {
                    Text(
                      text = msg.reasoningSummary,
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.tertiary,
                    )
                  }

                  MarkdownRichContent(
                    markdown = msg.content,
                    onOpenCodeAsArtifact = { lang, code ->
                      val type = when (lang.lowercase()) {
                        "html", "htm" -> ArtifactType.HTML
                        "jsx", "tsx", "react" -> ArtifactType.REACT
                        "svg" -> ArtifactType.SVG
                        else -> ArtifactType.CODE
                      }
                      viewModel.saveArtifact(
                        ArtifactItem(
                          title = "Snippet ($lang)",
                          artifactType = type.name,
                          language = lang,
                          content = code,
                          projectId = activeProjectId.orEmpty(),
                        ),
                        updateExistingVersion = false,
                      )
                      viewModel.navigateWorkspace(WorkspaceDrawerDest.ARTIFACTS)
                    },
                  )

                  if (msg.artifactId.isNotBlank()) {
                    OutlinedButton(onClick = { viewModel.openArtifact(msg.artifactId) }) {
                      Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(6.dp))
                      Text("Open Live Artifact")
                    }
                  }
                }
              }
            }
          }

          if (streaming != null) {
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = tokens.surface),
                modifier = Modifier
                  .fillMaxWidth()
                  .border(1.dp, tokens.primary, RoundedCornerShape(18.dp)),
              ) {
                Column(modifier = Modifier.padding(14.dp)) {
                  Text("${activeAgent.name} (Streaming...)", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
                  Spacer(Modifier.height(6.dp))
                  MarkdownRichContent(markdown = streaming.orEmpty())
                }
              }
            }
          }
        }

        // Pending Attachments strip
        if (pendingAttachments.isNotEmpty()) {
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 4.dp),
          ) {
            items(pendingAttachments, key = { it.id }) { att ->
              FilterChip(
                selected = true,
                onClick = { viewModel.removePendingAttachment(att.id) },
                label = { Text("${att.label} ✕") },
              )
            }
          }
        }

        // Input Composer
        Surface(
          color = tokens.surface.copy(alpha = 0.94f),
          shape = RoundedCornerShape(22.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .border(1.dp, tokens.border, RoundedCornerShape(22.dp)),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
              modifier = Modifier.testTag("attach_media_button"),
            ) {
              Icon(Icons.Default.Image, contentDescription = "Attach image or video", tint = tokens.icon)
            }
            IconButton(
              onClick = { filePicker.launch(arrayOf("*/*")) },
              modifier = Modifier.testTag("attach_file_button"),
            ) {
              Icon(Icons.Default.AttachFile, contentDescription = "Attach document or audio", tint = tokens.icon)
            }
            OutlinedTextField(
              value = inputText,
              onValueChange = { inputText = it },
              placeholder = { Text("Ask ${activeAgent.name}...") },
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
                  val text = inputText
                  inputText = ""
                  viewModel.sendMessage(text)
                },
                modifier = Modifier.testTag("send_chat_button"),
              ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message", tint = tokens.primary)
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
          val msg = editingMessage ?: return@Button
          editingMessage = null
          viewModel.editUserMessageAndResend(msg, editingDraft)
        }) { Text("Update & Send") }
      },
      dismissButton = {
        TextButton(onClick = { editingMessage = null }) { Text("Cancel") }
      },
    )
  }

  if (showVoiceSheet) {
    val tokens = LocalCosmicTheme.current
    AlertDialog(
      onDismissRequest = {
        showVoiceSheet = false
        viewModel.voiceEngine.stopVoiceSession()
      },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Default.GraphicEq, contentDescription = null, tint = tokens.primary)
          Text("Cosmic Live Voice")
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = when {
              voiceState.listening -> "Listening... say an agent's name (e.g. '${activeAgent.wakeWord}') or speak your request."
              voiceState.speaking -> "${activeAgent.name} is speaking (speak or tap Interrupt to cut in)."
              else -> "Voice session ready."
            },
            style = MaterialTheme.typography.bodyMedium,
          )
          if (voiceState.partialTranscript.isNotBlank()) {
            Text(
              text = "\"${voiceState.partialTranscript}\"",
              style = MaterialTheme.typography.titleMedium,
              color = tokens.primary,
            )
          }
          voiceState.detectedWakeWord?.let { wake ->
            Text("Activated Agent: $wake", style = MaterialTheme.typography.labelLarge, color = tokens.tertiary)
          }
          voiceState.lastError?.let { err ->
            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
          }
        }
      },
      confirmButton = {
        Button(onClick = { viewModel.voiceEngine.interruptSpeech(); viewModel.startVoiceChat(continuous = true) }) {
          Icon(Icons.Default.Mic, contentDescription = null)
          Spacer(Modifier.width(6.dp))
          Text(if (voiceState.speaking) "Interrupt & Speak" else "Listen Again")
        }
      },
      dismissButton = {
        TextButton(onClick = {
          showVoiceSheet = false
          viewModel.voiceEngine.stopVoiceSession()
        }) {
          Icon(Icons.Default.MicOff, contentDescription = null)
          Spacer(Modifier.width(4.dp))
          Text("End Voice")
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollabChatScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val messages by viewModel.activeMessages.collectAsStateWithLifecycle()
  val progress by viewModel.collabProgress.collectAsStateWithLifecycle()
  val activity by viewModel.aiActivity.collectAsStateWithLifecycle()

  val selectedIds = remember(agents) {
    mutableStateListOf<String>().apply {
      addAll(agents.take(4).map { it.id })
    }
  }
  var collabPrompt by remember { mutableStateOf("") }
  var directAgentNote by remember { mutableStateOf("") }

  Scaffold(
    containerColor = androidx.compose.ui.graphics.Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = "Open sidebar", tint = tokens.text)
          }
        },
        title = {
          Column {
            Text("4-Agent Collab Studio", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            Text("Orchestrator + Research + Logic + Coding + Peer Review", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("Select up to 4 Collaborating Agents (${selectedIds.size}/4)", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(agents, key = { it.id }) { agent ->
          val picked = agent.id in selectedIds
          FilterChip(
            selected = picked,
            onClick = {
              if (picked) {
                if (selectedIds.size > 1) selectedIds.remove(agent.id)
              } else if (selectedIds.size < 4) {
                selectedIds.add(agent.id)
              }
            },
            label = { Text(agent.name) },
          )
        }
      }

      if (progress != null) {
        val p = progress!!
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.primary, RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(p.stage, style = MaterialTheme.typography.titleMedium, color = tokens.primary)
              IconButton(onClick = { viewModel.stopGeneration() }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Stop, contentDescription = "Stop collaboration", tint = tokens.quaternary)
              }
            }
            LinearProgressIndicator(
              progress = { (p.stepIndex.toFloat() / p.totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth(),
            )
            Text("Active: ${p.activeAgentName} • Step ${p.stepIndex}/${p.totalSteps}", style = MaterialTheme.typography.labelSmall, color = tokens.icon)
          }
        }
      }

      LazyColumn(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(messages, key = { it.id }) { msg ->
          val roleColor = when (msg.resolvedRole()) {
            MessageRole.ORCHESTRATOR -> tokens.primary
            MessageRole.AGENT -> tokens.secondary
            MessageRole.ASSISTANT -> tokens.tertiary
            else -> tokens.text
          }
          Card(
            colors = CardDefaults.cardColors(containerColor = tokens.card.copy(alpha = 0.92f)),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, roleColor.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(msg.senderName, style = MaterialTheme.typography.titleMedium, color = roleColor)
              MarkdownRichContent(markdown = msg.content)
            }
          }
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
          value = collabPrompt,
          onValueChange = { collabPrompt = it },
          placeholder = { Text("Assign complex task to 4-Agent Team...") },
          modifier = Modifier
            .weight(1f)
            .testTag("collab_task_input"),
        )
        Button(
          onClick = {
            val task = collabPrompt
            collabPrompt = ""
            viewModel.startFourAgentCollab(task, selectedIds.toList())
          },
          enabled = activity == AiActivityState.IDLE || activity == AiActivityState.COMPLETED || activity == AiActivityState.ERROR,
          modifier = Modifier.testTag("start_collab_button"),
        ) {
          Icon(Icons.Default.Hub, contentDescription = null)
          Spacer(Modifier.width(6.dp))
          Text("Launch")
        }
      }

      if (messages.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
          OutlinedTextField(
            value = directAgentNote,
            onValueChange = { directAgentNote = it },
            placeholder = { Text("Follow up with an individual agent (e.g. @Alfred revise UI)...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedButton(onClick = {
            val txt = directAgentNote
            directAgentNote = ""
            viewModel.sendMessage(txt)
          }) {
            Text("Message")
          }
        }
      }
    }
  }
}
