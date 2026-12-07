package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.VoiceListeningMode
import com.example.services.AccessibilityBridge
import com.example.services.CosmicOverlayService
import com.example.services.OverlayStateBridge
import com.example.ui.CosmicViewModel
import com.example.ui.auth.ProviderSetupWizardScreen
import com.example.ui.components.TouchVisualIndicatorLayer
import com.example.ui.screens.ChatRootWorkspace
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.SettingsAndCustomizationScreen
import com.example.ui.theme.CosmicTheme
import com.example.ui.theme.LocalCosmicTheme

class MainActivity : ComponentActivity() {
  private var launchVoiceOnStart by mutableStateOf(false)
  private var openWindowPickerOnStart by mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    launchVoiceOnStart = intent?.getBooleanExtra(CosmicOverlayService.EXTRA_START_VOICE, false) == true
    openWindowPickerOnStart = intent?.getBooleanExtra(CosmicOverlayService.EXTRA_OPEN_WINDOW_PICKER, false) == true
    enableEdgeToEdge()

    setContent {
      val vm: CosmicViewModel = viewModel(
        factory = CosmicViewModel.provideFactory(applicationContext as Application),
      )
      CosmicWorkspaceApp(
        viewModel = vm,
        launchVoiceOnStart = launchVoiceOnStart,
        openWindowPickerOnStart = openWindowPickerOnStart,
        onConsumeVoiceLaunch = { launchVoiceOnStart = false },
        onConsumeWindowPickerLaunch = { openWindowPickerOnStart = false },
      )
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (intent.getBooleanExtra(CosmicOverlayService.EXTRA_START_VOICE, false)) {
      launchVoiceOnStart = true
    }
    if (intent.getBooleanExtra(CosmicOverlayService.EXTRA_OPEN_WINDOW_PICKER, false)) {
      openWindowPickerOnStart = true
    }
  }
}

@Composable
private fun CosmicWorkspaceApp(
  viewModel: CosmicViewModel,
  launchVoiceOnStart: Boolean,
  openWindowPickerOnStart: Boolean,
  onConsumeVoiceLaunch: () -> Unit,
  onConsumeWindowPickerLaunch: () -> Unit,
) {
  val context = LocalContext.current
  val tokens by viewModel.activeThemeTokens.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val activeTab by viewModel.activePrimaryTab.collectAsStateWithLifecycle()
  val bannerError by viewModel.bannerError.collectAsStateWithLifecycle()
  val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
  val touchVisual by AccessibilityBridge.touchVisual.collectAsStateWithLifecycle()
  val pendingSafetyConfirm by viewModel.pendingSafetyConfirm.collectAsStateWithLifecycle()
  val overlayRunning by OverlayStateBridge.isRunning.collectAsStateWithLifecycle()

  var showSetupHub by remember { mutableStateOf(false) }
  var setupInitialTab by remember { mutableIntStateOf(0) }
  var requestOpenFloatingPicker by remember { mutableStateOf(false) }
  var pendingRequestedVoiceMode by remember { mutableStateOf(VoiceListeningMode.SINGLE) }

  val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) viewModel.startVoiceWithMode(pendingRequestedVoiceMode, toggleIfActive = false)
    else viewModel.showError("Microphone permission denied.")
  }

  DisposableEffect(Unit) {
    OverlayStateBridge.onVoiceRequested = {
      val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
      if (ok) viewModel.startVoiceWithMode(VoiceListeningMode.ALWAYS, toggleIfActive = true)
      else {
        pendingRequestedVoiceMode = VoiceListeningMode.ALWAYS
        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
      }
    }
    OverlayStateBridge.onVoiceModeRequested = { mode ->
      val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
      if (ok) viewModel.startVoiceWithMode(mode, toggleIfActive = false)
      else {
        pendingRequestedVoiceMode = mode
        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
      }
    }
    OverlayStateBridge.onOpenFloatingAppsPicker = {
      viewModel.selectPrimaryTab(2)
      requestOpenFloatingPicker = true
    }
    onDispose {
      OverlayStateBridge.onVoiceRequested = null
      OverlayStateBridge.onVoiceModeRequested = null
      OverlayStateBridge.onOpenFloatingAppsPicker = null
    }
  }

  LaunchedEffect(launchVoiceOnStart) {
    if (launchVoiceOnStart) {
      onConsumeVoiceLaunch()
      val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
      if (ok) viewModel.startVoiceChat(continuous = true)
      else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  LaunchedEffect(openWindowPickerOnStart) {
    if (openWindowPickerOnStart) {
      onConsumeWindowPickerLaunch()
      viewModel.selectPrimaryTab(2)
      requestOpenFloatingPicker = true
    }
  }

  CosmicTheme(
    tokens = tokens,
    fontScale = prefs.fontScale,
    useDynamicColor = prefs.useDynamicSystemColor,
  ) {
    val activeTokens = LocalCosmicTheme.current
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(activeTokens.background),
    ) {
      if (showSetupHub) {
        ProviderSetupWizardScreen(
          viewModel = viewModel,
          initialTab = setupInitialTab,
          onClose = { showSetupHub = false },
        )
      } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val useRail = maxWidth >= 660.dp

          Scaffold(
            containerColor = activeTokens.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
              if (!useRail) {
                NavigationBar(containerColor = activeTokens.surface) {
                  NavigationBarItem(
                    selected = activeTab == 0,
                    onClick = { viewModel.selectPrimaryTab(0) },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home", maxLines = 1) },
                    modifier = Modifier.testTag("nav_home"),
                  )
                  NavigationBarItem(
                    selected = activeTab == 1,
                    onClick = { viewModel.selectPrimaryTab(1) },
                    icon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chat") },
                    label = { Text("Chat", maxLines = 1) },
                    modifier = Modifier.testTag("nav_chat"),
                  )
                  NavigationBarItem(
                    selected = activeTab == 2,
                    onClick = { viewModel.selectPrimaryTab(2) },
                    icon = { Icon(Icons.Default.Tune, contentDescription = "Settings") },
                    label = { Text("Settings", maxLines = 1) },
                    modifier = Modifier.testTag("nav_settings"),
                  )
                }
              }
            },
          ) { innerPadding ->
            Row(
              modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            ) {
              if (useRail) {
                NavigationRail(containerColor = activeTokens.surface) {
                  NavigationRailItem(
                    selected = activeTab == 0,
                    onClick = { viewModel.selectPrimaryTab(0) },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home") },
                  )
                  NavigationRailItem(
                    selected = activeTab == 1,
                    onClick = { viewModel.selectPrimaryTab(1) },
                    icon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chat") },
                    label = { Text("Chat") },
                  )
                  NavigationRailItem(
                    selected = activeTab == 2,
                    onClick = { viewModel.selectPrimaryTab(2) },
                    icon = { Icon(Icons.Default.Tune, contentDescription = "Settings") },
                    label = { Text("Settings") },
                  )
                }
              }

              Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                AnimatedVisibility(visible = bannerError != null || statusBanner != null) {
                  val isErr = bannerError != null
                  Surface(
                    color = if (isErr) activeTokens.quaternary.copy(alpha = 0.22f) else activeTokens.tertiary.copy(alpha = 0.20f),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(
                        text = bannerError ?: statusBanner.orEmpty(),
                        color = activeTokens.text,
                        modifier = Modifier.weight(1f),
                      )
                      TextButton(onClick = { viewModel.clearBanners() }) {
                        Text("OK")
                      }
                    }
                  }
                }

                when (activeTab) {
                  0 -> HomeDashboardScreen(
                    viewModel = viewModel,
                    onOpenChat = { viewModel.selectPrimaryTab(1) },
                    onOpenSettings = { viewModel.selectPrimaryTab(2) },
                    onOpenSetupHub = { tabIdx ->
                      setupInitialTab = tabIdx
                      showSetupHub = true
                    },
                  )
                  1 -> ChatRootWorkspace(viewModel = viewModel)
                  else -> SettingsAndCustomizationScreen(
                    viewModel = viewModel,
                    openFloatingAppPickerInitially = requestOpenFloatingPicker,
                    onConsumedFloatingPickerFlag = { requestOpenFloatingPicker = false },
                    onOpenSetupHub = { tabIdx ->
                      setupInitialTab = tabIdx
                      showSetupHub = true
                    },
                  )
                }
              }
            }
          }
        }
      }

      TouchVisualIndicatorLayer(point = touchVisual)

      val req = pendingSafetyConfirm
      if (req != null && !overlayRunning) {
        AlertDialog(
          onDismissRequest = { viewModel.resolveSafetyConfirm(req.id, false) },
          title = { Text(req.category.title) },
          text = { Text(req.summary) },
          confirmButton = {
            Button(
              onClick = { viewModel.resolveSafetyConfirm(req.id, true) },
              modifier = Modifier.testTag("tap_confirm_safety_button"),
            ) {
              Text("Tap Confirm")
            }
          },
          dismissButton = {
            TextButton(
              onClick = { viewModel.resolveSafetyConfirm(req.id, false) },
              modifier = Modifier.testTag("cancel_safety_button"),
            ) {
              Text("Cancel")
            }
          },
        )
      }
    }
  }
}
