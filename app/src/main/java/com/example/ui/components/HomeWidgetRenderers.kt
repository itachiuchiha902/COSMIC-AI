package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SouthEast
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AgentProfile
import com.example.data.model.DatabaseConfig
import com.example.data.model.HomeWidgetConfig
import com.example.data.model.HomeWidgetKind
import com.example.data.model.InbuiltWidgetType
import com.example.data.model.ProviderConfig
import com.example.services.HomeWidgetRuntime
import com.example.ui.theme.LocalCosmicTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

fun packWidgetRows(widgets: List<HomeWidgetConfig>): List<List<HomeWidgetConfig>> {
  val sorted = widgets.sortedBy { it.orderIndex }
  val rows = mutableListOf<List<HomeWidgetConfig>>()
  var idx = 0
  while (idx < sorted.size) {
    val first = sorted[idx]
    if (first.widthSpan >= 2) {
      rows.add(listOf(first))
      idx += 1
    } else {
      val second = sorted.getOrNull(idx + 1)
      if (second != null && second.widthSpan == 1) {
        rows.add(listOf(first, second))
        idx += 2
      } else {
        rows.add(listOf(first))
        idx += 1
      }
    }
  }
  return rows
}

@Composable
fun HomeWidgetCard(
  widget: HomeWidgetConfig,
  editMode: Boolean,
  agents: List<AgentProfile>,
  activeAgent: AgentProfile,
  activeProvider: ProviderConfig,
  activeDb: DatabaseConfig,
  onLongPressEdit: () -> Unit = {},
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onToggleSpan: () -> Unit,
  onChangeHeight: (Int) -> Unit,
  onDragResize: (Int, Int) -> Unit = { s, h -> if (s != widget.widthSpan) onToggleSpan(); onChangeHeight(h) },
  onCycleAutoRefresh: () -> Unit = {},
  onDelete: () -> Unit,
  onRefreshWeather: (String) -> Unit,
  onSaveNote: (String) -> Unit,
  onRefreshAgent: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  val density = LocalDensity.current
  var liveHeightDp by remember(widget.heightDp) { mutableFloatStateOf(widget.heightDp.toFloat()) }
  var liveSpan by remember(widget.widthSpan) { mutableIntStateOf(widget.widthSpan) }
  var dragAccumY by remember { mutableFloatStateOf(0f) }
  var dragAccumX by remember { mutableFloatStateOf(0f) }

  val supportsAutoRefresh = widget.resolvedKind() == HomeWidgetKind.AGENT ||
    (widget.resolvedKind() == HomeWidgetKind.INBUILT && widget.resolvedInbuiltType() == InbuiltWidgetType.WEATHER)

  Card(
    colors = CardDefaults.cardColors(containerColor = tokens.surface),
    shape = RoundedCornerShape(18.dp),
    modifier = modifier
      .height(liveHeightDp.toInt().dp)
      .border(
        width = if (editMode) 1.5.dp else 1.dp,
        color = if (editMode) tokens.primary else tokens.border,
        shape = RoundedCornerShape(18.dp),
      )
      .pointerInput(widget.id, editMode) {
        detectTapGestures(onLongPress = { onLongPressEdit() })
      }
      .testTag("home_widget_card_${widget.id}"),
  ) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val cardWidthDp = maxWidth.value.toInt().coerceAtLeast(130)
      val cardHeightDp = (maxHeight.value.toInt() - 28).coerceAtLeast(96)

      Column(modifier = Modifier.fillMaxSize()) {
        // Content Area
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(if (widget.resolvedKind() == HomeWidgetKind.APP_WIDGET) 4.dp else 12.dp),
        ) {
          when (widget.resolvedKind()) {
            HomeWidgetKind.INBUILT -> when (widget.resolvedInbuiltType()) {
              InbuiltWidgetType.CLOCK -> InbuiltClockContent()
              InbuiltWidgetType.CALENDAR -> InbuiltCalendarContent()
              InbuiltWidgetType.WEATHER -> InbuiltWeatherContent(widget, onRefreshWeather)
              InbuiltWidgetType.QUICK_NOTES -> InbuiltQuickNotesContent(widget, onSaveNote)
              InbuiltWidgetType.SYSTEM_STATUS -> InbuiltSystemPulseContent(activeAgent, activeProvider, activeDb)
            }
            HomeWidgetKind.WEB_EMBED -> WebEmbedWidgetContent(widget)
            HomeWidgetKind.APP_WIDGET -> AppHostWidgetContent(widget, cardWidthDp, cardHeightDp)
            HomeWidgetKind.AGENT -> AgentWidgetContent(widget, agents, onRefreshAgent)
          }
        }

        // Compact Edit Controls Bar + Corner-Pull Resize Handle
        if (editMode) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(tokens.background.copy(alpha = 0.94f))
              .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              // Drag grip up/down reorder directly
              Box(
                modifier = Modifier
                  .size(30.dp)
                  .pointerInput(widget.id) {
                    detectDragGestures(
                      onDragStart = { dragAccumY = 0f },
                      onDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumY += dragAmount.y
                        val thresholdPx = with(density) { 46.dp.toPx() }
                        if (dragAccumY < -thresholdPx) {
                          dragAccumY = 0f
                          onMoveUp()
                        } else if (dragAccumY > thresholdPx) {
                          dragAccumY = 0f
                          onMoveDown()
                        }
                      },
                    )
                  },
                contentAlignment = Alignment.Center,
              ) {
                Icon(Icons.Default.DragIndicator, contentDescription = "Drag to reorder", tint = tokens.tertiary, modifier = Modifier.size(16.dp))
              }
              MiniControlIcon(Icons.Default.ArrowUpward, "Move widget up", onMoveUp)
              MiniControlIcon(Icons.Default.ArrowDownward, "Move widget down", onMoveDown)
              MiniControlIcon(Icons.Default.OpenInFull, "Toggle width", onToggleSpan)
              if (supportsAutoRefresh) {
                Surface(
                  color = tokens.primary.copy(alpha = 0.16f),
                  shape = RoundedCornerShape(6.dp),
                  modifier = Modifier
                    .clickable { onCycleAutoRefresh() }
                    .padding(horizontal = 2.dp),
                ) {
                  Text(
                    text = if (widget.autoRefreshMinutes > 0) "${widget.autoRefreshMinutes}m" else "Man",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.primary,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                  )
                }
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              MiniControlIcon(Icons.Default.Close, "Remove widget", onDelete, tint = tokens.quaternary)
              // Bottom-right Corner-Pull Resize Handle
              Box(
                modifier = Modifier
                  .size(30.dp)
                  .pointerInput(widget.id) {
                    detectDragGestures(
                      onDragStart = { dragAccumX = 0f },
                      onDragEnd = { onDragResize(liveSpan, liveHeightDp.toInt()) },
                      onDragCancel = { onDragResize(liveSpan, liveHeightDp.toInt()) },
                      onDrag = { change, dragAmount ->
                        change.consume()
                        val deltaDp = dragAmount.y / density.density
                        liveHeightDp = (liveHeightDp + deltaDp).coerceIn(120f, 440f)
                        dragAccumX += dragAmount.x
                        val spanFlipPx = with(density) { 54.dp.toPx() }
                        if (dragAccumX > spanFlipPx) {
                          liveSpan = 2
                          dragAccumX = 0f
                        } else if (dragAccumX < -spanFlipPx) {
                          liveSpan = 1
                          dragAccumX = 0f
                        }
                      },
                    )
                  },
                contentAlignment = Alignment.Center,
              ) {
                Icon(Icons.Default.SouthEast, contentDescription = "Drag corner to resize", tint = tokens.primary, modifier = Modifier.size(16.dp))
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MiniControlIcon(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  desc: String,
  onClick: () -> Unit,
  tint: androidx.compose.ui.graphics.Color? = null,
) {
  val tokens = LocalCosmicTheme.current
  IconButton(
    onClick = onClick,
    modifier = Modifier.size(32.dp),
  ) {
    Icon(icon, contentDescription = desc, tint = tint ?: tokens.primary, modifier = Modifier.size(16.dp))
  }
}

@Composable
private fun InbuiltClockContent() {
  val tokens = LocalCosmicTheme.current
  var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      nowMillis = System.currentTimeMillis()
      delay(1000L)
    }
  }
  val date = remember(nowMillis) { Date(nowMillis) }
  val timeStr = remember(nowMillis / 1000L) {
    SimpleDateFormat("hh:mm", Locale.getDefault()).format(date)
  }
  val secAmPm = remember(nowMillis / 1000L) {
    SimpleDateFormat(":ss a", Locale.getDefault()).format(date)
  }
  val dayDate = remember(nowMillis / 60_000L) {
    SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(date)
  }

  Column(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Icon(Icons.Default.Schedule, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(15.dp))
      Text("TIME", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
    }
    Column {
      Row(verticalAlignment = Alignment.Bottom) {
        Text(
          text = timeStr,
          style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
          color = tokens.text,
          maxLines = 1,
        )
        Text(
          text = secAmPm,
          style = MaterialTheme.typography.labelMedium,
          color = tokens.tertiary,
          modifier = Modifier.padding(start = 3.dp, bottom = 4.dp),
          maxLines = 1,
        )
      }
      Text(dayDate, style = MaterialTheme.typography.bodySmall, color = tokens.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun InbuiltCalendarContent() {
  val tokens = LocalCosmicTheme.current
  val cal = remember { Calendar.getInstance() }
  val monthTitle = remember { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time) }
  val today = remember { cal.get(Calendar.DAY_OF_MONTH) }
  val daysInMonth = remember { cal.getActualMaximum(Calendar.DAY_OF_MONTH) }
  val firstDayOffset = remember {
    val c = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }
    (c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
  }

  Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
      Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(15.dp))
      Text(monthTitle, style = MaterialTheme.typography.labelMedium, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    val headers = listOf("S", "M", "T", "W", "T", "F", "S")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      headers.forEach { d ->
        Text(d, fontSize = 9.sp, color = tokens.icon, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
      }
    }

    val cells = List(firstDayOffset) { 0 } + (1..daysInMonth).toList()
    val weeks = cells.chunked(7).take(5)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      weeks.forEach { week ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          for (i in 0 until 7) {
            val day = week.getOrElse(i) { 0 }
            val isToday = day == today
            Box(
              modifier = Modifier
                .weight(1f)
                .clip(CircleShape)
                .background(if (isToday) tokens.primary else androidx.compose.ui.graphics.Color.Transparent),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = if (day > 0) "$day" else "",
                fontSize = 9.sp,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = if (isToday) tokens.background else tokens.text,
                maxLines = 1,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun InbuiltWeatherContent(
  widget: HomeWidgetConfig,
  onRefreshCity: (String) -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  var showCityDialog by remember { mutableStateOf(false) }
  var cityDraft by remember(widget.weatherCity) { mutableStateOf(widget.weatherCity) }

  LaunchedEffect(widget.id) {
    if (widget.cachedWeatherSummary.isBlank()) {
      onRefreshCity(widget.weatherCity)
    }
  }

  Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
          .weight(1f)
          .clickable { showCityDialog = true },
      ) {
        Icon(Icons.Default.WbSunny, contentDescription = null, tint = tokens.tertiary, modifier = Modifier.size(16.dp))
        Text(
          widget.weatherCity.ifBlank { "Weather" },
          style = MaterialTheme.typography.labelMedium,
          color = tokens.tertiary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = { onRefreshCity(widget.weatherCity) }, modifier = Modifier.size(28.dp)) {
        Icon(Icons.Default.Refresh, contentDescription = "Refresh weather", tint = tokens.primary, modifier = Modifier.size(15.dp))
      }
    }

    Text(
      text = widget.cachedWeatherSummary.ifBlank { "Tap refresh for live weather..." },
      style = MaterialTheme.typography.bodySmall,
      color = tokens.text,
      maxLines = 5,
      overflow = TextOverflow.Ellipsis,
    )
  }

  if (showCityDialog) {
    AlertDialog(
      onDismissRequest = { showCityDialog = false },
      title = { Text("Set Weather City") },
      text = {
        OutlinedTextField(
          value = cityDraft,
          onValueChange = { cityDraft = it },
          label = { Text("City Name") },
          singleLine = true,
        )
      },
      confirmButton = {
        TextButton(onClick = {
          onRefreshCity(cityDraft)
          showCityDialog = false
        }) { Text("Update") }
      },
      dismissButton = {
        TextButton(onClick = { showCityDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun InbuiltQuickNotesContent(
  widget: HomeWidgetConfig,
  onSaveNote: (String) -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  var showEditDialog by remember { mutableStateOf(false) }
  var draft by remember(widget.noteText) { mutableStateOf(widget.noteText) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .clickable { showEditDialog = true },
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(widget.title.ifBlank { "Quick Notes" }, style = MaterialTheme.typography.labelMedium, color = tokens.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Icon(Icons.Default.Edit, contentDescription = "Edit note", tint = tokens.icon, modifier = Modifier.size(14.dp))
    }
    Text(
      text = widget.noteText.ifBlank { "Tap to write a quick note or reminder..." },
      style = MaterialTheme.typography.bodySmall,
      color = if (widget.noteText.isBlank()) tokens.icon else tokens.text,
      maxLines = 6,
      overflow = TextOverflow.Ellipsis,
    )
  }

  if (showEditDialog) {
    AlertDialog(
      onDismissRequest = { showEditDialog = false },
      title = { Text(widget.title.ifBlank { "Quick Notes" }) },
      text = {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it },
          label = { Text("Note") },
          minLines = 3,
          maxLines = 6,
        )
      },
      confirmButton = {
        TextButton(onClick = {
          onSaveNote(draft)
          showEditDialog = false
        }) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun InbuiltSystemPulseContent(
  activeAgent: AgentProfile,
  activeProvider: ProviderConfig,
  activeDb: DatabaseConfig,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  var pulse by remember { mutableStateOf(HomeWidgetRuntime.readLiveDevicePulse(context)) }
  LaunchedEffect(Unit) {
    while (true) {
      pulse = HomeWidgetRuntime.readLiveDevicePulse(context)
      delay(15_000L)
    }
  }

  Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
      Icon(Icons.Default.Memory, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(15.dp))
      Text("DEVICE & AI PULSE", style = MaterialTheme.typography.labelSmall, color = tokens.primary, maxLines = 1)
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Default.BatteryChargingFull, contentDescription = null, tint = tokens.tertiary, modifier = Modifier.size(14.dp))
        Text(
          text = if (pulse.batteryPercent >= 0) {
            "Battery ${pulse.batteryPercent}%${if (pulse.isCharging) " (Charging)" else ""}"
          } else "Battery ready",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.text,
          maxLines = 1,
        )
      }
      Text(
        "RAM Free: ${pulse.availRamMb} / ${pulse.totalRamMb} MB",
        style = MaterialTheme.typography.bodySmall,
        color = tokens.icon,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        "${activeAgent.name} (${activeProvider.selectedModel}) • ${activeDb.displayName}",
        style = MaterialTheme.typography.labelSmall,
        color = tokens.secondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebEmbedWidgetContent(widget: HomeWidgetConfig) {
  val tokens = LocalCosmicTheme.current
  var reloadTick by remember { mutableIntStateOf(0) }
  val safeUrl = remember(widget.webUrl) {
    val u = widget.webUrl.trim()
    when {
      u.startsWith("http://") || u.startsWith("https://") || u.startsWith("data:") -> u
      u.isNotBlank() -> "https://$u"
      else -> "https://www.google.com"
    }
  }

  Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
        Icon(Icons.Default.Language, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(14.dp))
        Text(widget.title.ifBlank { "Web Widget" }, style = MaterialTheme.typography.labelMedium, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      IconButton(onClick = { reloadTick++ }, modifier = Modifier.size(24.dp)) {
        Icon(Icons.Default.Refresh, contentDescription = "Reload web widget", tint = tokens.primary, modifier = Modifier.size(14.dp))
      }
    }

    key(safeUrl, reloadTick) {
      AndroidView(
        factory = { ctx ->
          WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = object : WebViewClient() {
              override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
            }
            loadUrl(safeUrl)
          }
        },
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .clip(RoundedCornerShape(10.dp)),
      )
    }
  }
}

@Composable
private fun AppHostWidgetContent(
  widget: HomeWidgetConfig,
  widthDp: Int,
  heightDp: Int,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current

  key(widget.appWidgetId, widthDp, heightDp) {
    val hostView = remember(widget.appWidgetId, widthDp, heightDp) {
      HomeWidgetRuntime.createHostView(context, widget.appWidgetId, widthDp, heightDp)
    }
    if (hostView != null) {
      AndroidView(
        factory = { hostView },
        modifier = Modifier
          .fillMaxSize()
          .clip(RoundedCornerShape(14.dp)),
      )
    } else {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(Icons.Default.Widgets, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(
          widget.appWidgetLabel.ifBlank { widget.title },
          style = MaterialTheme.typography.labelLarge,
          color = tokens.text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          "Widget binding unavailable or removed by provider app.",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.icon,
          textAlign = TextAlign.Center,
          maxLines = 2,
        )
      }
    }
  }
}

@Composable
private fun AgentWidgetContent(
  widget: HomeWidgetConfig,
  agents: List<AgentProfile>,
  onRefresh: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val agentName = remember(widget.agentId, agents) {
    agents.firstOrNull { it.id == widget.agentId }?.name ?: "Agent"
  }

  Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(15.dp))
        Text(
          "${widget.title} • $agentName",
          style = MaterialTheme.typography.labelMedium,
          color = tokens.secondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onRefresh, modifier = Modifier.size(26.dp)) {
        Icon(Icons.Default.Refresh, contentDescription = "Refresh agent widget", tint = tokens.primary, modifier = Modifier.size(15.dp))
      }
    }
    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState()),
    ) {
      Text(
        text = widget.cachedAgentOutput.ifBlank { widget.agentPrompt.ifBlank { "Tap refresh to generate output from $agentName." } },
        style = MaterialTheme.typography.bodySmall,
        color = tokens.text,
      )
    }
  }
}
