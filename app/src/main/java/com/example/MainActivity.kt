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
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.firebase.configureAppCheck
import com.example.services.AccessibilityBridge
import com.example.services.CosmicOverlayService
import com.example.services.OverlayStateBridge
import com.example.ui.CosmicViewModel
import com.example.ui.auth.CosmicAuthScreen
import com.example.ui.auth.ProviderSetupWizardScreen
import com.example.ui.components.TouchVisualIndicatorLayer
import com.example.ui.screens.ChatRootWorkspace
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.SettingsAndCustomizationScreen
import com.example.ui.theme.CosmicTheme
import com.example.ui.theme.LocalCosmicTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
  private var launchVoiceOnStart by mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    launchVoiceOnStart = intent?.getBooleanExtra(CosmicOverlayService.EXTRA_START_VOICE, false) == true
    enableEdgeToEdge()

    setContent {
      val currentUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

      val user = currentUser
      if (user == null) {
        CosmicTheme {
          CosmicAuthScreen(onAuthSuccess = {})
        }
      } else {
        key(user.uid) {
          val vm: CosmicViewModel = viewModel(
            key = user.uid,
            factory = CosmicViewModel.provideFactory(applicationContext as Application, user.uid),
          )
          CosmicSignedInApp(
            viewModel = vm,
            launchVoiceOnStart = launchVoiceOnStart,
            onConsumeVoiceLaunch = { launchVoiceOnStart = false },
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    if (intent.getBooleanExtra(CosmicOverlayService.EXTRA_START_VOICE, false)) {
      launchVoiceOnStart = true
    }
  }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
  val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
  addAuthStateListener(listener)
  awaitClose { removeAuthStateListener(listener) }
}

@Composable
private fun CosmicSignedInApp(
  viewModel: CosmicViewModel,
  launchVoiceOnStart: Boolean,
  onConsumeVoiceLaunch: () -> Unit,
) {
  val context = LocalContext.current
  val tokens by viewModel.activeThemeTokens.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val activeTab by viewModel.activePrimaryTab.collectAsStateWithLifecycle()
  val bannerError by viewModel.bannerError.collectAsStateWithLifecycle()
  val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
  val touchVisual by AccessibilityBridge.touchVisual.collectAsStateWithLifecycle()

  var showProviderWizard by remember { mutableStateOf(false) }

  val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) viewModel.startVoiceChat(continuous = true)
    else viewModel.showError("Microphone permission denied.")
  }

  LaunchedEffect(Unit) {
    OverlayStateBridge.onVoiceRequested = {
      val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
      if (ok) viewModel.startVoiceChat(continuous = true)
      else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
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

  CosmicTheme(tokens = tokens) {
    val activeTokens = LocalCosmicTheme.current
    val firstLaunchPending = prefs != null && prefs?.onboardingDone == false

    BackHandler(enabled = showProviderWizard) {
      showProviderWizard = false
    }

    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(activeTokens.background, activeTokens.surface, activeTokens.background),
          ),
        ),
    ) {
      val appBg = prefs?.appBackgroundUri.orEmpty()
      if (appBg.isNotBlank()) {
        AsyncImage(
          model = ImageRequest.Builder(context).data(appBg).build(),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier
            .fillMaxSize()
            .alpha(0.24f),
        )
      }

      if (firstLaunchPending || showProviderWizard) {
        ProviderSetupWizardScreen(
          viewModel = viewModel,
          isFirstLaunch = firstLaunchPending,
          onDone = { showProviderWizard = false },
        )
      } else {
        val navItems = listOf(
          Triple(0, stringResource(R.string.nav_chat), Icons.Default.AutoAwesome),
          Triple(1, stringResource(R.string.nav_home), Icons.Default.Home),
          Triple(2, stringResource(R.string.nav_settings), Icons.Default.Settings),
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val isExpanded = maxWidth >= 600.dp

          Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
              if (!isExpanded) {
                NavigationBar(containerColor = activeTokens.surface.copy(alpha = 0.96f)) {
                  navItems.forEach { (idx, label, icon) ->
                    NavigationBarItem(
                      selected = activeTab == idx,
                      onClick = { viewModel.selectPrimaryTab(idx) },
                      icon = { Icon(icon, contentDescription = label) },
                      label = { Text(label) },
                      modifier = Modifier.testTag("nav_tab_${label.lowercase()}"),
                    )
                  }
                }
              }
            },
          ) { innerPadding ->
            Row(
              modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            ) {
              if (isExpanded) {
                NavigationRail(containerColor = activeTokens.surface.copy(alpha = 0.96f)) {
                  navItems.forEach { (idx, label, icon) ->
                    NavigationRailItem(
                      selected = activeTab == idx,
                      onClick = { viewModel.selectPrimaryTab(idx) },
                      icon = { Icon(icon, contentDescription = label) },
                      label = { Text(label) },
                      modifier = Modifier.testTag("nav_rail_${label.lowercase()}"),
                    )
                  }
                }
              }

              Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                AnimatedContent(targetState = activeTab, label = "primary_tabs") { tab ->
                  when (tab) {
                    0 -> ChatRootWorkspace(
                      viewModel = viewModel,
                      onOpenProviderSetup = { showProviderWizard = true },
                    )
                    1 -> HomeDashboardScreen(viewModel = viewModel)
                    else -> SettingsAndCustomizationScreen(
                      viewModel = viewModel,
                      onOpenProviderSetup = { showProviderWizard = true },
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Global live error / status toast card
      val alertMsg = bannerError ?: statusBanner
      if (alertMsg != null) {
        Card(
          colors = CardDefaults.cardColors(
            containerColor = if (bannerError != null) MaterialTheme.colorScheme.errorContainer else activeTokens.card,
          ),
          modifier = Modifier
            .align(Alignment.TopCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(12.dp)
            .fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = alertMsg,
              style = MaterialTheme.typography.bodyMedium,
              color = if (bannerError != null) MaterialTheme.colorScheme.onErrorContainer else activeTokens.text,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.clearAlerts() }) {
              Text("Dismiss")
            }
          }
        }
      }

      TouchVisualIndicatorLayer(event = touchVisual)
    }
  }
}
