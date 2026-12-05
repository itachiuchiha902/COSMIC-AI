package com.example.ai

import com.example.data.model.AgentProfile
import com.example.data.model.ProjectWorkspace
import com.example.data.model.SkillDefinition
import org.json.JSONArray
import org.json.JSONObject

object SkillEngine {

  fun matchRelevantSkills(
    prompt: String,
    agent: AgentProfile?,
    project: ProjectWorkspace?,
    allSkills: List<SkillDefinition>,
  ): List<SkillDefinition> {
    val enabledSkills = allSkills.filter { it.enabled }
    val explicitIds = buildSet {
      agent?.skillIds?.let(::addAll)
      project?.assignedSkillIds?.let(::addAll)
    }
    val explicit = enabledSkills.filter { it.id in explicitIds }
    val tokens = prompt.lowercase().split(Regex("\\W+")).filter { it.length > 2 }.toSet()

    val autoMatched = enabledSkills.filter { skill ->
      if (skill.id in explicitIds) return@filter false
      val haystack = "${skill.name} ${skill.description}".lowercase()
      tokens.any { token -> token in haystack }
    }.take(2)

    return (explicit + autoMatched).distinctBy { it.id }
  }

  fun buildSystemPrompt(
    agent: AgentProfile?,
    project: ProjectWorkspace?,
    activeSkills: List<SkillDefinition>,
    thinkHarder: Boolean,
  ): String = buildString {
    appendLine("You are ${agent?.name ?: "Cosmic AI"}, an advanced AI assistant inside Cosmic AI.")
    if (!agent?.personality.isNullOrBlank()) {
      appendLine("Personality: ${agent?.personality}")
    }
    if (!agent?.customInstructions.isNullOrBlank()) {
      appendLine("Agent Instructions: ${agent?.customInstructions}")
    }
    if (!agent?.memorySummary.isNullOrBlank()) {
      appendLine("Agent Memory: ${agent?.memorySummary}")
    }
    if (project != null) {
      appendLine("\n--- ACTIVE PROJECT CONTEXT: ${project.name} ---")
      if (project.description.isNotBlank()) appendLine("Project Description: ${project.description}")
      if (project.customInstructions.isNotBlank()) appendLine("Project Instructions: ${project.customInstructions}")
      if (project.memorySummary.isNotBlank()) appendLine("Project Memory: ${project.memorySummary}")
      if (project.knowledgeNotes.isNotBlank()) appendLine("Knowledge Base:\n${project.knowledgeNotes.take(4000)}")
      if (project.tasks.isNotEmpty()) appendLine("Project Tasks: ${project.tasks.joinToString("; ")}")
    }
    if (activeSkills.isNotEmpty()) {
      appendLine("\n--- ACTIVE SKILLS ---")
      activeSkills.forEach { skill ->
        appendLine("Skill [${skill.name}]: ${skill.instructions}")
        if (skill.workflowSteps.isNotBlank()) appendLine("Workflow: ${skill.workflowSteps}")
      }
    }
    if (thinkHarder) {
      appendLine("\n[THINK HARDER MODE ACTIVE]: Perform rigorous step-by-step verification, consider edge cases, and present a deeply reasoned solution.")
    }
    appendLine("\nWhen producing a complete HTML/React/SVG/Markdown/Code deliverable, wrap it in a fenced code block (e.g., ```html ... ``` or ```jsx ... ``` or ```svg ... ```) so Cosmic AI can render it live in the Artifact Workspace.")
  }

  fun exportSkillJson(skill: SkillDefinition): String = JSONObject().apply {
    put("name", skill.name)
    put("description", skill.description)
    put("instructions", skill.instructions)
    put("workflowSteps", skill.workflowSteps)
    put("toolDefinitions", skill.toolDefinitions)
    put("referenceNotes", skill.referenceNotes)
    put("enabled", skill.enabled)
  }.toString(2)

  fun importSkillJson(json: String): SkillDefinition {
    val obj = JSONObject(json)
    return SkillDefinition(
      name = obj.optString("name", "Imported Skill"),
      description = obj.optString("description", ""),
      instructions = obj.optString("instructions", ""),
      workflowSteps = obj.optString("workflowSteps", ""),
      toolDefinitions = obj.optString("toolDefinitions", ""),
      referenceNotes = obj.optString("referenceNotes", ""),
      enabled = obj.optBoolean("enabled", true),
      builtIn = false,
    )
  }

  fun exportAgentsJson(agents: List<AgentProfile>): String {
    val arr = JSONArray()
    agents.forEach { a ->
      arr.put(
        JSONObject().apply {
          put("name", a.name)
          put("avatarKey", a.avatarKey)
          put("providerType", a.providerType)
          put("modelId", a.modelId)
          put("personality", a.personality)
          put("customInstructions", a.customInstructions)
          put("wakeWord", a.wakeWord)
          put("memorySummary", a.memorySummary)
          put("voiceName", a.voiceName)
          put("voiceLanguage", a.voiceLanguage)
          put("voiceSpeed", a.voiceSpeed)
          put("voicePitch", a.voicePitch)
          put("voiceStyle", a.voiceStyle)
          put("skillIds", JSONArray(a.skillIds))
          put("enabledTools", JSONArray(a.enabledTools))
        },
      )
    }
    return arr.toString(2)
  }

  fun importAgentsJson(json: String, fallbackProviderId: String): List<AgentProfile> {
    val arr = JSONArray(json)
    return (0 until arr.length()).map { idx ->
      val o = arr.getJSONObject(idx)
      val skills = o.optJSONArray("skillIds")?.let { s -> (0 until s.length()).map { s.getString(it) } } ?: emptyList()
      val tools = o.optJSONArray("enabledTools")?.let { t -> (0 until t.length()).map { t.getString(it) } } ?: emptyList()
      AgentProfile(
        name = o.optString("name", "Imported Agent"),
        avatarKey = o.optString("avatarKey", "orb_cyan"),
        providerConfigId = fallbackProviderId,
        providerType = o.optString("providerType", "COSMIC_CLOUD"),
        modelId = o.optString("modelId", "gemini-4-hydrogen"),
        personality = o.optString("personality", ""),
        customInstructions = o.optString("customInstructions", ""),
        wakeWord = o.optString("wakeWord", ""),
        memorySummary = o.optString("memorySummary", ""),
        voiceName = o.optString("voiceName", "System Default"),
        voiceLanguage = o.optString("voiceLanguage", "en-US"),
        voiceSpeed = o.optDouble("voiceSpeed", 1.0),
        voicePitch = o.optDouble("voicePitch", 1.0),
        voiceStyle = o.optString("voiceStyle", "Balanced"),
        skillIds = skills,
        enabledTools = tools,
      )
    }
  }
}
