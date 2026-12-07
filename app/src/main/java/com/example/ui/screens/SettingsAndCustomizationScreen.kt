package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AnimationPreset
import com.example.data.model.BuiltInCatalog
import com.example.data.model.VoiceListeningMode
import com.example.data.model.WorkspaceDrawerDest
import com.example.services.AccessibilityBridge
import com.example.services.CosmicAppRuntime
import com.example.services.FloatingWindowKind
import com.example.services.NotificationReaderBridge
import com.example.services.OverlayStateBridge
import com.example.ui.CosmicViewModel
import com.example.ui.components.CosmicOrbPreview
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAndCustomizationScreen(
  viewModel: CosmicViewModel,
  openFloatingAppPickerInitially: Boolean = false,
  onConsumedFloatingPickerFlag: () -> Unit = {},
  onOpenSetupHub: (Int) -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val overlayRunning by OverlayStateBridge.isRunning.collectAsStateWithLifecycle()
  val overlayError by OverlayStateBridge.lastError.collectAsStateWithLifecycle()
  val accessibilityConnected by AccessibilityBridge.connected.collectAsStateWithLifecycle()
  val latestScreenSnapshot by viewModel.latestScreenSnapshot.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()
  val callState by viewModel.callAssistantState.collectAsStateWithLifecycle()
  val pinnedWindows by viewModel.pinnedFloatingWindows.collectAsStateWithLifecycle()
  val flappsConnected by viewModel.floatingAppsConnected.collectAsStateWithLifecycle()

  var showWindowPickerDialog by remember { mutableStateOf(false) }
  var pickerInitialTab by remember { mutableIntStateOf(0) }
  val sysAccessibilityEnabled = remember(accessibilityConnected) {
    accessibilityConnected || AccessibilityBridge.isAccessibilityEnabledInSystem(context)
  }

  LaunchedEffect(openFloatingAppPickerInitially) {
    if (openFloatingAppPickerInitially) {
      pickerInitialTab = 0
      showWindowPickerDialog = true
      onConsumedFloatingPickerFlag()
    }
  }

  var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
  var hasMicPermission by remember {
    mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
  }
  var hasPhoneContactsPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
    )
  }
  var hasNotifPermission by remember {
    mutableStateOf(
      Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
    )
  }

  val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    hasMicPermission = granted
    if (granted) viewModel.startVoiceChat(continuous = true, toggleIfActive = true)
    else viewModel.showError("Microphone permission is needed for Continuous Voice.")
  }

  val phoneContactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
    hasPhoneContactsPermission =
      results[Manifest.permission.CALL_PHONE] == true &&
      results[Manifest.permission.READ_CONTACTS] == true &&
      results[Manifest.permission.READ_PHONE_STATE] == true
    if (!hasPhoneContactsPermission) {
      viewModel.showError("Grant Phone & Contacts permissions so AI can place calls and talk on calls.")
    }
  }

  val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    hasNotifPermission = granted
  }

  val mediaSkinLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      viewModel.updateCustomMediaUri(uri.toString())
    }
  }

  val chatBgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
      viewModel.updateChatBackgroundUri(uri.toString())
    }
  }

  val currentPreset = remember(prefs.animationPreset) { AnimationPreset.safeValueOf(prefs.animationPreset) }
  val flappsPkg = remember { CosmicAppRuntime.findInstalledFloatingAppsPackage(context) }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(tokens.background),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Permissions Hub
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Permissions & Controls", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          PermissionRow(
            icon = Icons.Default.Layers,
            title = "Display Over Other Apps",
            subtitle = if (hasOverlayPermission) "Granted — Floating Ball & Windows active outside app" else "Required for Floating Ball outside app",
            granted = hasOverlayPermission,
            onAction = {
              context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                  .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
              )
              hasOverlayPermission = Settings.canDrawOverlays(context)
            },
          )
          PermissionRow(
            icon = Icons.Default.Mic,
            title = "Microphone (Continuous Voice & Call Talk)",
            subtitle = if (hasMicPermission) "Granted — speak anytime to interrupt or talk on calls" else "Required for always-on voice & call talk",
            granted = hasMicPermission,
            onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
          )
          PermissionRow(
            icon = Icons.Default.AccessibilityNew,
            title = "Full Phone Control & Screen Reader",
            subtitle = when {
              accessibilityConnected -> "Bound & Live (${latestScreenSnapshot?.nodes?.size ?: 0} UI elements read)"
              sysAccessibilityEnabled -> "Enabled in Settings — toggle COSMIC AI off & back on to rebind"
              else -> "Enable COSMIC AI so all providers & agents can read entire screen"
            },
            granted = accessibilityConnected,
            onAction = {
              context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
          )
          PermissionRow(
            icon = Icons.Default.Call,
            title = "Phone Calls & Contacts Access",
            subtitle = if (hasPhoneContactsPermission) "Granted — AI can place calls & talk with callers" else "Required to call contacts and handle voice calls",
            granted = hasPhoneContactsPermission,
            onAction = {
              phoneContactsLauncher.launch(
                arrayOf(
                  Manifest.permission.CALL_PHONE,
                  Manifest.permission.READ_CONTACTS,
                  Manifest.permission.READ_PHONE_STATE,
                ),
              )
            },
          )
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionRow(
              icon = Icons.Default.Notifications,
              title = "Foreground Notifications",
              subtitle = if (hasNotifPermission) "Granted" else "Keeps Floating Ball alive outside app",
              granted = hasNotifPermission,
              onAction = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            )
          }
          val notifReaderGranted = NotificationReaderBridge.isListenerEnabledInSystem(context)
          PermissionRow(
            icon = Icons.Default.Notifications,
            title = "Notification Reader & Quick Reply",
            subtitle = if (notifReaderGranted) "Enabled — read messages & send smart replies" else "Allow COSMIC to read notifications & quick reply",
            granted = notifReaderGranted,
            onAction = {
              context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
          )
        }
      }
    }

    // 2. Floating Ball & Continuous Voice
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.primary.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              CosmicOrbPreview(
                preset = currentPreset,
                speed = prefs.animationSpeed,
                intensity = prefs.animationIntensity,
                customMediaUri = prefs.customMediaUri,
                size = 48.dp,
              )
              Spacer(Modifier.width(10.dp))
              Column {
                Text("Floating Ball Overlay", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                Text(
                  if (overlayRunning) "Visible across all apps until turned off" else "Shows selected AI animation everywhere",
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.icon,
                )
              }
            }
            Switch(
              checked = overlayRunning || prefs.floatingBallEnabled,
              onCheckedChange = { want ->
                hasOverlayPermission = Settings.canDrawOverlays(context)
                if (want && !hasOverlayPermission) {
                  context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                  )
                  viewModel.showError("Enable Display Over Other Apps first, then toggle Floating Ball ON.")
                } else {
                  viewModel.setFloatingBallEnabled(want)
                }
              },
              modifier = Modifier.testTag("floating_ball_switch"),
            )
          }

          overlayError?.let { err ->
            Text(err, style = MaterialTheme.typography.bodySmall, color = tokens.quaternary)
          }

          val activeNick = viewModel.activeAgent().let { it.wakeWord.ifBlank { it.name } }
          Text(
            "Voice Modes: 'Single' runs 1 command now; 'Always' runs in background and replies when you say \"$activeNick\".",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
              onClick = {
                if (!hasMicPermission) {
                  micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                  viewModel.startVoiceWithMode(VoiceListeningMode.SINGLE, toggleIfActive = voiceState.active && voiceState.voiceMode == VoiceListeningMode.SINGLE)
                }
              },
              modifier = Modifier
                .weight(1f)
                .testTag("voice_mode_single_button"),
            ) {
              Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(if (voiceState.active && voiceState.voiceMode == VoiceListeningMode.SINGLE) "Stop" else "Single", maxLines = 1)
            }
            OutlinedButton(
              onClick = {
                if (!hasMicPermission) {
                  micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                  viewModel.startVoiceWithMode(VoiceListeningMode.ALWAYS, toggleIfActive = voiceState.active && voiceState.voiceMode == VoiceListeningMode.ALWAYS)
                }
              },
              modifier = Modifier
                .weight(1f)
                .testTag("toggle_continuous_voice_button"),
            ) {
              Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(if (voiceState.active && voiceState.voiceMode == VoiceListeningMode.ALWAYS) "Stop" else "Always", maxLines = 1)
            }
            OutlinedButton(
              onClick = {
                if (!hasMicPermission) {
                  micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else if (callState.talkOnCallEnabled) {
                  viewModel.stopCallVoiceBridge()
                } else {
                  viewModel.activateCallVoiceBridge()
                }
              },
              modifier = Modifier
                .weight(1f)
                .testTag("toggle_call_voice_bridge_button"),
            ) {
              Icon(Icons.Default.PhoneInTalk, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(
                if (callState.talkOnCallEnabled) "Call ON" else "Call AI",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          OutlinedButton(
            onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.ROUTINES) },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("open_routines_from_settings"),
          ) {
            Text("Scheduled & Auto-Pilot Routines")
          }
          if (callState.statusMessage.isNotBlank()) {
            Text(callState.statusMessage, style = MaterialTheme.typography.bodySmall, color = tokens.tertiary)
          }
        }
      }
    }

    // 3. Floating Windows: Installed Apps (No URL) & URL Windows
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, tint = tokens.tertiary)
            Text("Floating Windows (Apps & URLs)", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          Text(
            if (flappsPkg != null) "Play Store 'Floating Apps' detected ($flappsPkg). Pick any Installed App (like games/tools) or URL Window below!"
            else "Use Cosmic's built-in Floating Windows to run Installed Apps (e.g. Free Fire, WhatsApp) in freeform bounds OR resizable URL Web Windows!",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Connect Play Store Floating Apps", color = tokens.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
              checked = flappsConnected,
              onCheckedChange = { viewModel.setFloatingAppsConnected(it) },
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
              onClick = {
                pickerInitialTab = 0
                showWindowPickerDialog = true
              },
              modifier = Modifier
                .weight(1f)
                .testTag("choose_installed_apps_button"),
            ) {
              Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Installed Apps", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
              onClick = {
                pickerInitialTab = 1
                showWindowPickerDialog = true
              },
              modifier = Modifier
                .weight(1f)
                .testTag("choose_url_windows_button"),
            ) {
              Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("URL Windows", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pinnedWindows.forEach { pin ->
              AssistChip(
                onClick = {
                  if (pin.kind == FloatingWindowKind.INSTALLED_APP && pin.packageName.isNotBlank()) {
                    viewModel.launchInstalledAppInWindow(pin.packageName, pin.title)
                  } else {
                    viewModel.removeFloatingPin(pin.id)
                  }
                },
                label = { Text(pin.title, maxLines = 1) },
                trailingIcon = {
                  Icon(
                    Icons.Default.Close,
                    contentDescription = "Remove",
                    modifier = Modifier
                      .size(14.dp)
                      .clickable { viewModel.removeFloatingPin(pin.id) },
                  )
                },
              )
            }
          }
        }
      }
    }

    // 4. AI Orb Animation & Theme Customization
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.BubbleChart, contentDescription = null, tint = tokens.primary)
            Text("AI & Floating Ball Animation", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AnimationPreset.entries.forEach { preset ->
              FilterChip(
                selected = currentPreset == preset,
                onClick = { viewModel.updateAnimationPreset(preset) },
                label = { Text(preset.label, maxLines = 1) },
              )
            }
          }
          Text("Speed: ${String.format("%.1fx", prefs.animationSpeed)}", style = MaterialTheme.typography.labelMedium, color = tokens.text)
          Slider(
            value = prefs.animationSpeed,
            onValueChange = { viewModel.updateAnimationTuning(it, prefs.animationIntensity) },
            valueRange = 0.4f..2.6f,
          )
          Text("Glow Intensity: ${(prefs.animationIntensity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = tokens.text)
          Slider(
            value = prefs.animationIntensity,
            onValueChange = { viewModel.updateAnimationTuning(prefs.animationSpeed, it) },
            valueRange = 0.25f..1.4f,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
              onClick = { mediaSkinLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Orb Photo Skin", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
              onClick = { chatBgLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
              modifier = Modifier.weight(1f),
            ) {
              Text("Chat Wallpaper", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }

    // 5. Themes, API Providers & Database Storage Shortcuts
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Palette, contentDescription = null, tint = tokens.secondary)
            Text("Themes, Providers & Storage", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(BuiltInCatalog.themes, key = { it.id }) { profile ->
              val selected = prefs.activeThemeId == profile.id
              Card(
                colors = CardDefaults.cardColors(containerColor = Color(profile.surfaceArgb)),
                modifier = Modifier
                  .border(2.dp, if (selected) Color(profile.primaryArgb) else Color(profile.borderArgb), RoundedCornerShape(12.dp))
                  .clickable { viewModel.selectTheme(profile.id) },
              ) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Box(
                    modifier = Modifier
                      .size(14.dp)
                      .clip(CircleShape)
                      .background(Color(profile.primaryArgb)),
                  )
                  Text(profile.name, color = Color(profile.textArgb), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { onOpenSetupHub(0) }, modifier = Modifier.weight(1f)) {
              Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("AI Providers", maxLines = 1)
            }
            OutlinedButton(onClick = { onOpenSetupHub(1) }, modifier = Modifier.weight(1f)) {
              Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Database API", maxLines = 1)
            }
          }
        }
      }
    }
  }

  if (showWindowPickerDialog) {
    FloatingWindowsPickerDialog(
      viewModel = viewModel,
      initialTab = pickerInitialTab,
      onDismiss = { showWindowPickerDialog = false },
    )
  }
}

@Composable
private fun PermissionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  granted: Boolean,
  onAction: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, if (granted) tokens.tertiary.copy(alpha = 0.4f) else tokens.border, RoundedCornerShape(12.dp))
      .clickable { onAction() }
      .padding(10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(icon, contentDescription = null, tint = if (granted) tokens.tertiary else tokens.primary)
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.icon, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (granted) {
      Icon(Icons.Default.CheckCircle, contentDescription = "Granted", tint = tokens.tertiary)
    } else {
      Text("Enable", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
    }
  }
}

@Composable
private fun FloatingWindowsPickerDialog(
  viewModel: CosmicViewModel,
  initialTab: Int = 0,
  onDismiss: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val pinned by viewModel.pinnedFloatingWindows.collectAsStateWithLifecycle()
  val installedApps = remember { viewModel.loadInstalledApps() }
  var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
  var searchQuery by remember { mutableStateOf("") }
  var webTitle by remember { mutableStateOf("") }
  var webUrl by remember { mutableStateOf("") }

  val filteredApps = remember(installedApps, searchQuery) {
    if (searchQuery.isBlank()) installedApps
    else installedApps.filter { it.label.contains(searchQuery, ignoreCase = true) || it.packageName.contains(searchQuery, ignoreCase = true) }
  }
  val urlPins = remember(pinned) { pinned.filter { it.kind == FloatingWindowKind.WEB_APP } }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Floating Windows Manager") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TabRow(selectedTabIndex = selectedTab) {
          Tab(
            selected = selectedTab == 0,
            onClick = { selectedTab = 0 },
            text = { Text("Installed Apps", maxLines = 1, overflow = TextOverflow.Ellipsis) },
          )
          Tab(
            selected = selectedTab == 1,
            onClick = { selectedTab = 1 },
            text = { Text("URL Windows", maxLines = 1, overflow = TextOverflow.Ellipsis) },
          )
        }

        if (selectedTab == 0) {
          Text(
            "Select any installed phone app (like games or social apps) to add & launch in a floating window — no URL needed.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search installed apps") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 260.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(filteredApps, key = { it.packageName }) { app ->
              val checked = pinned.any { it.packageName == app.packageName }
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { viewModel.toggleFloatingAppPin(app) }
                  .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(checked = checked, onCheckedChange = { viewModel.toggleFloatingAppPin(app) })
                Column(modifier = Modifier.weight(1f)) {
                  Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = tokens.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { viewModel.launchInstalledAppInWindow(app.packageName, app.label) }) {
                  Icon(Icons.Default.OpenInNew, contentDescription = "Open in floating window", tint = tokens.primary)
                }
              }
            }
          }
        } else {
          Text(
            "Add custom websites or web tools to open inside Cosmic's resizable floating browser windows.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          OutlinedTextField(
            value = webTitle,
            onValueChange = { webTitle = it },
            label = { Text("Window Name (e.g. YouTube, Music)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = webUrl,
              onValueChange = { webUrl = it },
              label = { Text("https://...") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            Button(
              onClick = {
                if (webUrl.isNotBlank()) {
                  viewModel.addFloatingWebPin(webTitle, webUrl)
                  webTitle = ""
                  webUrl = ""
                }
              },
            ) { Text("Add") }
          }
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 180.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            items(urlPins, key = { it.id }) { pin ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .border(1.dp, tokens.border, RoundedCornerShape(10.dp))
                  .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(pin.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(pin.url, style = MaterialTheme.typography.labelSmall, color = tokens.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { viewModel.removeFloatingPin(pin.id) }) {
                  Icon(Icons.Default.Close, contentDescription = "Remove URL window", tint = tokens.quaternary)
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Done") }
    },
  )
}
