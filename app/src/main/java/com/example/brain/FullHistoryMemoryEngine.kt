package com.example.brain

import com.example.brain.db.AstraBrainRepository
import com.example.brain.db.ConversationMemoryEntity
import com.example.brain.db.MemoryEntity
import com.example.brain.db.ProjectMemoryEntity
import com.example.data.model.AgentProfile
import java.util.Locale

data class MemoryCommandResult(
  val handled: Boolean,
  val deletedCount: Int = 0,
  val replyText: String = "",
)

data class AssembledMemoryContext(
  val recalledMemories: List<MemoryEntity>,
  val conversationSummary: ConversationMemoryEntity? = null,
  val activeProjectMemory: ProjectMemoryEntity? = null,
  val crossAgentHandoffs: List<MemoryEntity> = emptyList(),
  val promptContextBlock: String = "",
)

/**
 * Systems 4 & 5: Full-History Layered Memory Engine
 * - Layer A: Indexed cross-chat conversation summaries + hybrid vector recall
 * - Layer B: Long-term personal preferences, goals, workflows & corrections
 * - Layer C: Rolling single-chat summary, decisions & pending tasks
 * - Layer D: Strictly isolated per-project memory (no cross-project bleed)
 * - Cross-Agent Handoff: Shared memory bridge when switching between built-in LEGEND agents
 *   and dedicated provider agents (honoring both global and per-agent shared-memory flags)
 */
class FullHistoryMemoryEngine(
  private val repository: AstraBrainRepository,
) {

  /**
   * Executes explicit user forget/deletion requests truthfully against Room DB.
   * Never claims an item was deleted unless rowsDeleted > 0.
   */
  suspend fun handleExplicitMemoryCommand(
    prompt: String,
    activeSessionId: String = "",
  ): MemoryCommandResult {
    val clean = prompt.trim()
    val lower = clean.lowercase(Locale.ROOT)

    val isClearAll = lower == "forget everything" ||
      lower == "forget all memories" ||
      lower == "clear all memory" ||
      lower == "clear long-term memory" ||
      lower == "sab bhul jao" ||
      lower == "saari memory delete karo"
    if (isClearAll) {
      val count = repository.clearLongTermGlobalMemories()
      return MemoryCommandResult(
        handled = true,
        deletedCount = count,
        replyText = if (count > 0) {
          "Deleted $count long-term personal/handoff memory entries from Room storage. (Isolated project records remain unless deleted per-project.)"
        } else {
          "No long-term global memory entries were stored to delete."
        },
      )
    }

    val isClearChat = lower == "clear this chat memory" ||
      lower == "forget this chat" ||
      lower == "is chat ki memory clear karo"
    if (isClearChat && activeSessionId.isNotBlank()) {
      val count = repository.clearSessionMemories(activeSessionId)
      return MemoryCommandResult(
        handled = true,
        deletedCount = count,
        replyText = if (count > 0) {
          "Cleared $count memory record(s) linked to the current chat session while keeping your long-term profile intact."
        } else {
          "No saved memory entries were linked to this chat session."
        },
      )
    }

    val topicPatterns = listOf(
      Regex("(?i)^(?:please\\s+)?forget\\s+(?:that\\s+|about\\s+)?(.+)$"),
      Regex("(?i)^don'?t\\s+remember\\s+(?:this|that)?\\s*(.*)$"),
      Regex("(?i)^erase\\s+memory\\s+(?:about\\s+)?(.+)$"),
      Regex("(?i)^delete\\s+memory\\s+(?:about\\s+)?(.+)$"),
      Regex("(?i)^yaad\\s+mat\\s+rakhna\\s*(.*)$"),
      Regex("(?i)^bhul\\s+jao\\s*(.*)$"),
    )
    for (rx in topicPatterns) {
      val m = rx.matchEntire(clean) ?: continue
      val topic = m.groupValues.getOrNull(1)?.trim().orEmpty()
      val count = if (topic.length >= 3) {
        repository.deleteMatchingMemories(topic, activeSessionId)
      } else if (activeSessionId.isNotBlank()) {
        repository.clearSessionMemories(activeSessionId)
      } else 0
      return MemoryCommandResult(
        handled = true,
        deletedCount = count,
        replyText = if (count > 0) {
          "Removed $count matching memory record(s) from the database."
        } else {
          "No stored memory matching '${topic.ifBlank { "that topic" }}' was found in the database, so nothing was deleted."
        },
      )
    }

    return MemoryCommandResult(handled = false)
  }

  /**
   * Assembles strictly isolated, intent-aware multi-layer memory context before inference.
   */
  suspend fun assembleContextForTurn(
    query: String,
    sessionId: String,
    activeProjectId: String,
    agent: AgentProfile,
    maxCrossChatRecalls: Int = 5,
  ): AssembledMemoryContext {
    val profile = repository.getOrCreateAdaptiveProfile()
    if (!profile.memorySystemEnabled) {
      return AssembledMemoryContext(recalledMemories = emptyList())
    }

    val lower = query.lowercase(Locale.ROOT)
    val shareAllowed = profile.crossAgentMemorySharingEnabled && agent.enableSharedBrainMemory

    // Detect explicit intent queries
    val wantsPreviousProject = listOf(
      "continue my previous project", "previous project", "pichla project", "resume project",
    ).any { lower.contains(it) }
    val wantsWhereStopped = listOf(
      "continue where we stopped", "where did we stop", "kahan ruke the", "what was the last task", "other agent task",
    ).any { lower.contains(it) }
    val wantsEarlierRequest = listOf(
      "what did i ask", "pehle kya pucha", "earlier conversation", "last chat", "previous agent",
    ).any { lower.contains(it) }

    // Layer C: Current conversation rolling memory
    val currentConv = if (sessionId.isNotBlank()) repository.getConversationMemory(sessionId) else null

    // Layer D: Strictly isolated active project memory (or latest project ONLY if user asked for previous project)
    val projectMemory = when {
      activeProjectId.isNotBlank() -> repository.getProjectMemory(activeProjectId)
      wantsPreviousProject -> repository.listMemoriesPaged(scopeFilter = "PROJECT", page = 0, pageSize = 1)
        .firstOrNull()?.projectId?.let { repository.getProjectMemory(it) }
      else -> null
    }

    // Layer B & D: Hybrid semantic recall (strictly isolated to activeProjectId + global facts)
    val recalled = repository.recall(
      query = query,
      limit = maxCrossChatRecalls,
      activeProjectId = activeProjectId,
      includeCrossAgentHandoffs = shareAllowed,
      includeOtherProjects = false,
    )

    // Cross-Agent Handoffs when switching agents/providers (only if sharing is ON for both profile and agent)
    val handoffs = if (shareAllowed) {
      val allHandoffs = repository.listRecentCrossAgentHandoffs(limit = 6)
      allHandoffs.filter { h ->
        (activeProjectId.isBlank() || h.projectId.isBlank() || h.projectId == activeProjectId) &&
          (wantsWhereStopped || h.sourceAgentId != agent.id || allHandoffs.size <= 3)
      }.take(4)
    } else emptyList()

    // Layer A: Relevant past chat summaries if user references earlier sessions (strictly honor agent sharing flag)
    val pastChats = if (wantsEarlierRequest || wantsWhereStopped) {
      repository.searchConversationMemories(query, limit = 3)
        .filter { conv ->
          conv.sessionId != sessionId &&
            (activeProjectId.isBlank() || conv.projectId.isBlank() || conv.projectId == activeProjectId) &&
            (shareAllowed || conv.lastAgentId == agent.id)
        }
    } else emptyList()

    val block = buildString {
      if (projectMemory != null) {
        appendLine("[Active Isolated Project Memory — ${projectMemory.projectName}]:")
        if (projectMemory.objective.isNotBlank()) appendLine("- Objective: ${projectMemory.objective}")
        if (projectMemory.techStack.isNotBlank()) appendLine("- Tech Stack: ${projectMemory.techStack}")
        if (projectMemory.previousDecisions.isNotBlank()) appendLine("- Decisions: ${projectMemory.previousDecisions}")
        if (projectMemory.pendingFeatures.isNotBlank()) appendLine("- Pending Tasks: ${projectMemory.pendingFeatures}")
        if (projectMemory.knownBugs.isNotBlank()) appendLine("- Known Issues: ${projectMemory.knownBugs}")
        if (projectMemory.nextSteps.isNotBlank()) appendLine("- Next Steps: ${projectMemory.nextSteps}")
      }
      if (currentConv != null && currentConv.rollingSummary.isNotBlank()) {
        appendLine("\n[Current Chat Rolling Memory]:")
        appendLine("- Summary: ${currentConv.rollingSummary}")
        if (currentConv.pendingTasks.isNotBlank()) appendLine("- Pending: ${currentConv.pendingTasks}")
        if (currentConv.keyDecisions.isNotBlank()) appendLine("- Decisions: ${currentConv.keyDecisions}")
      }
      if (handoffs.isNotEmpty()) {
        appendLine("\n[Shared Cross-Agent & Provider Task Handoffs]:")
        handoffs.forEach { h ->
          appendLine("- Agent '${h.sourceAgentName}': ${h.summary}")
        }
      }
      if (pastChats.isNotEmpty()) {
        appendLine("\n[Relevant Earlier Chat Sessions]:")
        pastChats.forEach { c ->
          appendLine("- Chat '${c.sessionTitle}' (Last Agent: ${c.lastAgentName}): ${c.rollingSummary}")
        }
      }
      if (recalled.isNotEmpty()) {
        appendLine("\n[Recalled Long-Term Facts & Preferences]:")
        recalled.forEach { m ->
          val agentTag = if (m.sourceAgentName.isNotBlank()) " via ${m.sourceAgentName}" else ""
          appendLine("- [${m.category}$agentTag | p=${m.importance}] ${m.summary}")
        }
      }
    }.trim()

    return AssembledMemoryContext(
      recalledMemories = recalled,
      conversationSummary = currentConv,
      activeProjectMemory = projectMemory,
      crossAgentHandoffs = handoffs,
      promptContextBlock = block,
    )
  }

  /**
   * Persists the turn outcome into Layer C (rolling chat summary), Layer D (isolated project state),
   * and Shared Cross-Agent Handoff records (when enabled on both global Brain and active Agent).
   */
  suspend fun recordTurnOutcome(
    sessionId: String,
    sessionTitle: String,
    activeProjectId: String,
    activeProjectName: String,
    agent: AgentProfile,
    providerId: String,
    userPrompt: String,
    assistantReply: String,
    usedTools: List<String>,
  ) {
    val profile = repository.getOrCreateAdaptiveProfile()
    if (!profile.memorySystemEnabled) return

    val safePrompt = AstraSecurityGuard.redactSecrets(userPrompt.trim()).take(180)
    val safeReply = AstraSecurityGuard.redactSecrets(assistantReply.trim()).take(220)
    if (safePrompt.isBlank() || safeReply.isBlank()) return

    val resolvedSessionId = sessionId.ifBlank { "default_session" }
    val existingConv = repository.getConversationMemory(resolvedSessionId)
    val turnSnippet = "User(${agent.name}): $safePrompt -> Outcome: ${safeReply.replace('\n', ' ').take(150)}"
    val updatedRolling = listOfNotNull(
      existingConv?.rollingSummary?.takeIf { it.isNotBlank() }?.takeLast(700),
      turnSnippet,
    ).joinToString(" | ").takeLast(1100)

    val inferredPending = if (
      safePrompt.lowercase(Locale.ROOT).let {
        it.contains("todo") || it.contains("next") || it.contains("build") || it.contains("create") || it.contains("pending")
      }
    ) {
      "Latest request with ${agent.name}: $safePrompt"
    } else {
      existingConv?.pendingTasks.orEmpty()
    }

    val decisionAdd = if (usedTools.isNotEmpty()) {
      "${agent.name} used ${usedTools.joinToString(",")} for '${safePrompt.take(60)}'"
    } else ""
    val mergedDecisions = listOfNotNull(
      existingConv?.keyDecisions?.takeIf { it.isNotBlank() }?.takeLast(400),
      decisionAdd.takeIf { it.isNotBlank() },
    ).joinToString("; ").takeLast(600)

    repository.upsertConversationMemory(
      ConversationMemoryEntity(
        sessionId = resolvedSessionId,
        sessionTitle = sessionTitle.ifBlank { existingConv?.sessionTitle ?: "Chat" },
        projectId = activeProjectId,
        lastAgentId = agent.id,
        lastAgentName = agent.name,
        lastProviderId = providerId,
        rollingSummary = updatedRolling,
        keyDecisions = mergedDecisions,
        pendingTasks = inferredPending,
        styleNotes = "${profile.preferredLanguage} / ${profile.preferredTone}",
        messageCountIndexed = (existingConv?.messageCountIndexed ?: 0) + 1,
      ),
    )

    // Strictly isolate Project Memory updates to activeProjectId only
    if (activeProjectId.isNotBlank()) {
      val existingProj = repository.getProjectMemory(activeProjectId)
      val nextStepsUpdate = safePrompt.take(160)
      repository.upsertProjectMemory(
        ProjectMemoryEntity(
          projectId = activeProjectId,
          projectName = activeProjectName.ifBlank { existingProj?.projectName ?: "Workspace" },
          objective = existingProj?.objective?.ifBlank { safePrompt.take(180) } ?: safePrompt.take(180),
          requirements = existingProj?.requirements.orEmpty(),
          techStack = existingProj?.techStack.orEmpty(),
          implementationStatus = existingProj?.implementationStatus ?: "ACTIVE",
          completedFeatures = existingProj?.completedFeatures.orEmpty(),
          pendingFeatures = existingProj?.pendingFeatures.orEmpty(),
          knownBugs = existingProj?.knownBugs.orEmpty(),
          previousDecisions = listOfNotNull(
            existingProj?.previousDecisions?.takeIf { it.isNotBlank() }?.takeLast(450),
            "${agent.name}: ${safeReply.take(120)}",
          ).joinToString(" | ").takeLast(700),
          filesAndConfigs = existingProj?.filesAndConfigs.orEmpty(),
          nextSteps = nextStepsUpdate,
          lastAgentName = agent.name,
        ),
      )
    }

    // Record cross-agent task handoff so switching to another agent or provider preserves task continuity
    if (profile.crossAgentMemorySharingEnabled && agent.enableSharedBrainMemory) {
      val handoffSummary = "Task with ${agent.name} (${providerId.ifBlank { agent.providerType }}): '${safePrompt.take(110)}' — Status: ${safeReply.replace('\n', ' ').take(130)}"
      repository.remember(
        summary = handoffSummary,
        category = "CROSS_AGENT_HANDOFF",
        detail = safeReply,
        tags = listOf("cross_agent", agent.name.lowercase(Locale.ROOT)),
        importance = 4,
        scope = "CROSS_AGENT_HANDOFF",
        projectId = activeProjectId,
        sourceSessionId = resolvedSessionId,
        sourceAgentId = agent.id,
        sourceAgentName = agent.name,
        sourceProviderId = providerId,
      )
    }
  }

  /**
   * Direct helper for device control / social account / codex executors in CosmicViewModel
   * so agent switching also recalls non-LLM task outcomes.
   */
  suspend fun recordCrossAgentTaskHandoff(
    sessionId: String,
    activeProjectId: String,
    agent: AgentProfile,
    providerId: String,
    taskTitle: String,
    outcomeSummary: String,
  ) {
    val profile = repository.getOrCreateAdaptiveProfile()
    if (!profile.memorySystemEnabled || !profile.crossAgentMemorySharingEnabled || !agent.enableSharedBrainMemory) {
      return
    }
    repository.remember(
      summary = "${agent.name} executed: ${taskTitle.take(100)} -> ${outcomeSummary.replace('\n', ' ').take(140)}",
      category = "CROSS_AGENT_HANDOFF",
      detail = outcomeSummary.take(600),
      tags = listOf("cross_agent", "task_execution"),
      importance = 4,
      scope = "CROSS_AGENT_HANDOFF",
      projectId = activeProjectId,
      sourceSessionId = sessionId,
      sourceAgentId = agent.id,
      sourceAgentName = agent.name,
      sourceProviderId = providerId,
    )
  }
}
