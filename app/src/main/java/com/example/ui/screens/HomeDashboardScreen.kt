package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.provider.CalendarContract
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.BuiltInCatalog
import com.example.data.model.DashboardPage
import com.example.data.model.DashboardWidgetItem
import com.example.ui.CosmicViewModel
import com.example.ui.WorkspaceDrawerDest
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
  viewModel: CosmicViewModel,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val pages by viewModel.dashboards.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val chats by viewModel.chats.collectAsStateWithLifecycle()
  val projects by viewModel.projects.collectAsStateWithLifecycle()
  val artifacts by viewModel.artifacts.collectAsStateWithLifecycle()
  val skills by viewModel.skills.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()

  var selectedPageIdx by remember { mutableIntStateOf(0) }
  var editMode by remember { mutableStateOf(false) }
  var showAddWidgetDialog by remember { mutableStateOf(false) }
  var showNewPageDialog by remember { mutableStateOf(false) }

  val currentPage = pages.getOrNull(selectedPageIdx.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
    ?: DashboardPage(id = "page_main", pageName = "Command Center", widgetsJson = BuiltInCatalog.defaultDashboardWidgetsJson())
  val widgets = remember(currentPage.widgetsJson) { viewModel.parseWidgetsJson(currentPage.widgetsJson) }

  Box(modifier = Modifier.fillMaxSize()) {
    val homeBg = prefs?.homeWallpaperUri.orEmpty()
    if (homeBg.isNotBlank()) {
      AsyncImage(
        model = ImageRequest.Builder(context).data(homeBg).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .alpha(0.30f),
      )
    }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = {
        TopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
          title = {
            Column {
              Text("COSMIC HOME", style = MaterialTheme.typography.titleLarge, color = tokens.text)
              Text(
                text = "${currentPage.pageName} • ${agents.size} Agents • ${providers.size} Providers",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.primary,
              )
            }
          },
          actions = {
            IconButton(
              onClick = { showAddWidgetDialog = true },
              modifier = Modifier.testTag("dashboard_add_widget_button"),
            ) {
              Icon(Icons.Default.Add, contentDescription = "Add widget", tint = tokens.primary)
            }
            IconButton(
              onClick = { editMode = !editMode },
              modifier = Modifier.testTag("dashboard_edit_toggle"),
            ) {
              Icon(Icons.Default.Edit, contentDescription = "Customize dashboard", tint = if (editMode) tokens.tertiary else tokens.icon)
            }
            IconButton(onClick = { viewModel.resetPrimaryDashboard() }) {
              Icon(Icons.Default.Refresh, contentDescription = "Reset dashboard", tint = tokens.icon)
            }
          },
        )
      },
    ) { innerPadding ->
      LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Hero Command Banner
        item(span = { GridItemSpan(2) }) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(144.dp)
              .clip(RoundedCornerShape(22.dp))
              .border(1.dp, tokens.primary.copy(alpha = 0.5f), RoundedCornerShape(22.dp)),
          ) {
            Image(
              painter = painterResource(id = R.drawable.img_cosmic_hero),
              contentDescription = "Cosmic Command Center Banner",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(
                  Brush.horizontalGradient(
                    listOf(tokens.background.copy(alpha = 0.90f), tokens.background.copy(alpha = 0.45f)),
                  ),
                ),
            )
            Column(
              modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text("Active Co-Pilot: ${viewModel.activeAgent().name}", style = MaterialTheme.typography.headlineMedium, color = tokens.text)
              Text(
                "${providers.sumOf { it.requestCount }} requests • ${providers.sumOf { it.tokenCount }} tokens across ${providers.size} providers",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.primary,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT) }) {
                  Text("Open Chat")
                }
                OutlinedButton(onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.COLLAB) }) {
                  Text("4-Agent Collab")
                }
              }
            }
          }
        }

        // Multi-page Dashboard Switcher
        item(span = { GridItemSpan(2) }) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            items(pages.size) { idx ->
              val pg = pages[idx]
              FilterChip(
                selected = idx == selectedPageIdx,
                onClick = { selectedPageIdx = idx },
                label = { Text(pg.pageName) },
              )
            }
            item {
              FilterChip(
                selected = false,
                onClick = { showNewPageDialog = true },
                label = { Text("+ Page") },
              )
            }
            if (editMode && pages.size > 1) {
              item {
                FilterChip(
                  selected = false,
                  onClick = {
                    viewModel.deleteDashboardPage(currentPage.id)
                    selectedPageIdx = 0
                  },
                  label = { Text("Delete Page") },
                )
              }
            }
          }
        }

        // Per-Provider Usage Telemetry Widgets (auto-created for every configured provider)
        items(providers.size, key = { providers[it].id }) { idx ->
          val prov = providers[idx]
          Card(
            colors = CardDefaults.cardColors(containerColor = tokens.card.copy(alpha = 0.92f)),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(prov.displayName, style = MaterialTheme.typography.titleSmall, color = tokens.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Default.QueryStats, contentDescription = null, tint = tokens.tertiary, modifier = Modifier.size(16.dp))
              }
              Text(prov.selectedModel, style = MaterialTheme.typography.labelSmall, color = tokens.icon, maxLines = 1)
              Text("${prov.tokenCount} tok • ${prov.requestCount} req", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
              Text(
                "Est. $${String.format("%.4f", prov.estimatedCostUsd)} • ${prov.connectionStatus}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.tertiary,
              )
            }
          }
        }

        // Customizable Dashboard Widgets
        itemsIndexed(
          items = widgets,
          key = { _, w -> w.id },
          span = { _, w -> GridItemSpan(w.spanCols.coerceIn(1, 2)) },
        ) { idx, w ->
          DashboardWidgetCard(
            widget = w,
            editMode = editMode,
            agentsCount = agents.size,
            chatsCount = chats.size,
            projectsCount = projects.size,
            artifactsCount = artifacts.size,
            skillsCount = skills.count { it.enabled },
            totalTokens = providers.sumOf { it.tokenCount },
            onMoveUp = {
              if (idx > 0) {
                val next = widgets.toMutableList()
                val tmp = next[idx - 1]
                next[idx - 1] = next[idx]
                next[idx] = tmp
                viewModel.saveDashboardWidgets(currentPage, next)
              }
            },
            onMoveDown = {
              if (idx < widgets.lastIndex) {
                val next = widgets.toMutableList()
                val tmp = next[idx + 1]
                next[idx + 1] = next[idx]
                next[idx] = tmp
                viewModel.saveDashboardWidgets(currentPage, next)
              }
            },
            onToggleSpan = {
              val next = widgets.toMutableList()
              next[idx] = w.copy(spanCols = if (w.spanCols == 2) 1 else 2)
              viewModel.saveDashboardWidgets(currentPage, next)
            },
            onRemove = {
              val next = widgets.toMutableList().apply { removeAt(idx) }
              viewModel.saveDashboardWidgets(currentPage, next)
            },
            onClick = {
              when (w.type) {
                "AGENTS" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.AGENTS)
                "QUICK_VOICE" -> viewModel.startVoiceChat(continuous = true)
                "BROWSER_SHORTCUT" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.BROWSER)
                "RECENT_CHATS" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT)
                "PROJECTS" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.PROJECTS)
                "ARTIFACTS" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.ARTIFACTS)
                "SKILLS" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.SKILLS)
                "FILES" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.FILES)
                "USAGE_STATS" -> viewModel.navigateWorkspace(WorkspaceDrawerDest.AGENTS)
                "CALENDAR" -> {
                  val calIntent = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                  runCatching { context.startActivity(calIntent) }
                }
                "WEB_EMBED" -> {
                  if (w.url.isNotBlank()) viewModel.updateBrowserLocation(w.url, w.title)
                  viewModel.navigateWorkspace(WorkspaceDrawerDest.BROWSER)
                }
              }
            },
          )
        }
      }
    }
  }

  if (showAddWidgetDialog) {
    var customTitle by remember { mutableStateOf("Live Web Widget") }
    var customUrl by remember { mutableStateOf("https://news.ycombinator.com") }
    AlertDialog(
      onDismissRequest = { showAddWidgetDialog = false },
      title = { Text("Add Dashboard Widget") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Quick Templates", style = MaterialTheme.typography.labelLarge)
          val presets = listOf(
            DashboardWidgetItem("w_${System.currentTimeMillis()}_1", "IMAGE_GEN", "Image Studio", "Nano Banana 2.1 & DALL-E", 1),
            DashboardWidgetItem("w_${System.currentTimeMillis()}_2", "COLLAB", "4-Agent Collab", "Orchestrated problem solving", 2),
            DashboardWidgetItem("w_${System.currentTimeMillis()}_3", "AGENTS", "AI Agents", "Switch active agent", 1),
            DashboardWidgetItem("w_${System.currentTimeMillis()}_4", "ARTIFACTS", "Artifacts", "Live sandbox previews", 1),
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(presets) { p ->
              FilterChip(
                selected = false,
                onClick = {
                  val next = widgets + p.copy(id = "w_${System.currentTimeMillis()}")
                  viewModel.saveDashboardWidgets(currentPage, next)
                  showAddWidgetDialog = false
                },
                label = { Text(p.title) },
              )
            }
          }
          Text("Or Embed Custom URL Widget", style = MaterialTheme.typography.labelLarge)
          OutlinedTextField(value = customTitle, onValueChange = { customTitle = it }, label = { Text("Widget Title") })
          OutlinedTextField(value = customUrl, onValueChange = { customUrl = it }, label = { Text("HTTPS URL") })
        }
      },
      confirmButton = {
        Button(onClick = {
          if (customUrl.startsWith("https://")) {
            viewModel.addUrlAsDashboardWidget(customTitle, customUrl, spanCols = 2)
          } else {
            viewModel.showError("URL must start with https://")
          }
          showAddWidgetDialog = false
        }) { Text("Embed URL Widget") }
      },
      dismissButton = { TextButton(onClick = { showAddWidgetDialog = false }) { Text("Close") } },
    )
  }

  if (showNewPageDialog) {
    var name by remember { mutableStateOf("Focus Workspace") }
    AlertDialog(
      onDismissRequest = { showNewPageDialog = false },
      title = { Text("New Dashboard Page") },
      text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Page Name") }) },
      confirmButton = {
        Button(onClick = {
          viewModel.createDashboardPage(name)
          showNewPageDialog = false
        }) { Text("Create Page") }
      },
      dismissButton = { TextButton(onClick = { showNewPageDialog = false }) { Text("Cancel") } },
    )
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun DashboardWidgetCard(
  widget: DashboardWidgetItem,
  editMode: Boolean,
  agentsCount: Int,
  chatsCount: Int,
  projectsCount: Int,
  artifactsCount: Int,
  skillsCount: Int,
  totalTokens: Long,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onToggleSpan: () -> Unit,
  onRemove: () -> Unit,
  onClick: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val icon = when (widget.type) {
    "AGENTS" -> Icons.Default.SmartToy
    "QUICK_VOICE" -> Icons.Default.GraphicEq
    "BROWSER_SHORTCUT", "WEB_EMBED" -> Icons.Default.Public
    "PROJECTS" -> Icons.Default.Folder
    "ARTIFACTS" -> Icons.Default.Code
    "SKILLS" -> Icons.Default.Bolt
    "FILES" -> Icons.Default.Description
    "CALENDAR" -> Icons.Default.CalendarMonth
    else -> Icons.Default.QueryStats
  }

  val metricLabel = when (widget.type) {
    "AGENTS" -> "$agentsCount Active Agents"
    "RECENT_CHATS" -> "$chatsCount Saved Threads"
    "PROJECTS" -> "$projectsCount Workspaces"
    "ARTIFACTS" -> "$artifactsCount Interactive Previews"
    "SKILLS" -> "$skillsCount Enabled Skills"
    "USAGE_STATS" -> "$totalTokens Total Tokens"
    else -> widget.subtitle
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = tokens.card.copy(alpha = 0.90f)),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, tokens.border, RoundedCornerShape(18.dp))
      .clickable(enabled = !editMode, onClick = onClick),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(tokens.primary.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(icon, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(widget.title, style = MaterialTheme.typography.titleMedium, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(metricLabel, style = MaterialTheme.typography.labelSmall, color = tokens.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }

      if (widget.type == "WEB_EMBED" && widget.url.startsWith("https://")) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
        ) {
          AndroidView(
            factory = { ctx ->
              WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                webViewClient = WebViewClient()
                loadUrl(widget.url)
              }
            },
            modifier = Modifier.fillMaxSize(),
          )
        }
      }

      if (editMode) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          IconButton(onClick = onMoveUp, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.ArrowUpward, contentDescription = "Move widget up", tint = tokens.icon)
          }
          IconButton(onClick = onMoveDown, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.ArrowDownward, contentDescription = "Move widget down", tint = tokens.icon)
          }
          IconButton(onClick = onToggleSpan, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.AspectRatio, contentDescription = "Resize widget", tint = tokens.primary)
          }
          IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Remove widget", tint = tokens.quaternary)
          }
        }
      }
    }
  }
}
