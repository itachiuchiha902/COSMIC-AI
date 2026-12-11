package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.browser.SystemIntegrationHelper
import com.example.browser.SystemRoleStatusKind
import com.example.data.model.AnimationPreset
import com.example.data.model.BrowserSearchEngine
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ProviderType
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

private enum class SettingsSection(val title: String) {
  ROOT("Settings"),
  CUSTOMIZE("Customize LEGEND"),
  GENERAL_FLOATING("General & Floating Ball"),
  SYSTEM_INTEGRATION("System Integration"),
  PERMISSIONS("Permissions & Control"),
  VOICE("Voice & Speech"),
  SAFETY("Safety & Controls"),
}

private data class SettingsSearchEntry(
  val title: String,
  val subtitle: String,
  val keywords: String,
  val icon: ImageVector,
  val onClick: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAndCustomizationScreen(
  viewModel: CosmicViewModel,
  openFloatingAppPickerInitially: Boolean = false,
  onConsumedFloatingPickerFlag: () -> Unit = {},
  onBackToChat: () -> Unit = {},
  onOpenSetupHub: (Int) -> Unit,
) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val networkAvailable by viewModel.networkAvailable.collectAsStateWithLifecycle()
  val overlayRunning by OverlayStateBridge.isRunning.collectAsStateWithLifecycle()
  val overlayError by OverlayStateBridge.lastError.collectAsStateWithLifecycle()
  val accessibilityConnected by AccessibilityBridge.connected.collectAsStateWithLifecycle()
  val latestScreenSnapshot by viewModel.latestScreenSnapshot.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()
  val callState by viewModel.callAssistantState.collectAsStateWithLifecycle()
  val pinnedWindows by viewModel.pinnedFloatingWindows.collectAsStateWithLifecycle()
  val flappsConnected by viewModel.floatingAppsConnected.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val databases by viewModel.databases.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val connectors by viewModel.connectors.collectAsStateWithLifecycle()
  val connectedConnectorsCount = remember(connectors) { connectors.count { it.connected && it.enabled } }
  val socialAccounts by viewModel.socialAccounts.collectAsStateWithLifecycle()
  val connectedAccountsCount = remember(socialAccounts) { socialAccounts.count { it.connected && it.enabled } }
  val defaultBrowserStatus by viewModel.defaultBrowserStatus.collectAsStateWithLifecycle()
  val defaultAssistantStatus by viewModel.defaultAssistantStatus.collectAsStateWithLifecycle()

  val roleRequestLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    viewModel.refreshSystemIntegrationStatuses()
  }

  var activeSection by remember { mutableStateOf(SettingsSection.ROOT) }
  var searchQuery by remember { mutableStateOf("") }
  var showInfoDialog by remember { mutableStateOf(false) }
  var showNotificationsDialog by remember { mutableStateOf(false) }
  var showWindowPickerDialog by remember { mutableStateOf(false) }
  var pickerInitialTab by remember { mutableIntStateOf(0) }

  val sysAccessibilityEnabled = remember(accessibilityConnected) {
    accessibilityConnected || AccessibilityBridge.isAccessibilityEnabledInSystem(context)
  }

  LaunchedEffect(openFloatingAppPickerInitially) {
    if (openFloatingAppPickerInitially) {
      activeSection = SettingsSection.GENERAL_FLOATING
      pickerInitialTab = 0
      showWindowPickerDialog = true
      onConsumedFloatingPickerFlag()
    }
  }

  BackHandler {
    when {
      activeSection != SettingsSection.ROOT -> activeSection = SettingsSection.ROOT
      searchQuery.isNotBlank() -> searchQuery = ""
      else -> onBackToChat()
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
    else viewModel.showError("Microphone permission is needed for Voice.")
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

  val activeAgent = remember(agents, prefs.activeAgentId) { viewModel.activeAgent() }
  val activeProvider = remember(providers, activeAgent) { viewModel.activeProvider() }
  val activeDatabase = remember(databases) { viewModel.activeDatabase() }
  val currentPreset = remember(prefs.animationPreset) { AnimationPreset.safeValueOf(prefs.animationPreset) }
  val flappsPkg = remember { CosmicAppRuntime.findInstalledFloatingAppsPackage(context) }

  val modeLabel = when {
    prefs.forceOfflineMode -> "Offline Mode"
    !networkAvailable -> "Offline (No Net)"
    viewModel.hasApiKey(activeProvider.id) -> "Online Cloud"
    else -> "Online Web"
  }

  val allSearchEntries = remember(activeAgent, activeProvider, activeDatabase, modeLabel, overlayRunning, flappsConnected) {
    listOf(
      SettingsSearchEntry("Active Agent", "${activeAgent.name} (Wake word: ${activeAgent.wakeWord})", "agent switch wake word nickname", Icons.Default.Person) {
        viewModel.navigateWorkspace(WorkspaceDrawerDest.AGENTS)
      },
      SettingsSearchEntry("LEGEND Hub", "Reasoning (${prefs.resolvedReasoningLevel().label}), Memory, Autonomous Tasks & GGUF", "legend hub reasoning memory gguf tasks fine tune eval", Icons.Default.Psychology) {
        viewModel.openBrainHubTab(0)
      },
      SettingsSearchEntry("Memory Center", "Full chat history, project isolation, shared memory & switches", "memory center forget delete project isolation shared agent history", Icons.Default.AutoAwesome) {
        viewModel.openBrainHubTab(1)
      },
      SettingsSearchEntry("Business Autopilot", "Strategy, competitor research, ledger & D/W/M execution plans", "business autopilot strategy market ledger revenue expense export", Icons.Default.AutoAwesome) {
        viewModel.openBrainHubTab(2)
      },
      SettingsSearchEntry("Social Growth Agent", "API account audits, trend research, calendars & publish approvals", "social growth instagram facebook youtube audit calendar trends", Icons.Default.AccountCircle) {
        viewModel.openBrainHubTab(3)
      },
      SettingsSearchEntry("AI Mode", modeLabel, "online offline hybrid network toggle cloud web", Icons.Default.Public) {
        viewModel.toggleForceOfflineMode()
      },
      SettingsSearchEntry("Providers & API Keys", "${activeProvider.selectedModel} (${activeProvider.providerType})", "openai gemini claude groq ollama api key model", Icons.Default.Key) {
        onOpenSetupHub(0)
      },
      SettingsSearchEntry("Database & Storage", activeDatabase.displayName, "supabase postgresql mysql firebase mongodb sqlite storage", Icons.Default.Storage) {
        onOpenSetupHub(1)
      },
      SettingsSearchEntry("Customize LEGEND", "Themes (Red+Black / COSMIC), Reactor Orb, wallpaper", "theme color red black cosmic orb animation speed glow photo wallpaper", Icons.Default.Tune) {
        activeSection = SettingsSection.CUSTOMIZE
      },
      SettingsSearchEntry("General & Floating Ball", if (overlayRunning) "Overlay Active" else "Floating Orb & Windows", "floating ball overlay windows installed apps url browser pip", Icons.Default.Settings) {
        activeSection = SettingsSection.GENERAL_FLOATING
      },
      SettingsSearchEntry("System Integration & Browser", "Browser: ${defaultBrowserStatus.statusLabel} • Assistant: ${defaultAssistantStatus.statusLabel}", "default browser default assistant search engine open links session incognito", Icons.Default.Language) {
        viewModel.refreshSystemIntegrationStatuses()
        activeSection = SettingsSection.SYSTEM_INTEGRATION
      },
      SettingsSearchEntry("Permissions & Control", "Overlay, Mic, Accessibility, Phone, Notifications", "permission accessibility screen reader overlay microphone calls", Icons.Default.AccessibilityNew) {
        activeSection = SettingsSection.PERMISSIONS
      },
      SettingsSearchEntry("Notifications & Quick Reply", "Read incoming messages & smart replies", "notification reply whatsapp message listener", Icons.Default.Notifications) {
        showNotificationsDialog = true
      },
      SettingsSearchEntry("Voice & Speech", "${activeAgent.voiceName} • ${voiceState.voiceMode.name}", "voice single always call deep male tts speech wake", Icons.Default.GraphicEq) {
        activeSection = SettingsSection.VOICE
      },
      SettingsSearchEntry("Safety & Controls", "3-Rule Confirmation Guard & Offline Lock", "safety confirm payment settings download delete stop", Icons.Default.VerifiedUser) {
        activeSection = SettingsSection.SAFETY
      },
      SettingsSearchEntry("Auto-Pilot & Routines", "Scheduled triggers & automation workflows", "routine automation schedule battery wifi app opened", Icons.Default.Schedule) {
        viewModel.navigateWorkspace(WorkspaceDrawerDest.ROUTINES)
      },
      SettingsSearchEntry("Connectors & MCP", "$connectedConnectorsCount active • GitHub, Notion, MCP URLs & Direct Apps", "connector plugin mcp server github notion slack url app permission", Icons.Default.Hub) {
        viewModel.navigateWorkspace(WorkspaceDrawerDest.CONNECTORS)
      },
      SettingsSearchEntry("Accounts & Pages", "$connectedAccountsCount connected • Instagram, Facebook, X, Custom Login", "instagram facebook x twitter whatsapp social account id password login post auto reply", Icons.Default.AccountCircle) {
        viewModel.navigateWorkspace(WorkspaceDrawerDest.SOCIAL_ACCOUNTS)
      },
    )
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(tokens.background)
      .statusBarsPadding(),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top Bar (Circular Back | Centered Title | Circular Info) matching Screenshot 3
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(
          onClick = {
            if (activeSection != SettingsSection.ROOT) {
              activeSection = SettingsSection.ROOT
            } else {
              onBackToChat()
            }
          },
          shape = CircleShape,
          color = tokens.surface,
          border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .testTag("settings_back_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = tokens.text,
              modifier = Modifier.size(20.dp),
            )
          }
        }

        Text(
          text = activeSection.title,
          fontSize = 19.sp,
          fontWeight = FontWeight.SemiBold,
          color = tokens.text,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        Surface(
          onClick = { showInfoDialog = true },
          shape = CircleShape,
          color = tokens.surface,
          border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .testTag("settings_info_button"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              Icons.Default.Info,
              contentDescription = "LEGEND Runtime Info",
              tint = tokens.text,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      if (activeSection == SettingsSection.ROOT) {
        val trimmedQuery = searchQuery.trim()
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = 104.dp,
          ),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          if (trimmedQuery.isNotBlank()) {
            val matches = allSearchEntries.filter {
              it.title.contains(trimmedQuery, ignoreCase = true) ||
                it.subtitle.contains(trimmedQuery, ignoreCase = true) ||
                it.keywords.contains(trimmedQuery, ignoreCase = true)
            }
            item {
              if (matches.isEmpty()) {
                Surface(
                  shape = RoundedCornerShape(22.dp),
                  color = tokens.surface,
                  border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = "No settings matching \"$trimmedQuery\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.icon,
                    modifier = Modifier.padding(20.dp),
                  )
                }
              } else {
                SettingsGroupCard {
                  matches.forEachIndexed { idx, entry ->
                    if (idx > 0) SettingsDivider()
                    SettingsGroupRow(
                      icon = entry.icon,
                      title = entry.title,
                      trailingValue = entry.subtitle,
                      onClick = entry.onClick,
                    )
                  }
                }
              }
            }
          } else {
            // GROUP 1: Identity, Mode, Providers, Database (4 rows matching Screenshot 3)
            item {
              SettingsGroupCard {
                SettingsGroupRow(
                  icon = Icons.Default.Person,
                  title = "Active Agent",
                  trailingValue = activeAgent.name,
                  testTag = "settings_agent_row",
                  onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.AGENTS) },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.Psychology,
                  title = "LEGEND",
                  trailingValue = prefs.resolvedReasoningLevel().label,
                  trailingHighlight = true,
                  testTag = "settings_brain_hub_row",
                  onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.BRAIN_HUB) },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = if (prefs.forceOfflineMode || !networkAvailable) Icons.Default.WifiOff else Icons.Default.Public,
                  title = "AI Mode",
                  trailingValue = modeLabel,
                  trailingHighlight = true,
                  testTag = "settings_ai_mode_row",
                  onClick = { viewModel.toggleForceOfflineMode() },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.Key,
                  title = "Providers & API Keys",
                  trailingValue = activeProvider.selectedModel,
                  testTag = "settings_providers_row",
                  onClick = { onOpenSetupHub(0) },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.AutoAwesome,
                  title = "Database & Storage",
                  trailingValue = activeDatabase.displayName,
                  highlightRow = true,
                  testTag = "settings_database_row",
                  onClick = { onOpenSetupHub(1) },
                )
              }
            }

            // GROUP 2: Featured Customize Card (matching Screenshot 3 middle card)
            item {
              SettingsGroupCard {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable { activeSection = SettingsSection.CUSTOMIZE }
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .testTag("settings_customize_row"),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                  Icon(
                    Icons.Default.Tune,
                    contentDescription = null,
                    tint = tokens.text,
                    modifier = Modifier.size(22.dp),
                  )
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                      text = "Customize LEGEND",
                      style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                      color = tokens.text,
                    )
                    Text(
                      text = "System / White / Black themes, COSMIC AI, Reactor Orb, wallpaper & speed",
                      style = MaterialTheme.typography.bodySmall,
                      color = tokens.icon,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = tokens.icon,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }

            // GROUP 3: System Controls & Features (6 rows matching Screenshot 3 bottom list)
            item {
              SettingsGroupCard {
                SettingsGroupRow(
                  icon = Icons.Default.Settings,
                  title = "General & Floating Ball",
                  trailingValue = if (overlayRunning) "Active" else "",
                  testTag = "settings_general_floating_row",
                  onClick = { activeSection = SettingsSection.GENERAL_FLOATING },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.Language,
                  title = "System Integration",
                  trailingValue = if (defaultBrowserStatus.kind == SystemRoleStatusKind.ENABLED) "Default Browser" else "Browser & AI",
                  testTag = "settings_system_integration_row",
                  onClick = {
                    viewModel.refreshSystemIntegrationStatuses()
                    activeSection = SettingsSection.SYSTEM_INTEGRATION
                  },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.AccessibilityNew,
                  title = "Permissions & Control",
                  trailingValue = if (accessibilityConnected && hasOverlayPermission && hasMicPermission) "Ready" else "Setup",
                  testTag = "settings_permissions_row",
                  onClick = { activeSection = SettingsSection.PERMISSIONS },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.Notifications,
                  title = "Notifications & Quick Reply",
                  testTag = "settings_notifications_row",
                  onClick = { showNotificationsDialog = true },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.GraphicEq,
                  title = "Voice & Speech",
                  trailingValue = voiceState.voiceMode.name.lowercase().replaceFirstChar { it.uppercase() },
                  testTag = "settings_voice_row",
                  onClick = { activeSection = SettingsSection.VOICE },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.VerifiedUser,
                  title = "Safety & Controls",
                  testTag = "settings_safety_row",
                  onClick = { activeSection = SettingsSection.SAFETY },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.Hub,
                  title = "Plugins & Connectors (MCP)",
                  trailingValue = if (connectedConnectorsCount > 0) "$connectedConnectorsCount active" else "Connect",
                  testTag = "settings_connectors_row",
                  onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.CONNECTORS) },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.AccountCircle,
                  title = "Accounts & Pages",
                  trailingValue = if (connectedAccountsCount > 0) "$connectedAccountsCount connected" else "Connect",
                  testTag = "settings_social_accounts_row",
                  onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.SOCIAL_ACCOUNTS) },
                )
                SettingsDivider()
                SettingsGroupRow(
                  icon = Icons.Default.Schedule,
                  title = "Auto-Pilot & Routines",
                  testTag = "open_routines_from_settings",
                  onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.ROUTINES) },
                )
              }
            }
          }
        }
      } else {
        // Sub-pages keeping 100% of LEGEND controls rich & accessible
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 36.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          when (activeSection) {
            SettingsSection.CUSTOMIZE -> {
              item {
                val activeAppearanceMode = com.example.data.model.ThemeAppearanceMode.safeValueOf(prefs.themeAppearanceMode)
                val sysDark = isSystemInDarkTheme()
                val resolvedSurfaceWord = if (tokens.isDark) "Black" else "White"
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      Icon(Icons.Default.Palette, contentDescription = null, tint = tokens.primary)
                      Column {
                        Text("Themes & Surface Mode", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                        Text(
                          "Pick any accent + switch between System, White (Light), or Black (Dark)",
                          style = MaterialTheme.typography.bodySmall,
                          color = tokens.icon,
                        )
                      }
                    }

                    Text("Base Surface (White / Black)", style = MaterialTheme.typography.labelLarge, color = tokens.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                      com.example.data.model.ThemeAppearanceMode.entries.forEach { mode ->
                        val chipTag = when (mode) {
                          com.example.data.model.ThemeAppearanceMode.SYSTEM -> "appearance_mode_system"
                          com.example.data.model.ThemeAppearanceMode.LIGHT -> "appearance_mode_light"
                          com.example.data.model.ThemeAppearanceMode.DARK -> "appearance_mode_dark"
                        }
                        FilterChip(
                          selected = activeAppearanceMode == mode,
                          onClick = { viewModel.setThemeAppearanceMode(mode) },
                          label = { Text(mode.label, maxLines = 1) },
                          modifier = Modifier.testTag(chipTag),
                        )
                      }
                    }

                    Text("Color Palette ($resolvedSurfaceWord + Accent)", style = MaterialTheme.typography.labelLarge, color = tokens.text)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      items(BuiltInCatalog.themes, key = { it.id }) { profile ->
                        val selected = prefs.activeThemeId == profile.id
                        val previewTokens = com.example.ui.theme.CosmicThemeTokens.fromProfile(
                          p = profile,
                          appearanceMode = activeAppearanceMode,
                          systemDark = sysDark,
                        )
                        Card(
                          colors = CardDefaults.cardColors(containerColor = previewTokens.surface),
                          modifier = Modifier
                            .border(
                              width = 2.dp,
                              color = if (selected) previewTokens.primary else previewTokens.border,
                              shape = RoundedCornerShape(14.dp),
                            )
                            .clickable { viewModel.selectTheme(profile.id) }
                            .testTag("theme_card_${profile.id}"),
                        ) {
                          Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                          ) {
                            Box(
                              modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(previewTokens.primary),
                            )
                            Box(
                              modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(previewTokens.background)
                                .border(1.dp, previewTokens.border, CircleShape),
                            )
                            Text(
                              "${profile.name} + $resolvedSurfaceWord",
                              color = previewTokens.text,
                              style = MaterialTheme.typography.labelLarge,
                              maxLines = 1,
                            )
                          }
                        }
                      }
                    }
                  }
                }
              }

              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                      CosmicOrbPreview(
                        preset = currentPreset,
                        speed = prefs.animationSpeed,
                        intensity = prefs.animationIntensity,
                        customMediaUri = prefs.customMediaUri,
                        size = 52.dp,
                      )
                      Column {
                        Text("AI & Floating Ball Animation", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                        Text("Interactive Red+Black LEGEND Reactor or COSMIC presets", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                      }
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
            }

            SettingsSection.GENERAL_FLOATING -> {
              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.primary.copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            if (overlayRunning) "Visible across all apps until turned off" else "Shows selected AI orb across every app",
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
                  }
                }
              }

              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, tint = tokens.tertiary)
                      Text("Floating Windows (Apps & URLs)", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                    }
                    Text(
                      if (flappsPkg != null) "Play Store 'Floating Apps' detected ($flappsPkg). Pick any Installed App or URL Window below!"
                      else "Run Installed Apps (e.g. Free Fire, WhatsApp) in freeform bounds OR resizable URL Web Windows!",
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
            }

            SettingsSection.PERMISSIONS -> {
              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("System Permissions & Phone Control", style = MaterialTheme.typography.titleMedium, color = tokens.text)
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
                      title = "Microphone (Voice & Call Talk)",
                      subtitle = if (hasMicPermission) "Granted — talk anytime or wake via agent name" else "Required for live voice & always-on listening",
                      granted = hasMicPermission,
                      onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    )
                    PermissionRow(
                      icon = Icons.Default.AccessibilityNew,
                      title = "Full Phone Control & Screen Reader",
                      subtitle = when {
                        accessibilityConnected -> "Bound & Live (${latestScreenSnapshot?.nodes?.size ?: 0} UI elements read)"
                        sysAccessibilityEnabled -> "Enabled in Settings — toggle LEGEND off & back on to rebind"
                        else -> "Enable LEGEND so all agents can read screen & automate tasks"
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
                      subtitle = if (notifReaderGranted) "Enabled — read messages & send smart replies" else "Allow LEGEND to read notifications & quick reply",
                      granted = notifReaderGranted,
                      onAction = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                      },
                    )
                  }
                }
              }
            }

            SettingsSection.VOICE -> {
              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val activeNick = activeAgent.wakeWord.ifBlank { activeAgent.name }
                    Text("Listening Modes", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                    Text(
                      "Single captures one command now. Always runs continuously in background and responds when you say \"$activeNick\".",
                      style = MaterialTheme.typography.bodySmall,
                      color = tokens.icon,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                      OutlinedButton(
                        onClick = {
                          if (!hasMicPermission) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                          else viewModel.startVoiceWithMode(VoiceListeningMode.SINGLE, toggleIfActive = voiceState.active && voiceState.voiceMode == VoiceListeningMode.SINGLE)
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
                          if (!hasMicPermission) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                          else viewModel.startVoiceWithMode(VoiceListeningMode.ALWAYS, toggleIfActive = voiceState.active && voiceState.voiceMode == VoiceListeningMode.ALWAYS)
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
                        Text(if (callState.talkOnCallEnabled) "Call ON" else "Call AI", maxLines = 1, overflow = TextOverflow.Ellipsis)
                      }
                    }
                    if (callState.statusMessage.isNotBlank()) {
                      Text(callState.statusMessage, style = MaterialTheme.typography.bodySmall, color = tokens.tertiary)
                    }
                  }
                }
              }

              item {
                val pType = ProviderType.safeValueOf(activeProvider.providerType)
                val voices = remember(pType) { viewModel.voiceEngine.voicesForProvider(pType) }
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${activeAgent.name}'s Voice Profile", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                    Text("Tap any voice (including Deep Male Natural) to apply & hear a live preview.", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                      voices.forEach { v ->
                        FilterChip(
                          selected = activeAgent.voiceName == v,
                          onClick = { viewModel.switchActiveAgentVoice(v, speakSample = true) },
                          label = { Text(v, maxLines = 1) },
                        )
                      }
                    }
                  }
                }
              }
            }

            SettingsSection.SAFETY -> {
              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      Icon(Icons.Default.Shield, contentDescription = null, tint = tokens.primary)
                      Text("Strict 3-Point Confirmation Guard", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                    }
                    Text(
                      "Agents execute regular chats, screen reads, navigation, app builds, files & videos immediately — and ONLY pause for explicit confirmation on these 3 sensitive actions:",
                      style = MaterialTheme.typography.bodySmall,
                      color = tokens.icon,
                    )
                    Text("1. Payment / UPI / Checkout transactions", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
                    Text("2. Changing device hardware or system settings", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
                    Text("3. Downloading or deleting apps, files, or data", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
                  }
                }
              }

              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text("Force Offline Mode", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                        Text(
                          if (prefs.forceOfflineMode) "ON — runs 100% locally with zero network requests"
                          else "OFF — Hybrid auto-switches seamlessly between Online Cloud/Web & Offline LEGEND",
                          style = MaterialTheme.typography.bodySmall,
                          color = tokens.icon,
                        )
                      }
                      Switch(
                        checked = prefs.forceOfflineMode,
                        onCheckedChange = { viewModel.toggleForceOfflineMode(it) },
                        modifier = Modifier.testTag("force_offline_switch"),
                      )
                    }
                  }
                }
              }
            }

            SettingsSection.SYSTEM_INTEGRATION -> {
              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(
                      1.dp,
                      if (defaultBrowserStatus.kind == SystemRoleStatusKind.ENABLED) tokens.primary else tokens.border,
                      RoundedCornerShape(20.dp),
                    ),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Language, contentDescription = null, tint = tokens.primary)
                        Text(defaultBrowserStatus.title, style = MaterialTheme.typography.titleMedium, color = tokens.text)
                      }
                      Surface(
                        color = if (defaultBrowserStatus.kind == SystemRoleStatusKind.ENABLED) {
                          tokens.primary.copy(alpha = 0.2f)
                        } else {
                          tokens.border.copy(alpha = 0.35f)
                        },
                        shape = RoundedCornerShape(10.dp),
                      ) {
                        Text(
                          text = defaultBrowserStatus.statusLabel,
                          style = MaterialTheme.typography.labelMedium,
                          color = if (defaultBrowserStatus.kind == SystemRoleStatusKind.ENABLED) tokens.primary else tokens.text,
                          fontWeight = FontWeight.Bold,
                          modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("default_browser_status_badge"),
                        )
                      }
                    }
                    Text(defaultBrowserStatus.detail, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                      Button(
                        onClick = {
                          runCatching {
                            roleRequestLauncher.launch(SystemIntegrationHelper.createRequestDefaultBrowserIntent(context))
                          }.onFailure {
                            viewModel.showError("Unable to open system Default Browser prompt: ${it.message}")
                          }
                        },
                        modifier = Modifier
                          .weight(1f)
                          .testTag("set_default_browser_button"),
                      ) {
                        Text("Set as Default Browser", maxLines = 1, overflow = TextOverflow.Ellipsis)
                      }
                      OutlinedButton(
                        onClick = {
                          runCatching {
                            context.startActivity(
                              SystemIntegrationHelper.createDefaultAppsSettingsIntent(context)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                          }
                        },
                        modifier = Modifier.testTag("open_default_apps_settings_button"),
                      ) {
                        Text("Default Apps")
                      }
                    }
                  }
                }
              }

              item {
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(
                      1.dp,
                      if (defaultAssistantStatus.kind == SystemRoleStatusKind.ENABLED) tokens.primary else tokens.border,
                      RoundedCornerShape(20.dp),
                    ),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = tokens.tertiary)
                        Text(defaultAssistantStatus.title, style = MaterialTheme.typography.titleMedium, color = tokens.text)
                      }
                      Surface(
                        color = if (defaultAssistantStatus.kind == SystemRoleStatusKind.ENABLED) {
                          tokens.primary.copy(alpha = 0.2f)
                        } else {
                          tokens.border.copy(alpha = 0.35f)
                        },
                        shape = RoundedCornerShape(10.dp),
                      ) {
                        Text(
                          text = defaultAssistantStatus.statusLabel,
                          style = MaterialTheme.typography.labelMedium,
                          color = if (defaultAssistantStatus.kind == SystemRoleStatusKind.ENABLED) tokens.primary else tokens.text,
                          fontWeight = FontWeight.Bold,
                          modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("default_assistant_status_badge"),
                        )
                      }
                    }
                    Text(defaultAssistantStatus.detail, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                      Button(
                        onClick = {
                          runCatching {
                            roleRequestLauncher.launch(SystemIntegrationHelper.createRequestDefaultAssistantIntent(context))
                          }.onFailure {
                            viewModel.showError("Unable to open system Assistant prompt: ${it.message}")
                          }
                        },
                        modifier = Modifier
                          .weight(1f)
                          .testTag("set_default_assistant_button"),
                      ) {
                        Text("Set Default AI Assistant", maxLines = 1, overflow = TextOverflow.Ellipsis)
                      }
                      OutlinedButton(
                        onClick = {
                          runCatching {
                            context.startActivity(
                              SystemIntegrationHelper.createAssistantSettingsIntent(context)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                          }
                        },
                        modifier = Modifier.testTag("open_assistant_settings_button"),
                      ) {
                        Text("Assistant Settings")
                      }
                    }
                  }
                }
              }

              item {
                val activeEngine = prefs.resolvedSearchEngine()
                Card(
                  colors = CardDefaults.cardColors(containerColor = tokens.surface),
                  modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
                ) {
                  Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Browser Preferences", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                    Text("Default Search Engine", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                      BrowserSearchEngine.entries.forEach { engine ->
                        FilterChip(
                          selected = activeEngine == engine,
                          onClick = { viewModel.updateBrowserPreferences(searchEngine = engine) },
                          label = { Text(engine.label) },
                          modifier = Modifier.testTag("search_engine_${engine.name.lowercase()}"),
                        )
                      }
                    }

                    HorizontalDivider(color = tokens.border)

                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text("Open links inside LEGEND Browser", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
                        Text("Tap links in AI chat to open inside the built-in browser instead of Chrome", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                      }
                      Switch(
                        checked = prefs.openLinksInAppBrowser,
                        onCheckedChange = { viewModel.updateBrowserPreferences(openLinksInAppBrowser = it) },
                        modifier = Modifier.testTag("pref_open_links_in_app_switch"),
                      )
                    }

                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text("Preserve browser sessions", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
                        Text("Keep normal open tabs saved when switching screens or restarting", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                      }
                      Switch(
                        checked = prefs.preserveBrowserSessions,
                        onCheckedChange = { viewModel.updateBrowserPreferences(preserveBrowserSessions = it) },
                        modifier = Modifier.testTag("pref_preserve_sessions_switch"),
                      )
                    }

                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text("Enable browser AI integration", style = MaterialTheme.typography.bodyMedium, color = tokens.text)
                        Text("Show AI assistant beside browser bar & auto-research web requests from chat", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
                      }
                      Switch(
                        checked = prefs.enableBrowserAiIntegration,
                        onCheckedChange = { viewModel.updateBrowserPreferences(enableBrowserAiIntegration = it) },
                        modifier = Modifier.testTag("pref_enable_browser_ai_switch"),
                      )
                    }

                    OutlinedButton(
                      onClick = { viewModel.openInBuiltInBrowser() },
                      modifier = Modifier
                        .fillMaxWidth()
                        .testTag("launch_builtin_browser_from_settings"),
                    ) {
                      Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(6.dp))
                      Text("Open Built-In AI Browser")
                    }
                  }
                }
              }
            }

            SettingsSection.ROOT -> Unit
          }
        }
      }
    }

    // Floating Bottom "Search settings" Capsule matching Screenshot 3
    if (activeSection == SettingsSection.ROOT) {
      Box(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .navigationBarsPadding()
          .imePadding()
          .padding(horizontal = 16.dp, vertical = 12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(28.dp),
          color = tokens.surface,
          shadowElevation = 6.dp,
          border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Default.Search, contentDescription = null, tint = tokens.icon, modifier = Modifier.size(20.dp))
            Box(modifier = Modifier.weight(1f)) {
              if (searchQuery.isEmpty()) {
                Text("Search settings", color = tokens.icon, style = MaterialTheme.typography.bodyLarge)
              }
              BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = tokens.text),
                cursorBrush = SolidColor(tokens.primary),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("settings_search_input"),
              )
            }
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = tokens.icon, modifier = Modifier.size(18.dp))
              }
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

  if (showNotificationsDialog) {
    NotificationsInboxDialog(viewModel = viewModel, onDismiss = { showNotificationsDialog = false })
  }

  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = { Text("LEGEND AI Status") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Active Agent: ${activeAgent.name} (Wake word: ${activeAgent.wakeWord})")
          Text("Engine Mode: $modeLabel")
          Text("Provider: ${activeProvider.providerType} • ${activeProvider.selectedModel}")
          Text("Database: ${activeDatabase.displayName}")
          Text("Accessibility: ${if (accessibilityConnected) "Connected" else "Not connected"}")
          Text("Floating Overlay: ${if (overlayRunning) "Running" else "Off"}")
        }
      },
      confirmButton = {
        TextButton(onClick = { showInfoDialog = false }) { Text("Close") }
      },
    )
  }
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
  val tokens = LocalCosmicTheme.current
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = tokens.surface,
    border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      content()
    }
  }
}

@Composable
private fun SettingsDivider() {
  val tokens = LocalCosmicTheme.current
  HorizontalDivider(
    color = tokens.border.copy(alpha = 0.65f),
    modifier = Modifier.padding(horizontal = 16.dp),
  )
}

@Composable
private fun SettingsGroupRow(
  icon: ImageVector,
  title: String,
  trailingValue: String = "",
  trailingHighlight: Boolean = false,
  highlightRow: Boolean = false,
  testTag: String? = null,
  onClick: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val titleTint = if (highlightRow) tokens.primary else tokens.text
  val iconTint = if (highlightRow) tokens.primary else tokens.text
  val valueTint = if (trailingHighlight) tokens.primary else tokens.icon
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
      .clickable(onClick = onClick)
      .padding(horizontal = 18.dp, vertical = 15.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Icon(
      icon,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(21.dp),
    )
    Text(
      text = title,
      style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Normal),
      color = titleTint,
      modifier = Modifier.weight(1f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (trailingValue.isNotBlank()) {
      Text(
        text = trailingValue,
        style = MaterialTheme.typography.bodyMedium,
        color = valueTint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Icon(
      Icons.AutoMirrored.Filled.KeyboardArrowRight,
      contentDescription = null,
      tint = tokens.icon,
      modifier = Modifier.size(20.dp),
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
            "Add custom websites or web tools to open inside LEGEND's resizable floating browser windows.",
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
