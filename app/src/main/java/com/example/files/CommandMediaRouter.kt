package com.example.files

import java.util.Locale

data class FileCreationSpec(
  val title: String,
  val format: ExportFileFormat,
  val explicitFileName: String? = null,
  val topicPrompt: String,
)

data class VideoGenerationSpec(
  val topic: String,
  val durationSeconds: Int = 8,
  val landscape: Boolean = false,
)

data class AppBuildSpec(
  val instruction: String,
  val targetTypeName: String,
)

object CommandMediaRouter {

  private val creationVerbs = listOf(
    "create ", "make ", "generate ", "build ", "save ", "export ", "prepare ", "draft ", "write ",
    "banao", "banado", "bana do", "taiyar karo", "generate karo", "create karo", "save karo",
    "likh do", "likho", "बनाओ", "बना दो", "तैयार करो", "जनरेट", "क्रिएट", "सेव",
  )

  private val videoPhrases = listOf(
    "generate video", "generate a video", "create video", "create a video",
    "make video", "make a video", "render video", "render a video",
    "produce a video", "build a video", "make an ai video", "generate an ai video",
    "video generate", "video create", "video banao", "video banado", "video bana do",
    "video taiyar", "ek video banao", "ek video generate",
    "वीडियो बनाओ", "वीडियो बना दो", "वीडियो जनरेट", "वीडियो क्रिएट",
  )

  private val videoExcludePhrases = listOf(
    "open youtube", "search youtube", "youtube video", "play video", "play next video",
    "next video", "pause video", "stop video", "watch video", "what is a video",
  )

  fun detectAppBuildCommand(prompt: String): AppBuildSpec? {
    val clean = prompt.trim()
    val lower = clean.lowercase(Locale.ROOT)
    if (lower.isBlank()) return null
    if (lower.startsWith("open ") || lower.startsWith("close ") || lower.startsWith("what is ") || lower.startsWith("explain ")) {
      return null
    }
    if (detectVideoGenerationCommand(clean) != null) return null

    val hasAppNoun = listOf(
      "app", "apk", "web app", "webapp", "website", "mini app", "dashboard app", "game app",
      "web game", "browser game", "arcade game", "mobile app", "android app", "compose app", "html5 game",
    ).any { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(lower) || lower.contains("webapp") }
    if (!hasAppNoun) return null

    val hasBuildVerb = listOf(
      "build", "create", "make", "develop", "design", "code ", "engineer", "generate",
      "banao", "banado", "bana do", "taiyar karo", "बनाओ", "बना दो",
    ).any { lower.contains(it) }
    if (!hasBuildVerb) return null

    val isWebTarget = lower.contains("web app") || lower.contains("webapp") || lower.contains("website") ||
      lower.contains("html5") || lower.contains("web game") || lower.contains("browser game")
    return AppBuildSpec(
      instruction = clean,
      targetTypeName = if (isWebTarget) "WEB_APP" else "ANDROID_APK",
    )
  }

  fun detectVideoGenerationCommand(prompt: String): VideoGenerationSpec? {
    val clean = prompt.trim()
    val lower = clean.lowercase(Locale.ROOT)
    if (lower.isBlank()) return null
    if (videoExcludePhrases.any { lower.contains(it) }) return null
    if (lower.startsWith("what is ") || lower.startsWith("explain ")) return null

    val hasExplicitPhrase = videoPhrases.any { lower.contains(it) }
    val hasMp4Intent = lower.contains(".mp4") && creationVerbs.any { lower.contains(it.trim()) }
    val hasCombo = (lower.contains("video") || lower.contains("वीडियो") || lower.contains("reel") || lower.contains("clip")) &&
      listOf("generate", "create", "make ", "render", "banao", "banado", "bana do", "बनाओ", "बना दो", "जनरेट")
        .any { lower.contains(it) } &&
      !lower.contains("open ") &&
      !lower.contains("play ") &&
      !lower.contains("check ") &&
      !lower.contains("share ")

    if (!hasExplicitPhrase && !hasMp4Intent && !hasCombo) return null

    val durationSec = Regex("(\\d{1,2})\\s*(?:sec|secs|second|seconds|s)\\b")
      .find(lower)
      ?.groupValues
      ?.getOrNull(1)
      ?.toIntOrNull()
      ?.coerceIn(5, 16)
      ?: 8

    val landscape = lower.contains("landscape") || lower.contains("16:9") || lower.contains("widescreen") || lower.contains("horizontal")

    var topic = clean
    val stripPrefixes = listOf(
      "please ", "can you ", "could you ", "hey ", "legend ", "jarvis ", "cosmic ",
      "generate a video of ", "generate a video about ", "generate a video on ", "generate a video for ",
      "generate video of ", "generate video about ", "generate video on ", "generate video ",
      "create a video of ", "create a video about ", "create a video on ", "create a video ",
      "create video of ", "create video about ", "create video on ", "create video ",
      "make a video of ", "make a video about ", "make a video on ", "make a video ",
      "make video of ", "make video ",
    )
    var changed = true
    while (changed) {
      changed = false
      for (prefix in stripPrefixes) {
        if (topic.lowercase(Locale.ROOT).startsWith(prefix)) {
          topic = topic.substring(prefix.length).trim()
          changed = true
        }
      }
    }
    topic = topic
      .replace(Regex("(?i)\\b(video generate karo|video create karo|video banao|video banado|video bana do|ek video banao|ka video banao|ki video banao|वीडियो बनाओ|वीडियो जनरेट करो)\\b"), "")
      .trim()
      .ifBlank { clean }

    return VideoGenerationSpec(
      topic = topic,
      durationSeconds = durationSec,
      landscape = landscape,
    )
  }

  fun detectFileCreationCommand(prompt: String): FileCreationSpec? {
    val clean = prompt.trim()
    val lower = clean.lowercase(Locale.ROOT)
    if (lower.isBlank()) return null

    // Ignore pure questions or app/UI navigation or video generation
    if (detectVideoGenerationCommand(clean) != null) return null
    if (lower.startsWith("what is ") || lower.startsWith("who is ") || lower.startsWith("why is ") || lower.startsWith("explain ")) {
      return null
    }
    if (lower.startsWith("open file") || lower.startsWith("delete file") || lower.startsWith("remove file")) {
      return null
    }

    val explicitFileMatch = Regex("\\b([a-zA-Z0-9_\\-]{2,36}\\.(pdf|txt|md|csv|html|json|py|kt|js))\\b", RegexOption.IGNORE_CASE)
      .find(clean)
    val hasVerb = creationVerbs.any { lower.contains(it.trim()) }
    if (!hasVerb) return null

    val detectedFormat: ExportFileFormat = when {
      explicitFileMatch != null -> extensionToFormat(explicitFileMatch.groupValues[2].lowercase(Locale.ROOT))
      lower.contains("pdf") || lower.contains("पीडीएफ") -> ExportFileFormat.PDF
      lower.contains("csv") || lower.contains("excel") || lower.contains("spreadsheet") -> ExportFileFormat.CSV
      lower.contains("html") || lower.contains("webpage") || lower.contains("web page") -> ExportFileFormat.HTML
      lower.contains("json") -> ExportFileFormat.JSON
      lower.contains("python") || lower.contains(".py") -> ExportFileFormat.PYTHON
      lower.contains("kotlin") || lower.contains(".kt") -> ExportFileFormat.KOTLIN
      lower.contains("javascript") || lower.contains(".js") -> ExportFileFormat.JAVASCRIPT
      lower.contains("markdown") || lower.contains("readme") || lower.contains(".md") -> ExportFileFormat.MARKDOWN
      lower.contains("txt") || lower.contains("text file") || lower.contains("notepad") -> ExportFileFormat.TEXT
      lower.contains("file") || lower.contains("फाइल") || lower.contains("document") || lower.contains("दस्तावेज़") -> ExportFileFormat.MARKDOWN
      else -> null
    } ?: return null

    // Guard: "write a python script to sort" -> only treat as file creation if "file" / extension / "save" / "banao" / "generate" is used, OR PDF/CSV/HTML/JSON file requested
    val explicitlyAsksFileOrFormat = explicitFileMatch != null ||
      listOf("file", "फाइल", "pdf", "पीडीएफ", "csv", "excel", "spreadsheet", "html", "json", "save ", "export ", "banao", "banado", "बनाओ")
        .any { lower.contains(it) }
    if (!explicitlyAsksFileOrFormat) return null

    val explicitName = explicitFileMatch?.groupValues?.getOrNull(1)
    val baseTitle = explicitName?.substringBeforeLast('.')
      ?: deriveTitleFromPrompt(clean, detectedFormat)

    return FileCreationSpec(
      title = baseTitle,
      format = detectedFormat,
      explicitFileName = explicitName,
      topicPrompt = clean,
    )
  }

  private fun extensionToFormat(ext: String): ExportFileFormat = when (ext) {
    "pdf" -> ExportFileFormat.PDF
    "csv" -> ExportFileFormat.CSV
    "html", "htm" -> ExportFileFormat.HTML
    "json" -> ExportFileFormat.JSON
    "py" -> ExportFileFormat.PYTHON
    "kt" -> ExportFileFormat.KOTLIN
    "js" -> ExportFileFormat.JAVASCRIPT
    "txt" -> ExportFileFormat.TEXT
    "mp4" -> ExportFileFormat.MP4
    else -> ExportFileFormat.MARKDOWN
  }

  private fun deriveTitleFromPrompt(clean: String, format: ExportFileFormat): String {
    val cleaned = clean
      .replace(Regex("(?i)\\b(please|create|make|generate|build|save|export|write|prepare|draft|file|document|pdf|csv|html|json|markdown|txt|text|python|kotlin|javascript|script|for|about|on|of|ek|banao|banado|karo|ki|ka|me|mein)\\b"), " ")
      .replace(Regex("[^a-zA-Z0-9\\s]+"), " ")
      .trim()
      .replace(Regex("\\s+"), "_")
      .lowercase(Locale.ROOT)
      .take(28)
      .trim('_')
    return cleaned.ifBlank { "cosmic_${format.extension}" }
  }
}
