package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppBuilderProject
import com.example.data.model.BuilderTargetType
import com.example.data.model.MessageRole
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBuilderScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val builderProjects by viewModel.builderProjects.collectAsStateWithLifecycle()
  val builderBusy by viewModel.builderBusy.collectAsStateWithLifecycle()
  val builderProgress by viewModel.builderProgress.collectAsStateWithLifecycle()
  val apkBusy by viewModel.apkBuildBusy.collectAsStateWithLifecycle()
  val apkLog by viewModel.apkBuildLog.collectAsStateWithLifecycle()

  val activeProject = remember(builderProjects, prefs.activeBuilderProjectId) {
    builderProjects.firstOrNull { it.id == prefs.activeBuilderProjectId }
      ?: builderProjects.firstOrNull()
      ?: AppBuilderProject()
  }
  val activeAgent = remember(agents, prefs.activeAgentId) { viewModel.activeAgent() }

  var selectedTab by remember { mutableIntStateOf(0) } // 0=Build Chat, 1=Preview, 2=Code, 3=APK & Export
  var showProjectsDialog by remember { mutableStateOf(false) }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer, modifier = Modifier.testTag("builder_menu_button")) {
            Icon(Icons.Default.Menu, contentDescription = "Open chat categories", tint = tokens.text)
          }
        },
        title = {
          Column {
            Text(
              activeProject.name,
              style = MaterialTheme.typography.titleMedium,
              color = tokens.text,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "${activeProject.resolvedTargetType().label} • ${activeProject.files.size} files",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          IconButton(
            onClick = {
              viewModel.runBuilderStaticTests()
              selectedTab = 1
            },
            modifier = Modifier.testTag("builder_quick_test_btn"),
          ) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Run preview and test", tint = tokens.tertiary)
          }
          IconButton(
            onClick = { showProjectsDialog = true },
            modifier = Modifier.testTag("builder_projects_btn"),
          ) {
            Icon(Icons.Default.Folder, contentDescription = "Switch app projects", tint = tokens.icon)
          }
          IconButton(
            onClick = { viewModel.createNewBuilderProject(activeProject.resolvedTargetType()) },
            modifier = Modifier.testTag("builder_new_project_btn"),
          ) {
            Icon(Icons.Default.Add, contentDescription = "Create new app", tint = tokens.primary)
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .background(tokens.background),
    ) {
      TabRow(
        selectedTabIndex = selectedTab,
        containerColor = tokens.surface,
        contentColor = tokens.primary,
      ) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text("Build Chat", maxLines = 1) },
          modifier = Modifier.testTag("builder_tab_chat"),
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text("Preview", maxLines = 1) },
          modifier = Modifier.testTag("builder_tab_preview"),
        )
        Tab(
          selected = selectedTab == 2,
          onClick = { selectedTab = 2 },
          text = { Text("Code", maxLines = 1) },
          modifier = Modifier.testTag("builder_tab_code"),
        )
        Tab(
          selected = selectedTab == 3,
          onClick = { selectedTab = 3 },
          text = { Text("APK", maxLines = 1) },
          modifier = Modifier.testTag("builder_tab_apk"),
        )
      }

      if (builderBusy) {
        Column(modifier = Modifier.fillMaxWidth()) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = tokens.tertiary)
          builderProgress?.let { msg ->
            Text(
              msg,
              style = MaterialTheme.typography.labelSmall,
              color = tokens.tertiary,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
          }
        }
      }

      when (selectedTab) {
        0 -> BuilderChatPane(
          project = activeProject,
          agents = agents,
          selectedAgentId = activeProject.agentId.ifBlank { activeAgent.id },
          builderBusy = builderBusy,
          onSelectAgent = { agId -> viewModel.selectAgent(agId) },
          onSwitchTarget = { t -> viewModel.switchBuilderTargetType(t) },
          onSendInstruction = { prompt, agId, tType ->
            viewModel.sendBuilderInstruction(prompt, agId, tType)
          },
          onOpenPreview = { selectedTab = 1 },
          onOpenApkExport = { selectedTab = 3 },
          modifier = Modifier.weight(1f),
        )
        1 -> Box(modifier = Modifier.weight(1f)) {
          BuilderLivePreviewTab(project = activeProject, viewModel = viewModel)
        }
        2 -> Box(modifier = Modifier.weight(1f)) {
          BuilderCodeBrowserTab(project = activeProject)
        }
        3 -> Box(modifier = Modifier.weight(1f)) {
          BuilderExportApkTab(
            project = activeProject,
            apkBusy = apkBusy,
            apkLog = apkLog,
            viewModel = viewModel,
          )
        }
      }
    }
  }

  if (showProjectsDialog) {
    AlertDialog(
      onDismissRequest = { showProjectsDialog = false },
      title = { Text("App Builder Projects") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          builderProjects.forEach { proj ->
            val current = proj.id == activeProject.id
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .background(
                  if (current) tokens.primary.copy(alpha = 0.14f) else tokens.background,
                  RoundedCornerShape(10.dp),
                )
                .border(1.dp, if (current) tokens.primary else tokens.border, RoundedCornerShape(10.dp))
                .clickable {
                  viewModel.selectBuilderProject(proj.id)
                  showProjectsDialog = false
                }
                .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(proj.name, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${proj.resolvedTargetType().label} • ${proj.files.size} files", style = MaterialTheme.typography.labelSmall, color = tokens.icon)
              }
              if (builderProjects.size > 1) {
                IconButton(onClick = { viewModel.deleteBuilderProject(proj.id) }, modifier = Modifier.size(32.dp)) {
                  Icon(Icons.Default.Delete, contentDescription = "Delete project", tint = tokens.quaternary, modifier = Modifier.size(16.dp))
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          viewModel.createNewBuilderProject(activeProject.resolvedTargetType())
          showProjectsDialog = false
        }) {
          Text("+ New App")
        }
      },
      dismissButton = {
        TextButton(onClick = { showProjectsDialog = false }) { Text("Close") }
      },
    )
  }
}

@Composable
private fun BuilderChatPane(
  project: AppBuilderProject,
  agents: List<com.example.data.model.AgentProfile>,
  selectedAgentId: String,
  builderBusy: Boolean,
  onSelectAgent: (String) -> Unit,
  onSwitchTarget: (BuilderTargetType) -> Unit,
  onSendInstruction: (String, String, BuilderTargetType) -> Unit,
  onOpenPreview: () -> Unit,
  onOpenApkExport: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  var promptDraft by remember { mutableStateOf("") }
  var currentAgentId by remember(selectedAgentId) { mutableStateOf(selectedAgentId) }
  var currentTarget by remember(project.targetType) { mutableStateOf(project.resolvedTargetType()) }
  val listState = rememberLazyListState()

  LaunchedEffect(project.messages.size) {
    if (project.messages.isNotEmpty() && !listState.isScrollInProgress) {
      listState.animateScrollToItem((project.messages.size - 1).coerceAtLeast(0))
    }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    // Any Agent Switcher + Target Mode Bar
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .background(tokens.surface.copy(alpha = 0.75f))
        .padding(horizontal = 12.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        agents.forEach { ag ->
          FilterChip(
            selected = ag.id == currentAgentId,
            onClick = {
              currentAgentId = ag.id
              onSelectAgent(ag.id)
            },
            leadingIcon = { Icon(Icons.Default.SmartToy, contentDescription = null, modifier = Modifier.size(14.dp)) },
            label = { Text(ag.name, maxLines = 1) },
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = currentTarget == BuilderTargetType.ANDROID_APK,
          onClick = {
            currentTarget = BuilderTargetType.ANDROID_APK
            onSwitchTarget(BuilderTargetType.ANDROID_APK)
          },
          leadingIcon = { Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(15.dp)) },
          label = { Text("Android APK App") },
        )
        FilterChip(
          selected = currentTarget == BuilderTargetType.WEB_APP,
          onClick = {
            currentTarget = BuilderTargetType.WEB_APP
            onSwitchTarget(BuilderTargetType.WEB_APP)
          },
          leadingIcon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(15.dp)) },
          label = { Text("Web App / Game") },
        )
      }
    }

    // Build Conversation
    LazyColumn(
      state = listState,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentPadding = PaddingValues(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(project.messages, key = { it.id }) { msg ->
        val isUser = msg.role == MessageRole.USER
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        ) {
          Card(
            colors = CardDefaults.cardColors(
              containerColor = if (isUser) tokens.primary.copy(alpha = 0.22f) else tokens.surface,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .widthIn(max = 520.dp)
              .border(1.dp, if (isUser) tokens.primary.copy(alpha = 0.45f) else tokens.border, RoundedCornerShape(16.dp)),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                msg.agentName,
                style = MaterialTheme.typography.labelSmall,
                color = if (isUser) tokens.primary else tokens.tertiary,
                fontWeight = FontWeight.SemiBold,
              )
              Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
            }
          }
        }
      }

      if (project.previewHtml.isNotBlank()) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(onClick = onOpenPreview, modifier = Modifier.weight(1f).testTag("builder_chat_open_preview_btn")) {
              Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Open Live Preview")
            }
            OutlinedButton(onClick = onOpenApkExport, modifier = Modifier.weight(1f).testTag("builder_chat_open_apk_btn")) {
              Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Build .APK / .ZIP")
            }
          }
        }
      }

      if (project.buildLogSteps.isNotEmpty()) {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = tokens.surface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
              .testTag("builder_engineering_log_card"),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(Icons.Default.Code, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(16.dp))
                Text(
                  text = "Autonomous Engineering Log",
                  style = MaterialTheme.typography.labelLarge,
                  color = tokens.primary,
                )
              }
              project.buildLogSteps.forEach { step ->
                Text(
                  text = step,
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.text,
                )
              }
            }
          }
        }
      }

      item {
        project.lastTestReport?.let { rep ->
          BuilderTestReportBanner(report = rep)
        }
      }

      if (project.files.isEmpty()) {
        item {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf(
              "Build a Neon Draw & Paint Canvas studio app",
              "Build a Fitness workout & water tracker app",
              "Build a Playable Snake Arcade web game",
              "Build a Flashcard & quiz study studio app",
            ).forEach { starter ->
              AssistChip(
                onClick = {
                  onSendInstruction(starter, currentAgentId, currentTarget)
                },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text(starter.take(30) + "...") },
              )
            }
          }
        }
      }
    }

    // Composer Input Bar
    Surface(
      color = tokens.surface,
      tonalElevation = 4.dp,
      modifier = Modifier
        .fillMaxWidth()
        .imePadding(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = promptDraft,
          onValueChange = { promptDraft = it },
          placeholder = {
            Text(
              if (project.files.isEmpty()) "Describe the app or game to build..." else "Request edits, new screens, or features...",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          maxLines = 4,
          modifier = Modifier
            .weight(1f)
            .testTag("builder_prompt_input"),
        )
        IconButton(
          onClick = {
            val txt = promptDraft.trim()
            if (txt.isNotEmpty() && !builderBusy) {
              promptDraft = ""
              onSendInstruction(txt, currentAgentId, currentTarget)
            }
          },
          enabled = !builderBusy,
          modifier = Modifier.testTag("builder_send_button"),
        ) {
          Icon(
            Icons.AutoMirrored.Filled.Send,
            contentDescription = "Build with agent",
            tint = if (builderBusy) tokens.icon else tokens.primary,
          )
        }
      }
    }
  }
}
