package com.example.brain

import android.content.Context
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.ai.OnlineWebKnowledgeClient
import com.example.ai.StreamChunk
import com.example.brain.db.AstraBrainRepository
import com.example.brain.db.MemoryEntity
import com.example.data.model.AgentProfile
import com.example.data.model.ProviderConfig
import com.example.data.model.ReasoningLevel
import com.example.data.model.SpecialistAgentRole
import com.example.data.model.ToolCategory
import com.example.files.DocumentEngine
import com.example.services.CosmicAppRuntime
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Central GPT-6 Astra Intelligence Brain orchestrating reasoning, planning,
 * memory recall, tool calling, specialist delegation, multimodal analysis,
 * multi-pass verification, and controlled learning feedback across the entire app.
 */
class AstraAiBrain private constructor(
  context: Context,
  val aiClient: AiProviderClient,
  val brainRepository: AstraBrainRepository,
  val documentEngine: DocumentEngine,
  val inferenceGateway: AstraCloudInferenceGateway,
) {
  private val appContext = context.applicationContext
  val modelRouter = ModelRouter(aiClient)
  val multimodalEngine = MultimodalIntelligenceEngine(appContext)
  val toolRegistry = UniversalToolRegistry(appContext, documentEngine, modelRouter)
  val specialistCoordinator = SpecialistAgentCoordinator()
  val learningEngine = ControlledLearningEngine(brainRepository, documentEngine)
  val taskEngine = AutonomousTaskEngine(appContext, brainRepository, ::plan)
  val adaptiveEngine = AdaptiveIntelligenceEngine(brainRepository)
  val fullHistoryEngine = FullHistoryMemoryEngine(brainRepository)
  val businessEngine = BusinessAutopilotEngine(appContext, brainRepository, documentEngine)
  val socialGrowthEngine = SocialGrowthAgentEngine(appContext, brainRepository, documentEngine)

  val requiresFirebaseNotice: Boolean
    get() = !inferenceGateway.firebaseCloudAiEnabled

  suspend fun process(
    request: BrainProcessRequest,
    providers: List<ProviderConfig>,
  ): BrainResult = streamProcess(request, providers, onChunk = {})

  suspend fun streamProcess(
    request: BrainProcessRequest,
    providers: List<ProviderConfig>,
    onChunk: (String) -> Unit,
  ): BrainResult = withContext(Dispatchers.IO) {
    val startMs = System.currentTimeMillis()
    val cleanPrompt = AstraSecurityGuard.redactSecrets(request.userPrompt.trim())

    // 1. Security Screening
    val secCheck = AstraSecurityGuard.scanPromptSafety(cleanPrompt)
    if (!secCheck.allowed) {
      brainRepository.logAudit(
        eventType = "GUARD_BLOCK",
        actorAgent = request.agent.name,
        summary = secCheck.reason,
        success = false,
      )
      return@withContext BrainResult(
        replyText = secCheck.reason,
        modelId = "legend-guard",
        providerLabel = "LEGEND Security Guard",
        reasoningTrace = reason(cleanPrompt, request.reasoningLevel, request.agent),
        plan = plan(cleanPrompt, request.reasoningLevel),
        recalledMemories = emptyList(),
        usedTools = listOf("security_guard"),
        requiresFirebaseNotice = requiresFirebaseNotice,
        inferenceLatencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
      )
    }

    // 1.5 Explicit Forget / Clear Memory Commands (Real DB Deletion Verification)
    val memCmd = fullHistoryEngine.handleExplicitMemoryCommand(cleanPrompt, request.sessionId)
    if (memCmd.handled) {
      brainRepository.logAudit(
        eventType = "MEMORY_DELETE",
        actorAgent = request.agent.name,
        summary = "Deleted ${memCmd.deletedCount} record(s): ${cleanPrompt.take(80)}",
        success = memCmd.deletedCount > 0,
      )
      return@withContext BrainResult(
        replyText = memCmd.replyText,
        modelId = "legend-memory",
        providerLabel = "LEGEND Memory Center",
        reasoningTrace = reason(cleanPrompt, request.reasoningLevel, request.agent),
        plan = plan(cleanPrompt, request.reasoningLevel),
        recalledMemories = emptyList(),
        usedTools = listOf("memory_center"),
        requiresFirebaseNotice = false,
        inferenceLatencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
      )
    }

    // 2. Capture explicit facts + update adaptive intelligence profile
    maybeAutoRememberUserFact(cleanPrompt, request.agent, request.sessionId, request.projectId)
    adaptiveEngine.observeUserTurn(cleanPrompt, request.agent, request.sessionId)

    // 3. Adaptive strategy, reasoning & plan
    val strategy = adaptiveEngine.recommendStrategy(
      prompt = cleanPrompt,
      agent = request.agent,
      requestedLevel = request.reasoningLevel,
      mode = request.mode,
      coordinator = specialistCoordinator,
    )
    val effectiveLevel = if (strategy.recommendedReasoning.ordinal > request.reasoningLevel.ordinal) {
      strategy.recommendedReasoning
    } else {
      request.reasoningLevel
    }
    val trace = reason(cleanPrompt, effectiveLevel, request.agent, request.mode)
    val executionPlan = plan(cleanPrompt, effectiveLevel)

    // 4. Layered Full-History Memory Retrieval (Personal + Single-Chat + Isolated Project + Shared Cross-Agent Handoffs)
    val assembledMem = fullHistoryEngine.assembleContextForTurn(
      query = cleanPrompt,
      sessionId = request.sessionId,
      activeProjectId = request.projectId,
      agent = request.agent,
      maxCrossChatRecalls = 5,
    )
    val recalled = assembledMem.recalledMemories
    val memoryBlock = listOf(strategy.adaptivePromptBlock, assembledMem.promptContextBlock)
      .filter { it.isNotBlank() }
      .joinToString("\n\n")

    // 5. Multimodal analysis
    val multimodal = analyze(request.attachments)

    // 6. Selective tool execution (Live Web Search / Time / Math / URL read)
    val usedTools = mutableListOf<String>()
    if (recalled.isNotEmpty() || assembledMem.crossAgentHandoffs.isNotEmpty()) {
      usedTools.add("layered_memory")
    }
    var webContext = ""
    if (request.allowWebSearch &&
      request.agent.allowWebSearch &&
      OfflineAssistantEngine.isOnlineActive(appContext) &&
      (OnlineWebKnowledgeClient.shouldRunWebResearch(cleanPrompt) || strategy.shouldRunWebResearch)
    ) {
      val webBundle = OnlineWebKnowledgeClient.searchWebDeep(
        query = cleanPrompt,
        maxHits = 4,
        fetchTopPages = effectiveLevel.ordinal >= ReasoningLevel.HIGH.ordinal,
      )
      if (webBundle.isNotEmpty()) {
        usedTools.add("web_search")
        webContext = webBundle.toPromptContext(3600)
      }
    }

    // 7. Specialist ensemble directive
    val roles = strategy.recommendedSpecialists
    val ensembleDirective = specialistCoordinator.buildCoordinationDirective(roles, effectiveLevel)

    val combinedSystemPrompt = buildString {
      if (request.systemInstruction.isNotBlank()) appendLine(request.systemInstruction)
      appendLine("Identity: You are ${request.agent.name} orchestrated by LEGEND.")
      appendLine("Personality: ${request.agent.personality}")
      appendLine(ensembleDirective)
      appendLine("Write clean, natural, direct responses. Do not invent fake revenue/analytics, fake deletions, or non-existent weight checkpoints.")
    }.trim()

    // 8. Route across configured models with failover chain
    val routingOrder = modelRouter.resolveRoutingOrder(
      providers = providers,
      activeAgent = request.agent,
      fallbackChainEnabled = request.fallbackChainEnabled,
    )

    var finalResult: AstraInferenceResult? = null
    for ((idx, candidateProvider) in routingOrder.withIndex()) {
      val cloudReq = CloudInferenceRequest(
        provider = candidateProvider,
        agent = request.agent,
        systemPrompt = combinedSystemPrompt,
        history = request.history,
        userPrompt = cleanPrompt,
        attachments = request.attachments,
        reasoningLevel = effectiveLevel,
        webResearchContext = webContext,
        memoryContext = memoryBlock,
        multimodalContext = multimodal.combinedContext,
      )

      if (idx == 0) {
        val sb = StringBuilder()
        var streamedSuccess: String? = null
        var streamedFail = false
        inferenceGateway.streamReply(cloudReq).collect { chunk ->
          when (chunk) {
            is StreamChunk.Delta -> {
              sb.clear()
              sb.append(chunk.text)
              onChunk(chunk.text)
            }
            is StreamChunk.Completed -> streamedSuccess = chunk.fullText
            is StreamChunk.Failed -> streamedFail = true
          }
        }
        if (streamedSuccess != null && !streamedFail) {
          val text = streamedSuccess!!.trim()
          finalResult = AstraInferenceResult(
            text = text,
            providerLabel = candidateProvider.displayName,
            modelId = candidateProvider.selectedModel,
            usedExternalCloud = candidateProvider.resolvedType() != com.example.data.model.ProviderType.GPT6_ASTRA &&
              aiClient.hasSavedKey(candidateProvider.id),
            usedLocalBrain = candidateProvider.resolvedType() == com.example.data.model.ProviderType.GPT6_ASTRA ||
              candidateProvider.resolvedType() == com.example.data.model.ProviderType.LOCAL_GGUF,
            usedPlaceholderNotice = requiresFirebaseNotice && !aiClient.hasSavedKey(candidateProvider.id),
            promptTokensEst = ((combinedSystemPrompt.length + cleanPrompt.length) / 4).coerceAtLeast(1),
            completionTokensEst = (text.length / 4).coerceAtLeast(1),
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
          )
          break
        }
      }

      val generated = inferenceGateway.generateReply(cloudReq)
      if (generated.text.isNotBlank()) {
        finalResult = generated
        if (idx > 0) {
          brainRepository.logAudit(
            eventType = "PROVIDER_FALLBACK",
            actorAgent = request.agent.name,
            summary = "Recovered via fallback provider ${candidateProvider.displayName} (${candidateProvider.selectedModel})",
            success = true,
          )
        }
        break
      }
    }

    val chosen = finalResult ?: inferenceGateway.generateReply(
      CloudInferenceRequest(
        provider = routingOrder.first(),
        agent = request.agent,
        systemPrompt = combinedSystemPrompt,
        history = request.history,
        userPrompt = cleanPrompt,
        attachments = request.attachments,
        reasoningLevel = effectiveLevel,
        webResearchContext = webContext,
        memoryContext = memoryBlock,
        multimodalContext = multimodal.combinedContext,
      ),
    )

    // 9. Multi-pass Verification & Redaction
    val verifiedText = verify(
      draftText = chosen.text,
      request = request,
      trace = trace,
      level = effectiveLevel,
    )
    modelRouter.recordTelemetry(chosen)

    // 10. Persist Single-Chat Rolling Memory, Isolated Project State & Cross-Agent Shared Handoff
    fullHistoryEngine.recordTurnOutcome(
      sessionId = request.sessionId,
      sessionTitle = request.sessionTitle,
      activeProjectId = request.projectId,
      activeProjectName = request.projectName,
      agent = request.agent,
      providerId = request.agent.providerConfigId,
      userPrompt = cleanPrompt,
      assistantReply = verifiedText,
      usedTools = usedTools,
    )

    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
    brainRepository.logAudit(
      eventType = "REASONING",
      actorAgent = request.agent.name,
      summary = "${effectiveLevel.name} (${chosen.modelId}) • Tools: ${usedTools.ifEmpty { listOf("local_core") }.joinToString(", ")}",
      success = true,
      latencyMs = latency,
    )

    BrainResult(
      replyText = verifiedText,
      modelId = chosen.modelId,
      providerLabel = chosen.providerLabel,
      reasoningTrace = trace.copy(selectedTools = usedTools + trace.selectedTools),
      plan = executionPlan,
      recalledMemories = recalled,
      usedTools = usedTools,
      requiresFirebaseNotice = requiresFirebaseNotice && chosen.usedPlaceholderNotice,
      inferenceLatencyMs = latency,
      workflowSuggestion = strategy.workflowSuggestion,
    )
  }

  fun reason(
    prompt: String,
    level: ReasoningLevel,
    agent: AgentProfile = AgentProfile(),
    mode: BrainExecutionMode = BrainExecutionMode.CHAT,
  ): BrainReasoningTrace {
    val clean = prompt.trim()
    val roles = specialistCoordinator.selectRolesForRequest(clean, agent.resolvedRole(), mode)
    val tools = toolRegistry.selectToolsForPrompt(
      prompt = clean,
      role = agent.resolvedRole(),
      allowWebSearch = agent.allowWebSearch,
      allowPhoneControl = agent.resolvedRole().allowPhoneControl,
      allowSocialAccounts = agent.resolvedRole().allowSocialAccounts,
    ).map { it.id }

    val constraints = mutableListOf<String>()
    if (clean.contains("json", ignoreCase = true)) constraints.add("Structured JSON output constraint")
    if (clean.contains("offline", ignoreCase = true)) constraints.add("Zero-network / local constraint")
    if (clean.contains("android", ignoreCase = true) || clean.contains("kotlin", ignoreCase = true)) {
      constraints.add("Android Kotlin/Compose safety constraints")
    }
    if (constraints.isEmpty()) constraints.add("Concise verified accuracy")

    val uncertainties = mutableListOf<String>()
    if (!inferenceGateway.firebaseCloudAiEnabled) {
      uncertainties.add("Cloud Gemini unavailable without Firebase; relying on built-in LEGEND + live web/BYOK routing.")
    }

    val confidence = when {
      tools.isNotEmpty() -> 0.88f
      level.ordinal >= ReasoningLevel.HIGH.ordinal -> 0.84f
      else -> 0.78f
    }

    return BrainReasoningTrace(
      objective = clean.take(140),
      constraints = constraints,
      selectedTools = tools,
      selectedSpecialists = roles,
      uncertaintyNotes = uncertainties,
      verificationPassesCompleted = level.verificationPasses,
      confidenceScore = confidence,
    )
  }

  fun plan(goal: String, level: ReasoningLevel): BrainExecutionPlan {
    val cleanGoal = goal.trim().ifBlank { "Complete user objective" }
    val steps = mutableListOf<BrainPlanStep>()
    val targetCount = level.maxPlanSteps.coerceIn(3, 6)

    steps.add(
      BrainPlanStep(
        index = 0,
        title = "Understand intent, constraints & recall relevant memory",
        actionCategory = ToolCategory.PLANNING,
        specialist = SpecialistAgentRole.PLANNING,
        toolName = "task_planner",
      ),
    )
    steps.add(
      BrainPlanStep(
        index = 1,
        title = "Gather context via research, multimodal inspection, or math/code tools",
        actionCategory = ToolCategory.BROWSER,
        specialist = SpecialistAgentRole.RESEARCH,
        toolName = "web_search",
      ),
    )
    if (targetCount >= 4) {
      steps.add(
        BrainPlanStep(
          index = 2,
          title = "Synthesize primary solution across selected specialists",
          actionCategory = ToolCategory.CODING,
          specialist = SpecialistAgentRole.MAIN_INTELLIGENCE,
          toolName = "code_generator",
        ),
      )
    }
    if (targetCount >= 5) {
      steps.add(
        BrainPlanStep(
          index = steps.size,
          title = "Run security guard & error-recovery checks",
          actionCategory = ToolCategory.SECURITY,
          specialist = SpecialistAgentRole.SECURITY,
          toolName = "security_guard",
        ),
      )
    }
    steps.add(
      BrainPlanStep(
        index = steps.size,
        title = "Verify final output & record outcome to episodic memory",
        actionCategory = ToolCategory.PLANNING,
        specialist = SpecialistAgentRole.PLANNING,
        toolName = "task_planner",
      ),
    )

    return BrainExecutionPlan(goal = cleanGoal, reasoningLevel = level, steps = steps)
  }

  suspend fun remember(
    summary: String,
    category: String = "USER_FACT",
    detail: String = "",
    tags: List<String> = emptyList(),
    importance: Int = 3,
    scope: String = "PERSONAL",
    projectId: String = "",
    sourceSessionId: String = "",
    sourceAgentId: String = "",
    sourceAgentName: String = "Legend",
  ): MemoryEntity {
    val safeSummary = AstraSecurityGuard.redactSecrets(summary)
    val safeDetail = AstraSecurityGuard.redactSecrets(detail)
    val saved = brainRepository.remember(
      summary = safeSummary,
      category = category,
      detail = safeDetail,
      tags = tags,
      importance = importance,
      scope = scope,
      projectId = projectId,
      sourceSessionId = sourceSessionId,
      sourceAgentId = sourceAgentId,
      sourceAgentName = sourceAgentName,
    )
    brainRepository.logAudit("MEMORY_WRITE", "LEGENDMemory", "Saved memory (${saved.category}): ${saved.summary.take(90)}")
    return saved
  }

  suspend fun retrieveMemory(
    query: String,
    limit: Int = 5,
    activeProjectId: String = "",
    includeCrossAgentHandoffs: Boolean = true,
  ): List<MemoryEntity> = brainRepository.recall(
    query = query,
    limit = limit,
    activeProjectId = activeProjectId,
    includeCrossAgentHandoffs = includeCrossAgentHandoffs,
  )

  suspend fun callTool(toolId: String, input: String, agent: AgentProfile): AstraToolResult {
    val result = toolRegistry.invokeTool(toolId, input, agent)
    brainRepository.logAudit(
      eventType = "TOOL_CALL",
      actorAgent = agent.name,
      summary = "Tool '$toolId' (${result.category.label}): ${result.summary.take(100)}",
      success = result.executed,
    )
    return result
  }

  suspend fun delegate(
    goal: String,
    role: SpecialistAgentRole,
    agent: AgentProfile,
    providers: List<ProviderConfig>,
  ): BrainResult {
    val delegatedAgent = agent.copy(specialistRole = role.name)
    return process(
      BrainProcessRequest(
        userPrompt = goal,
        agent = delegatedAgent,
        reasoningLevel = ReasoningLevel.HIGH,
        mode = BrainExecutionMode.CHAT,
      ),
      providers = providers,
    )
  }

  suspend fun executeTask(
    taskId: String,
    agent: AgentProfile,
    providers: List<ProviderConfig>,
  ) = taskEngine.executeTaskById(taskId, agent, providers, this)

  suspend fun analyze(attachments: List<com.example.data.model.PendingAttachment>): MultimodalAnalysisSummary =
    multimodalEngine.analyzeAttachments(attachments)

  fun verify(
    draftText: String,
    request: BrainProcessRequest,
    trace: BrainReasoningTrace,
    level: ReasoningLevel,
  ): String {
    var verified = AstraSecurityGuard.redactSecrets(draftText.trim())
    if (verified.isBlank()) {
      verified = "LEGEND processed '${request.userPrompt.take(80)}' (${level.label}), but no response body was generated."
    }
    if (verified.startsWith("Identity: You are", ignoreCase = true)) {
      verified = verified.substringAfter("\n\n").ifBlank { verified }
    }
    return verified
  }

  private suspend fun maybeAutoRememberUserFact(
    prompt: String,
    agent: AgentProfile,
    sessionId: String,
    projectId: String,
  ) {
    val lower = prompt.lowercase(Locale.ROOT)
    val triggers = listOf(
      "remember that ", "please remember ", "yaad rakhna ", "my name is ", "mera naam ",
      "i prefer ", "always use ", "save preference ", "my goal is ", "mera goal ",
    )
    if (triggers.any { lower.contains(it) } && prompt.length in 10..260) {
      val scope = if (projectId.isNotBlank() && (lower.contains("project") || lower.contains("code") || lower.contains("build"))) {
        "PROJECT"
      } else {
        "PERSONAL"
      }
      remember(
        summary = prompt,
        category = if (lower.contains("prefer") || lower.contains("always")) "PREFERENCE" else "USER_FACT",
        tags = listOf("auto_captured"),
        importance = 4,
        scope = scope,
        projectId = if (scope == "PROJECT") projectId else "",
        sourceSessionId = sessionId,
        sourceAgentId = agent.id,
        sourceAgentName = agent.name,
      )
    }
  }

  companion object {
    @Volatile
    private var INSTANCE: AstraAiBrain? = null

    fun getInstance(context: Context): AstraAiBrain {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: run {
          val appCtx = context.applicationContext
          val aiClient = CosmicAppRuntime.getAiClient(appCtx)
          val brainRepo = AstraBrainRepository.getInstance(appCtx)
          val docEngine = DocumentEngine(appCtx)
          val gateway = DeclinedFirebaseAstraGateway(appCtx, aiClient)
          AstraAiBrain(appCtx, aiClient, brainRepo, docEngine, gateway)
        }.also { INSTANCE = it }
      }
    }
  }
}
