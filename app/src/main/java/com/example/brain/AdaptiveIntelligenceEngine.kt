package com.example.brain

import com.example.brain.db.AdaptiveUserProfileEntity
import com.example.brain.db.AstraBrainRepository
import com.example.data.model.AgentProfile
import com.example.data.model.ReasoningLevel
import com.example.data.model.SpecialistAgentRole
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

data class AdaptiveStrategyRecommendation(
  val profile: AdaptiveUserProfileEntity,
  val recommendedReasoning: ReasoningLevel,
  val recommendedSpecialists: List<SpecialistAgentRole>,
  val shouldRunWebResearch: Boolean,
  val workflowSuggestion: String? = null,
  val adaptivePromptBlock: String = "",
)

/**
 * System 1: Adaptive Intelligence Engine
 * Continuously adapts style, workflows, reasoning depth, and mistake-avoidance rules
 * from actual conversation outcomes, explicit user corrections, and persisted profile state.
 * Distinguishes temporary per-turn/per-chat instructions from permanent preferences.
 */
class AdaptiveIntelligenceEngine(
  private val repository: AstraBrainRepository,
) {

  suspend fun recommendStrategy(
    prompt: String,
    agent: AgentProfile,
    requestedLevel: ReasoningLevel,
    mode: BrainExecutionMode,
    coordinator: SpecialistAgentCoordinator,
  ): AdaptiveStrategyRecommendation {
    val profile = repository.getOrCreateAdaptiveProfile()
    val clean = prompt.trim()
    val lower = clean.lowercase(Locale.ROOT)

    val specialists = coordinator.selectRolesForRequest(clean, agent.resolvedRole(), mode)
    val needsResearch = agent.allowWebSearch && (
      lower.contains("latest") || lower.contains("market") || lower.contains("competitor") ||
        lower.contains("trend") || lower.contains("price") || lower.contains("news") ||
        lower.contains("research") || lower.contains("compare")
      )

    val complexMarkers = listOf(
      "architecture", "strategy", "autopilot", "debug", "refactor", "security",
      "multi-step", "business plan", "growth plan", "analytics", "full code",
    )
    val recommendedLevel = when {
      requestedLevel == ReasoningLevel.MAXIMUM || requestedLevel == ReasoningLevel.EXTRA_HIGH -> requestedLevel
      complexMarkers.any { lower.contains(it) } || clean.length > 220 -> ReasoningLevel.HIGH
      else -> requestedLevel
    }

    val tempMode = isTemporaryInstruction(lower)
    val habits = parseStringList(profile.workingHabitsJson)
    val corrections = parseStringList(profile.correctionRulesJson)
    val taskCounts = parseCountMap(profile.repeatedTaskCountsJson)
    val topCategory = classifyTaskCategory(lower)
    val countForCat = taskCounts[topCategory] ?: 0
    val workflowSuggestion = if (profile.adaptiveLearningEnabled && countForCat >= 3) {
      buildWorkflowSuggestion(topCategory, countForCat)
    } else null

    val promptBlock = buildAdaptivePromptBlock(
      profile = profile,
      tempNote = if (tempMode) clean.take(180) else profile.temporaryInstruction,
      habits = habits,
      corrections = corrections,
    )

    return AdaptiveStrategyRecommendation(
      profile = profile,
      recommendedReasoning = recommendedLevel,
      recommendedSpecialists = specialists,
      shouldRunWebResearch = needsResearch,
      workflowSuggestion = workflowSuggestion,
      adaptivePromptBlock = promptBlock,
    )
  }

  /**
   * Observes user input & updates adaptive working habits, repeated workflow counters,
   * temporary instructions, or explicit persistent preference changes — NEVER silently
   * changing core preferences unless explicitly requested persistently.
   */
  suspend fun observeUserTurn(
    userPrompt: String,
    agent: AgentProfile,
    sessionId: String = "",
  ): AdaptiveUserProfileEntity {
    val profile = repository.getOrCreateAdaptiveProfile()
    if (!profile.adaptiveLearningEnabled) return profile

    val clean = userPrompt.trim()
    val lower = clean.lowercase(Locale.ROOT)
    if (clean.isBlank()) return profile

    // 1. Check temporary instruction vs persistent preference change
    var updated = profile
    if (isTemporaryInstruction(lower)) {
      updated = updated.copy(temporaryInstruction = clean.take(240))
      repository.saveAdaptiveProfile(updated)
      return updated
    }

    // Explicit persistent preference updates only when user unambiguously uses persistent framing
    val persistentCue = listOf("always ", "hamesha ", "from now on", "save preference", "ab se ")
      .any { lower.contains(it) }

    if (persistentCue) {
      val nextLang = when {
        lower.contains("hinglish") -> "Hinglish"
        lower.contains("hindi") -> "Hindi"
        lower.contains("english") -> "English"
        else -> updated.preferredLanguage
      }
      val nextDetail = when {
        lower.contains("short") || lower.contains("concise") || lower.contains("brief") -> "Concise"
        lower.contains("detailed") || lower.contains("in-depth") || lower.contains("step by step") -> "Detailed"
        else -> updated.detailLevel
      }
      val nextTone = when {
        lower.contains("formal") || lower.contains("professional") -> "Professional & Formal"
        lower.contains("friendly") || lower.contains("casual") -> "Friendly & Conversational"
        lower.contains("direct") -> "Clear & Direct"
        else -> updated.preferredTone
      }
      updated = updated.copy(
        preferredLanguage = nextLang,
        detailLevel = nextDetail,
        preferredTone = nextTone,
      )
      repository.supersedeAndRemember(
        conflictKeyword = "preference",
        newSummary = "User persistent preference: Language=$nextLang, Tone=$nextTone, Detail=$nextDetail",
        category = "PREFERENCE",
        scope = "STYLE",
        sourceSessionId = sessionId,
        sourceAgentId = agent.id,
        sourceAgentName = agent.name,
        importance = 5,
      )
    }

    // 2. Detect explicit corrections / mistakes to avoid
    if (looksLikeCorrection(lower)) {
      val currentRules = parseStringList(updated.correctionRulesJson).toMutableList()
      val condensed = AstraSecurityGuard.redactSecrets(clean).take(180)
      if (currentRules.none { it.equals(condensed, ignoreCase = true) }) {
        currentRules.add(0, condensed)
      }
      updated = updated.copy(
        correctionRulesJson = JSONArray(currentRules.take(15)).toString(),
      )
      repository.remember(
        summary = "Correction rule: $condensed",
        category = "CORRECTION",
        scope = "CORRECTION",
        sourceSessionId = sessionId,
        sourceAgentId = agent.id,
        sourceAgentName = agent.name,
        tags = listOf("correction", "mistake_avoidance"),
        importance = 5,
      )
    }

    // 3. Track repeated workflow frequencies + habits
    val category = classifyTaskCategory(lower)
    val counts = parseCountMap(updated.repeatedTaskCountsJson).toMutableMap()
    counts[category] = (counts[category] ?: 0) + 1
    val habits = parseStringList(updated.workingHabitsJson).toMutableList()
    val inferredLangHabit = detectLanguageStyle(clean)
    if (inferredLangHabit.isNotBlank() && habits.none { it.startsWith("Language pattern:") }) {
      habits.add("Language pattern: Frequently writes in $inferredLangHabit")
    }
    if ((counts[category] ?: 0) == 3) {
      val habitEntry = "Frequent workflow: $category (${counts[category]}x)"
      if (habits.none { it.contains(category) }) habits.add(0, habitEntry)
      repository.remember(
        summary = "User repeatedly performs '$category' tasks — proactively offer structured workflows & templates.",
        category = "WORKFLOW",
        scope = "WORKFLOW",
        sourceSessionId = sessionId,
        sourceAgentId = agent.id,
        sourceAgentName = agent.name,
        tags = listOf("workflow", category),
        importance = 4,
      )
    }

    val countsJson = JSONObject().apply {
      counts.forEach { (k, v) -> put(k, v) }
    }.toString()

    updated = updated.copy(
      workingHabitsJson = JSONArray(habits.take(10)).toString(),
      repeatedTaskCountsJson = countsJson,
    )
    repository.saveAdaptiveProfile(updated)
    return updated
  }

  suspend fun recordExplicitCorrection(ruleText: String, agentName: String = "User Feedback") {
    val clean = AstraSecurityGuard.redactSecrets(ruleText.trim()).take(200)
    if (clean.isBlank()) return
    val profile = repository.getOrCreateAdaptiveProfile()
    val list = parseStringList(profile.correctionRulesJson).toMutableList()
    if (list.none { it.equals(clean, ignoreCase = true) }) {
      list.add(0, clean)
    }
    repository.saveAdaptiveProfile(
      profile.copy(correctionRulesJson = JSONArray(list.take(15)).toString()),
    )
    repository.remember(
      summary = "Avoid mistake: $clean",
      category = "CORRECTION",
      scope = "CORRECTION",
      sourceAgentName = agentName,
      tags = listOf("correction"),
      importance = 5,
    )
  }

  suspend fun updateUserPreferencesExplicitly(
    language: String? = null,
    tone: String? = null,
    detailLevel: String? = null,
    adaptiveLearningEnabled: Boolean? = null,
    memorySystemEnabled: Boolean? = null,
    crossAgentSharingEnabled: Boolean? = null,
    clearTemporaryInstruction: Boolean = false,
  ): AdaptiveUserProfileEntity {
    val cur = repository.getOrCreateAdaptiveProfile()
    val next = cur.copy(
      preferredLanguage = language ?: cur.preferredLanguage,
      preferredTone = tone ?: cur.preferredTone,
      detailLevel = detailLevel ?: cur.detailLevel,
      adaptiveLearningEnabled = adaptiveLearningEnabled ?: cur.adaptiveLearningEnabled,
      memorySystemEnabled = memorySystemEnabled ?: cur.memorySystemEnabled,
      crossAgentMemorySharingEnabled = crossAgentSharingEnabled ?: cur.crossAgentMemorySharingEnabled,
      temporaryInstruction = if (clearTemporaryInstruction) "" else cur.temporaryInstruction,
    )
    repository.saveAdaptiveProfile(next)
    return next
  }

  fun parseStringList(json: String): List<String> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotBlank() } }
  }.getOrDefault(emptyList())

  fun parseCountMap(json: String): Map<String, Int> = runCatching {
    val obj = JSONObject(json)
    buildMap {
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        put(k, obj.optInt(k, 0))
      }
    }
  }.getOrDefault(emptyMap())

  private fun buildAdaptivePromptBlock(
    profile: AdaptiveUserProfileEntity,
    tempNote: String,
    habits: List<String>,
    corrections: List<String>,
  ): String = buildString {
    appendLine("[Adaptive User Intelligence]:")
    appendLine("- Preferred Language: ${profile.preferredLanguage} • Tone: ${profile.preferredTone} • Detail Level: ${profile.detailLevel}")
    if (tempNote.isNotBlank()) {
      appendLine("- Temporary Current-Task Instruction (do NOT overwrite permanent preferences): $tempNote")
    }
    if (habits.isNotEmpty()) {
      appendLine("- Observed Habits: ${habits.take(3).joinToString(" | ")}")
    }
    if (corrections.isNotEmpty()) {
      appendLine("- Corrections / Mistakes to Strictly Avoid:")
      corrections.take(4).forEach { c -> appendLine("  * $c") }
    }
  }.trim()

  private fun isTemporaryInstruction(lower: String): Boolean {
    val cues = listOf(
      "for this chat only", "only for this", "just this once", "temporarily",
      "sirf is chat", "abhi ke liye bas", "sirf is baar", "temp instruction",
    )
    return cues.any { lower.contains(it) }
  }

  private fun looksLikeCorrection(lower: String): Boolean {
    val cues = listOf(
      "that was wrong", "wrong answer", "galat hai", "galat bataya", "don't do that",
      "mat karo", "stop doing", "correction:", "instead of", "you forgot", "fix this mistake",
    )
    return cues.any { lower.contains(it) }
  }

  private fun classifyTaskCategory(lower: String): String = when {
    listOf("instagram", "youtube", "tiktok", "linkedin", "caption", "hashtag", "reel", "social", "growth", "calendar")
      .any { lower.contains(it) } -> "social_growth"
    listOf("business", "revenue", "expense", "profit", "competitor", "marketing plan", "startup", "sales")
      .any { lower.contains(it) } -> "business_autopilot"
    listOf("kotlin", "compose", "android", "html", "python", "bug", "error", "code", "gradle", "build")
      .any { lower.contains(it) } -> "software_development"
    listOf("search", "latest", "news", "weather", "compare", "research")
      .any { lower.contains(it) } -> "web_research"
    listOf("pdf", "csv", "file", "export", "report", "video", "mp4")
      .any { lower.contains(it) } -> "document_media_export"
    else -> "general_assistant"
  }

  private fun detectLanguageStyle(text: String): String {
    if (text.any { it in '\u0900'..'\u097F' }) return "Hindi"
    val hinglishHints = listOf("karo", "batao", "hai", "kya", "nahi", "chahiye", "kaise", "isko", "mera", "bhai")
    val lower = text.lowercase(Locale.ROOT)
    return if (hinglishHints.count { Regex("\\b$it\\b").containsMatchIn(lower) } >= 2) "Hinglish" else "English"
  }

  private fun buildWorkflowSuggestion(category: String, count: Int): String = when (category) {
    "social_growth" -> "Detected repeated Social Growth requests (${count}x). Open LEGEND Hub -> Social Growth to manage content calendars & trends in one place."
    "business_autopilot" -> "Detected repeated Business planning tasks (${count}x). Use LEGEND Hub -> Business Autopilot to track real revenue/expenses & plans."
    "software_development" -> "Detected frequent Coding workflows (${count}x). Use Project Workspaces or Memory Center to keep your tech stack strictly isolated per project."
    "document_media_export" -> "Detected repeated File/Report exports (${count}x). Visit Files Vault to generate PDF, CSV, HTML, or MP4 deliverables directly."
    else -> "Detected repeated '$category' workflow (${count}x). Saved pattern to Adaptive Intelligence."
  }
}
