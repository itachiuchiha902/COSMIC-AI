package com.example.ui.components

import android.app.Activity
import android.appwidget.AppWidgetManager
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.example.data.model.AgentProfile
import com.example.data.model.HomeWidgetConfig
import com.example.data.model.HomeWidgetKind
import com.example.data.model.InbuiltWidgetType
import com.example.services.HomeWidgetRuntime
import com.example.services.InstalledAppWidgetItem
import com.example.ui.theme.LocalCosmicTheme

@Composable
fun AddHomeWidgetDialog(
  existingWidgets: List<HomeWidgetConfig>,
  agents: List<AgentProfile>,
  activeAgent: AgentProfile,
  onDismiss: () -> Unit,
  onConfirmAdd: (HomeWidgetConfig, Int) -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current

  var step by remember { mutableIntStateOf(0) } // 0 = Choose & Configure, 1 = Place & Resize
  var selectedKind by remember { mutableStateOf(HomeWidgetKind.INBUILT) }

  // Inbuilt config state
  var selectedInbuilt by remember { mutableStateOf(InbuiltWidgetType.WEATHER) }
  var weatherCity by remember { mutableStateOf("New Delhi") }
  var quickNoteDraft by remember { mutableStateOf("") }

  // Web Embed config state
  var webTitle by remember { mutableStateOf("YouTube") }
  var webUrl by remember { mutableStateOf("https://m.youtube.com") }

  // Apps Widgets config state
  val installedAppWidgets = remember { HomeWidgetRuntime.loadInstalledWidgetProviders(context) }
  var appSearch by remember { mutableStateOf("") }
  var selectedAppWidget by remember { mutableStateOf<InstalledAppWidgetItem?>(installedAppWidgets.firstOrNull()) }

  // Agent & Auto-Refresh config state
  var chosenAgentId by remember { mutableStateOf(activeAgent.id) }
  var agentWidgetTitle by remember { mutableStateOf("Daily AI Brief") }
  var agentPrompt by remember { mutableStateOf("Give me a crisp 3-bullet summary of productivity focus tips for today.") }
  var autoRefreshMinutes by remember { mutableIntStateOf(0) }

  // Step 2: Placement & Resize state
  var insertIndex by remember { mutableIntStateOf(existingWidgets.size) }
  var widthSpan by remember { mutableIntStateOf(1) }
  var heightDp by remember { mutableFloatStateOf(175f) }

  var pendingBindWidgetId by remember { mutableIntStateOf(-1) }
  var pendingConfigToSave by remember { mutableStateOf<HomeWidgetConfig?>(null) }

  val appWidgetBindLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult(),
  ) { result ->
    val cfg = pendingConfigToSave
    if (result.resultCode == Activity.RESULT_OK && cfg != null && pendingBindWidgetId > 0) {
      HomeWidgetRuntime.launchConfigureIfNeeded(context as? Activity, context, pendingBindWidgetId)
      onConfirmAdd(cfg.copy(appWidgetId = pendingBindWidgetId), insertIndex)
      onDismiss()
    } else if (pendingBindWidgetId > 0) {
      HomeWidgetRuntime.deleteAppWidgetId(context, pendingBindWidgetId)
      pendingBindWidgetId = -1
      pendingConfigToSave = null
    }
  }

  fun buildDraftConfig(): HomeWidgetConfig {
    return when (selectedKind) {
      HomeWidgetKind.INBUILT -> HomeWidgetConfig(
        title = selectedInbuilt.label,
        kind = HomeWidgetKind.INBUILT.name,
        inbuiltType = selectedInbuilt.name,
        weatherCity = weatherCity.trim().ifBlank { "New Delhi" },
        noteText = quickNoteDraft.trim(),
        widthSpan = widthSpan,
        heightDp = heightDp.toInt(),
        orderIndex = insertIndex,
        autoRefreshMinutes = if (selectedInbuilt == InbuiltWidgetType.WEATHER) autoRefreshMinutes else 0,
      )
      HomeWidgetKind.WEB_EMBED -> HomeWidgetConfig(
        title = webTitle.trim().ifBlank { "Web Embed" },
        kind = HomeWidgetKind.WEB_EMBED.name,
        webUrl = webUrl.trim().ifBlank { "https://www.google.com" },
        widthSpan = widthSpan,
        heightDp = heightDp.toInt(),
        orderIndex = insertIndex,
      )
      HomeWidgetKind.APP_WIDGET -> {
        val chosen = selectedAppWidget
        HomeWidgetConfig(
          title = chosen?.label ?: "App Widget",
          kind = HomeWidgetKind.APP_WIDGET.name,
          appWidgetProviderPackage = chosen?.packageName.orEmpty(),
          appWidgetProviderClass = chosen?.className.orEmpty(),
          appWidgetLabel = chosen?.label ?: "App Widget",
          widthSpan = widthSpan,
          heightDp = heightDp.toInt(),
          orderIndex = insertIndex,
        )
      }
      HomeWidgetKind.AGENT -> HomeWidgetConfig(
        title = agentWidgetTitle.trim().ifBlank { "AI Widget" },
        kind = HomeWidgetKind.AGENT.name,
        agentId = chosenAgentId,
        agentPrompt = agentPrompt.trim(),
        widthSpan = widthSpan,
        heightDp = heightDp.toInt(),
        orderIndex = insertIndex,
        autoRefreshMinutes = autoRefreshMinutes,
      )
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = tokens.surface,
      shape = RoundedCornerShape(24.dp),
      modifier = Modifier
        .fillMaxWidth(0.94f)
        .widthIn(max = 580.dp)
        .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(24.dp)),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(16.dp)
          .heightIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (step == 0) "Add Home Widget" else "Place & Resize on Home",
              style = MaterialTheme.typography.titleLarge,
              color = tokens.text,
            )
            Text(
              text = if (step == 0) "Choose Inbuilt, Web Embed, Apps Widgets, or Agent"
              else "Pick position & dimensions, then tap Confirm",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = tokens.icon)
          }
        }

        if (step == 0) {
          // 4 Category Selector Pills
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
          ) {
            items(HomeWidgetKind.entries) { kind ->
              val selected = selectedKind == kind
              val icon = when (kind) {
                HomeWidgetKind.INBUILT -> Icons.Default.Tune
                HomeWidgetKind.WEB_EMBED -> Icons.Default.Language
                HomeWidgetKind.APP_WIDGET -> Icons.Default.Widgets
                HomeWidgetKind.AGENT -> Icons.Default.AutoAwesome
              }
              FilterChip(
                selected = selected,
                onClick = {
                  selectedKind = kind
                  if (kind == HomeWidgetKind.WEB_EMBED || kind == HomeWidgetKind.AGENT) {
                    widthSpan = 2
                    heightDp = 220f
                  } else if (kind == HomeWidgetKind.APP_WIDGET && selectedAppWidget != null) {
                    widthSpan = if ((selectedAppWidget?.minWidthDp ?: 140) > 190) 2 else 1
                    heightDp = (selectedAppWidget?.minHeightDp ?: 170).toFloat().coerceIn(130f, 360f)
                  }
                },
                label = { Text(kind.label, maxLines = 1) },
                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("widget_kind_${kind.name}"),
              )
            }
          }

          Column(
            modifier = Modifier
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            when (selectedKind) {
              HomeWidgetKind.INBUILT -> {
                InbuiltWidgetType.entries.forEach { inbuilt ->
                  val active = selectedInbuilt == inbuilt
                  Card(
                    colors = CardDefaults.cardColors(
                      containerColor = if (active) tokens.primary.copy(alpha = 0.14f) else tokens.background,
                    ),
                    modifier = Modifier
                      .fillMaxWidth()
                      .border(1.dp, if (active) tokens.primary else tokens.border, RoundedCornerShape(14.dp))
                      .clickable {
                        selectedInbuilt = inbuilt
                        widthSpan = if (inbuilt == InbuiltWidgetType.WEATHER || inbuilt == InbuiltWidgetType.SYSTEM_STATUS) 2 else 1
                        heightDp = if (inbuilt == InbuiltWidgetType.CLOCK || inbuilt == InbuiltWidgetType.CALENDAR) 156f else 184f
                      },
                  ) {
                    Row(
                      modifier = Modifier.padding(12.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(inbuilt.label, style = MaterialTheme.typography.titleSmall, color = tokens.text)
                        Text(inbuilt.subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                      }
                      if (active) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = tokens.primary)
                      }
                    }
                  }
                }
                if (selectedInbuilt == InbuiltWidgetType.WEATHER) {
                  OutlinedTextField(
                    value = weatherCity,
                    onValueChange = { weatherCity = it },
                    label = { Text("City Name (Live Weather)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  Text("Auto-Refresh Interval", style = MaterialTheme.typography.labelMedium, color = tokens.primary)
                  LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0 to "Manual", 15 to "15m", 30 to "30m", 60 to "60m")) { (mins, lbl) ->
                      FilterChip(
                        selected = autoRefreshMinutes == mins,
                        onClick = { autoRefreshMinutes = mins },
                        label = { Text(lbl) },
                      )
                    }
                  }
                } else if (selectedInbuilt == InbuiltWidgetType.QUICK_NOTES) {
                  OutlinedTextField(
                    value = quickNoteDraft,
                    onValueChange = { quickNoteDraft = it },
                    label = { Text("Initial Note Text (Optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
              }

              HomeWidgetKind.WEB_EMBED -> {
                OutlinedTextField(
                  value = webTitle,
                  onValueChange = { webTitle = it },
                  label = { Text("Widget Title") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = webUrl,
                  onValueChange = { webUrl = it },
                  label = { Text("Website URL (https://...)") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                Text("Quick Web Embeds", style = MaterialTheme.typography.labelMedium, color = tokens.icon)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  val presets = listOf(
                    "YouTube" to "https://m.youtube.com",
                    "Google" to "https://www.google.com",
                    "Wikipedia" to "https://en.m.wikipedia.org",
                    "TradingView" to "https://www.tradingview.com/markets/",
                  )
                  items(presets) { (label, url) ->
                    FilterChip(
                      selected = webUrl == url,
                      onClick = {
                        webTitle = label
                        webUrl = url
                      },
                      label = { Text(label) },
                    )
                  }
                }
              }

              HomeWidgetKind.APP_WIDGET -> {
                OutlinedTextField(
                  value = appSearch,
                  onValueChange = { appSearch = it },
                  label = { Text("Search installed app widgets") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                val filtered = remember(appSearch, installedAppWidgets) {
                  val q = appSearch.trim().lowercase()
                  if (q.isBlank()) installedAppWidgets
                  else installedAppWidgets.filter {
                    it.label.lowercase().contains(q) || it.appName.lowercase().contains(q)
                  }
                }
                if (filtered.isEmpty()) {
                  Text(
                    "No third-party app widgets found on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.icon,
                    modifier = Modifier.padding(12.dp),
                  )
                } else {
                  filtered.take(25).forEach { item ->
                    val chosen = selectedAppWidget?.componentName == item.componentName
                    val iconBmp = remember(item.packageName, item.className) {
                      runCatching { item.icon?.toBitmap(64, 64)?.asImageBitmap() }.getOrNull()
                    }
                    Card(
                      colors = CardDefaults.cardColors(
                        containerColor = if (chosen) tokens.primary.copy(alpha = 0.14f) else tokens.background,
                      ),
                      modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (chosen) tokens.primary else tokens.border, RoundedCornerShape(14.dp))
                        .clickable {
                          selectedAppWidget = item
                          widthSpan = if (item.minWidthDp > 190) 2 else 1
                          heightDp = item.minHeightDp.toFloat().coerceIn(130f, 360f)
                        },
                    ) {
                      Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                      ) {
                        if (iconBmp != null) {
                          Image(
                            bitmap = iconBmp,
                            contentDescription = item.appName,
                            modifier = Modifier
                              .size(34.dp)
                              .clip(RoundedCornerShape(8.dp)),
                          )
                        } else {
                          Icon(Icons.Default.Widgets, contentDescription = null, tint = tokens.secondary)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                          Text(item.label, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                          Text("${item.appName} • ~${item.minWidthDp}x${item.minHeightDp}dp", style = MaterialTheme.typography.bodySmall, color = tokens.icon, maxLines = 1)
                        }
                        if (chosen) Icon(Icons.Default.Check, contentDescription = null, tint = tokens.primary)
                      }
                    }
                  }
                }
              }

              HomeWidgetKind.AGENT -> {
                Text("Select AI Agent", style = MaterialTheme.typography.labelMedium, color = tokens.primary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  items(agents, key = { it.id }) { ag ->
                    FilterChip(
                      selected = chosenAgentId == ag.id,
                      onClick = { chosenAgentId = ag.id },
                      label = { Text(ag.name) },
                      leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) },
                    )
                  }
                }
                OutlinedTextField(
                  value = agentWidgetTitle,
                  onValueChange = { agentWidgetTitle = it },
                  label = { Text("Widget Title") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = agentPrompt,
                  onValueChange = { agentPrompt = it },
                  label = { Text("What should this Agent show on Home?") },
                  minLines = 3,
                  modifier = Modifier.fillMaxWidth(),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  val templates = listOf(
                    "Focus Plan" to "Give 3 short priority focus actions for today.",
                    "Daily Quote" to "Write 1 short inspiring quote with 1 practical takeaway.",
                    "Hindi-English Word" to "Teach 1 useful Hindi-English daily phrase with example.",
                  )
                  items(templates) { (tTitle, tPrompt) ->
                    FilterChip(
                      selected = agentPrompt == tPrompt,
                      onClick = {
                        agentWidgetTitle = tTitle
                        agentPrompt = tPrompt
                      },
                      label = { Text(tTitle) },
                    )
                  }
                }
                Text("Auto-Refresh Interval", style = MaterialTheme.typography.labelMedium, color = tokens.primary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  items(listOf(0 to "Manual", 15 to "15m", 30 to "30m", 60 to "60m")) { (mins, lbl) ->
                    FilterChip(
                      selected = autoRefreshMinutes == mins,
                      onClick = { autoRefreshMinutes = mins },
                      label = { Text(lbl) },
                    )
                  }
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = onDismiss,
              modifier = Modifier
                .weight(1f)
                .height(48.dp),
            ) { Text("Cancel") }
            Button(
              onClick = { step = 1 },
              enabled = selectedKind != HomeWidgetKind.APP_WIDGET || selectedAppWidget != null,
              colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
              modifier = Modifier
                .weight(1.4f)
                .height(48.dp)
                .testTag("widget_next_place_resize_btn"),
            ) {
              Text("Next: Place & Resize")
            }
          }
        } else {
          // STEP 2: VISUAL HOME PLACEMENT & RESIZE + CONFIRM
          val draft = buildDraftConfig()
          Column(
            modifier = Modifier
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            // Live Minimap Preview of Home Layout
            Card(
              colors = CardDefaults.cardColors(containerColor = tokens.background),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(16.dp)),
            ) {
              Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(tokens.surface),
                  contentAlignment = Alignment.CenterStart,
                ) {
                  Text("  COSMIC AI Info Box (Top)", fontSize = 10.sp, color = tokens.icon)
                }
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(tokens.surface.copy(alpha = 0.7f)),
                  contentAlignment = Alignment.CenterStart,
                ) {
                  Text("  Agents Strip • Cosmic • Jarvis ...", fontSize = 9.sp, color = tokens.primary)
                }

                // Construct preview list with new draft inserted at insertIndex
                val previewList = existingWidgets.sortedBy { it.orderIndex }.toMutableList().apply {
                  add(insertIndex.coerceIn(0, size), draft.copy(id = "__new_preview__"))
                }
                val previewRows = packWidgetRows(previewList)
                previewRows.forEach { rowItems ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    rowItems.forEach { item ->
                      val isNew = item.id == "__new_preview__"
                      val previewScaledH = (item.heightDp * 0.34f).dp.coerceIn(40.dp, 132.dp)
                      Box(
                        modifier = Modifier
                          .weight(1f)
                          .height(previewScaledH)
                          .clip(RoundedCornerShape(10.dp))
                          .background(
                            if (isNew) tokens.primary.copy(alpha = 0.24f) else tokens.surface,
                          )
                          .border(
                            width = if (isNew) 1.5.dp else 1.dp,
                            color = if (isNew) tokens.primary else tokens.border,
                            shape = RoundedCornerShape(10.dp),
                          )
                          .padding(6.dp),
                        contentAlignment = Alignment.Center,
                      ) {
                        Text(
                          text = if (isNew) "NEW: ${item.title} (${if (widthSpan == 2) "Full" else "Half"} • ${heightDp.toInt()}dp)" else item.title,
                          fontSize = 10.sp,
                          fontWeight = if (isNew) FontWeight.Bold else FontWeight.Normal,
                          color = if (isNew) tokens.primary else tokens.icon,
                          maxLines = 2,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                    if (rowItems.size == 1 && rowItems.first().widthSpan == 1) {
                      Spacer(modifier = Modifier.weight(1f))
                    }
                  }
                }
              }
            }

            // Placement Slot Controls
            Text("Place Position (Slot #${insertIndex + 1} of ${existingWidgets.size + 1})", style = MaterialTheme.typography.titleSmall, color = tokens.text)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedButton(
                onClick = { insertIndex = (insertIndex - 1).coerceAtLeast(0) },
                enabled = insertIndex > 0,
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Move Up")
              }
              OutlinedButton(
                onClick = { insertIndex = (insertIndex + 1).coerceAtMost(existingWidgets.size) },
                enabled = insertIndex < existingWidgets.size,
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Move Down")
              }
            }

            // Resize Width Controls
            Text("Resize Width", style = MaterialTheme.typography.titleSmall, color = tokens.text)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilterChip(
                selected = widthSpan == 1,
                onClick = { widthSpan = 1 },
                label = { Text("Half Width (1x)") },
                modifier = Modifier.weight(1f),
              )
              FilterChip(
                selected = widthSpan == 2,
                onClick = { widthSpan = 2 },
                label = { Text("Full Width (2x)") },
                modifier = Modifier.weight(1f),
              )
            }

            // Resize Height Controls
            Text("Resize Height: ${heightDp.toInt()} dp", style = MaterialTheme.typography.titleSmall, color = tokens.text)
            Slider(
              value = heightDp,
              onValueChange = { heightDp = it },
              valueRange = 130f..400f,
              modifier = Modifier.fillMaxWidth(),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("Small" to 140f, "Medium" to 190f, "Tall" to 270f, "Large" to 360f).forEach { (lbl, hVal) ->
                item {
                  FilterChip(
                    selected = kotlin.math.abs(heightDp - hVal) < 12f,
                    onClick = { heightDp = hVal },
                    label = { Text(lbl) },
                  )
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = { step = 0 },
              modifier = Modifier
                .weight(1f)
                .height(48.dp),
            ) { Text("Back") }
            Button(
              onClick = {
                val cfg = buildDraftConfig()
                if (cfg.resolvedKind() == HomeWidgetKind.APP_WIDGET && selectedAppWidget != null) {
                  val target = selectedAppWidget!!
                  val allocatedId = HomeWidgetRuntime.allocateAppWidgetId(context)
                  if (allocatedId > 0) {
                    val alreadyAllowed = HomeWidgetRuntime.tryBindAppWidget(context, allocatedId, target.componentName)
                    if (alreadyAllowed) {
                      HomeWidgetRuntime.launchConfigureIfNeeded(context as? Activity, context, allocatedId)
                      onConfirmAdd(cfg.copy(appWidgetId = allocatedId), insertIndex)
                      onDismiss()
                    } else {
                      pendingBindWidgetId = allocatedId
                      pendingConfigToSave = cfg
                      appWidgetBindLauncher.launch(
                        HomeWidgetRuntime.buildBindIntent(allocatedId, target.componentName),
                      )
                    }
                  } else {
                    onConfirmAdd(cfg, insertIndex)
                    onDismiss()
                  }
                } else {
                  onConfirmAdd(cfg, insertIndex)
                  onDismiss()
                }
              },
              colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
              modifier = Modifier
                .weight(1.4f)
                .height(48.dp)
                .testTag("confirm_add_widget_btn"),
            ) {
              Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Confirm")
            }
          }
        }
      }
    }
  }
}
