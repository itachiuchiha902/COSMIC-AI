package com.example

import com.example.ai.OfflineBrainEngine
import com.example.ai.OnlineWebKnowledgeClient
import com.example.data.model.AnimationPreset
import com.example.data.model.DatabaseType
import com.example.data.model.ProviderType
import com.example.services.AutonomousDeviceAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun `enum safe parsers resolve presets and providers`() {
    assertEquals(AnimationPreset.LEGEND, AnimationPreset.safeValueOf("UNKNOWN"))
    assertEquals(AnimationPreset.COSMIC, AnimationPreset.safeValueOf("COSMIC"))
    assertEquals(ProviderType.GEMINI, ProviderType.safeValueOf("GEMINI"))
    assertEquals(DatabaseType.SUPABASE, DatabaseType.safeValueOf("SUPABASE"))
  }

  @Test
  fun `compound goal splitter breaks English and Hinglish steps cleanly`() {
    val steps = AutonomousDeviceAgent.splitCompoundGoalSteps("open instagram and then go to dm fir reply to Rahul")
    assertEquals(listOf("open instagram", "go to dm", "reply to Rahul"), steps)
    val topic = OnlineWebKnowledgeClient.extractSearchTopic("Tell me about Quantum Computing?")
    assertTrue(topic.equals("Quantum Computing", ignoreCase = true))
  }

  @Test
  fun `offline recursive descent math evaluator and local routing rules work accurately`() {
    val mathRes = OfflineBrainEngine.tryEvaluateFullMathExpression(
      clean = "(12 + 8) * 5 - 2^3",
      lower = "(12 + 8) * 5 - 2^3",
      wantsHinglish = false,
    )
    assertTrue(mathRes?.contains("92") == true)

    assertTrue(OnlineWebKnowledgeClient.shouldPreferLocalBrain("write python fibonacci code"))
    assertTrue(OnlineWebKnowledgeClient.shouldPreferLocalBrain("emi 500000 10 5"))
    assertFalse(OnlineWebKnowledgeClient.shouldPreferLocalBrain("who is albert einstein"))
  }

  @Test
  fun `connector auth header formatting permissions and agent scoping work cleanly`() {
    assertEquals("Bearer abc123", com.example.connectors.ConnectorEngine.formatAuthValue("Authorization", "abc123"))
    assertEquals("Bearer xyz", com.example.connectors.ConnectorEngine.formatAuthValue("Authorization", "Bearer xyz"))
    assertEquals("raw-key", com.example.connectors.ConnectorEngine.formatAuthValue("x-api-key", "raw-key"))

    val tools = listOf(
      com.example.data.model.McpToolInfo(
        name = "search_issues",
        description = "Search GitHub issues",
        inputSchemaSummary = "params: query, repo",
      ),
    )

    val conn = com.example.data.model.ConnectorProfile(
      id = "conn_mcp_test",
      name = "Linear MCP",
      kind = com.example.data.model.ConnectorKind.MCP_URL.name,
      serverOrAppUrl = "https://mcp.linear.app/sse",
      connected = true,
      enabled = true,
      grantedPermissions = listOf(com.example.data.model.ConnectorPermission.READ_DATA.name),
      allowedAgentIds = listOf("agent_jarvis_ops"),
      mcpTools = tools,
    )
    assertTrue(conn.isAuthorizedForAgent("agent_jarvis_ops"))
    assertFalse(conn.isAuthorizedForAgent("agent_cosmic_default"))
    assertTrue(conn.hasPermission(com.example.data.model.ConnectorPermission.READ_DATA))
    assertFalse(conn.hasPermission(com.example.data.model.ConnectorPermission.WRITE_ACTIONS))

    val jarvisBlock = com.example.connectors.ConnectorEngine.buildAgentConnectorsPromptBlock(
      agent = com.example.data.model.AgentProfile(id = "agent_jarvis_ops", name = "Jarvis"),
      connectors = listOf(conn),
    )
    assertTrue(jarvisBlock.contains("Linear MCP") && jarvisBlock.contains("search_issues"))
  }

  @Test
  fun `universal account matching, intent detection, capability registry, and offline drafts work accurately`() {
    val igAccount = com.example.data.model.SocialAccountProfile(
      id = "acc_ig_1",
      platform = com.example.data.model.SocialPlatformType.INSTAGRAM.name,
      accountHandle = "@legend_creator",
      externalAccountId = "17841400001",
      assignedAgentId = "agent_jarvis_ops",
      connected = true,
      enabled = true,
      oauthVerified = true,
      allowCreatePosts = true,
      allowChatDm = true,
      allowAutoReply = true,
      autoReplyActive = true,
      brandVoicePrompt = "Friendly Hinglish creator voice",
    )
    val wpBlog = com.example.data.model.SocialAccountProfile(
      id = "acc_wp_1",
      platform = com.example.data.model.SocialPlatformType.WORDPRESS.name,
      customName = "My Dev Blog",
      accountHandle = "devblog",
      apiBaseUrl = "https://blog.example.com/wp-json/wp/v2",
      assignedAgentId = "",
      connected = true,
      enabled = true,
      oauthVerified = true,
    )
    val accounts = listOf(igAccount, wpBlog)

    // Match by @handle, custom name, and platform keyword
    assertEquals("acc_ig_1", com.example.connectors.AccountAutomationEngine.matchAccountForPrompt("reply to DMs on @legend_creator", accounts)?.id)
    assertEquals("acc_wp_1", com.example.connectors.AccountAutomationEngine.matchAccountForPrompt("publish a blog on My Dev Blog about Kotlin", accounts)?.id)
    assertEquals("acc_ig_1", com.example.connectors.AccountAutomationEngine.matchAccountForPrompt("publish a post on instagram", accounts)?.id)

    // Universal intent classification & phone-control isolation
    assertEquals(com.example.connectors.AccountActionIntent.CREATE_POST, com.example.connectors.AccountAutomationEngine.detectAccountIntent("Publish a post on Instagram"))
    assertEquals(com.example.connectors.AccountActionIntent.CHAT_OR_REPLY, com.example.connectors.AccountAutomationEngine.detectAccountIntent("Reply to Facebook messages"))
    assertEquals(com.example.connectors.AccountActionIntent.UPLOAD_VIDEO, com.example.connectors.AccountAutomationEngine.detectAccountIntent("Upload a video to YouTube"))
    assertEquals(com.example.connectors.AccountActionIntent.UPDATE_PROFILE, com.example.connectors.AccountAutomationEngine.detectAccountIntent("Change my YouTube channel description"))
    assertEquals(com.example.connectors.AccountActionIntent.PUBLISH_BLOG, com.example.connectors.AccountAutomationEngine.detectAccountIntent("Publish a blog on WordPress"))
    assertEquals(com.example.connectors.AccountActionIntent.CHECK_ALL_ACTIVITY, com.example.connectors.AccountAutomationEngine.detectAccountIntent("Check all connected account activities"))
    assertTrue(com.example.connectors.AccountAutomationEngine.isAccountManagementPrompt("Reply to Facebook messages", accounts))
    assertTrue(com.example.connectors.AccountAutomationEngine.isAccountManagementPrompt("Check all connected account activities", accounts))

    // Capability Registry accuracy: Instagram API rejects bio edit; WordPress allows blog & profile edit
    val igBioCheck = com.example.connectors.PlatformCapabilityRegistry.checkCapability(
      igAccount,
      hasAccessToken = true,
      action = com.example.connectors.PlatformActionType.UPDATE_PROFILE,
    )
    assertFalse(igBioCheck.allowed)
    assertTrue(igBioCheck.reason.contains("does not support", ignoreCase = true))

    val wpBlogCheck = com.example.connectors.PlatformCapabilityRegistry.checkCapability(
      wpBlog,
      hasAccessToken = true,
      action = com.example.connectors.PlatformActionType.PUBLISH_BLOG,
    )
    assertTrue(wpBlogCheck.allowed)

    // Authorization & prompt block checks
    val jarvis = com.example.data.model.AgentProfile(id = "agent_jarvis_ops", name = "Jarvis")
    val other = com.example.data.model.AgentProfile(id = "agent_other", name = "Other")
    assertTrue(igAccount.isAgentAuthorized(jarvis.id))
    assertFalse(igAccount.isAgentAuthorized(other.id))
    assertTrue(wpBlog.isAgentAuthorized(other.id))

    val promptBlock = com.example.connectors.AccountAutomationEngine.buildAgentAccountsPromptBlock(jarvis, accounts)
    assertTrue(promptBlock.contains("Instagram") && promptBlock.contains("@legend_creator") && promptBlock.contains("My Dev Blog"))

    val draft = com.example.connectors.AccountAutomationEngine.buildOfflineContentDraft(
      prompt = "Publish a post on Instagram about morning productivity",
      platform = com.example.data.model.SocialPlatformType.INSTAGRAM,
      agentName = "Jarvis",
    )
    assertTrue(draft.contains("morning productivity", ignoreCase = true) && draft.contains("#"))
  }

  @Test
  fun `codex directive parser, HTML click audit, brace checker, SSRF filter, and app build router work accurately`() {
    val rawDirective = "Let me check.\n[[TOOL:SEARCH|kotlin coroutines]]\n[[TOOL:WRITE_FILE|src/Demo.kt|fun ok() { val x = (1 + 2) }]]\nDone!"
    val directives = com.example.ai.AgentTerminalCodexEngine.parseToolDirectives(rawDirective)
    assertEquals(2, directives.size)
    assertEquals("SEARCH", directives[0].toolName)
    assertEquals("kotlin coroutines", directives[0].arg1)
    assertEquals("WRITE_FILE", directives[1].toolName)
    assertEquals("src/Demo.kt", directives[1].arg1)
    assertTrue(directives[1].arg2.contains("fun ok()"))

    val cleaned = com.example.ai.AgentTerminalCodexEngine.stripToolDirectives(rawDirective)
    assertFalse(cleaned.contains("[[TOOL:"))
    assertTrue(cleaned.contains("Done!"))

    val brokenHtml = """<html><body><button onclick="saveItem()">Save</button><button onclick="ghostFn()">Run</button><script>function saveItem(){}</script></body></html>"""
    val missing = com.example.ai.AgentTerminalCodexEngine.findMissingHtmlClickHandlers(brokenHtml)
    assertEquals(listOf("ghostFn"), missing)

    assertTrue(com.example.ai.AgentTerminalCodexEngine.hasBalancedBracesAndParens("""fun demo(a: Int) { if (a > 0) { println("(ok)") } }"""))
    assertFalse(com.example.ai.AgentTerminalCodexEngine.hasBalancedBracesAndParens("""fun broken(a: Int) { if (a > 0) { println(a) }"""))

    assertTrue(OnlineWebKnowledgeClient.isSafePublicHttpUrl("https://kotlinlang.org/docs/home.html"))
    assertFalse(OnlineWebKnowledgeClient.isSafePublicHttpUrl("http://127.0.0.1:8080/admin"))
    assertFalse(OnlineWebKnowledgeClient.isSafePublicHttpUrl("http://localhost/secrets"))
    assertFalse(OnlineWebKnowledgeClient.isSafePublicHttpUrl("http://192.168.1.10/router"))
    assertFalse(OnlineWebKnowledgeClient.isSafePublicHttpUrl("http://10.0.0.5/internal"))
    assertFalse(OnlineWebKnowledgeClient.isSafePublicHttpUrl("file:///etc/passwd"))

    val androidBuild = com.example.files.CommandMediaRouter.detectAppBuildCommand("Build a fitness workout tracker android app")
    assertEquals(com.example.data.model.BuilderTargetType.ANDROID_APK.name, androidBuild?.targetTypeName)

    val webBuild = com.example.files.CommandMediaRouter.detectAppBuildCommand("Create a snake arcade web game")
    assertEquals(com.example.data.model.BuilderTargetType.WEB_APP.name, webBuild?.targetTypeName)

    assertEquals(null, com.example.files.CommandMediaRouter.detectAppBuildCommand("open youtube"))
    assertEquals(null, com.example.files.CommandMediaRouter.detectAppBuildCommand("create a pdf file on space"))
  }

  @Test
  fun `response parser keeps plain text without markdown formatting while supporting code blocks and runnable html`() {
    val sample = """
      Hello from LEGEND Agent!
      Visit https://legend.ai/docs for details.

      ```kotlin
      fun ping() = "ok"
      ```

      <!DOCTYPE html>
      <html><body><h1>Live Demo</h1></body></html>
    """.trimIndent()

    val blocks = com.example.ui.components.RichMarkdownParser.parseBlocks(sample)
    assertTrue(blocks.any { it is com.example.ui.components.RichBlock.TextBlock && it.text.contains("Hello from LEGEND Agent!") })
    assertTrue(blocks.any { it is com.example.ui.components.RichBlock.CodeBlock && it.language == "kotlin" && !it.isRunnableWeb() })

    val htmlBlock = blocks.filterIsInstance<com.example.ui.components.RichBlock.CodeBlock>().firstOrNull { it.language == "html" }
    assertTrue(htmlBlock?.isRunnableWeb() == true)
  }

  @Test
  fun `theme appearance mode adapts red and orange themes cleanly between system white light and black dark`() {
    val redProfile = com.example.data.model.BuiltInCatalog.themes.first { it.id == "legend_crimson" }
    val orangeProfile = com.example.data.model.BuiltInCatalog.themes.first { it.id == "solar_gold" }
    val lightBlueProfile = com.example.data.model.BuiltInCatalog.themes.first { it.id == "arctic_daylight" }

    // SYSTEM mode follows systemDark flag dynamically
    val sysLightRed = com.example.ui.theme.CosmicThemeTokens.fromProfile(
      redProfile,
      com.example.data.model.ThemeAppearanceMode.SYSTEM,
      systemDark = false,
    )
    assertFalse(sysLightRed.isDark)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), sysLightRed.background)

    val sysDarkRed = com.example.ui.theme.CosmicThemeTokens.fromProfile(
      redProfile,
      com.example.data.model.ThemeAppearanceMode.SYSTEM,
      systemDark = true,
    )
    assertTrue(sysDarkRed.isDark)
    assertEquals(androidx.compose.ui.graphics.Color(redProfile.backgroundArgb), sysDarkRed.background)

    // Explicit LIGHT turns Black+Orange -> White+Orange
    val whiteOrange = com.example.ui.theme.CosmicThemeTokens.fromProfile(
      orangeProfile,
      com.example.data.model.ThemeAppearanceMode.LIGHT,
      systemDark = true,
    )
    assertFalse(whiteOrange.isDark)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), whiteOrange.background)

    // Explicit DARK turns light profile into dark surface
    val darkArctic = com.example.ui.theme.CosmicThemeTokens.fromProfile(
      lightBlueProfile,
      com.example.data.model.ThemeAppearanceMode.DARK,
      systemDark = false,
    )
    assertTrue(darkArctic.isDark)
  }

  @Test
  fun `inline link formatter colors urls in active theme primary without markdown text styling`() {
    val purpleProfile = com.example.data.model.BuiltInCatalog.themes.first { it.id == "royal_purple" }
    val purpleTokens = com.example.ui.theme.CosmicThemeTokens.fromProfile(purpleProfile)
    val orangeTokens = com.example.ui.theme.CosmicThemeTokens.fromProfile(
      com.example.data.model.BuiltInCatalog.themes.first { it.id == "solar_gold" },
    )

    val annotated = com.example.ui.components.buildRichInlineAnnotatedString(
      "Plain **text** and https://legend.ai/docs plus www.example.com",
      purpleTokens,
    )
    // No bold/italic span formatting applied to **text**
    assertTrue(annotated.text.contains("**text**"))
    assertEquals(0, annotated.spanStyles.size)

    val links = annotated.getLinkAnnotations(0, annotated.length)
    assertEquals(2, links.size)
    assertEquals(purpleTokens.primary, links[0].item.styles?.style?.color)
    assertEquals(purpleTokens.primary, links[1].item.styles?.style?.color)

    val orangeStyled = com.example.ui.components.buildRichInlineAnnotatedString("See www.example.com", orangeTokens)
    val orangeLinks = orangeStyled.getLinkAnnotations(0, orangeStyled.length)
    assertEquals(1, orangeLinks.size)
    assertEquals(orangeTokens.primary, orangeLinks[0].item.styles?.style?.color)
  }
}

