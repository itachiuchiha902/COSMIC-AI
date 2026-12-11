package com.example.data.model

import java.util.UUID

enum class ReasoningLevel(
  val label: String,
  val summary: String,
  val verificationPasses: Int,
  val maxPlanSteps: Int,
  val anthropicThinkingBudget: Int,
  val openaiEffort: String,
) {
  LOW(
    label = "Low (Fast)",
    summary = "Fast single-pass reasoning with direct response.",
    verificationPasses = 1,
    maxPlanSteps = 3,
    anthropicThinkingBudget = 1024,
    openaiEffort = "low",
  ),
  MEDIUM(
    label = "Medium (Balanced)",
    summary = "Balanced depth with standard verification checks.",
    verificationPasses = 1,
    maxPlanSteps = 5,
    anthropicThinkingBudget = 2048,
    openaiEffort = "medium",
  ),
  HIGH(
    label = "High (Deep)",
    summary = "Deep multi-step reasoning, constraint analysis, and dual-pass verification.",
    verificationPasses = 2,
    maxPlanSteps = 8,
    anthropicThinkingBudget = 4096,
    openaiEffort = "high",
  ),
  EXTRA_HIGH(
    label = "Extra High (Advanced)",
    summary = "Comprehensive exploration, edge-case hardening, and rigorous planning.",
    verificationPasses = 2,
    maxPlanSteps = 12,
    anthropicThinkingBudget = 8192,
    openaiEffort = "high",
  ),
  MAXIMUM(
    label = "Maximum (Autonomous)",
    summary = "Exhaustive cognitive planning, multi-agent synthesis, self-correction, and 3-pass verification.",
    verificationPasses = 3,
    maxPlanSteps = 16,
    anthropicThinkingBudget = 12288,
    openaiEffort = "high",
  );

  companion object {
    fun safeValueOf(raw: String): ReasoningLevel =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: HIGH
  }
}

enum class SpecialistAgentRole(
  val title: String,
  val mission: String,
  val allowedToolCategories: Set<ToolCategory>,
  val allowPhoneControl: Boolean,
  val allowSocialAccounts: Boolean,
) {
  MAIN_INTELLIGENCE(
    title = "Main Intelligence",
    mission = "Orchestrate general conversations, intent understanding, and general task routing.",
    allowedToolCategories = setOf(ToolCategory.PRODUCTIVITY, ToolCategory.BROWSER, ToolCategory.FILES),
    allowPhoneControl = false,
    allowSocialAccounts = true,
  ),
  RESEARCH(
    title = "Research Agent",
    mission = "Perform deep web retrieval, factual verification, and synthesized summaries.",
    allowedToolCategories = setOf(ToolCategory.BROWSER, ToolCategory.PRODUCTIVITY),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  CODING(
    title = "Coding Agent",
    mission = "Develop Android apps, write clean Kotlin/Compose code, debug errors, and execute sandbox commands.",
    allowedToolCategories = setOf(ToolCategory.CODING, ToolCategory.FILES),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  PHONE_CONTROL(
    title = "Phone Control Agent",
    mission = "Execute on-device Android navigation, UI taps, scrolls, and application control.",
    allowedToolCategories = setOf(ToolCategory.PHONE, ToolCategory.PRODUCTIVITY),
    allowPhoneControl = true,
    allowSocialAccounts = false,
  ),
  BROWSER(
    title = "Browser Agent",
    mission = "Navigate external URLs, fetch web page content, and inspect web apps.",
    allowedToolCategories = setOf(ToolCategory.BROWSER),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  SOCIAL_MEDIA(
    title = "Social Media Manager",
    mission = "Manage authorized platform accounts, publish posts, reply to webhooks, and inspect analytics.",
    allowedToolCategories = setOf(ToolCategory.SOCIAL_MEDIA, ToolCategory.PRODUCTIVITY),
    allowPhoneControl = false,
    allowSocialAccounts = true,
  ),
  CONTENT_CREATION(
    title = "Content Creator",
    mission = "Draft engaging blogs, captions, hashtags, video scripts, and marketing copy.",
    allowedToolCategories = setOf(ToolCategory.CONTENT, ToolCategory.FILES),
    allowPhoneControl = false,
    allowSocialAccounts = true,
  ),
  BUSINESS(
    title = "Business Strategist",
    mission = "Analyze business metrics, revenue projections, marketing strategies, and pricing.",
    allowedToolCategories = setOf(ToolCategory.BUSINESS, ToolCategory.PRODUCTIVITY),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  FILE_MANAGEMENT(
    title = "File Management Agent",
    mission = "Organize, export, convert, and manage local files, PDFs, DOCX, XLSX, and PPTX archives.",
    allowedToolCategories = setOf(ToolCategory.FILES),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  DATA_ANALYSIS(
    title = "Data Analyst",
    mission = "Inspect structured datasets, CSV sheets, tables, and telemetry metrics.",
    allowedToolCategories = setOf(ToolCategory.DATA_ANALYSIS, ToolCategory.FILES),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  PERSONAL_ASSISTANT(
    title = "Personal Assistant",
    mission = "Manage calendar events, alarms, reminders, notes, and drafts.",
    allowedToolCategories = setOf(ToolCategory.PRODUCTIVITY),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  SECURITY(
    title = "Security & Guard",
    mission = "Screen for prompt injections, audit vault credentials, and enforce safety policies.",
    allowedToolCategories = setOf(ToolCategory.SECURITY, ToolCategory.PRODUCTIVITY),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  PLANNING(
    title = "Planning & Strategy Agent",
    mission = "Decompose complex multi-step goals into robust execution plans and checkpoints.",
    allowedToolCategories = setOf(ToolCategory.PLANNING, ToolCategory.PRODUCTIVITY, ToolCategory.FILES),
    allowPhoneControl = false,
    allowSocialAccounts = false,
  ),
  ;

  companion object {
    fun safeValueOf(raw: String): SpecialistAgentRole =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: MAIN_INTELLIGENCE
  }
}

enum class ToolCategory(val label: String) {
  PRODUCTIVITY("Productivity & Assistant"),
  BROWSER("Web & Research"),
  CODING("Coding & Sandbox"),
  PHONE("Phone & Device Control"),
  SOCIAL_MEDIA("Social Accounts & Webhooks"),
  CONTENT("Content Creation"),
  BUSINESS("Business Strategy"),
  FILES("Files & Documents"),
  DATA_ANALYSIS("Data & Spreadsheets"),
  SECURITY("Security & Guard"),
  PLANNING("Autonomous Planning"),
  ;

  companion object {
    fun safeValueOf(raw: String): ToolCategory =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: PRODUCTIVITY
  }
}
