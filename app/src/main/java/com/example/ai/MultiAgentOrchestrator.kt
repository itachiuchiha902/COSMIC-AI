package com.example.ai

import com.example.data.model.AgentProfile
import com.example.data.model.AiActivityState
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.data.model.PendingAttachment
import com.example.data.model.ProviderConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class CollabProgress(
  val stage: String,
  val activeAgentName: String,
  val stepIndex: Int,
  val totalSteps: Int,
)

class MultiAgentOrchestrator(
  private val aiClient: AiProviderClient,
) {
  suspend fun runFourAgentCollaboration(
    task: String,
    agents: List<AgentProfile>,
    providersById: Map<String, ProviderConfig>,
    fallbackProvider: ProviderConfig,
    attachments: List<PendingAttachment>,
    thinkHarder: Boolean,
    onProgress: suspend (CollabProgress) -> Unit,
    onActivity: (AiActivityState) -> Unit,
    onMessageProduced: suspend (ChatMessage) -> Unit,
    onUsageRecorded: suspend (providerId: String, tokens: Long) -> Unit,
  ): Result<String> = try {
    val team = agents.take(4)
    require(team.isNotEmpty()) { "Select at least one Agent for Collaboration." }
    val totalSteps = team.size * 2 + 2

    val roleLabels = listOf(
      "Research & Discovery",
      "Logic & Problem Solving",
      "Architecture & Implementation",
      "Review & Alternatives",
    )

    onActivity(AiActivityState.COLLABORATION)
    onProgress(CollabProgress("Orchestrator decomposing task...", "Orchestrator", 1, totalSteps))

    val orchestratorProv = providersById[team.first().providerConfigId] ?: fallbackProvider
    val planResult = aiClient.streamChatCompletion(
      provider = orchestratorProv,
      modelOverride = team.first().modelId,
      systemPrompt = "You are the Cosmic AI Orchestrator. Break the user task into clear subtasks for ${team.size} specialist agents: ${team.mapIndexed { i, a -> "${a.name} (${roleLabels.getOrElse(i) { "Specialist" }})" }.joinToString(", ")}. Be concise.",
      history = emptyList(),
      userPrompt = "Task: $task",
      attachments = attachments,
      thinkHarder = false,
      onDelta = {},
    )
    onUsageRecorded(orchestratorProv.id, planResult.estimatedTokens)

    onMessageProduced(
      ChatMessage(
        role = MessageRole.ORCHESTRATOR.name,
        senderName = "Orchestrator",
        modelId = planResult.modelUsed,
        content = "**Collaboration Plan**\n\n${planResult.text}",
      ),
    )

    // Phase 1: Individual agent contributions (capped to team.size <= 4)
    val contributions = mutableListOf<Pair<AgentProfile, String>>()
    team.forEachIndexed { index, agent ->
      currentCoroutineContext().ensureActive()
      val roleTitle = roleLabels.getOrElse(index) { "Specialist" }
      onProgress(CollabProgress("${agent.name} working on $roleTitle...", agent.name, index + 2, totalSteps))
      val prov = providersById[agent.providerConfigId] ?: fallbackProvider
      val agentRes = runCatching {
        aiClient.streamChatCompletion(
          provider = prov,
          modelOverride = agent.modelId,
          systemPrompt = "You are ${agent.name}. Role: $roleTitle. Personality: ${agent.personality}. ${agent.customInstructions}",
          history = emptyList(),
          userPrompt = "Main Task: $task\n\nOrchestrator Assignment:\n${planResult.text}\n\nDeliver your $roleTitle contribution concisely.",
          attachments = attachments,
          thinkHarder = thinkHarder,
          onDelta = {},
        )
      }
      val text = agentRes.fold(
        onSuccess = {
          onUsageRecorded(prov.id, it.estimatedTokens)
          it.text
        },
        onFailure = { err ->
          if (err is CancellationException) throw err
          "Recovery note: ${agent.name} encountered an API error (${err.message?.take(120)}). Continuing synthesis with remaining agents."
        },
      )
      contributions.add(agent to text)
      onMessageProduced(
        ChatMessage(
          role = MessageRole.AGENT.name,
          senderName = "${agent.name} • $roleTitle",
          agentId = agent.id,
          modelId = agent.modelId,
          content = text,
        ),
      )
    }

    // Phase 2: Peer Review pass (capped at 1 review pass per agent to prevent loops)
    val combinedDigest = contributions.joinToString("\n\n") { (a, c) -> "### ${a.name}:\n${c.take(1600)}" }
    val reviews = mutableListOf<String>()
    team.forEachIndexed { index, agent ->
      currentCoroutineContext().ensureActive()
      onProgress(CollabProgress("${agent.name} reviewing peer work...", agent.name, team.size + index + 2, totalSteps))
      val prov = providersById[agent.providerConfigId] ?: fallbackProvider
      val reviewRes = runCatching {
        aiClient.streamChatCompletion(
          provider = prov,
          modelOverride = agent.modelId,
          systemPrompt = "You are ${agent.name}. Briefly identify errors, risks, or stronger alternatives in the team's proposals.",
          history = emptyList(),
          userPrompt = "Task: $task\n\nTeam Contributions:\n$combinedDigest\n\nProvide a concise peer critique (max 5 bullets).",
          attachments = emptyList(),
          thinkHarder = false,
          onDelta = {},
        )
      }
      val critique = reviewRes.fold(
        onSuccess = {
          onUsageRecorded(prov.id, it.estimatedTokens)
          it.text
        },
        onFailure = { err ->
          if (err is CancellationException) throw err
          "Peer review skipped (${err.message?.take(80)})."
        },
      )
      reviews.add("**${agent.name} Review**:\n$critique")
    }

    onMessageProduced(
      ChatMessage(
        role = MessageRole.AGENT.name,
        senderName = "Peer Review Round",
        content = reviews.joinToString("\n\n"),
      ),
    )

    // Phase 3: Final Orchestrator synthesis
    onProgress(CollabProgress("Orchestrator synthesizing final output...", "Orchestrator", totalSteps, totalSteps))
    val finalRes = aiClient.streamChatCompletion(
      provider = orchestratorProv,
      modelOverride = team.first().modelId,
      systemPrompt = "You are the Cosmic AI Orchestrator. Combine all agent contributions and resolve every peer-review point into a single authoritative final answer.",
      history = emptyList(),
      userPrompt = "Original Task: $task\n\nContributions:\n$combinedDigest\n\nPeer Reviews:\n${reviews.joinToString("\n\n")}",
      attachments = emptyList(),
      thinkHarder = thinkHarder,
      onDelta = {},
    )
    onUsageRecorded(orchestratorProv.id, finalRes.estimatedTokens)
    onMessageProduced(
      ChatMessage(
        role = MessageRole.ASSISTANT.name,
        senderName = "Orchestrator • Final Answer",
        modelId = finalRes.modelUsed,
        content = finalRes.text,
      ),
    )
    onActivity(AiActivityState.COMPLETED)
    Result.success(finalRes.text)
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    onActivity(AiActivityState.ERROR)
    Result.failure(e)
  }
}
