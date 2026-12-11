package com.example.brain

import com.example.data.model.ReasoningLevel
import com.example.data.model.SpecialistAgentRole
import java.util.Locale

class SpecialistAgentCoordinator {

  fun selectRolesForRequest(
    prompt: String,
    primaryRole: SpecialistAgentRole,
    mode: BrainExecutionMode,
  ): List<SpecialistAgentRole> {
    val lower = prompt.lowercase(Locale.ROOT)
    val selected = linkedSetOf(primaryRole)

    when (mode) {
      BrainExecutionMode.SOCIAL_COMMAND -> {
        selected.clear()
        selected.add(SpecialistAgentRole.SOCIAL_MEDIA)
        selected.add(SpecialistAgentRole.CONTENT_CREATION)
      }
      BrainExecutionMode.APP_BUILDER -> {
        selected.add(SpecialistAgentRole.CODING)
        selected.add(SpecialistAgentRole.PLANNING)
      }
      BrainExecutionMode.MULTIMODAL -> {
        selected.add(SpecialistAgentRole.DATA_ANALYSIS)
        selected.add(SpecialistAgentRole.FILE_MANAGEMENT)
      }
      else -> {
        if (listOf("code", "kotlin", "python", "html", "sql", "bug", "error", "app").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.CODING)
        }
        if (listOf("search", "latest", "research", "news", "compare", "who is", "what is").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.RESEARCH)
        }
        if (listOf("http://", "https://", "website", "browse", "link").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.BROWSER)
        }
        if (listOf("csv", "data", "chart", "metrics", "analyze", "table").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.DATA_ANALYSIS)
        }
        if (listOf("business", "startup", "revenue", "pricing", "marketing").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.BUSINESS)
        }
        if (listOf("pdf", "docx", "xlsx", "pptx", "file", "export", "folder").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.FILE_MANAGEMENT)
        }
        if (listOf("post", "caption", "blog", "email", "story", "poem", "write").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.CONTENT_CREATION)
        }
        if (listOf("plan", "roadmap", "steps", "architecture", "workflow").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.PLANNING)
        }
        if (listOf("security", "token", "password", "audit", "safe").any { lower.contains(it) }) {
          selected.add(SpecialistAgentRole.SECURITY)
        }
      }
    }

    return selected.take(4)
  }

  fun buildCoordinationDirective(
    roles: List<SpecialistAgentRole>,
    reasoningLevel: ReasoningLevel,
  ): String {
    val rolesSummary = roles.joinToString("; ") { "${it.title}: ${it.mission}" }
    return "Active Specialist Ensemble (${roles.size}): $rolesSummary. Reasoning Depth: ${reasoningLevel.label}."
  }
}
