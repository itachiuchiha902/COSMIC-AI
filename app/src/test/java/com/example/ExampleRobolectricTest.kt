package com.example

import android.content.Context
import android.graphics.Rect
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.ai.OfflineAssistantEngine
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.AgentProfile
import com.example.data.model.AutomationRoutine
import com.example.data.model.ChatMessage
import com.example.data.model.CollabMessage
import com.example.data.model.DatabaseConfig
import com.example.data.model.DatabaseType
import com.example.data.model.HomeWidgetConfig
import com.example.data.model.HomeWidgetKind
import com.example.data.model.InbuiltWidgetType
import com.example.data.model.MessageRole
import com.example.data.model.ProviderType
import com.example.data.model.RoutineTriggerType
import com.example.services.AccessibilityBridge
import com.example.services.AutonomousDeviceAgent
import com.example.services.CapturedNotification
import com.example.services.CosmicAccessibilityService
import com.example.services.CosmicAppRuntime
import com.example.services.DeviceTaskExecutor
import com.example.services.FloatingWindowKind
import com.example.services.FloatingWindowPin
import com.example.services.HomeWidgetRuntime
import com.example.services.NotificationReaderBridge
import com.example.services.RoutineEvaluator
import com.example.services.ScreenNodeInfo
import com.example.services.ScreenSnapshot
import com.example.services.SensitiveActionCategory
import com.example.services.SensitiveActionGuard
import com.example.ui.components.packWidgetRows
import com.example.voice.CosmicVoiceEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

  @Test
  fun `app name matches COSMIC AI`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("COSMIC AI", context.getString(R.string.app_name))
  }

  @Test
  fun `local mobile RAM repository persists messages collab history and database configs`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = LocalCosmicRepository(context)
    val session = repo.createSession("Test Chat", "proj_general", "agent_cosmic_default")
    repo.addMessage(ChatMessage(sessionId = session.id, role = MessageRole.USER, text = "Hello Cosmic"))

    val collab = repo.createCollabSession("Space Mission Plan", listOf("agent_cosmic_default", "agent_jarvis_ops"), 3)
    repo.addCollabMessage(CollabMessage(sessionId = collab.id, senderName = "Cosmic", senderAgentId = "agent_cosmic_default", modelId = "gemini-2.5-flash", text = "Phase 1 ready"))

    val snapshot = repo.exportWorkspaceSnapshotJson()
    assertTrue(snapshot.contains("Hello Cosmic"))
    assertTrue(snapshot.contains("Space Mission Plan"))
    assertTrue(snapshot.contains("Phase 1 ready"))

    repo.saveDatabase(
      DatabaseConfig(
        id = "db_supa_test",
        displayName = "Supabase Test",
        databaseType = DatabaseType.SUPABASE.name,
        endpointUrl = "https://example.supabase.co",
        active = true,
      ),
    )
    assertTrue(repo.databases.value.any { it.id == "db_supa_test" })
  }

  @Test
  fun `device task executor classifies complex multi step automation and screen read`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val executor = DeviceTaskExecutor(context)

    val complexRes = executor.tryExecute("open youtube and check my profile latest video and share it to my friend on WhatsApp app after sending call my friend")
    assertTrue(complexRes.requiresAutonomousLoop)
    assertFalse(complexRes.isSingleStepControl)

    val instagramBigTask = executor.tryExecute("open Instagram and go on chat section and send message on my friends dm type message or reply according to their message")
    assertTrue(instagramBigTask.requiresAutonomousLoop)
    assertFalse(instagramBigTask.isSingleStepControl)

    val oneByOneCommands = listOf(
      "open chat section",
      "go to dm",
      "tap Rahul",
      "type message hello kaise ho",
      "reply according to his message",
      "चैट सेक्शन खोलो",
      "जवाब दो",
    )
    oneByOneCommands.forEach { cmd ->
      val res = executor.tryExecute(cmd)
      assertTrue("Expected autonomous single-step control for: $cmd", res.requiresAutonomousLoop && res.isSingleStepControl)
    }

    val normalChat = executor.tryExecute("write a poem about clouds")
    assertFalse(normalChat.handled)
    assertFalse(normalChat.requiresAutonomousLoop)
    assertFalse(normalChat.isScreenReadRequest)

    assertEquals("instagram", AutonomousDeviceAgent.resolveAppAlias("insta"))
    assertEquals("whatsapp", AutonomousDeviceAgent.resolveAppAlias("व्हाट्सएप"))

    val readQueries = listOf(
      "read the screen",
      "read my screen right now",
      "screen pe kya chal raha hai dekh ke batao",
      "स्क्रीन पर क्या है पढ़ो",
      "lee la pantalla",
      "اقرأ الشاشة",
      "lis l'écran",
      "读取屏幕内容",
      "画面を読んで",
      "স্ক্রিন পড়ো",
    )
    readQueries.forEach { q ->
      assertTrue("Expected screen read detection for: $q", executor.tryExecute(q).isScreenReadRequest)
    }

    assertTrue(executor.looksLikeCallTalkCommand("call pe baat karo"))
  }

  @Test
  fun `accessibility bridge detects system enabled status and holds rich screen snapshot`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
    assertFalse(AccessibilityBridge.isAccessibilityEnabledInSystem(context))

    val expectedComponent = "${context.packageName}/${CosmicAccessibilityService::class.java.name}"
    Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, expectedComponent)
    assertTrue(AccessibilityBridge.isAccessibilityEnabledInSystem(context))

    val snap = ScreenSnapshot(
      packageName = "com.google.android.youtube",
      windowCount = 1,
      nodes = listOf(
        ScreenNodeInfo(
          index = 1,
          windowTitle = "YouTube",
          packageName = "com.google.android.youtube",
          text = "Subscribe",
          contentDesc = "Subscribe to channel",
          hintText = "",
          stateText = "",
          viewId = "subscribe_button",
          className = "Button",
          clickable = true,
          editable = false,
          scrollable = false,
          checked = null,
          selected = false,
          enabled = true,
          bounds = Rect(10, 20, 200, 90),
        ),
      ),
      promptSummary = "Active App Package: com.google.android.youtube\n[1] \"Subscribe\"",
    )
    assertEquals(1, snap.nodes.size)
    assertEquals("com.google.android.youtube", snap.packageName)
  }

  @Test
  fun `floating window pins support installed apps without url and web url windows`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val updated = CosmicAppRuntime.addPinnedWindow(
      context,
      FloatingWindowPin(
        id = "pin_app_com.dts.freefireth",
        title = "Free Fire",
        kind = FloatingWindowKind.INSTALLED_APP,
        packageName = "com.dts.freefireth",
      ),
    )
    assertTrue(updated.any { it.kind == FloatingWindowKind.INSTALLED_APP && it.packageName == "com.dts.freefireth" && it.url.isEmpty() })
  }

  @Test
  fun `voice engine provides distinct voices per provider and handles preview without crashing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val engine = CosmicVoiceEngine(context)
    assertTrue(engine.voicesForProvider(ProviderType.GEMINI).contains("Aoede (Warm)"))
    assertTrue(engine.voicesForProvider(ProviderType.OPENAI).contains("Nova (Bright)"))
    engine.speakForAgent("Testing voice preview", AgentProfile(name = "Cosmic", voiceName = "Aoede (Warm)"))
    engine.shutdown()
  }

  @Test
  fun `home widgets support inbuilt web embed app widget agent placement resize and row packing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = LocalCosmicRepository(context)
    assertTrue(repo.homeWidgets.value.isNotEmpty())

    val webWidget = HomeWidgetConfig(
      id = "hw_web_1",
      title = "YouTube",
      kind = HomeWidgetKind.WEB_EMBED.name,
      webUrl = "https://m.youtube.com",
      widthSpan = 2,
      heightDp = 240,
    )
    repo.saveHomeWidget(webWidget, insertAtIndex = 0)
    assertEquals("hw_web_1", repo.homeWidgets.value.first().id)

    val agentWidget = HomeWidgetConfig(
      id = "hw_agent_1",
      title = "Cosmic Brief",
      kind = HomeWidgetKind.AGENT.name,
      agentId = "agent_cosmic_default",
      agentPrompt = "Daily briefing",
      widthSpan = 1,
      heightDp = 180,
    )
    repo.saveHomeWidget(agentWidget, insertAtIndex = 1)
    assertEquals(1, repo.homeWidgets.value.indexOfFirst { it.id == "hw_agent_1" })

    repo.resizeHomeWidget("hw_agent_1", widthSpan = 2, heightDp = 310)
    val resized = repo.homeWidgets.value.first { it.id == "hw_agent_1" }
    assertEquals(2, resized.widthSpan)
    assertEquals(310, resized.heightDp)

    repo.moveHomeWidget("hw_agent_1", -1)
    assertEquals("hw_agent_1", repo.homeWidgets.value.first().id)

    val rows = packWidgetRows(repo.homeWidgets.value)
    assertTrue(rows.isNotEmpty())
    assertEquals(1, rows.first().size)

    val snapshot = repo.exportWorkspaceSnapshotJson()
    assertTrue(snapshot.contains("hw_web_1"))
    assertTrue(snapshot.contains("hw_agent_1"))

    // Installed app widget query should execute safely under Robolectric
    val providers = HomeWidgetRuntime.loadInstalledWidgetProviders(context)
    assertTrue(providers.size >= 0)
  }

  @Test
  fun `sensitive action guard triggers ONLY on payment settings change and download or delete`() {
    assertEquals(SensitiveActionCategory.PAYMENT, SensitiveActionGuard.classify("pay 500 via upi on google pay"))
    assertEquals(SensitiveActionCategory.PAYMENT, SensitiveActionGuard.classify("complete checkout payment"))

    assertEquals(SensitiveActionCategory.DEVICE_SETTINGS_CHANGE, SensitiveActionGuard.classify("turn off wifi"))
    assertEquals(SensitiveActionCategory.DEVICE_SETTINGS_CHANGE, SensitiveActionGuard.classify("change device setting brightness"))
    assertEquals(
      SensitiveActionCategory.DEVICE_SETTINGS_CHANGE,
      SensitiveActionGuard.classify("toggle Bluetooth switch", targetPackage = "com.android.settings"),
    )

    assertEquals(SensitiveActionCategory.DOWNLOAD_OR_DELETE, SensitiveActionGuard.classify("download gta app"))
    assertEquals(SensitiveActionCategory.DOWNLOAD_OR_DELETE, SensitiveActionGuard.classify("delete recent note"))
    assertEquals(SensitiveActionCategory.DOWNLOAD_OR_DELETE, SensitiveActionGuard.classify("uninstall app"))

    // Normal actions MUST NOT trigger confirmation
    assertNull(SensitiveActionGuard.classify("open wifi settings"))
    assertNull(SensitiveActionGuard.classify("open youtube and play music"))
    assertNull(SensitiveActionGuard.classify("open instagram and send dm to Rahul"))
    assertNull(SensitiveActionGuard.classify("scroll down"))
    assertNull(SensitiveActionGuard.classify("call mom"))
  }

  @Test
  fun `active agent wake word responds only when switched agent nickname is spoken`() {
    val jarvis = AgentProfile(id = "a_jarvis", name = "Jarvis", wakeWord = "Jarvis")
    val cosmic = AgentProfile(id = "a_cosmic", name = "Cosmic", wakeWord = "Cosmic")

    val (jarvisHit, stripped) = CosmicVoiceEngine.matchActiveAgentWakeWord("Jarvis open youtube", jarvis)
    assertTrue(jarvisHit)
    assertEquals("open youtube", stripped)

    val (wrongAgentHit, _) = CosmicVoiceEngine.matchActiveAgentWakeWord("Cosmic open youtube", jarvis)
    assertFalse(wrongAgentHit)

    val (noNickHit, _) = CosmicVoiceEngine.matchActiveAgentWakeWord("open youtube right now", jarvis)
    assertFalse(noNickHit)

    val (cosmicHit, cosmicCmd) = CosmicVoiceEngine.matchActiveAgentWakeWord("hey Cosmic what is the time", cosmic)
    assertTrue(cosmicHit)
    assertEquals("what is the time", cosmicCmd)
  }

  @Test
  fun `offline assistant engine answers normal chat math conversions and qa offline`() {
    val cosmic = AgentProfile(name = "Cosmic", wakeWord = "Cosmic")

    assertTrue(OfflineAssistantEngine.answerOfflineChat("Hello kaise ho", cosmic).contains("Cosmic"))
    assertTrue(OfflineAssistantEngine.answerOfflineChat("25 * 4", cosmic).contains("100"))
    assertTrue(OfflineAssistantEngine.answerOfflineChat("15% of 200", cosmic).contains("30"))
    assertTrue(OfflineAssistantEngine.answerOfflineChat("10 km to miles", cosmic).contains("6.21"))
    assertTrue(OfflineAssistantEngine.answerOfflineChat("what is photosynthesis", cosmic).contains("chloroplast", ignoreCase = true))
    assertTrue(OfflineAssistantEngine.answerOfflineChat("capital of india", cosmic).contains("New Delhi"))
  }

  @Test
  fun `routines repository persistence evaluator and notification smart replies work`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = LocalCosmicRepository(context)

    val routine = AutomationRoutine(
      id = "rtn_test_app",
      name = "YouTube Focus",
      triggerType = RoutineTriggerType.APP_OPENED.name,
      triggerValue = "youtube",
      taskPrompt = "Remind me to watch study playlists",
      enabled = true,
      lastRunMs = 0L,
    )
    repo.saveRoutine(routine)
    assertTrue(repo.routines.value.any { it.id == "rtn_test_app" })

    assertTrue(
      RoutineEvaluator.shouldTriggerNow(
        routine = routine,
        nowMs = 1_000_000L,
        currentBatteryPct = 80,
        foregroundPackage = "com.google.android.youtube",
        lastForegroundPkg = "com.example",
      ),
    )

    val batteryRtn = AutomationRoutine(
      triggerType = RoutineTriggerType.BATTERY_LOW.name,
      triggerValue = "20",
      enabled = true,
      lastRunMs = 0L,
    )
    assertTrue(RoutineEvaluator.shouldTriggerNow(batteryRtn, 5_000_000L, currentBatteryPct = 15, "", ""))
    assertFalse(RoutineEvaluator.shouldTriggerNow(batteryRtn, 5_000_000L, currentBatteryPct = 55, "", ""))

    val notif = CapturedNotification(
      key = "k1",
      packageName = "com.whatsapp",
      appName = "WhatsApp",
      sender = "Rahul",
      message = "Kahan pahuncha?",
      postedAtMs = 123L,
      canDirectReply = true,
    )
    val replies = NotificationReaderBridge.suggestOfflineReplies(notif)
    assertTrue(replies.isNotEmpty())
  }
}
