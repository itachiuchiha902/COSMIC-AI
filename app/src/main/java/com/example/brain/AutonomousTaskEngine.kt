package com.example.brain

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import com.example.brain.db.AstraBrainRepository
import com.example.brain.db.AutonomousTaskEntity
import com.example.data.model.AgentProfile
import com.example.data.model.ProviderConfig
import com.example.data.model.ReasoningLevel
import com.example.data.model.SpecialistAgentRole
import com.example.services.AstraBrainJobService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class AutonomousTaskEngine(
  context: Context,
  private val repository: AstraBrainRepository,
  private val planner: (String, ReasoningLevel) -> BrainExecutionPlan,
) {
  private val appContext = context.applicationContext

  fun scheduleBackgroundWorker(earliestLatencyMs: Long = 8_000L): Boolean {
    return runCatching {
      val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return false
      val component = ComponentName(appContext, AstraBrainJobService::class.java)
      val info = JobInfo.Builder(JOB_ID_ASTRA_BRAIN, component)
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        .setPersisted(true)
        .setMinimumLatency(earliestLatencyMs.coerceAtLeast(1_000L))
        .setOverrideDeadline((earliestLatencyMs + 5 * 60_000L).coerceAtLeast(60_000L))
        .setBackoffCriteria(60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
        .build()
      scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS
    }.getOrDefault(false)
  }

  suspend fun enqueueGoal(
    goalPrompt: String,
    reasoningLevel: ReasoningLevel,
    scheduleWorker: Boolean = true,
  ): AutonomousTaskEntity {
    val plan = planner(goalPrompt, reasoningLevel)
    val planJson = JSONArray().apply {
      plan.steps.forEach { s ->
        put(JSONObject().apply {
          put("index", s.index)
          put("title", s.title)
          put("category", s.actionCategory.name)
          put("specialist", s.specialist.name)
          put("toolName", s.toolName)
          put("status", s.status)
        })
      }
    }.toString()

    val entity = repository.enqueueAutonomousTask(
      title = goalPrompt.trim().take(54),
      goalPrompt = goalPrompt.trim(),
      reasoningLevel = reasoningLevel,
      totalSteps = plan.steps.size.coerceAtLeast(1),
      planJson = planJson,
    )
    repository.logAudit(
      eventType = "AUTONOMOUS_QUEUED",
      actorAgent = "AutonomousTaskEngine",
      summary = "Queued task '${entity.title}' (${entity.totalSteps} steps, ${reasoningLevel.name})",
      success = true,
    )
    if (scheduleWorker) scheduleBackgroundWorker(2_000L)
    return entity
  }

  suspend fun executeTaskById(
    taskId: String,
    agent: AgentProfile,
    providers: List<ProviderConfig>,
    brain: AstraAiBrain,
  ): AutonomousTaskEntity? = withContext(Dispatchers.IO) {
    val initial = repository.getTask(taskId) ?: return@withContext null
    val level = ReasoningLevel.safeValueOf(initial.reasoningLevel)
    val running = initial.copy(status = "RUNNING")
    repository.upsertTask(running)

    val steps = parsePlanSteps(running.planJson, running.goalPrompt, level)
    val outputs = mutableListOf<String>()

    var activeTask = running
    for (idx in running.currentStepIndex until steps.size) {
      val step = steps[idx]
      val stepResult = runCatching {
        val toolId = step.toolName.ifBlank { "task_planner" }
        val stepReq = BrainProcessRequest(
          userPrompt = "Execute step ${idx + 1}/${steps.size} (${step.title}) for goal: ${running.goalPrompt}",
          agent = agent.copy(specialistRole = step.specialist.name),
          reasoningLevel = level,
          mode = BrainExecutionMode.AUTONOMOUS_TASK,
          allowWebSearch = agent.allowWebSearch,
        )
        val res = brain.process(stepReq, providers)
        res.replyText.take(650)
      }

      if (stepResult.isSuccess) {
        val out = stepResult.getOrThrow()
        outputs.add("Step ${idx + 1} (${step.title}): $out")
        activeTask = activeTask.copy(
          currentStepIndex = idx + 1,
          resultSummary = outputs.joinToString("\n\n").take(3500),
          lastError = "",
        )
        repository.upsertTask(activeTask)
        repository.logAudit(
          eventType = "AUTONOMOUS_STEP",
          actorAgent = step.specialist.title,
          summary = "Completed step ${idx + 1}/${steps.size}: ${step.title}",
          success = true,
        )
      } else {
        val errMsg = stepResult.exceptionOrNull()?.message ?: "Step execution error"
        val nextRetry = activeTask.retryCount + 1
        val finalStatus = if (nextRetry <= activeTask.maxRetries) "QUEUED" else "FAILED"
        val failed = activeTask.copy(
          status = finalStatus,
          retryCount = nextRetry,
          lastError = errMsg,
        )
        repository.upsertTask(failed)
        repository.logAudit(
          eventType = "AUTONOMOUS_ERROR",
          actorAgent = step.specialist.title,
          summary = "Step ${idx + 1} failed ($finalStatus): $errMsg",
          success = false,
        )
        return@withContext failed
      }
    }

    val done = activeTask.copy(
      status = "COMPLETED",
      currentStepIndex = steps.size,
      resultSummary = outputs.joinToString("\n\n").take(4000).ifBlank { "Goal completed cleanly." },
    )
    repository.upsertTask(done)
    repository.remember(
      summary = "Completed autonomous goal: ${done.title}",
      category = "TOOL_OUTCOME",
      detail = done.resultSummary.take(400),
      tags = listOf("autonomous", level.name.lowercase()),
      importance = 4,
    )
    done
  }

  private fun parsePlanSteps(rawJson: String, goal: String, level: ReasoningLevel): List<BrainPlanStep> {
    val parsed = runCatching {
      val arr = JSONArray(rawJson)
      (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        BrainPlanStep(
          index = o.optInt("index", i),
          title = o.optString("title", "Execute milestone ${i + 1}"),
          actionCategory = com.example.data.model.ToolCategory.safeValueOf(o.optString("category")),
          specialist = SpecialistAgentRole.safeValueOf(o.optString("specialist")),
          toolName = o.optString("toolName", "task_planner"),
          status = o.optString("status", "PENDING"),
        )
      }
    }.getOrDefault(emptyList())
    return if (parsed.isNotEmpty()) parsed else planner(goal, level).steps
  }

  companion object {
    const val JOB_ID_ASTRA_BRAIN = 77099
  }
}
