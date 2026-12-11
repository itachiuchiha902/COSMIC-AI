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
import kotlinx.coroutines.flow.firstOrNull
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
  fun `app name matches LEGEND and default theme and orb preserve COSMIC AI option`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("LEGEND", context.getString(R.string.app_name))

    val themes = com.example.data.model.BuiltInCatalog.themes
    assertEquals("legend_crimson", themes.first().id)
    assertTrue(themes.any { it.id == "cosmic_nebula" && it.name == "COSMIC AI" })

    val prefs = com.example.data.model.UserPreferences()
    assertEquals("legend_crimson", prefs.activeThemeId)
    assertEquals(com.example.data.model.AnimationPreset.LEGEND.name, prefs.animationPreset)

    val orb = com.example.services.FloatingOrbView(context)
    orb.notifyPressDown()
    orb.notifyDragMovement(18f, -12f)
    orb.notifySnapOrTap()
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
  fun `voice engine provides deep male natural voices and conversational turn routing without wake word`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val engine = CosmicVoiceEngine(context)

    val geminiVoices = engine.voicesForProvider(ProviderType.GEMINI)
    val openAiVoices = engine.voicesForProvider(ProviderType.OPENAI)
    val otherVoices = engine.voicesForProvider(ProviderType.ANTHROPIC)

    assertTrue(geminiVoices.contains("Aoede (Warm)"))
    assertTrue(geminiVoices.contains("Orus (Deep Male • Natural)"))
    assertTrue(geminiVoices.contains("Charon (Deep Male • Calm)"))
    assertTrue(openAiVoices.contains("Nova (Bright)"))
    assertTrue(openAiVoices.contains("Onyx (Deep Male • Natural)"))
    assertTrue(otherVoices.contains("Deep Male (Natural)"))
    assertTrue(otherVoices.contains("Warm Male (Studio)"))

    val deepTuning = engine.resolveVoiceTuning("Orus (Deep Male • Natural)")
    assertTrue(deepTuning.wantMale)
    assertTrue(deepTuning.isDeep)
    assertTrue(deepTuning.pitch >= 0.84f)

    val naturalDeepOther = engine.resolveVoiceTuning("Deep Male (Natural)")
    assertTrue(naturalDeepOther.wantMale)
    assertTrue(naturalDeepOther.isDeep)

    var receivedPrompt: String? = null
    val cosmicAgent = AgentProfile(name = "Cosmic", wakeWord = "Cosmic", voiceName = "Orus (Deep Male • Natural)")
    engine.startVoiceSession(
      agents = listOf(cosmicAgent),
      activeAgent = cosmicAgent,
      mode = com.example.data.model.VoiceListeningMode.ALWAYS,
      continuous = true,
      requireWakeWord = false,
    ) { transcript, _ ->
      receivedPrompt = transcript
    }

    // In Live Voice conversation (requireWakeWord = false), natural sentences go straight to AI without repeating wake word
    engine.handleFinalTranscript("How is the weather today")
    assertEquals("How is the weather today", receivedPrompt)
    assertTrue(engine.state.value.taskRunning)
    assertFalse(engine.state.value.listening)
    assertEquals("How is the weather today", engine.state.value.lastUserSpoken)

    engine.setMicMuted(true)
    assertTrue(engine.state.value.micMuted)
    engine.setMicMuted(false)
    assertFalse(engine.state.value.micMuted)

    engine.speakForAgent("Testing deep male natural voice preview", cosmicAgent)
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

  @Test
  fun `file creation and video generation commands work across all formats and agents`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val executor = DeviceTaskExecutor(context)

    val pdfCmd = com.example.files.CommandMediaRouter.detectFileCreationCommand("create a pdf file on solar system")
    assertEquals(com.example.files.ExportFileFormat.PDF, pdfCmd?.format)

    val pyCmd = com.example.files.CommandMediaRouter.detectFileCreationCommand("snake_game.py file banao")
    assertEquals(com.example.files.ExportFileFormat.PYTHON, pyCmd?.format)
    assertEquals("snake_game.py", pyCmd?.explicitFileName)

    val htmlCmd = com.example.files.CommandMediaRouter.detectFileCreationCommand("generate html webpage portfolio")
    assertEquals(com.example.files.ExportFileFormat.HTML, htmlCmd?.format)

    val csvCmd = com.example.files.CommandMediaRouter.detectFileCreationCommand("monthly budget csv file create karo")
    assertEquals(com.example.files.ExportFileFormat.CSV, csvCmd?.format)

    val jsonCmd = com.example.files.CommandMediaRouter.detectFileCreationCommand("config.json create")
    assertEquals(com.example.files.ExportFileFormat.JSON, jsonCmd?.format)

    // Normal chat & safety check must not collide
    assertNull(com.example.files.CommandMediaRouter.detectFileCreationCommand("write a poem about clouds"))
    assertNull(com.example.files.CommandMediaRouter.detectFileCreationCommand("what is a pdf"))
    assertNull(SensitiveActionGuard.classify("create a pdf file on AI"))
    assertNull(SensitiveActionGuard.classify("ek sunset video banao"))

    val vidEn = com.example.files.CommandMediaRouter.detectVideoGenerationCommand("generate a 10s landscape video of sunset mountains")
    assertEquals(10, vidEn?.durationSeconds)
    assertTrue(vidEn?.landscape == true)

    val vidHi = com.example.files.CommandMediaRouter.detectVideoGenerationCommand("ek cyberpunk city ka video banao")
    assertTrue(vidHi != null && vidHi.topic.contains("cyberpunk", ignoreCase = true))

    assertNull(com.example.files.CommandMediaRouter.detectVideoGenerationCommand("open youtube video"))
    assertNull(com.example.files.CommandMediaRouter.detectVideoGenerationCommand("play next video"))

    assertTrue(executor.tryExecute("make a python file for calculator").isFileCreateRequest)
    assertTrue(executor.tryExecute("ek space video generate karo").isVideoGenRequest)

    val docEngine = com.example.files.DocumentEngine(context)
    val savedPdf = docEngine.saveExport("Solar Notes", "The Sun is a star.\nPlanets orbit it.", com.example.files.ExportFileFormat.PDF)
    val savedPy = docEngine.saveExport("Calc Script", "print(2 + 2)", com.example.files.ExportFileFormat.PYTHON)
    assertTrue(java.io.File(savedPdf.localPath).exists())
    assertTrue(java.io.File(savedPdf.localPath).length() > 100L)
    assertTrue(java.io.File(savedPy.localPath).exists())
    assertTrue(docEngine.listSavedFiles().any { it.fileName == savedPdf.fileName })

    val scenes = com.example.files.VideoGenerationEngine.buildFallbackStoryboard("Sunset Over Mountains", "Jarvis")
    assertEquals(4, scenes.size)
    assertEquals(com.example.files.VideoMotif.SUNSET, scenes.first().motif)

    val parsedJson = com.example.files.VideoGenerationEngine.parseStoryboardJson(
      raw = """[{"title":"Cosmic Dawn","caption":"Light breaks.","accentHex":"#38BDF8","motif":"ORBIT"}]""",
      topic = "Space",
      agentName = "Cosmic",
    )
    assertEquals(1, parsedJson.size)
    assertEquals(com.example.files.VideoMotif.ORBIT, parsedJson.first().motif)
  }

  @Test
  fun `application builder generates android apk and web projects, runs agent self tests, and exports valid zip`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val docEngine = com.example.files.DocumentEngine(context)
    val builderEngine = com.example.builder.AppBuilderEngine(context, docEngine)
    val repo = LocalCosmicRepository(context)

    // 1. Offline / multi-agent template generation for Android APK Calculator
    val calcTpl = com.example.builder.AppBuilderTemplates.generateOfflineOrTemplateApp(
      instruction = "Build a neon scientific calculator Android APK app",
      targetType = com.example.data.model.BuilderTargetType.ANDROID_APK,
      existing = null,
    )
    assertTrue(calcTpl.previewHtml.contains("calc()"))
    assertTrue(calcTpl.files.any { it.path.endsWith("MainActivity.kt") })
    assertTrue(calcTpl.files.any { it.path.endsWith("AndroidManifest.xml") })
    assertTrue(calcTpl.files.any { it.path.endsWith("app/build.gradle.kts") })
    assertTrue(calcTpl.files.any { it.path == ".github/workflows/build-apk.yml" })

    val project = com.example.data.model.AppBuilderProject(
      id = "test_app_calc",
      name = calcTpl.appName,
      packageName = calcTpl.packageName,
      targetType = com.example.data.model.BuilderTargetType.ANDROID_APK.name,
      files = calcTpl.files,
      previewHtml = calcTpl.previewHtml,
    )
    val staticReport = builderEngine.runStaticVerification(project)
    assertTrue(staticReport.passed)
    assertEquals("6/6 checks passed", staticReport.scoreLabel)

    val liveAuditMerged = builderEngine.mergeWebViewRuntimeAudit(
      staticReport,
      """{"buttons":19,"inputs":0,"textLen":42,"errors":[]}""",
    )
    assertTrue(liveAuditMerged.passed)
    assertTrue(liveAuditMerged.checks.any { it.contains("Live WebView JS runtime: 0 console/runtime errors") })

    // 2. AI JSON parsing for custom Web App
    val aiWebOut = builderEngine.parseAiBuilderJson(
      rawResponse = """
        ```json
        {
          "appName": "Habit Pulse",
          "packageName": "com.cosmic.apps.habitpulse",
          "summary": "Created interactive habit tracker web app.",
          "files": [{"path": "index.html", "content": "<!DOCTYPE html><html><body><button onclick='x()'>Go</button><script>function x(){}</script></body></html>"}],
          "previewHtml": "<!DOCTYPE html><html><body><button onclick='x()'>Go</button><script>function x(){}</script></body></html>"
        }
        ```
      """.trimIndent(),
      instruction = "Habit tracker web app",
      targetType = com.example.data.model.BuilderTargetType.WEB_APP,
      existing = null,
    )
    assertEquals("Habit Pulse", aiWebOut.appName)
    assertTrue(aiWebOut.files.any { it.path == "index.html" })

    // 3. Real Project ZIP export & verification
    val zipRecord = builderEngine.exportProjectZip(project)
    val zipFile = java.io.File(zipRecord.localPath)
    assertTrue(zipFile.exists())
    assertTrue(zipFile.length() > 500L)
    val entryNames = mutableListOf<String>()
    java.util.zip.ZipInputStream(java.io.FileInputStream(zipFile)).use { zis ->
      var e = zis.nextEntry
      while (e != null) {
        entryNames.add(e.name)
        e = zis.nextEntry
      }
    }
    assertTrue(entryNames.contains("app/src/main/AndroidManifest.xml"))
    assertTrue(entryNames.contains("app/build.gradle.kts"))
    assertTrue(entryNames.contains(".github/workflows/build-apk.yml"))

    // 4. Repository persistence
    repo.saveBuilderProject(project.copy(lastTestReport = liveAuditMerged))
    assertTrue(repo.builderProjects.value.any { it.id == "test_app_calc" && it.lastTestReport?.passed == true })
  }

  @Test
  fun `hybrid online offline toggle persists preference syncs runtime and parses live web json`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = LocalCosmicRepository(context)

    assertFalse(repo.preferences.value.forceOfflineMode)
    repo.updatePreferences(repo.preferences.value.copy(forceOfflineMode = true))
    assertTrue(CosmicAppRuntime.isForceOffline(context))
    assertFalse(OfflineAssistantEngine.isOnlineActive(context, forceOffline = true))

    Thread.sleep(200)
    val reloaded = LocalCosmicRepository(context)
    assertTrue(reloaded.preferences.value.forceOfflineMode)

    reloaded.updatePreferences(reloaded.preferences.value.copy(forceOfflineMode = false))
    assertFalse(CosmicAppRuntime.isForceOffline(context))

    val ddgAnswer = com.example.ai.OnlineWebKnowledgeClient.parseDuckDuckGoJson(
      """{"Heading":"Mars","AbstractText":"Mars is the fourth planet from the Sun."}""",
    )
    assertEquals("Mars is the fourth planet from the Sun.", ddgAnswer)

    val wikiAnswer = com.example.ai.OnlineWebKnowledgeClient.parseWikipediaSummaryJson(
      """{"title":"Albert Einstein","extract":"Theoretical physicist who developed relativity."}""",
    )
    assertTrue(wikiAnswer?.contains("Albert Einstein") == true)
    assertTrue(wikiAnswer?.contains("relativity") == true)

    val agentCollab = OfflineAssistantEngine.answerForCollabRound(
      topic = "Build AI Drone",
      agent = AgentProfile(name = "Jarvis", personality = "Device Ops"),
      round = 1,
      previousSummary = "",
      context = context,
    )
    assertTrue(agentCollab.contains("Jarvis"))
  }

  @Test
  fun `bundled offline brain answers coding writing finance health translation and encyclopedia without API key`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val legend = AgentProfile(name = "LEGEND", wakeWord = "LEGEND")
    com.example.ai.OfflineBrainEngine.warmUp(context)

    // Bundled legend_offline_brain.json encyclopedia lookup
    val composeAns = OfflineAssistantEngine.answerOfflineChat("explain jetpack compose recomposition", legend, context = context)
    assertTrue(composeAns.contains("Jetpack Compose", ignoreCase = true))

    val isroAns = OfflineAssistantEngine.answerOfflineChat("tell me about ISRO chandrayaan", legend, context = context)
    assertTrue(isroAns.contains("ISRO", ignoreCase = true))

    // Code generation offline
    val pyFib = OfflineAssistantEngine.answerOfflineChat("write python fibonacci code", legend, context = context)
    assertTrue(pyFib.contains("def fibonacci") && pyFib.contains("```python"))

    val sqlAns = OfflineAssistantEngine.answerOfflineChat("write sql query for users", legend, context = context)
    assertTrue(sqlAns.contains("SELECT") && sqlAns.contains("CREATE TABLE"))

    // Structured writing offline
    val emailAns = OfflineAssistantEngine.answerOfflineChat("write a leave application email", legend, context = context)
    assertTrue(emailAns.contains("Subject:", ignoreCase = true) && (emailAns.contains("Sincerely", ignoreCase = true) || emailAns.contains("Regards", ignoreCase = true)))

    val poemAns = OfflineAssistantEngine.answerOfflineChat("write a poem about rain", legend, context = context)
    assertTrue(poemAns.lines().size >= 4)

    // Finance & Health calculators offline
    val bmiAns = OfflineAssistantEngine.answerOfflineChat("bmi 70 175", legend, context = context)
    assertTrue(bmiAns.contains("22.9"))

    val emiAns = OfflineAssistantEngine.answerOfflineChat("emi 500000 10 5", legend, context = context)
    assertTrue(emiAns.contains("EMI", ignoreCase = true) && emiAns.contains("106"))

    // Translation offline
    val transAns = OfflineAssistantEngine.answerOfflineChat("translate good morning to hindi", legend, context = context)
    assertTrue(transAns.contains("Suprabhat", ignoreCase = true))

    // Attachments offline without API key
    val attAns = OfflineAssistantEngine.answerOfflineChat(
      prompt = "explain python code",
      agent = legend,
      context = context,
      attachmentNames = listOf("script.py"),
    )
    assertTrue(attAns.contains("script.py"))
  }

  @Test
  fun `offline system utilities and expanded app builder blueprints work locally`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val executor = DeviceTaskExecutor(context)

    val battRes = executor.tryExecute("check battery percentage")
    assertTrue(battRes.handled)
    assertTrue(battRes.summary.contains("Battery", ignoreCase = true))

    val storeRes = executor.tryExecute("check phone storage")
    assertTrue(storeRes.handled)
    assertTrue(storeRes.summary.contains("Storage", ignoreCase = true))

    val volRes = executor.tryExecute("volume up")
    assertTrue(volRes.handled)

    val compoundYt = executor.tryExecute("open youtube and search coding tutorial and play first video")
    assertTrue(compoundYt.requiresAutonomousLoop && !compoundYt.isSingleStepControl)

    val notesTpl = com.example.builder.AppBuilderTemplates.generateOfflineOrTemplateApp(
      instruction = "Build a personal notes journal Android APK app",
      targetType = com.example.data.model.BuilderTargetType.ANDROID_APK,
      existing = null,
    )
    assertTrue(notesTpl.previewHtml.contains("addNote") && notesTpl.files.any { it.path.endsWith("MainActivity.kt") })

    val timerTpl = com.example.builder.AppBuilderTemplates.generateOfflineOrTemplateApp(
      instruction = "Build a pomodoro focus timer app",
      targetType = com.example.data.model.BuilderTargetType.WEB_APP,
      existing = null,
    )
    assertTrue(timerTpl.previewHtml.contains("function toggle()") && timerTpl.previewHtml.contains("reset(25)"))

    val storeTpl = com.example.builder.AppBuilderTemplates.generateOfflineOrTemplateApp(
      instruction = "Build an ecommerce store shopping cart web app",
      targetType = com.example.data.model.BuilderTargetType.WEB_APP,
      existing = null,
    )
    assertTrue(storeTpl.previewHtml.contains("function checkout()"))

    val musicTpl = com.example.builder.AppBuilderTemplates.generateOfflineOrTemplateApp(
      instruction = "Build a music audio player app",
      targetType = com.example.data.model.BuilderTargetType.WEB_APP,
      existing = null,
    )
    assertTrue(musicTpl.previewHtml.contains("function tog()"))
  }

  @Test
  fun `connectors persist securely enforce agent permissions and support offline cache execution`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = LocalCosmicRepository(context)
    val vault = com.example.data.security.SecureKeyVault(context)
    val engine = com.example.connectors.ConnectorEngine(context, vault)

    val ssePayload = """
      event: message
      data: {"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"list_tables","description":"List DB tables","inputSchema":{"properties":{"schema":{"type":"string"}}}},{"name":"run_sql","description":"Run read SQL"}]}}
    """.trimIndent()
    val parsedTools = com.example.connectors.ConnectorEngine.parseMcpToolsList(ssePayload)
    assertEquals(2, parsedTools.size)
    assertEquals("list_tables", parsedTools.first().name)
    assertTrue(parsedTools.first().inputSchemaSummary.contains("schema"))

    val callRes = com.example.connectors.ConnectorEngine.extractMcpToolResultText(
      """{"jsonrpc":"2.0","id":5,"result":{"content":[{"type":"text","text":"Tables: users, orders"}]}}""",
    )
    assertEquals("Tables: users, orders", callRes)

    val customMcp = com.example.data.model.ConnectorProfile(
      id = "conn_custom_mcp_1",
      name = "Supabase MCP",
      kind = com.example.data.model.ConnectorKind.MCP_URL.name,
      serverOrAppUrl = "https://mcp.supabase.example/mcp",
      connected = true,
      enabled = true,
      cachedSnapshotSummary = "Tables: users, orders, invoices",
      mcpTools = listOf(com.example.data.model.McpToolInfo(name = "list_tables", description = "List DB tables")),
      grantedPermissions = listOf(
        com.example.data.model.ConnectorPermission.READ_DATA.name,
        com.example.data.model.ConnectorPermission.OFFLINE_CACHE.name,
      ),
      allowedAgentIds = listOf("agent_cosmic_default"),
    )
    repo.saveConnector(customMcp)
    engine.saveToken(customMcp.id, "secret-mcp-token-999")
    assertTrue(engine.hasToken(customMcp.id))
    assertEquals("secret-mcp-token-999", engine.getToken(customMcp.id))

    // Exported snapshot MUST NOT leak tokens, while preserving metadata + MCP tools
    val snapshot = repo.exportWorkspaceSnapshotJson()
    assertTrue(snapshot.contains("Supabase MCP"))
    assertTrue(snapshot.contains("list_tables"))
    assertFalse(snapshot.contains("secret-mcp-token-999"))

    Thread.sleep(200)
    val reloaded = LocalCosmicRepository(context)
    val reloadedMcp = reloaded.connectors.value.firstOrNull { it.id == "conn_custom_mcp_1" }
    assertEquals("Supabase MCP", reloadedMcp?.name)
    assertEquals(1, reloadedMcp?.mcpTools?.size)

    val legendAgent = AgentProfile(id = "agent_cosmic_default", name = "Legend")
    val unauthorizedAgent = AgentProfile(id = "agent_other", name = "Other")

    // Without EXECUTE_TOOLS, calling MCP tool returns permissionDenied = true
    val deniedOut = kotlinx.coroutines.runBlocking {
      engine.executeForPrompt(
        prompt = "run list_tables on Supabase MCP",
        agent = legendAgent,
        connectors = listOf(customMcp),
        onlineActive = false,
      )
    }
    assertTrue(deniedOut?.permissionDenied == true)

    // With EXECUTE_TOOLS granted, offline execution returns cached summary for authorized agent
    val permittedMcp = customMcp.copy(
      grantedPermissions = customMcp.grantedPermissions + com.example.data.model.ConnectorPermission.EXECUTE_TOOLS.name,
    )
    val offlineOut = kotlinx.coroutines.runBlocking {
      engine.executeForPrompt(
        prompt = "run list_tables on Supabase MCP",
        agent = legendAgent,
        connectors = listOf(permittedMcp),
        onlineActive = false,
      )
    }
    assertFalse(offlineOut?.permissionDenied == true)
    assertTrue(offlineOut?.summaryText?.contains("Tables: users, orders, invoices") == true)

    // Restricted to agent_cosmic_default -> other agent does NOT get access
    val unauthOut = kotlinx.coroutines.runBlocking {
      engine.executeForPrompt(
        prompt = "run list_tables on Supabase MCP",
        agent = unauthorizedAgent,
        connectors = listOf(permittedMcp),
        onlineActive = false,
      )
    }
    assertNull(unauthOut)
  }

  @Test
  fun `universal api accounts isolate encrypted tokens, validate pkce and webhook hmac, enforce capabilities, and persist scheduled cloud jobs`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = LocalCosmicRepository(context)
    val vault = com.example.data.security.SecureKeyVault(context)
    val engine = com.example.connectors.AccountAutomationEngine(context, vault)

    // 1. Strict HTTPS & SSRF checks on API endpoints
    assertTrue(com.example.connectors.AccountSecurityEngine.isAllowedApiEndpointUrl("https://graph.facebook.com/v21.0"))
    assertFalse(com.example.connectors.AccountSecurityEngine.isAllowedApiEndpointUrl("http://graph.facebook.com/v21.0"))
    assertFalse(com.example.connectors.AccountSecurityEngine.isAllowedApiEndpointUrl("https://127.0.0.1/oauth"))
    assertFalse(com.example.connectors.AccountSecurityEngine.isAllowedApiEndpointUrl("https://192.168.1.50/wp-json"))
    assertFalse(com.example.connectors.AccountSecurityEngine.isAllowedApiEndpointUrl("javascript:alert(1)"))

    // 2. Cryptographic HMAC-SHA256 webhook signature verification
    val webhookSecret = "whsec_legend_secret_42"
    val bodyBytes = """{"message":"Hello from client"}""".toByteArray(Charsets.UTF_8)
    val metaSig = "sha256=" + com.example.connectors.AccountSecurityEngine.computeHmacSha256Hex(webhookSecret, bodyBytes)
    assertTrue(
      com.example.connectors.AccountSecurityEngine.verifyWebhookSignature(
        platform = com.example.data.model.SocialPlatformType.FACEBOOK,
        secret = webhookSecret,
        rawBody = bodyBytes,
        headers = mapOf("X-Hub-Signature-256" to metaSig),
      ),
    )
    assertFalse(
      com.example.connectors.AccountSecurityEngine.verifyWebhookSignature(
        platform = com.example.data.model.SocialPlatformType.FACEBOOK,
        secret = webhookSecret,
        rawBody = bodyBytes,
        headers = mapOf("X-Hub-Signature-256" to "sha256=deadbeef"),
      ),
    )

    // 3. Save OAuth tokens & secrets exclusively inside encrypted vault (never in snapshot JSON)
    val fbAccount = com.example.data.model.SocialAccountProfile(
      id = "acc_robo_fb",
      platform = com.example.data.model.SocialPlatformType.FACEBOOK.name,
      accountHandle = "Legend Page",
      externalAccountId = "1029384756",
      oauthClientId = "meta_client_123",
      assignedAgentId = "agent_cosmic_default",
      connected = true,
      enabled = true,
      oauthVerified = true,
      allowCreatePosts = false,
      allowChatDm = true,
      allowAutoReply = true,
      autoReplyActive = true,
      allowPromptControl = true,
      allowSchedulePosts = true,
    )
    engine.security.saveOAuthTokens(
      accountId = fbAccount.id,
      accessToken = "EAAG_SECRET_ACCESS_999",
      refreshToken = "REFRESH_SECRET_888",
      clientSecret = "CLIENT_SECRET_777",
      webhookSecret = webhookSecret,
    )
    assertTrue(engine.hasAccessToken(fbAccount.id))
    assertTrue(engine.hasRefreshToken(fbAccount.id))
    assertTrue(engine.hasWebhookSecret(fbAccount.id))

    // 4. OAuth 2.0 PKCE session generation + redirect URI validation
    val pkce = engine.security.createPkceSession(fbAccount.id, com.example.data.model.SocialPlatformType.FACEBOOK)
    val authUriRes = engine.security.buildOAuthAuthorizeUri(fbAccount, pkce)
    assertTrue(authUriRes.isSuccess)
    val authUri = authUriRes.getOrThrow()
    assertEquals("S256", authUri.getQueryParameter("code_challenge_method"))
    assertEquals(com.example.connectors.AccountSecurityEngine.OAUTH_REDIRECT_URI, authUri.getQueryParameter("redirect_uri"))
    assertEquals(pkce.state, engine.security.findPendingPkceByState(pkce.state)?.state)

    // 5. Repository persistence + scheduled job + secret leakage prevention
    repo.saveSocialAccount(fbAccount)
    repo.saveAccountJob(
      com.example.data.model.AccountScheduledJob(
        id = "job_test_1",
        accountId = fbAccount.id,
        platform = fbAccount.platform,
        actionType = "PUBLISH_POST",
        contentText = "Scheduled official launch post",
      ),
    )
    val snapshot = repo.exportWorkspaceSnapshotJson()
    assertTrue(snapshot.contains("Legend Page"))
    assertTrue(snapshot.contains("job_test_1"))
    assertFalse(snapshot.contains("EAAG_SECRET_ACCESS_999"))
    assertFalse(snapshot.contains("REFRESH_SECRET_888"))
    assertFalse(snapshot.contains("CLIENT_SECRET_777"))
    assertFalse(snapshot.contains(webhookSecret))

    // 6. Webhook unverified signature rejection via AccountAutomationEngine
    val aiClient = com.example.ai.AiProviderClient(vault)
    val legendAgent = AgentProfile(id = "agent_cosmic_default", name = "Legend")
    val unauthorizedAgent = AgentProfile(id = "agent_other", name = "Other")
    val provider = com.example.data.model.ProviderConfig()

    val (badWebhook, badLog) = kotlinx.coroutines.runBlocking {
      engine.processVerifiedWebhookPayload(
        account = fbAccount,
        senderId = "user_55",
        senderName = "Riya",
        conversationId = "conv_55",
        messageText = "Price please?",
        rawBody = bodyBytes,
        headers = mapOf("X-Hub-Signature-256" to "sha256=wrong"),
        agent = legendAgent,
        provider = provider,
        aiClient = aiClient,
        requireSignatureVerification = true,
      )
    }
    assertEquals("UNVERIFIED_REJECTED", badWebhook.status)
    assertFalse(badLog.success)

    // 7. Permission & agent boundary enforcement
    val postDenied = kotlinx.coroutines.runBlocking {
      engine.executeAccountPrompt(
        prompt = "Publish a post on Facebook Page about new launch",
        agent = legendAgent,
        accounts = listOf(fbAccount),
        provider = provider,
        aiClient = aiClient,
        videoEngine = null,
        onlineActive = false,
      )
    }
    assertTrue(postDenied?.permissionDenied == true)

    val wrongAgent = kotlinx.coroutines.runBlocking {
      engine.executeAccountPrompt(
        prompt = "Publish a post on Facebook Page about new launch",
        agent = unauthorizedAgent,
        accounts = listOf(fbAccount.copy(allowCreatePosts = true)),
        provider = provider,
        aiClient = aiClient,
        videoEngine = null,
        onlineActive = false,
      )
    }
    assertTrue(wrongAgent?.permissionDenied == true)

    // 8. Scheduling queues persistent job without touching phone UI automation
    val scheduledRes = kotlinx.coroutines.runBlocking {
      engine.executeAccountPrompt(
        prompt = "Schedule a post on Facebook Page tomorrow about AI Cloud",
        agent = legendAgent,
        accounts = listOf(fbAccount.copy(allowCreatePosts = true)),
        provider = provider,
        aiClient = aiClient,
        videoEngine = null,
        onlineActive = false,
      )
    }
    assertFalse(scheduledRes?.permissionDenied == true)
    assertEquals("PUBLISH_POST", scheduledRes?.scheduledJob?.actionType)
  }

  @Test
  fun `agent codex sandbox, web parsers, dynamic app synthesizer, 5-phase builder, and trace persistence work end to end`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vault = com.example.data.security.SecureKeyVault(context)
    val aiClient = com.example.ai.AiProviderClient(vault)
    val codex = com.example.ai.AgentTerminalCodexEngine(context)

    // 1. Sandboxed workspace commands & path traversal protection
    val (mkOk, _) = kotlinx.coroutines.runBlocking { codex.runSandboxedCommand("mkdir src_test") }
    assertTrue(mkOk)

    val (wrOk, _) = kotlinx.coroutines.runBlocking {
      codex.runSandboxedCommand("""write src_test/Sample.kt <<< fun greet(n: String) { println(n) }""")
    }
    assertTrue(wrOk)

    val (catOk, catOut) = kotlinx.coroutines.runBlocking { codex.runSandboxedCommand("cat src_test/Sample.kt") }
    assertTrue(catOk && catOut.contains("fun greet"))

    val (grepOk, grepOut) = kotlinx.coroutines.runBlocking { codex.runSandboxedCommand("grep greet") }
    assertTrue(grepOk && grepOut.contains("Sample.kt"))

    val (chkOk, chkOut) = kotlinx.coroutines.runBlocking { codex.runSandboxedCommand("check src_test/Sample.kt") }
    assertTrue(chkOk && chkOut.contains("clean", ignoreCase = true))

    val (calcOk, calcOut) = kotlinx.coroutines.runBlocking { codex.runSandboxedCommand("calc (15 * 4) + 12") }
    assertTrue(calcOk && calcOut.contains("72"))

    val (travOk, travOut) = kotlinx.coroutines.runBlocking { codex.runSandboxedCommand("cat ../../etc/passwd") }
    assertFalse(travOk)
    assertTrue(
      travOut.contains("Access denied", ignoreCase = true) ||
        travOut.contains("escapes", ignoreCase = true) ||
        travOut.contains("blocked", ignoreCase = true),
    )

    // 2. Live Web Search HTML & StackOverflow JSON parsers
    val ddgHtml = """
      <div class="result">
        <a class="result__a" href="https://kotlinlang.org/docs/coroutines-guide.html">Kotlin Coroutines Guide</a>
        <a class="result__snippet">Asynchronous programming with suspend functions and structured concurrency.</a>
      </div>
    """.trimIndent()
    val ddgHits = com.example.ai.OnlineWebKnowledgeClient.parseDuckDuckGoHtmlResults(ddgHtml)
    assertEquals(1, ddgHits.size)
    assertTrue(ddgHits.first().title.contains("Kotlin Coroutines"))

    val soJson = """
      {"items":[{"title":"How to collect StateFlow in Jetpack Compose?","link":"https://stackoverflow.com/questions/123","score":42,"is_answered":true}]}
    """.trimIndent()
    val soHits = com.example.ai.OnlineWebKnowledgeClient.parseStackOverflowSearchJson(soJson)
    assertEquals(1, soHits.size)
    assertTrue(soHits.first().snippet.contains("Score: 42"))

    // 3. DynamicAppCodeSynthesizer builds interactive multi-domain apps that pass static verification
    val docEngine = com.example.files.DocumentEngine(context)
    val builderEngine = com.example.builder.AppBuilderEngine(context, docEngine)

    val domainPrompts = listOf(
      "Build a Neon Draw & Paint Canvas studio app" to com.example.data.model.BuilderTargetType.WEB_APP,
      "Build a Playable Snake Arcade web game" to com.example.data.model.BuilderTargetType.WEB_APP,
      "Build a Fitness workout & water tracker app" to com.example.data.model.BuilderTargetType.ANDROID_APK,
      "Build a Bakery Inventory & Order CRM dashboard app" to com.example.data.model.BuilderTargetType.ANDROID_APK,
    )
    domainPrompts.forEach { (prompt, target) ->
      val tpl = com.example.builder.AppBuilderTemplates.generateOfflineOrTemplateApp(prompt, target, existing = null)
      assertEquals(emptyList<String>(), com.example.ai.AgentTerminalCodexEngine.findMissingHtmlClickHandlers(tpl.previewHtml))
      val proj = com.example.data.model.AppBuilderProject(
        id = "syn_${prompt.hashCode()}",
        name = tpl.appName,
        packageName = tpl.packageName,
        targetType = target.name,
        files = tpl.files,
        previewHtml = tpl.previewHtml,
      )
      val report = builderEngine.runStaticVerification(proj)
      assertTrue("Expected static verification pass for '$prompt': ${report.checks}", report.passed)
    }

    // 4. Full 5-phase generateOrUpdateApp offline flow emits engineering log & verified project
    val legendAgent = AgentProfile(id = "agent_cosmic_default", name = "LEGEND", allowWebSearch = true, allowTerminalCodex = true)
    val outcome = kotlinx.coroutines.runBlocking {
      builderEngine.generateOrUpdateApp(
        agent = legendAgent,
        provider = com.example.data.model.ProviderConfig(),
        aiClient = aiClient,
        targetType = com.example.data.model.BuilderTargetType.WEB_APP,
        instruction = "Build a Flashcard & quiz study studio app",
        existingProject = null,
        hasApiKey = false,
      )
    }
    assertTrue(outcome.buildSteps.size >= 3)
    assertTrue(outcome.testReport.passed)
    assertTrue(outcome.previewHtml.contains("flipCard") || outcome.previewHtml.contains("addCard"))

    // 5. Repository persists allowWebSearch, allowTerminalCodex, toolTraceSummary, builderProjectId, and buildLogSteps
    val repo = LocalCosmicRepository(context)
    val customAgent = AgentProfile(
      id = "agent_codex_check",
      name = "CodexPro",
      allowWebSearch = false,
      allowTerminalCodex = true,
    )
    repo.saveAgent(customAgent)
    val session = repo.createSession("Trace Session", "proj_general", customAgent.id)
    repo.addMessage(
      ChatMessage(
        sessionId = session.id,
        role = MessageRole.ASSISTANT,
        text = "Built Flashcard Studio.",
        toolTraceSummary = "1. Web Search -> ok\n2. Codex Lint -> PASS",
        builderProjectId = "proj_flash_1",
      ),
    )
    repo.saveBuilderProject(
      com.example.data.model.AppBuilderProject(
        id = "proj_flash_1",
        name = outcome.appName,
        packageName = outcome.packageName,
        targetType = com.example.data.model.BuilderTargetType.WEB_APP.name,
        files = outcome.files,
        previewHtml = outcome.previewHtml,
        buildLogSteps = outcome.buildSteps,
        lastTestReport = outcome.testReport,
      ),
    )

    Thread.sleep(200)
    val reloaded = LocalCosmicRepository(context)
    val savedAgent = reloaded.agents.value.firstOrNull { it.id == "agent_codex_check" }
    assertFalse(savedAgent?.allowWebSearch ?: true)
    assertTrue(savedAgent?.allowTerminalCodex ?: false)

    val savedMsgs = kotlinx.coroutines.runBlocking {
      reloaded.observeMessages(session.id).firstOrNull()
    }.orEmpty()
    val savedMsg = savedMsgs.firstOrNull { it.builderProjectId == "proj_flash_1" }
    assertTrue(savedMsg?.toolTraceSummary?.contains("Codex Lint") == true)

    val savedProj = reloaded.builderProjects.value.firstOrNull { it.id == "proj_flash_1" }
    assertTrue((savedProj?.buildLogSteps?.size ?: 0) >= 3)
  }

  @Test
  fun `theme appearance mode defaults to SYSTEM and persists LIGHT and DARK overrides`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = LocalCosmicRepository(context)
    assertEquals(com.example.data.model.ThemeAppearanceMode.SYSTEM.name, repo.preferences.value.themeAppearanceMode)

    repo.updatePreferences(
      repo.preferences.value.copy(
        activeThemeId = "solar_gold",
        themeAppearanceMode = com.example.data.model.ThemeAppearanceMode.LIGHT.name,
      ),
    )
    Thread.sleep(200)
    val reloaded = LocalCosmicRepository(context)
    assertEquals("solar_gold", reloaded.preferences.value.activeThemeId)
    assertEquals(com.example.data.model.ThemeAppearanceMode.LIGHT.name, reloaded.preferences.value.themeAppearanceMode)
  }
}

