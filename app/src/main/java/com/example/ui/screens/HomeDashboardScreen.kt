package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AnimationPreset
import com.example.data.model.HomeWidgetKind
import com.example.data.model.InbuiltWidgetType
import com.example.services.HomeWidgetRuntime
import com.example.services.OverlayStateBridge
import com.example.ui.CosmicViewModel
import com.example.ui.components.AddHomeWidgetDialog
import com.example.ui.components.CosmicOrbPreview
import com.example.ui.components.HomeWidgetCard
import com.example.ui.components.packWidgetRows
import com.example.ui.theme.LocalCosmicTheme

@Composable
fun HomeDashboardScreen(
  viewModel: CosmicViewModel,
  onOpenChat: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenSetupHub: (Int) -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val sessions by viewModel.sessions.collectAsStateWithLifecycle()
  val homeWidgets by viewModel.homeWidgets.collectAsStateWithLifecycle()
  val overlayRunning by OverlayStateBridge.isRunning.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()

  val activeAgent = remember(agents, prefs.activeAgentId) { viewModel.activeAgent() }
  val activeProvider = viewModel.activeProvider()
  val activeDb = viewModel.activeDatabase()
  val orbPreset = remember(prefs.animationPreset) { AnimationPreset.safeValueOf(prefs.animationPreset) }
  val widgetRows = remember(homeWidgets) { packWidgetRows(homeWidgets) }

  var showAddWidgetDialog by remember { mutableStateOf(false) }
  var editWidgetsMode by remember { mutableStateOf(false) }

  DisposableEffect(Unit) {
    HomeWidgetRuntime.startListening(context)
    onDispose {
      HomeWidgetRuntime.stopListening(context)
    }
  }

  LaunchedEffect(homeWidgets) {
    while (true) {
      kotlinx.coroutines.delay(60_000L)
      val now = System.currentTimeMillis()
      homeWidgets.forEach { w ->
        if (w.autoRefreshMinutes > 0 && now - w.lastUpdatedMs >= w.autoRefreshMinutes * 60_000L) {
          when {
            w.resolvedKind() == HomeWidgetKind.INBUILT && w.resolvedInbuiltType() == InbuiltWidgetType.WEATHER ->
              viewModel.refreshWeatherWidget(w.id, w.weatherCity)
            w.resolvedKind() == HomeWidgetKind.AGENT ->
              viewModel.refreshAgentWidget(w.id)
          }
        }
      }
    }
  }

  LaunchedEffect(homeWidgets) {
    while (true) {
      kotlinx.coroutines.delay(60_000L)
      val now = System.currentTimeMillis()
      homeWidgets.forEach { w ->
        if (w.autoRefreshMinutes > 0 && now - w.lastUpdatedMs >= w.autoRefreshMinutes * 60_000L) {
          when {
            w.resolvedKind() == HomeWidgetKind.INBUILT && w.resolvedInbuiltType() == InbuiltWidgetType.WEATHER ->
              viewModel.refreshWeatherWidget(w.id, w.weatherCity)
            w.resolvedKind() == HomeWidgetKind.AGENT ->
              viewModel.refreshAgentWidget(w.id)
          }
        }
      }
    }
  }

  val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) viewModel.startVoiceChat(continuous = true, toggleIfActive = true)
    else viewModel.showError("Microphone permission is needed for live voice.")
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(tokens.background),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. Top Hero Nebula Info Box (Unchanged)
    item {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(22.dp))
          .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(22.dp)),
      ) {
        Image(
          painter = painterResource(id = R.drawable.img_cosmic_hero_banner_1796532059099),
          contentDescription = "Cosmic AI nebula backdrop",
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .matchParentSize()
            .clip(RoundedCornerShape(22.dp)),
        )
        Box(
          modifier = Modifier
            .matchParentSize()
            .background(
              Brush.verticalGradient(
                listOf(tokens.background.copy(alpha = 0.55f), tokens.surface.copy(alpha = 0.92f)),
              ),
            ),
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          CosmicOrbPreview(
            preset = orbPreset,
            speed = prefs.animationSpeed,
            intensity = prefs.animationIntensity,
            customMediaUri = prefs.customMediaUri,
            isBusy = voiceState.speaking || voiceState.listening,
            size = 76.dp,
          )
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              "COSMIC AI",
              style = MaterialTheme.typography.headlineSmall,
              color = tokens.text,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "${activeAgent.name} • ${activeProvider.selectedModel}",
              style = MaterialTheme.typography.labelLarge,
              color = tokens.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "Storage: ${activeDb.displayName}",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.tertiary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    // 2. Thin Horizontal Scrollable Saved Agent Switcher Strip
    item {
      Surface(
        color = tokens.surface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
      ) {
        LazyRow(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("home_agent_switcher_strip"),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          items(agents, key = { it.id }) { ag ->
            val selected = ag.id == activeAgent.id
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) tokens.primary.copy(alpha = 0.2f) else tokens.background.copy(alpha = 0.65f))
                .border(
                  width = 1.dp,
                  color = if (selected) tokens.primary else tokens.border.copy(alpha = 0.7f),
                  shape = RoundedCornerShape(10.dp),
                )
                .clickable { viewModel.switchAgentOnHome(ag) }
                .padding(horizontal = 12.dp)
                .testTag("agent_strip_chip_${ag.id}"),
            ) {
              Box(
                modifier = Modifier
                  .size(7.dp)
                  .clip(CircleShape)
                  .background(if (selected) tokens.primary else tokens.icon.copy(alpha = 0.5f)),
              )
              Text(
                text = ag.name,
                style = MaterialTheme.typography.labelLarge.copy(
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) tokens.primary else tokens.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (selected) {
                Icon(
                  Icons.Default.Check,
                  contentDescription = "Active agent",
                  tint = tokens.primary,
                  modifier = Modifier.size(14.dp),
                )
              }
            }
          }
        }
      }
    }

    // 3. Widgets Section Header (+ Add Widget & Arrange/Resize Toggle)
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Widgets", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          Surface(
            color = tokens.surface,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.border(1.dp, tokens.border, RoundedCornerShape(8.dp)),
          ) {
            Text(
              text = "${homeWidgets.size}",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            )
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          if (homeWidgets.isNotEmpty()) {
            IconButton(
              onClick = { editWidgetsMode = !editWidgetsMode },
              modifier = Modifier
                .size(48.dp)
                .testTag("edit_widgets_button"),
            ) {
              Icon(
                Icons.Default.Tune,
                contentDescription = if (editWidgetsMode) "Done editing widgets" else "Resize and reorder widgets",
                tint = if (editWidgetsMode) tokens.tertiary else tokens.icon,
              )
            }
          }
          IconButton(
            onClick = { showAddWidgetDialog = true },
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(tokens.primary.copy(alpha = 0.16f))
              .border(1.dp, tokens.primary.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
              .testTag("add_widget_button"),
          ) {
            Icon(
              Icons.Default.Add,
              contentDescription = "Add widget",
              tint = tokens.primary,
            )
          }
        }
      }
    }

    if (homeWidgets.isEmpty()) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(16.dp))
            .clickable { showAddWidgetDialog = true },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = tokens.primary)
            Text(
              "Tap + to add Inbuilt, Web Embed, App Widgets, or Agent widgets.",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )
          }
        }
      }
    } else {
      items(
        items = widgetRows,
        key = { row -> row.joinToString("_") { it.id } },
      ) { rowWidgets ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          rowWidgets.forEach { widget ->
            HomeWidgetCard(
              widget = widget,
              editMode = editWidgetsMode,
              agents = agents,
              activeAgent = activeAgent,
              activeProvider = activeProvider,
              activeDb = activeDb,
              onLongPressEdit = { editWidgetsMode = true },
              onMoveUp = { viewModel.moveHomeWidget(widget.id, -1) },
              onMoveDown = { viewModel.moveHomeWidget(widget.id, 1) },
              onToggleSpan = {
                val nextSpan = if (widget.widthSpan >= 2) 1 else 2
                viewModel.resizeHomeWidget(widget.id, nextSpan, widget.heightDp)
              },
              onChangeHeight = { newH ->
                viewModel.resizeHomeWidget(widget.id, widget.widthSpan, newH)
              },
              onDragResize = { span, newH ->
                viewModel.resizeHomeWidget(widget.id, span, newH)
              },
              onCycleAutoRefresh = {
                val cycle = listOf(0, 15, 30, 60)
                val nextIdx = (cycle.indexOf(widget.autoRefreshMinutes) + 1) % cycle.size
                viewModel.updateHomeWidgetAutoRefresh(widget.id, cycle[nextIdx])
              },
              onDelete = { viewModel.removeHomeWidget(widget) },
              onRefreshWeather = { city -> viewModel.refreshWeatherWidget(widget.id, city) },
              onSaveNote = { note -> viewModel.updateHomeWidgetNote(widget.id, note) },
              onRefreshAgent = { viewModel.refreshAgentWidget(widget.id) },
              modifier = Modifier.weight(1f),
            )
          }
          if (rowWidgets.size == 1 && rowWidgets.first().widthSpan == 1) {
            Spacer(modifier = Modifier.weight(1f))
          }
        }
      }
    }

    // 4. Quick Action Controls
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = onOpenChat,
            colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
            modifier = Modifier
              .weight(1f)
              .height(52.dp)
              .testTag("home_open_chat_btn"),
          ) {
            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Chat & Tasks", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }

          OutlinedButton(
            onClick = {
              val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
              if (hasMic) viewModel.startVoiceChat(continuous = true, toggleIfActive = true)
              else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            modifier = Modifier
              .weight(1f)
              .height(52.dp)
              .testTag("home_voice_btn"),
          ) {
            Icon(Icons.Default.Mic, contentDescription = null, tint = if (voiceState.active) tokens.tertiary else tokens.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (voiceState.active) "Voice ON" else "Live Voice", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedButton(
            onClick = {
              if (!Settings.canDrawOverlays(context)) {
                context.startActivity(
                  Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                viewModel.showStatus("Grant 'Display over other apps' permission, then tap Floating Ball.")
              } else {
                viewModel.setFloatingBallEnabled(!overlayRunning)
              }
            },
            modifier = Modifier
              .weight(1f)
              .height(50.dp)
              .testTag("home_floating_ball_btn"),
          ) {
            Icon(Icons.Default.BubbleChart, contentDescription = null, tint = if (overlayRunning) tokens.tertiary else tokens.secondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (overlayRunning) "Ball Active" else "Floating Ball", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }

          OutlinedButton(
            onClick = { onOpenSetupHub(0) },
            modifier = Modifier
              .weight(1f)
              .height(50.dp)
              .testTag("home_setup_providers_btn"),
          ) {
            Icon(Icons.Default.Key, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("API & DB Hub", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }

    // 5. Storage & Recent Chats
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(16.dp))
          .clickable { onOpenSetupHub(1) },
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(Icons.Default.Storage, contentDescription = null, tint = tokens.tertiary)
          Column(modifier = Modifier.weight(1f)) {
            Text("Storage: ${activeDb.displayName}", style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              "Runs fast on Mobile Storage + RAM; tap to connect Supabase or any Database API.",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Icon(Icons.Default.Memory, contentDescription = null, tint = tokens.icon)
        }
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Recent Conversations", style = MaterialTheme.typography.titleMedium, color = tokens.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(onClick = onOpenSettings) {
            Text("Agents", maxLines = 1)
          }
          OutlinedButton(onClick = { viewModel.createNewSession() }) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("New Chat", maxLines = 1)
          }
        }
      }
    }

    items(sessions, key = { it.id }) { session ->
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(14.dp))
          .clickable { viewModel.selectSession(session.id) },
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = tokens.primary)
          Text(
            session.title,
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }

  if (showAddWidgetDialog) {
    AddHomeWidgetDialog(
      existingWidgets = homeWidgets,
      agents = agents,
      activeAgent = activeAgent,
      onDismiss = { showAddWidgetDialog = false },
      onConfirmAdd = { config, insertAt ->
        viewModel.addOrUpdateHomeWidget(config, insertAtIndex = insertAt)
      },
    )
  }
}
