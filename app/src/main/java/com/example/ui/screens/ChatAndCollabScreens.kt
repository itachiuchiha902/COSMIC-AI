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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GroupWork
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.AnimationPreset
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.model.ProviderType
import com.example.data.model.WorkspaceDrawerDest
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.components.CosmicOrbPreview
import com.example.ui.components.GeneratedMediaAttachmentCard
import com.example.ui.components.InAppVideoPlayerDialog
import com.example.ui.components.RichResponseFormatter
import com.example.ui.theme.LocalCosmicTheme
import kotlinx.coroutines.launch

@Composable
fun ChatRootWorkspace(
  viewModel: CosmicViewModel,
  onOpenSettings: () -> Unit = {},
  onOpenSetupHub: (Int) -> Unit = {},
) {
  val tokens = LocalCosmicTheme.current
  val drawerDest by viewModel.activeDrawerDest.collectAsStateWithLifecycle()
  val sessions by viewModel.sessions.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val drawerState = rememberDrawerState(DrawerValue.Closed)
  val scope = rememberCoroutineScope()

  var showDrawerSearch by remember { mutableStateOf(false) }
  var drawerSearchQuery by remember { mutableStateOf("") }

  BackHandler(enabled = drawerDest != WorkspaceDrawerDest.CHAT) {
    viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT)
  }

  ModalNavigationDrawer(
    drawerState = drawerState,
    drawerContent = {
      ModalDrawerSheet(
        drawerContainerColor = tokens.background,
        drawerContentColor = tokens.text,
        modifier = Modifier.widthIn(max = 315.dp),
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        ) {
          // 1. Drawer Top Header ("LEGEND" + Circular Search Button)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "LEGEND",
              fontSize = 23.sp,
              fontWeight = FontWeight.Bold,
              color = tokens.text,
            )
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tokens.surface)
                .border(1.dp, tokens.border, CircleShape)
                .clickable {
                  showDrawerSearch = !showDrawerSearch
                  if (!showDrawerSearch) drawerSearchQuery = ""
                }
                .testTag("drawer_search_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Default.Search, contentDescription = "Search chats", tint = tokens.text, modifier = Modifier.size(20.dp))
            }
          }

          if (showDrawerSearch) {
            OutlinedTextField(
              value = drawerSearchQuery,
              onValueChange = { drawerSearchQuery = it },
              placeholder = { Text("Search chats...") },
              singleLine = true,
              trailingIcon = {
                if (drawerSearchQuery.isNotBlank()) {
                  IconButton(onClick = { drawerSearchQuery = "" }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                  }
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            )
          }

          // 2. Top Category Items (Exact ChatGPT Drawer vertical order, LEGEND features)
          Column(modifier = Modifier.padding(horizontal = 8.dp)) {
            DrawerCategoryRow(
              icon = Icons.Default.Psychology,
              label = "LEGEND Hub",
              selected = drawerDest == WorkspaceDrawerDest.BRAIN_HUB,
              testTag = "drawer_brain_hub",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.BRAIN_HUB)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.Language,
              label = "AI Browser",
              selected = drawerDest == WorkspaceDrawerDest.BROWSER,
              testTag = "drawer_browser",
              onClick = {
                viewModel.openInBuiltInBrowser()
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.Android,
              label = "App Builder",
              selected = drawerDest == WorkspaceDrawerDest.APP_BUILDER,
              testTag = "drawer_app_builder",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.APP_BUILDER)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.SmartToy,
              label = "Agents",
              selected = drawerDest == WorkspaceDrawerDest.AGENTS,
              testTag = "drawer_agents",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.AGENTS)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.GroupWork,
              label = "Collab Roundtable",
              selected = drawerDest == WorkspaceDrawerDest.COLLAB,
              testTag = "drawer_collab",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.COLLAB)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.Folder,
              label = "Projects",
              selected = drawerDest == WorkspaceDrawerDest.PROJECTS,
              testTag = "drawer_projects",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.PROJECTS)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.Description,
              label = "Files & Videos",
              selected = drawerDest == WorkspaceDrawerDest.FILES,
              testTag = "drawer_files",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.FILES)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.Hub,
              label = "Connectors & MCP",
              selected = drawerDest == WorkspaceDrawerDest.CONNECTORS,
              testTag = "drawer_connectors",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.CONNECTORS)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.AccountCircle,
              label = "Accounts & Pages",
              selected = drawerDest == WorkspaceDrawerDest.SOCIAL_ACCOUNTS,
              testTag = "drawer_social_accounts",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.SOCIAL_ACCOUNTS)
                scope.launch { drawerState.close() }
              },
            )
            DrawerCategoryRow(
              icon = Icons.Default.Schedule,
              label = "Skills & Routines",
              selected = drawerDest == WorkspaceDrawerDest.ROUTINES || drawerDest == WorkspaceDrawerDest.SKILLS,
              testTag = "drawer_routines",
              onClick = {
                viewModel.navigateWorkspace(WorkspaceDrawerDest.ROUTINES)
                scope.launch { drawerState.close() }
              },
            )
          }

          HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = tokens.border)

          // 3. Scrollable Chat History List
          val filteredSessions = remember(sessions, drawerSearchQuery) {
            if (drawerSearchQuery.isBlank()) sessions
            else sessions.filter { it.title.contains(drawerSearchQuery, ignoreCase = true) }
          }
          LazyColumn(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            items(filteredSessions, key = { it.id }) { s ->
              val isCurrent = drawerDest == WorkspaceDrawerDest.CHAT && s.id == prefs.activeSessionId
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(if (isCurrent) tokens.surface else Color.Transparent)
                  .clickable {
                    viewModel.selectSession(s.id)
                    scope.launch { drawerState.close() }
                  }
                  .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = s.title,
                  color = if (isCurrent) tokens.primary else tokens.text,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                if (sessions.size > 1) {
                  IconButton(
                    onClick = { viewModel.deleteSession(s.id) },
                    modifier = Modifier.size(28.dp),
                  ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete chat", tint = tokens.icon, modifier = Modifier.size(16.dp))
                  }
                }
              }
            }
          }

          // 4. Pinned Bottom Footer ([Chat Pill]  [Settings Circle])
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Surface(
              color = tokens.primary,
              contentColor = tokens.background,
              shape = RoundedCornerShape(50),
              modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable {
                  viewModel.createNewSession()
                  scope.launch { drawerState.close() }
                }
                .testTag("drawer_new_chat_pill"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Chat", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
              }
            }

            Box(
              modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(tokens.surface)
                .border(1.dp, tokens.border, CircleShape)
                .clickable {
                  scope.launch { drawerState.close() }
                  onOpenSettings()
                }
                .testTag("drawer_settings_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Default.Settings, contentDescription = "Open Settings", tint = tokens.text, modifier = Modifier.size(20.dp))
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
        onOpenSetupHub = onOpenSetupHub,
      )
      WorkspaceDrawerDest.BRAIN_HUB -> BrainHubScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
        onOpenSetupHub = onOpenSetupHub,
      )
      WorkspaceDrawerDest.APP_BUILDER -> AppBuilderScreen(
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
      WorkspaceDrawerDest.CONNECTORS -> ConnectorsScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.SOCIAL_ACCOUNTS -> SocialAccountsScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
      WorkspaceDrawerDest.BROWSER -> BuiltInBrowserScreen(
        viewModel = viewModel,
        onOpenDrawer = { scope.launch { drawerState.open() } },
      )
    }
  }

  val playingVideo by viewModel.playingVideoRecord.collectAsStateWithLifecycle()
  playingVideo?.let { rec ->
    InAppVideoPlayerDialog(
      record = rec,
      onDismiss = { viewModel.dismissVideoPlayer() },
      onShare = { viewModel.shareExport(it) },
    )
  }

  val oauthAccount by viewModel.activeOAuthAccount.collectAsStateWithLifecycle()
  oauthAccount?.let { acc ->
    AccountOAuthConsentModal(
      account = acc,
      viewModel = viewModel,
      onDismiss = { viewModel.closeOAuthModalForAccount() },
    )
  }
}

@Composable
private fun DrawerCategoryRow(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(if (selected) tokens.primary.copy(alpha = 0.14f) else Color.Transparent)
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 12.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (selected) tokens.primary else tokens.text,
      modifier = Modifier.size(21.dp),
    )
    Text(
      text = label,
      color = if (selected) tokens.primary else tokens.text,
      style = MaterialTheme.typography.bodyLarge,
      fontWeight = FontWeight.Medium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatConversationScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
  onOpenSetupHub: (Int) -> Unit = {},
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val messages by viewModel.currentMessages.collectAsStateWithLifecycle()
  val streaming by viewModel.streamingText.collectAsStateWithLifecycle()
  val liveStatus by viewModel.agentLiveStatus.collectAsStateWithLifecycle()
  val attachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
  val thinkHarder by viewModel.thinkHarder.collectAsStateWithLifecycle()
  val networkAvailable by viewModel.networkAvailable.collectAsStateWithLifecycle()
  val notifications by viewModel.notifications.collectAsStateWithLifecycle()

  var inputText by remember { mutableStateOf("") }
  var showSearchBar by remember { mutableStateOf(false) }
  var inChatSearch by remember { mutableStateOf("") }
  var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
  var editingDraft by remember { mutableStateOf("") }
  var showNotificationsDialog by remember { mutableStateOf(false) }
  var showPlusToolsSheet by remember { mutableStateOf(false) }
  var showAgentModeSheet by remember { mutableStateOf(false) }
  var showTerminalDialog by remember { mutableStateOf(false) }
  val uiScope = rememberCoroutineScope()

  val activeAgent = remember(agents, prefs.activeAgentId) { viewModel.activeAgent() }
  val activeProv = remember(providers, agents, prefs.activeAgentId) { viewModel.activeProvider() }
  val hasCloudKey = remember(activeProv.id, providers) { viewModel.hasApiKey(activeProv.id) }
  val onlineActive = !prefs.forceOfflineMode && networkAvailable
  val noticeDismissed by viewModel.firebaseNoticeDismissed.collectAsStateWithLifecycle()
  val workflowSuggestion by viewModel.lastWorkflowSuggestion.collectAsStateWithLifecycle()
  val modeBadgeLabel = when {
    !onlineActive -> "LEGEND Offline"
    activeProv.resolvedType() == ProviderType.GPT6_ASTRA -> "LEGEND"
    hasCloudKey -> "Cloud AI"
    else -> "LEGEND Web"
  }
  val currentPreset = remember(prefs.animationPreset) { AnimationPreset.safeValueOf(prefs.animationPreset) }
  val listState = rememberLazyListState()

  val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) viewModel.addAttachmentFromUri(uri)
  }
  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) viewModel.addAttachmentFromUri(uri)
  }
  val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) {
      viewModel.openLiveVoiceConversation()
    } else {
      viewModel.showError("Microphone permission is required for voice chat.")
    }
  }

  val openVoiceChat = {
    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (hasMic) viewModel.openLiveVoiceConversation()
    else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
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
  val hasUserConversation = remember(messages, streaming) {
    messages.any { it.role == MessageRole.USER } || streaming != null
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

    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding(),
    ) {
      // 1. Top Floating Pill Header (Exact Screenshot 1 order: [Menu Circle] [Agent/Mode Pill] ... [New Chat Circle])
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(tokens.surface)
            .border(1.dp, tokens.border, CircleShape)
            .clickable { onOpenDrawer() }
            .testTag("chat_menu_button"),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text, modifier = Modifier.size(20.dp))
        }

        Spacer(Modifier.width(10.dp))

        Surface(
          color = tokens.primary.copy(alpha = 0.16f),
          shape = RoundedCornerShape(50),
          modifier = Modifier
            .border(1.dp, tokens.primary.copy(alpha = 0.35f), RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .clickable { showAgentModeSheet = true }
            .testTag("chat_mode_agent_pill"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(16.dp))
            Text(
              text = "${activeAgent.name} • $modeBadgeLabel",
              color = tokens.primary,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Spacer(Modifier.weight(1f))

        Box(
          modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(tokens.surface)
            .border(1.dp, tokens.border, CircleShape)
            .clickable { viewModel.createNewSession() }
            .testTag("chat_new_chat_button"),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Default.AddComment, contentDescription = "New Chat", tint = tokens.text, modifier = Modifier.size(20.dp))
        }
      }

      if (showSearchBar) {
        OutlinedTextField(
          value = inChatSearch,
          onValueChange = { inChatSearch = it },
          placeholder = { Text("Search messages...") },
          singleLine = true,
          trailingIcon = {
            IconButton(onClick = { showSearchBar = false; inChatSearch = "" }) {
              Icon(Icons.Default.Close, contentDescription = "Close search")
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        )
      }

      if (viewModel.requiresFirebaseNotice && !noticeDismissed) {
        Surface(
          color = tokens.surface,
          shape = RoundedCornerShape(14.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .testTag("chat_firebase_notice_banner"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Default.Psychology, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(16.dp))
            Text(
              text = "LEGEND active (0 API keys). Cloud Gemini requires Firebase.",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.icon,
              modifier = Modifier.weight(1f),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.BRAIN_HUB) }) {
              Text("LEGEND Hub", maxLines = 1)
            }
            IconButton(
              onClick = { viewModel.dismissFirebaseNotice() },
              modifier = Modifier.size(28.dp),
            ) {
              Icon(Icons.Default.Close, contentDescription = "Dismiss notice", tint = tokens.icon, modifier = Modifier.size(15.dp))
            }
          }
        }
      }

      workflowSuggestion?.takeIf { it.isNotBlank() }?.let { suggestion ->
        Surface(
          color = tokens.primary.copy(alpha = 0.12f),
          shape = RoundedCornerShape(14.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, tokens.primary.copy(alpha = 0.35f)),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp)
            .testTag("chat_workflow_suggestion_banner"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(16.dp))
            Text(
              text = suggestion,
              style = MaterialTheme.typography.labelSmall,
              color = tokens.text,
              modifier = Modifier.weight(1f),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            IconButton(
              onClick = { viewModel.dismissWorkflowSuggestion() },
              modifier = Modifier.size(28.dp),
            ) {
              Icon(Icons.Default.Close, contentDescription = "Dismiss workflow suggestion", tint = tokens.icon, modifier = Modifier.size(15.dp))
            }
          }
        }
      }

      // 2. Main Canvas (Start Screen matching Screenshot 1 OR active conversation stream)
      if (!hasUserConversation) {
        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
          verticalArrangement = Arrangement.Bottom,
        ) {
          Column(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(
              modifier = Modifier
                .clip(CircleShape)
                .clickable { openVoiceChat() },
            ) {
              CosmicOrbPreview(
                preset = currentPreset,
                speed = prefs.animationSpeed,
                intensity = prefs.animationIntensity,
                customMediaUri = prefs.customMediaUri,
                size = 104.dp,
              )
            }
            Spacer(Modifier.height(10.dp))
            Text(
              text = activeAgent.name,
              style = MaterialTheme.typography.titleMedium,
              color = tokens.text,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = if (onlineActive) {
                if (hasCloudKey) "Online Cloud AI + Local Brain" else "Online Web + Local Brain Ready"
              } else {
                "Offline LEGEND + Local Tasks Ready"
              },
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )
          }

          // 3 Bottom Quick Action Rows (Exact Screenshot 1 position & vertical rhythm!)
          StartActionRow(
            icon = Icons.Default.Headphones,
            label = "Start a voice chat",
            testTag = "starter_voice_chat",
            onClick = { openVoiceChat() },
          )
          StartActionRow(
            icon = Icons.Default.Image,
            label = "Build an app or generate video",
            testTag = "starter_build_app",
            onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.APP_BUILDER) },
          )
          StartActionRow(
            icon = Icons.Default.Edit,
            label = "Write, read screen, or run a task",
            testTag = "starter_write_task",
            onClick = { inputText = "Open YouTube and search relaxing music" },
          )
          Spacer(Modifier.height(10.dp))
        }
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(filteredMessages.filter { it.role != MessageRole.SYSTEM }, key = { it.id }) { msg ->
            val isUser = msg.role == MessageRole.USER
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            ) {
              Card(
                colors = CardDefaults.cardColors(
                  containerColor = when {
                    isUser -> tokens.primary.copy(alpha = if (tokens.isDark) 0.18f else 0.10f)
                    msg.isTaskLog -> tokens.secondary.copy(alpha = 0.14f)
                    else -> tokens.surface
                  },
                ),
                shape = RoundedCornerShape(if (isUser) 20.dp else 18.dp),
                modifier = Modifier
                  .widthIn(max = if (isUser) 300.dp else 560.dp)
                  .then(if (!isUser) Modifier.fillMaxWidth(0.96f) else Modifier)
                  .border(
                    width = 1.dp,
                    color = if (isUser) tokens.primary.copy(alpha = 0.40f) else tokens.primary.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(if (isUser) 20.dp else 18.dp),
                  )
                  .testTag(if (isUser) "user_message_box_${msg.id}" else "agent_response_box_${msg.id}"),
              ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                  if (!isUser) {
                    val clipboard = LocalClipboardManager.current
                    var copiedAll by remember(msg.id) { mutableStateOf(false) }
                    LaunchedEffect(copiedAll) {
                      if (copiedAll) {
                        kotlinx.coroutines.delay(1500)
                        copiedAll = false
                      }
                    }
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.primary.copy(alpha = if (tokens.isDark) 0.12f else 0.07f))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                      ) {
                        Box(
                          modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(tokens.primary),
                        )
                        Text(
                          msg.agentName,
                          style = MaterialTheme.typography.labelLarge,
                          color = tokens.primary,
                          fontWeight = FontWeight.Bold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                          onClick = {
                            clipboard.setText(AnnotatedString(msg.text))
                            copiedAll = true
                          },
                          modifier = Modifier.size(30.dp),
                        ) {
                          Icon(
                            imageVector = if (copiedAll) Icons.Default.Check else Icons.Default.ContentCopy,
                            contentDescription = "Copy response",
                            tint = if (copiedAll) tokens.tertiary else tokens.icon,
                            modifier = Modifier.size(15.dp),
                          )
                        }
                        IconButton(
                          onClick = { viewModel.voiceEngine.speakForAgent(msg.text, activeAgent, activeProv) },
                          modifier = Modifier.size(30.dp),
                        ) {
                          Icon(Icons.Default.VolumeUp, contentDescription = "Read aloud", tint = tokens.icon, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                          onClick = { viewModel.rateAssistantMessage(msg, true) },
                          modifier = Modifier
                            .size(30.dp)
                            .testTag("rate_up_${msg.id}"),
                        ) {
                          Icon(Icons.Default.ThumbUp, contentDescription = "Rate helpful", tint = tokens.icon, modifier = Modifier.size(15.dp))
                        }
                        IconButton(
                          onClick = { viewModel.rateAssistantMessage(msg, false) },
                          modifier = Modifier
                            .size(30.dp)
                            .testTag("rate_down_${msg.id}"),
                        ) {
                          Icon(Icons.Default.ThumbDown, contentDescription = "Rate needs improvement", tint = tokens.icon, modifier = Modifier.size(15.dp))
                        }
                        IconButton(
                          onClick = { viewModel.exportDocument("legend_reply", msg.text, ExportFileFormat.MARKDOWN) },
                          modifier = Modifier.size(30.dp),
                        ) {
                          Icon(Icons.Default.Description, contentDescription = "Save to Files", tint = tokens.icon, modifier = Modifier.size(16.dp))
                        }
                      }
                    }
                    HorizontalDivider(color = tokens.border, thickness = 0.8.dp)
                  }

                  Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    if (isUser) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        IconButton(
                          onClick = {
                            editingMessage = msg
                            editingDraft = msg.text
                          },
                          modifier = Modifier.size(24.dp),
                        ) {
                          Icon(Icons.Default.Edit, contentDescription = "Edit prompt", tint = tokens.icon, modifier = Modifier.size(14.dp))
                        }
                      }
                      RichResponseFormatter(text = msg.text, tokens = tokens)
                    } else {
                      SelectionContainer {
                        RichResponseFormatter(text = msg.text, tokens = tokens)
                      }
                    }

                    if (!isUser && msg.builderProjectId.isNotBlank()) {
                      OutlinedButton(
                        onClick = { viewModel.openBuiltProjectPreview(msg.builderProjectId) },
                        modifier = Modifier
                          .fillMaxWidth()
                          .testTag("chat_open_built_preview_${msg.id}"),
                      ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Live Preview & Code")
                      }
                    }

                    if (msg.generatedFilePath.isNotBlank()) {
                      GeneratedMediaAttachmentCard(
                        fileName = msg.generatedFileName.ifBlank { "generated_output" },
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
          }

          if (!streaming.isNullOrBlank()) {
            item(key = "live_streaming_reply") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
              ) {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  shape = RoundedCornerShape(18.dp),
                  modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(0.96f)
                    .border(1.dp, tokens.primary.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                ) {
                  Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.primary.copy(alpha = if (tokens.isDark) 0.12f else 0.07f))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Box(
                        modifier = Modifier
                          .size(8.dp)
                          .clip(CircleShape)
                          .background(tokens.primary),
                      )
                      Text(
                        activeAgent.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.primary,
                        fontWeight = FontWeight.Bold,
                      )
                    }
                    HorizontalDivider(color = tokens.border, thickness = 0.8.dp)
                    Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                      RichResponseFormatter(text = streaming.orEmpty(), tokens = tokens)
                    }
                  }
                }
              }
            }
          }
        }
      }

      // 3. Bottom Composer Pill (Exact Screenshot 1 bottom bar: [+] [Ask Legend] [Mic] [Waveform/Send])
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (!liveStatus.isNullOrBlank()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.Center,
          ) {
            Surface(
              color = tokens.surface,
              shape = RoundedCornerShape(20.dp),
              shadowElevation = 2.dp,
              modifier = Modifier.border(1.dp, tokens.primary.copy(alpha = 0.4f), RoundedCornerShape(20.dp)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tokens.primary),
                )
                Text(
                  text = liveStatus.orEmpty(),
                  style = MaterialTheme.typography.labelMedium,
                  color = tokens.primary,
                )
              }
            }
          }
        }
        if (attachments.isNotEmpty() || thinkHarder) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (thinkHarder) {
              AssistChip(
                onClick = { viewModel.toggleThinkHarder() },
                label = { Text("Think Harder ON ✕", maxLines = 1) },
              )
            }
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
            .clip(RoundedCornerShape(30.dp))
            .background(tokens.surface)
            .border(1.dp, tokens.border, RoundedCornerShape(30.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          IconButton(
            onClick = { showPlusToolsSheet = true },
            modifier = Modifier
              .size(40.dp)
              .testTag("chat_plus_menu_button"),
          ) {
            Icon(Icons.Default.Add, contentDescription = "Tools and attachments", tint = tokens.text)
          }

          Box(
            modifier = Modifier
              .weight(1f)
              .padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (inputText.isEmpty()) {
              Text(
                text = "Ask ${activeAgent.name}",
                color = tokens.icon,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            BasicTextField(
              value = inputText,
              onValueChange = { inputText = it },
              textStyle = MaterialTheme.typography.bodyLarge.copy(color = tokens.text),
              cursorBrush = SolidColor(tokens.primary),
              maxLines = 4,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
              keyboardActions = KeyboardActions(
                onSend = {
                  if (inputText.isNotBlank() || attachments.isNotEmpty()) {
                    val prompt = inputText
                    inputText = ""
                    viewModel.sendMessage(prompt)
                  }
                },
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("chat_prompt_input"),
            )
          }

          IconButton(
            onClick = { openVoiceChat() },
            modifier = Modifier
              .size(38.dp)
              .testTag("chat_mic_button"),
          ) {
            Icon(Icons.Default.Mic, contentDescription = "Voice dictation", tint = tokens.text)
          }

          if (streaming != null) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tokens.quaternary)
                .clickable { viewModel.stopGeneration() },
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Default.Stop, contentDescription = "Stop generating", tint = tokens.background, modifier = Modifier.size(20.dp))
            }
          } else if (inputText.isNotBlank() || attachments.isNotEmpty()) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tokens.primary)
                .clickable {
                  val prompt = inputText
                  inputText = ""
                  viewModel.sendMessage(prompt)
                }
                .testTag("send_chat_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = tokens.background, modifier = Modifier.size(19.dp))
            }
          } else {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tokens.primary)
                .clickable { openVoiceChat() }
                .testTag("open_voice_chat_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.Default.GraphicEq, contentDescription = "Voice chat", tint = tokens.background, modifier = Modifier.size(20.dp))
            }
          }
        }
      }
    }
  }

  // Plus (+) Tools & Attachments Sheet
  if (showPlusToolsSheet) {
    ModalBottomSheet(
      onDismissRequest = { showPlusToolsSheet = false },
      containerColor = tokens.surface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp, vertical = 10.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text("Tools & Attachments", style = MaterialTheme.typography.titleMedium, color = tokens.text, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          OutlinedButton(
            onClick = {
              showPlusToolsSheet = false
              mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            modifier = Modifier.weight(1f).testTag("attach_media_button"),
          ) {
            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Photos")
          }
          OutlinedButton(
            onClick = {
              showPlusToolsSheet = false
              filePicker.launch(arrayOf("*/*"))
            },
            modifier = Modifier.weight(1f).testTag("attach_file_button"),
          ) {
            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Files")
          }
        }
        SheetOptionRow(
          icon = Icons.Default.Psychology,
          title = "Think Harder",
          subtitle = if (thinkHarder) "Enabled for deep reasoning" else "Tap to enable deeper answers",
          testTag = "think_harder_toggle",
          onClick = {
            viewModel.toggleThinkHarder()
            showPlusToolsSheet = false
          },
        )
        SheetOptionRow(
          icon = Icons.Default.Search,
          title = "Search This Chat",
          subtitle = "Filter messages in current session",
          testTag = "chat_search_toggle",
          onClick = {
            showSearchBar = !showSearchBar
            showPlusToolsSheet = false
          },
        )
        SheetOptionRow(
          icon = Icons.Default.Notifications,
          title = "Notifications & Quick Reply",
          subtitle = "${notifications.size} captured alerts",
          testTag = "chat_notifications_button",
          onClick = {
            showPlusToolsSheet = false
            showNotificationsDialog = true
          },
        )
        SheetOptionRow(
          icon = Icons.Default.Psychology,
          title = "LEGEND Hub",
          subtitle = "Reasoning level, memory vault, autonomous tasks & local GGUF",
          testTag = "cat_chip_brain_hub",
          onClick = {
            showPlusToolsSheet = false
            viewModel.navigateWorkspace(WorkspaceDrawerDest.BRAIN_HUB)
          },
        )
        SheetOptionRow(
          icon = Icons.Default.Language,
          title = "Built-In AI Browser",
          subtitle = "Browse real websites with tabs, incognito & integrated AI page reader",
          testTag = "cat_chip_browser",
          onClick = {
            showPlusToolsSheet = false
            viewModel.openInBuiltInBrowser()
          },
        )
        SheetOptionRow(
          icon = Icons.Default.Terminal,
          title = "Codex Terminal Sandbox",
          subtitle = "Run ls, grep, check, calc & web lookups in workspace",
          testTag = "cat_chip_codex_terminal",
          onClick = {
            showPlusToolsSheet = false
            showTerminalDialog = true
          },
        )
        SheetOptionRow(
          icon = Icons.Default.Android,
          title = "Application Builder",
          subtitle = "Create Android APK / Web apps with live preview",
          testTag = "cat_chip_app_builder",
          onClick = {
            showPlusToolsSheet = false
            viewModel.navigateWorkspace(WorkspaceDrawerDest.APP_BUILDER)
          },
        )
        SheetOptionRow(
          icon = Icons.Default.GroupWork,
          title = "Multi-Agent Roundtable",
          subtitle = "Discuss topics across multiple saved agents",
          testTag = "cat_chip_collab",
          onClick = {
            showPlusToolsSheet = false
            viewModel.navigateWorkspace(WorkspaceDrawerDest.COLLAB)
          },
        )
        SheetOptionRow(
          icon = Icons.Default.Hub,
          title = "Plugins & MCP Connectors",
          subtitle = "Connect GitHub, Notion, MCP servers & URLs with agent permissions",
          testTag = "cat_chip_connectors",
          onClick = {
            showPlusToolsSheet = false
            viewModel.navigateWorkspace(WorkspaceDrawerDest.CONNECTORS)
          },
        )
        SheetOptionRow(
          icon = Icons.Default.AccountCircle,
          title = "Social & Page Accounts",
          subtitle = "Connect Instagram, X, Facebook, or custom page via ID/Password",
          testTag = "cat_chip_social_accounts",
          onClick = {
            showPlusToolsSheet = false
            viewModel.navigateWorkspace(WorkspaceDrawerDest.SOCIAL_ACCOUNTS)
          },
        )
        Spacer(Modifier.height(10.dp))
      }
    }
  }

  // Top Pill Agent & Hybrid Online/Offline Switcher Sheet
  if (showAgentModeSheet) {
    ModalBottomSheet(
      onDismissRequest = { showAgentModeSheet = false },
      containerColor = tokens.surface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp, vertical = 10.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("AI Mode & Active Agent", style = MaterialTheme.typography.titleMedium, color = tokens.text, fontWeight = FontWeight.SemiBold)

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp))
            .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = when {
              !onlineActive -> Icons.Default.WifiOff
              hasCloudKey -> Icons.Default.CloudDone
              else -> Icons.Default.Public
            },
            contentDescription = null,
            tint = tokens.primary,
          )
          Spacer(Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              if (prefs.forceOfflineMode) "Offline Mode Only" else "Hybrid Online + Offline",
              style = MaterialTheme.typography.titleSmall,
              color = tokens.text,
            )
            Text(
              if (prefs.forceOfflineMode) "Using local brain & offline commands"
              else if (hasCloudKey) "Using ${activeProv.displayName} (${activeProv.selectedModel})"
              else "Live web lookup + offline brain active",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )
          }
          Switch(
            checked = !prefs.forceOfflineMode,
            onCheckedChange = { wantOnline -> viewModel.toggleForceOfflineMode(!wantOnline) },
            modifier = Modifier.testTag("chat_hybrid_online_switch"),
          )
        }

        Button(
          onClick = {
            showAgentModeSheet = false
            onOpenSetupHub(0)
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(if (hasCloudKey) "Manage API Keys (${activeProv.displayName})" else "Add API Key for Cloud LLM")
        }

        Text("Switch Agent", style = MaterialTheme.typography.labelLarge, color = tokens.icon)
        agents.forEach { ag ->
          val selected = ag.id == activeAgent.id
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(if (selected) tokens.primary.copy(alpha = 0.14f) else Color.Transparent)
              .clickable {
                viewModel.selectAgent(ag.id)
                showAgentModeSheet = false
              }
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.SmartToy, contentDescription = null, tint = if (selected) tokens.primary else tokens.icon, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(ag.name, color = tokens.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
              Text("Wake: ${ag.wakeWord} • ${ag.voiceName}", color = tokens.icon, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (selected) {
              Icon(Icons.Default.Check, contentDescription = "Active", tint = tokens.primary)
            }
          }
        }
        Spacer(Modifier.height(10.dp))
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

  if (showNotificationsDialog) {
    NotificationsInboxDialog(viewModel = viewModel, onDismiss = { showNotificationsDialog = false })
  }

  if (showTerminalDialog) {
    var cmdInput by remember { mutableStateOf("ls") }
    var terminalLog by remember {
      mutableStateOf("Codex Workspace ready.\nCommands: ls, find, mkdir, write, cat, grep, check, calc, search, fetch, sysinfo")
    }
    var runningCmd by remember { mutableStateOf(false) }

    AlertDialog(
      onDismissRequest = { if (!runningCmd) showTerminalDialog = false },
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Default.Terminal, contentDescription = null, tint = tokens.primary)
          Text("Codex Terminal Sandbox")
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(210.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(Color(0xFF0E1116))
              .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
              .padding(10.dp),
          ) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
              item {
                Text(
                  text = terminalLog,
                  style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                  color = Color(0xFFD8F3DC),
                )
              }
            }
          }
          OutlinedTextField(
            value = cmdInput,
            onValueChange = { cmdInput = it },
            label = { Text("Command") },
            singleLine = true,
            enabled = !runningCmd,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("codex_terminal_input"),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = !runningCmd && cmdInput.isNotBlank(),
          onClick = {
            val entered = cmdInput.trim()
            runningCmd = true
            uiScope.launch {
              val (ok, output) = viewModel.runAgentTerminalCommand(entered)
              val statusTag = if (ok) "OK" else "ERR"
              terminalLog = (terminalLog + "\n\n$ $entered [$statusTag]\n$output").takeLast(6000)
              runningCmd = false
            }
          },
          modifier = Modifier.testTag("codex_terminal_run_button"),
        ) {
          Text(if (runningCmd) "Running..." else "Run")
        }
      },
      dismissButton = {
        TextButton(onClick = { if (!runningCmd) showTerminalDialog = false }) { Text("Close") }
      },
    )
  }
}

@Composable
private fun StartActionRow(
  icon: ImageVector,
  label: String,
  testTag: String,
  onClick: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp, vertical = 11.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Icon(icon, contentDescription = null, tint = tokens.icon, modifier = Modifier.size(21.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = tokens.text,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun SheetOptionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  testTag: String,
  onClick: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 10.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(icon, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(20.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.text)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}
