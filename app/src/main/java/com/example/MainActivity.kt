package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.example.ui.components.LiveVoiceConversationDialog
import com.example.ui.components.TouchVisualIndicatorLayer
import com.example.ui.screens.ChatRootWorkspace
import com.example.ui.screens.SettingsAndCustomizationScreen
import com.example.ui.theme.CosmicTheme
import com.example.ui.theme.LocalCosmicTheme

class MainActivity : ComponentActivity() {
  private var launchVoiceOnStart by mutableStateOf(false)
  private var openWindowPickerOnStart by mutableStateOf(false)
  private var pendingOAuthCallbackUri by mutableStateOf<android.net.Uri?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    launchVoiceOnStart = intent?.getBooleanExtra(CosmicOverlayService.EXTRA_START_VOICE, false) == true
    openWindowPickerOnStart = intent?.getBooleanExtra(CosmicOverlayService.EXTRA_OPEN_WINDOW_PICKER, false) == true
    captureOAuthIntent(intent)
    enableEdgeToEdge()

    setContent {
      val vm: CosmicViewModel = viewModel(
        factory = CosmicViewModel.provideFactory(applicationContext as Application),
      )
      LaunchedEffect(pendingOAuthCallbackUri) {
        val uri = pendingOAuthCallbackUri
        if (uri != null) {
          pendingOAuthCallbackUri = null
          vm.handleOAuthRedirectUri(uri)
        }
      }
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
    captureOAuthIntent(intent)
  }

  private fun captureOAuthIntent(intent: Intent?) {
    val data = intent?.data ?: return
    if (data.scheme == "legendai" && data.host == "oauth") {
      pendingOAuthCallbackUri = data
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
  val sysDark = isSystemInDarkTheme()
  LaunchedEffect(sysDark) {
    viewModel.updateSystemDarkTheme(sysDark)
  }
  val tokens by viewModel.activeThemeTokens.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val activeTab by viewModel.activePrimaryTab.collectAsStateWithLifecycle()
  val bannerError by viewModel.bannerError.collectAsStateWithLifecycle()
  val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
  val touchVisual by AccessibilityBridge.touchVisual.collectAsStateWithLifecycle()
  val pendingSafetyConfirm by viewModel.pendingSafetyConfirm.collectAsStateWithLifecycle()
  val overlayRunning by OverlayStateBridge.isRunning.collectAsStateWithLifecycle()
  val liveVoiceVisible by viewModel.liveVoiceSheetVisible.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val messages by viewModel.currentMessages.collectAsStateWithLifecycle()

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
      viewModel.selectPrimaryTab(1)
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
      viewModel.selectPrimaryTab(1)
      requestOpenFloatingPicker = true
    }
  }

  BackHandler(enabled = showSetupHub) {
    showSetupHub = false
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
      Column(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = bannerError != null || statusBanner != null) {
          val isErr = bannerError != null
          Surface(
            color = if (isErr) activeTokens.quaternary.copy(alpha = 0.22f) else activeTokens.tertiary.copy(alpha = 0.20f),
            modifier = Modifier
              .fillMaxWidth()
              .statusBarsPadding(),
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

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
          if (showSetupHub) {
            ProviderSetupWizardScreen(
              viewModel = viewModel,
              initialTab = setupInitialTab,
              onClose = { showSetupHub = false },
            )
          } else if (activeTab == 1) {
            SettingsAndCustomizationScreen(
              viewModel = viewModel,
              openFloatingAppPickerInitially = requestOpenFloatingPicker,
              onConsumedFloatingPickerFlag = { requestOpenFloatingPicker = false },
              onBackToChat = { viewModel.selectPrimaryTab(0) },
              onOpenSetupHub = { tabIdx ->
                setupInitialTab = tabIdx
                showSetupHub = true
              },
            )
          } else {
            ChatRootWorkspace(
              viewModel = viewModel,
              onOpenSettings = { viewModel.selectPrimaryTab(1) },
              onOpenSetupHub = { tabIdx ->
                setupInitialTab = tabIdx
                showSetupHub = true
              },
            )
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
      if (liveVoiceVisible) {
        val activeAgent = remember(agents, prefs.activeAgentId) { viewModel.activeAgent() }
        val activeProv = remember(agents, prefs.activeAgentId) { viewModel.activeProvider() }
        val availableVoices = remember(activeProv.providerType) {
          viewModel.voiceEngine.voicesForProvider(activeProv.resolvedType())
        }
        val latestReply = remember(messages) {
          messages.lastOrNull { it.role == com.example.data.model.MessageRole.ASSISTANT }?.text.orEmpty()
        }
        LiveVoiceConversationDialog(
          agent = activeAgent,
          voiceState = voiceState,
          availableVoices = availableVoices,
          latestReply = latestReply,
          onSelectVoice = { v -> viewModel.switchActiveAgentVoice(v, speakSample = true) },
          onToggleMute = { viewModel.toggleVoiceMicMute() },
          onInterruptOrResume = {
            if (voiceState.speaking || voiceState.taskRunning) {
              viewModel.voiceEngine.triggerBargeInInterrupt()
            } else {
              viewModel.startLiveVoiceConversation(continuous = true)
            }
          },
          onSendTypedPrompt = { prompt -> viewModel.sendMessage(prompt, speakResponse = true) },
          onClose = { viewModel.closeLiveVoiceConversation() },
        )
      }
    }
  }
}
