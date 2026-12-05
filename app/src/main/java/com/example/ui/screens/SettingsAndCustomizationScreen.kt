package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Assistant
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AiActivityState
import com.example.data.model.AnimationPreset
import com.example.data.model.CosmicThemeProfile
import com.example.services.AccessibilityBridge
import com.example.services.CosmicOverlayService
import com.example.services.CosmicVoiceForegroundService
import com.example.services.OverlayStateBridge
import com.example.ui.CosmicViewModel
import com.example.ui.WorkspaceDrawerDest
import com.example.ui.auth.signOutUser
import com.example.ui.components.JarvisWorkingHud
import com.example.ui.theme.LocalCosmicTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class WallpaperSlot { APP, HOME, CHAT, BROWSER, ANIMATION }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAndCustomizationScreen(
  viewModel: CosmicViewModel,
  onOpenProviderSetup: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember { CredentialManager.create(context) }

  val themes by viewModel.themes.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()

  val overlayRunning by OverlayStateBridge.isRunning.collectAsStateWithLifecycle()
  val a11yConnected by AccessibilityBridge.isConnected.collectAsStateWithLifecycle()
  val a11yPaused by AccessibilityBridge.isPaused.collectAsStateWithLifecycle()
  val detectedNodes by AccessibilityBridge.detectedNodes.collectAsStateWithLifecycle()
  val actionHistory by AccessibilityBridge.actionHistory.collectAsStateWithLifecycle()
  val currentPkg by AccessibilityBridge.currentPackage.collectAsStateWithLifecycle()

  var activeSlot by remember { mutableStateOf(WallpaperSlot.APP) }
  var showThemeStudio by remember { mutableStateOf(false) }
  var showImportThemeDialog by remember { mutableStateOf(false) }
  var importThemeJson by remember { mutableStateOf("") }
  var phoneCmdInput by remember { mutableStateOf("") }
  var lastScreenshot by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

  val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      val uriStr = uri.toString()
      when (activeSlot) {
        WallpaperSlot.APP -> viewModel.updatePreferences { it.copy(appBackgroundUri = uriStr) }
        WallpaperSlot.HOME -> viewModel.updatePreferences { it.copy(homeWallpaperUri = uriStr) }
        WallpaperSlot.CHAT -> viewModel.updatePreferences { it.copy(chatBackgroundUri = uriStr) }
        WallpaperSlot.BROWSER -> viewModel.updatePreferences { it.copy(browserBackgroundUri = uriStr) }
        WallpaperSlot.ANIMATION -> viewModel.updatePreferences {
          it.copy(animationPreset = AnimationPreset.CUSTOM_MEDIA.name, customAnimationUri = uriStr)
        }
      }
      viewModel.showStatus("Updated ${activeSlot.name.lowercase()} media")
    }
  }

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        title = { Text("COSMIC SETTINGS & CONTROL", style = MaterialTheme.typography.titleLarge, color = tokens.text) },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // 1. Multi-Provider & Agent Config
      item {
        SettingsSectionCard(title = "Providers & AI Agents", icon = Icons.Default.Key) {
          Text(
            "${providers.size} Providers configured • ${agents.size} Agents active",
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.icon,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = onOpenProviderSetup,
              modifier = Modifier
                .weight(1f)
                .testTag("settings_providers_button"),
            ) {
              Text("API Providers")
            }
            OutlinedButton(
              onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.AGENTS) },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Default.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Agent Studio")
            }
          }
        }
      }

      // 2. Themes & Complete Color Studio
      item {
        SettingsSectionCard(title = "Theme & Color Studio", icon = Icons.Default.ColorLens) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(themes, key = { it.id }) { theme ->
              val selected = prefs?.activeThemeId == theme.id
              FilterChip(
                selected = selected,
                onClick = { viewModel.selectTheme(theme.id) },
                leadingIcon = {
                  Box(
                    modifier = Modifier
                      .size(14.dp)
                      .clip(CircleShape)
                      .background(Color(theme.primaryHex.toInt())),
                  )
                },
                label = { Text(theme.name) },
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { showThemeStudio = true },
              modifier = Modifier
                .weight(1f)
                .testTag("open_custom_theme_studio"),
            ) {
              Text("Color Studio")
            }
            OutlinedButton(onClick = { viewModel.selectTheme("theme_cosmic") }) {
              Text("Reset")
            }
            IconButton(onClick = {
              val active = themes.firstOrNull { it.id == prefs?.activeThemeId } ?: themes.firstOrNull()
              if (active != null) {
                val obj = JSONObject().apply {
                  put("name", active.name)
                  put("primaryHex", active.primaryHex)
                  put("secondaryHex", active.secondaryHex)
                  put("tertiaryHex", active.tertiaryHex)
                  put("quaternaryHex", active.quaternaryHex)
                  put("backgroundHex", active.backgroundHex)
                  put("surfaceHex", active.surfaceHex)
                  put("cardHex", active.cardHex)
                  put("textHex", active.textHex)
                  put("iconHex", active.iconHex)
                  put("borderHex", active.borderHex)
                  put("accentHex", active.accentHex)
                  put("darkMode", active.darkMode)
                }
                clipboard.setText(AnnotatedString(obj.toString(2)))
                viewModel.showStatus("Theme JSON copied to clipboard")
              }
            }) {
              Icon(Icons.Default.Download, contentDescription = "Export theme JSON", tint = tokens.icon)
            }
            IconButton(onClick = { showImportThemeDialog = true }) {
              Icon(Icons.Default.Upload, contentDescription = "Import theme JSON", tint = tokens.icon)
            }
          }
        }
      }

      // 3. Jarvis Working Animation Studio
      item {
        val activePreset = AnimationPreset.safeValueOf(prefs?.animationPreset ?: AnimationPreset.COSMIC.name)
        val speed = (prefs?.animationSpeed ?: 1.0).toFloat()
        val intensity = (prefs?.animationIntensity ?: 1.0).toFloat()
        SettingsSectionCard(title = "Jarvis Animation Studio", icon = Icons.Default.Animation) {
          JarvisWorkingHud(
            activity = AiActivityState.REASONING,
            preset = activePreset,
            speed = speed,
            intensity = intensity,
            customMediaUri = prefs?.customAnimationUri.orEmpty(),
            statusDetail = "Live preview (${activePreset.label})",
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AnimationPreset.entries) { preset ->
              FilterChip(
                selected = activePreset == preset,
                onClick = { viewModel.updatePreferences { it.copy(animationPreset = preset.name) } },
                label = { Text(preset.label) },
              )
            }
          }
          Text("Animation Speed (${String.format("%.2f", speed)}x)", style = MaterialTheme.typography.labelMedium)
          Slider(
            value = speed,
            onValueChange = { next -> viewModel.updatePreferences { it.copy(animationSpeed = next.toDouble()) } },
            valueRange = 0.4f..2.5f,
          )
          Text("Glow & Pulse Intensity (${String.format("%.2f", intensity)}x)", style = MaterialTheme.typography.labelMedium)
          Slider(
            value = intensity,
            onValueChange = { next -> viewModel.updatePreferences { it.copy(animationIntensity = next.toDouble()) } },
            valueRange = 0.2f..1.6f,
          )
          OutlinedButton(
            onClick = {
              activeSlot = WallpaperSlot.ANIMATION
              galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Pick Custom Animation GIF / Video from Gallery")
          }
        }
      }

      // 4. Gallery Wallpapers & Dynamic App Icon
      item {
        SettingsSectionCard(title = "Wallpapers & App Icon", icon = Icons.Default.Wallpaper) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val slots = listOf(
              WallpaperSlot.APP to "App BG",
              WallpaperSlot.HOME to "Home BG",
              WallpaperSlot.CHAT to "Chat BG",
              WallpaperSlot.BROWSER to "Browser BG",
            )
            items(slots) { (slot, label) ->
              OutlinedButton(onClick = {
                activeSlot = slot
                galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
              }) {
                Text(label)
              }
            }
          }
          TextButton(onClick = {
            viewModel.updatePreferences {
              it.copy(appBackgroundUri = "", homeWallpaperUri = "", chatBackgroundUri = "", browserBackgroundUri = "")
            }
            viewModel.showStatus("Cleared all custom wallpapers")
          }) {
            Text("Clear All Custom Backgrounds")
          }

          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Apps, contentDescription = null, tint = tokens.primary)
            Text("Launcher App Icon Style", style = MaterialTheme.typography.titleSmall, color = tokens.text)
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("DEFAULT" to "Cosmic Core", "NEBULA" to "Nebula Round", "AURORA" to "Jarvis Orb").forEach { (key, label) ->
              FilterChip(
                selected = (prefs?.launcherIconStyle ?: "DEFAULT") == key,
                onClick = { viewModel.applyLauncherIcon(key) },
                label = { Text(label) },
              )
            }
          }
        }
      }

      // 5. Floating AI Ball Overlay & Voice Background Service
      item {
        val canDraw = Settings.canDrawOverlays(context)
        SettingsSectionCard(title = "Floating AI Ball & Live Voice", icon = Icons.Default.BubbleChart) {
          Text(
            text = if (canDraw) "Overlay Permission: Granted" else "Overlay Permission: Required to display floating ball over other apps",
            style = MaterialTheme.typography.bodyMedium,
            color = if (canDraw) tokens.tertiary else tokens.quaternary,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!canDraw) {
              Button(
                onClick = {
                  val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                  )
                  context.startActivity(intent)
                },
                modifier = Modifier.weight(1f),
              ) { Text("Grant Overlay") }
            } else {
              Button(
                onClick = {
                  val svcIntent = Intent(context, CosmicOverlayService::class.java)
                  if (overlayRunning) {
                    context.stopService(svcIntent)
                  } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(svcIntent)
                    else context.startService(svcIntent)
                  }
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("toggle_floating_ball_button"),
              ) {
                Text(if (overlayRunning) "Stop Floating Ball" else "Start Floating Ball")
              }
            }
            OutlinedButton(
              onClick = {
                val vIntent = Intent(context, CosmicVoiceForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(vIntent)
                else context.startService(vIntent)
                viewModel.showStatus("Background voice monitor service started")
              },
              modifier = Modifier.weight(1f),
            ) {
              Text("Voice Monitor")
            }
          }
        }
      }

      // 6. Phone Control & Accessibility Cockpit
      item {
        SettingsSectionCard(title = "Phone Control & Accessibility", icon = Icons.Default.AccessibilityNew) {
          Text(
            text = if (a11yConnected) "Accessibility Service Connected • Active Window: ${currentPkg.ifBlank { "System" }}"
            else "Accessibility Service Disconnected — enable 'Cosmic AI Screen Assistant' in Android Settings.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (a11yConnected) tokens.tertiary else tokens.quaternary,
          )

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
              modifier = Modifier.weight(1f),
            ) {
              Text("Android Settings")
            }
            OutlinedButton(
              onClick = { AccessibilityBridge.refreshScreenTree() },
              enabled = a11yConnected,
            ) {
              Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Scan UI")
            }
            OutlinedButton(
              onClick = {
                scope.launch { lastScreenshot = AccessibilityBridge.captureScreenBitmap() }
              },
              enabled = a11yConnected && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
            ) {
              Icon(Icons.Default.Screenshot, contentDescription = null, modifier = Modifier.size(16.dp))
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { AccessibilityBridge.setPaused(!a11yPaused) },
              modifier = Modifier.weight(1f),
            ) {
              Icon(if (a11yPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text(if (a11yPaused) "Resume" else "Pause")
            }
            Button(
              colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
              onClick = { AccessibilityBridge.emergencyStop() },
              modifier = Modifier
                .weight(1f)
                .testTag("accessibility_emergency_stop"),
            ) {
              Icon(Icons.Default.StopCircle, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text("Emergency Stop")
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
              value = phoneCmdInput,
              onValueChange = { phoneCmdInput = it },
              placeholder = { Text("Command: e.g. 'tap Settings', 'scroll down', 'type hello'") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            Button(
              onClick = {
                val cmd = phoneCmdInput.trim()
                val lower = cmd.lowercase()
                AccessibilityBridge.resetStopFlag()
                when {
                  lower.startsWith("tap ") -> AccessibilityBridge.tapNodeMatching(cmd.substringAfter("tap ").trim())
                  lower.contains("scroll down") -> AccessibilityBridge.scrollScreen(true)
                  lower.contains("scroll up") -> AccessibilityBridge.scrollScreen(false)
                  lower.startsWith("type ") -> AccessibilityBridge.typeIntoFocusedOrFirstField(cmd.substringAfter("type ").trim())
                  cmd.isNotBlank() -> AccessibilityBridge.tapNodeMatching(cmd)
                }
              },
              enabled = a11yConnected,
            ) { Text("Run") }
          }

          lastScreenshot?.let { bmp ->
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Captured screen snapshot",
              modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(12.dp)),
            )
          }

          if (detectedNodes.isNotEmpty()) {
            Text("Detected Screen Elements (${detectedNodes.size})", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(detectedNodes.take(15)) { node ->
                FilterChip(
                  selected = false,
                  onClick = { AccessibilityBridge.tapAt(node.bounds.exactCenterX(), node.bounds.exactCenterY(), node.text) },
                  label = { Text(node.text.ifBlank { node.viewId }.take(22)) },
                )
              }
            }
          }

          if (actionHistory.isNotEmpty()) {
            Text("Recent Control Actions", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            actionHistory.take(5).forEach { log ->
              Text(
                "• [${log.actionType}] ${log.detail} (${if (log.success) "OK" else "Blocked"})",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.icon,
              )
            }
          }
        }
      }

      // 7. Default Digital Assistant & Account Privacy
      item {
        SettingsSectionCard(title = "Default Digital Assistant & Account", icon = Icons.Default.Assistant) {
          Text(
            "Set Cosmic AI as your Android Default Digital Assistant app to activate via power button or corner swipe.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          OutlinedButton(
            onClick = {
              runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Open Default Digital Assistant Settings")
          }

          val userEmail = Firebase.auth.currentUser?.email ?: "Authenticated Cosmic Account"
          Text("Signed in: $userEmail", style = MaterialTheme.typography.labelMedium, color = tokens.primary)
          OutlinedButton(
            onClick = { signOutUser(credentialManager, scope) },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("sign_out_button"),
          ) {
            Icon(Icons.Default.Logout, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Sign Out")
          }
        }
      }
    }
  }

  if (showThemeStudio) {
    val base = themes.firstOrNull { it.id == prefs?.activeThemeId } ?: CosmicThemeProfile()
    CustomThemeEditorDialog(
      initial = base,
      onDismiss = { showThemeStudio = false },
      onSave = { custom ->
        viewModel.saveCustomTheme(custom, activate = true)
        showThemeStudio = false
      },
    )
  }

  if (showImportThemeDialog) {
    AlertDialog(
      onDismissRequest = { showImportThemeDialog = false },
      title = { Text("Import Theme JSON") },
      text = {
        OutlinedTextField(
          value = importThemeJson,
          onValueChange = { importThemeJson = it },
          minLines = 4,
          placeholder = { Text("Paste exported Theme JSON...") },
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(onClick = {
          runCatching {
            val o = JSONObject(importThemeJson)
            viewModel.saveCustomTheme(
              CosmicThemeProfile(
                name = o.optString("name", "Imported Theme"),
                primaryHex = o.optLong("primaryHex", 0xFF38BDF8L),
                secondaryHex = o.optLong("secondaryHex", 0xFFA855F7L),
                tertiaryHex = o.optLong("tertiaryHex", 0xFF22D3EEL),
                quaternaryHex = o.optLong("quaternaryHex", 0xFFF472B6L),
                backgroundHex = o.optLong("backgroundHex", 0xFF070916L),
                surfaceHex = o.optLong("surfaceHex", 0xFF10152DL),
                cardHex = o.optLong("cardHex", 0xFF171E3EL),
                textHex = o.optLong("textHex", 0xFFF1F5F9L),
                iconHex = o.optLong("iconHex", 0xFF94A3B8L),
                borderHex = o.optLong("borderHex", 0xFF2B3666L),
                accentHex = o.optLong("accentHex", 0xFF6366F1L),
                darkMode = o.optBoolean("darkMode", true),
                builtIn = false,
              ),
              activate = true,
            )
          }.onFailure { viewModel.showError("Invalid Theme JSON") }
          showImportThemeDialog = false
          importThemeJson = ""
        }) { Text("Apply") }
      },
      dismissButton = { TextButton(onClick = { showImportThemeDialog = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  content: @Composable () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  Card(
    colors = CardDefaults.cardColors(containerColor = tokens.card.copy(alpha = 0.92f)),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = tokens.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.text)
      }
      content()
    }
  }
}

@Composable
private fun CustomThemeEditorDialog(
  initial: CosmicThemeProfile,
  onDismiss: () -> Unit,
  onSave: (CosmicThemeProfile) -> Unit,
) {
  var name by remember { mutableStateOf("${initial.name} Custom") }
  var primaryHex by remember { mutableStateOf(initial.primaryHex) }
  var secondaryHex by remember { mutableStateOf(initial.secondaryHex) }
  var tertiaryHex by remember { mutableStateOf(initial.tertiaryHex) }
  var quaternaryHex by remember { mutableStateOf(initial.quaternaryHex) }
  var backgroundHex by remember { mutableStateOf(initial.backgroundHex) }
  var surfaceHex by remember { mutableStateOf(initial.surfaceHex) }
  var cardHex by remember { mutableStateOf(initial.cardHex) }
  var textHex by remember { mutableStateOf(initial.textHex) }
  var iconHex by remember { mutableStateOf(initial.iconHex) }
  var borderHex by remember { mutableStateOf(initial.borderHex) }
  var accentHex by remember { mutableStateOf(initial.accentHex) }
  var darkMode by remember { mutableStateOf(initial.darkMode) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Custom Theme Color Studio") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Theme Name") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
          Text("Dark Color Scheme")
          Switch(checked = darkMode, onCheckedChange = { darkMode = it })
        }
        ColorRoleEditor("Primary", primaryHex) { primaryHex = it }
        ColorRoleEditor("Secondary", secondaryHex) { secondaryHex = it }
        ColorRoleEditor("Tertiary", tertiaryHex) { tertiaryHex = it }
        ColorRoleEditor("Quaternary", quaternaryHex) { quaternaryHex = it }
        ColorRoleEditor("Background", backgroundHex) { backgroundHex = it }
        ColorRoleEditor("Surface", surfaceHex) { surfaceHex = it }
        ColorRoleEditor("Card", cardHex) { cardHex = it }
        ColorRoleEditor("Text", textHex) { textHex = it }
        ColorRoleEditor("Icons", iconHex) { iconHex = it }
        ColorRoleEditor("Borders", borderHex) { borderHex = it }
        ColorRoleEditor("Accent", accentHex) { accentHex = it }
      }
    },
    confirmButton = {
      Button(onClick = {
        onSave(
          CosmicThemeProfile(
            name = name.trim().ifBlank { "Custom" },
            primaryHex = primaryHex,
            secondaryHex = secondaryHex,
            tertiaryHex = tertiaryHex,
            quaternaryHex = quaternaryHex,
            backgroundHex = backgroundHex,
            surfaceHex = surfaceHex,
            cardHex = cardHex,
            textHex = textHex,
            iconHex = iconHex,
            borderHex = borderHex,
            accentHex = accentHex,
            darkMode = darkMode,
            builtIn = false,
          ),
        )
      }) { Text("Save & Apply") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun ColorRoleEditor(
  label: String,
  argbHex: Long,
  onChange: (Long) -> Unit,
) {
  val color = Color(argbHex.toInt())
  var hexText by remember(argbHex) { mutableStateOf(String.format("#%06X", argbHex.toInt() and 0xFFFFFF)) }
  var expanded by remember { mutableStateOf(false) }

  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clickable { expanded = !expanded },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier
          .size(26.dp)
          .clip(CircleShape)
          .background(color)
          .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape),
      )
      Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
      OutlinedTextField(
        value = hexText,
        onValueChange = { raw ->
          hexText = raw
          val clean = raw.removePrefix("#").trim()
          if (clean.length == 6) {
            clean.toLongOrNull(16)?.let { rgb -> onChange(0xFF000000L or rgb) }
          }
        },
        singleLine = true,
        modifier = Modifier.width(120.dp),
      )
    }
    if (expanded) {
      val r = ((argbHex shr 16) and 0xFF).toFloat()
      val g = ((argbHex shr 8) and 0xFF).toFloat()
      val b = (argbHex and 0xFF).toFloat()
      Slider(value = r, onValueChange = { nr ->
        onChange((0xFFL shl 24) or (nr.toLong() shl 16) or (g.toLong() shl 8) or b.toLong())
      }, valueRange = 0f..255f)
      Slider(value = g, onValueChange = { ng ->
        onChange((0xFFL shl 24) or (r.toLong() shl 16) or (ng.toLong() shl 8) or b.toLong())
      }, valueRange = 0f..255f)
      Slider(value = b, onValueChange = { nb ->
        onChange((0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or nb.toLong())
      }, valueRange = 0f..255f)
    }
  }
}
