package com.example.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.data.model.AgentProfile
import com.example.data.model.GeneratedFileRecord
import com.example.data.model.ProviderConfig
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ExportFileFormat(val extension: String, val mimeType: String, val label: String) {
  MARKDOWN("md", "text/markdown", "Markdown (.md)"),
  TEXT("txt", "text/plain", "Plain Text (.txt)"),
  CSV("csv", "text/csv", "CSV Table (.csv)"),
  HTML("html", "text/html", "Web Page (.html)"),
  JSON("json", "application/json", "JSON Data (.json)"),
  PYTHON("py", "text/x-python", "Python Script (.py)"),
  KOTLIN("kt", "text/x-kotlin", "Kotlin Source (.kt)"),
  JAVASCRIPT("js", "application/javascript", "JavaScript (.js)"),
  PDF("pdf", "application/pdf", "PDF Document (.pdf)"),
  MP4("mp4", "video/mp4", "AI Video (.mp4)"),
  ZIP("zip", "application/zip", "Android Project (.zip)"),
  APK("apk", "application/vnd.android.package-archive", "Android App (.apk)");

  companion object {
    fun fromExtension(ext: String): ExportFileFormat =
      entries.firstOrNull { it.extension.equals(ext, ignoreCase = true) } ?: TEXT
  }
}

class DocumentEngine(private val context: Context) {
  private val appContext = context.applicationContext
  val exportDir: File = File(appContext.filesDir, "exports").apply { mkdirs() }

  fun listSavedFiles(): List<GeneratedFileRecord> =
    exportDir.listFiles()
      ?.filter { it.isFile }
      ?.sortedByDescending { it.lastModified() }
      ?.map { f ->
        val fmt = ExportFileFormat.fromExtension(f.extension)
        GeneratedFileRecord(
          id = f.name,
          fileName = f.name,
          formatLabel = fmt.label,
          localPath = f.absolutePath,
          createdAtMs = f.lastModified(),
          sizeBytes = f.length(),
        )
      }
      ?: emptyList()

  suspend fun generateAndSaveAgentFile(
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    spec: FileCreationSpec,
    hasApiKey: Boolean,
    conversationContext: String = "",
  ): GeneratedFileRecord = withContext(Dispatchers.IO) {
    val isOnlineAndReady = hasApiKey && OfflineAssistantEngine.isOnlineActive(appContext)
    val rawContent = if (isOnlineAndReady) {
      val sysPrompt = buildFileSystemPrompt(agent, spec.format)
      val userPrompt = buildString {
        append("User request: ${spec.topicPrompt}\n")
        append("Target filename: ${spec.explicitFileName ?: "${spec.title}.${spec.format.extension}"}\n")
        if (conversationContext.isNotBlank()) {
          append("\nContext from conversation:\n${conversationContext.take(1800)}")
        }
      }
      aiClient.completeOnce(
        provider = provider,
        systemPrompt = sysPrompt,
        userPrompt = userPrompt,
      ).getOrElse {
        OfflineAssistantEngine.generateOfflineFileContent(spec, agent, appContext)
      }
    } else {
      OfflineAssistantEngine.generateOfflineFileContent(spec, agent, appContext)
    }

    val sanitized = sanitizeContentForFormat(rawContent, spec.format, spec.title)
    saveExport(
      title = spec.title,
      body = sanitized,
      format = spec.format,
      explicitFileName = spec.explicitFileName,
      authorLabel = "${agent.name} (${provider.selectedModel.ifBlank { agent.modelId }})",
    )
  }

  fun saveExport(
    title: String,
    body: String,
    format: ExportFileFormat,
    explicitFileName: String? = null,
    authorLabel: String = "LEGEND",
  ): GeneratedFileRecord {
    val base = (explicitFileName?.substringBeforeLast('.') ?: title)
      .lowercase(Locale.ROOT)
      .replace(Regex("[^a-z0-9]+"), "_")
      .trim('_')
      .ifBlank { "legend_file" }
    val targetName = "${base}_${System.currentTimeMillis() % 100000}.${format.extension}"
    val file = File(exportDir, targetName)

    when (format) {
      ExportFileFormat.PDF -> writePdfFile(file, title.ifBlank { base }, body, authorLabel)
      ExportFileFormat.HTML -> {
        val html = if (body.trimStart().startsWith("<!DOCTYPE", ignoreCase = true) ||
          body.trimStart().startsWith("<html", ignoreCase = true)
        ) {
          body
        } else {
          """
          <!DOCTYPE html>
          <html lang="en">
          <head>
            <meta charset="utf-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1" />
            <title>${escapeHtml(title)}</title>
            <style>
              body { font-family: system-ui, sans-serif; background:#0b1120; color:#e2e8f0; margin:24px; line-height:1.6; }
              .card { background:#111827; border:1px solid #334155; border-radius:16px; padding:24px; max-width:860px; margin:auto; }
              h1 { color:#38bdf8; margin-top:0; }
              pre { white-space:pre-wrap; font-family:inherit; }
            </style>
          </head>
          <body>
            <div class="card">
              <h1>${escapeHtml(title.replace('_', ' '))}</h1>
              <pre>${escapeHtml(body)}</pre>
            </div>
          </body>
          </html>
          """.trimIndent()
        }
        file.writeText(html)
      }
      ExportFileFormat.CSV -> {
        val csvBody = if (body.contains(",")) body
        else "title,content\n\"${title.replace("\"", "\"\"")}\",\"${body.replace("\"", "\"\"")}\""
        file.writeText(csvBody)
      }
      ExportFileFormat.MP4 -> {
        // Video files are written directly by VideoGenerationEngine; fallback copy if body is raw path
      }
      else -> file.writeText(body)
    }

    if (format != ExportFileFormat.MP4) {
      publishCopyToDownloadsBestEffort(file, format.mimeType)
    }

    return GeneratedFileRecord(
      id = file.name,
      fileName = file.name,
      formatLabel = format.label,
      localPath = file.absolutePath,
      createdAtMs = file.lastModified(),
      sizeBytes = file.length(),
    )
  }

  fun registerBinaryExport(
    file: File,
    format: ExportFileFormat,
  ): GeneratedFileRecord {
    if (file.exists()) {
      publishCopyToDownloadsBestEffort(file, format.mimeType)
    }
    return GeneratedFileRecord(
      id = file.name,
      fileName = file.name,
      formatLabel = format.label,
      localPath = file.absolutePath,
      createdAtMs = file.lastModified(),
      sizeBytes = file.length(),
    )
  }

  private fun writePdfFile(file: File, title: String, body: String, authorLabel: String) {
    val wrappedLines = wrapTextToLines(body, Paint(), 510f)
    val builtWithAndroidPdf = runCatching {
      val pdf = PdfDocument()
      try {
        val pageWidth = 595
        val pageHeight = 842
        val marginX = 42f
        val maxLineWidth = pageWidth - marginX * 2

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#0284C7")
          textSize = 18f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#64748B")
          textSize = 9.5f
        }
        val dividerPaint = Paint().apply {
          color = Color.parseColor("#CBD5E1")
          strokeWidth = 1f
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#0F172A")
          textSize = 11.5f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val androidLines = wrapTextToLines(body, bodyPaint, maxLineWidth)
        val linesPerPage = 39
        val totalPages = ((androidLines.size + linesPerPage - 1) / linesPerPage).coerceAtLeast(1)
        val dateStamp = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())

        for (pageIdx in 0 until totalPages) {
          val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIdx + 1).create()
          val page = pdf.startPage(pageInfo)
          val canvas = page.canvas

          var y = 48f
          if (pageIdx == 0) {
            canvas.drawText(title.replace('_', ' ').take(44), marginX, y, titlePaint)
            y += 18f
            canvas.drawText("Generated by $authorLabel • $dateStamp", marginX, y, metaPaint)
            y += 12f
            canvas.drawLine(marginX, y, pageWidth - marginX, y, dividerPaint)
            y += 22f
          } else {
            canvas.drawText("${title.replace('_', ' ').take(40)} (cont.)", marginX, y, metaPaint)
            y += 22f
          }

          val start = pageIdx * linesPerPage
          val end = ((pageIdx + 1) * linesPerPage).coerceAtMost(androidLines.size)
          for (i in start until end) {
            canvas.drawText(androidLines[i], marginX, y, bodyPaint)
            y += 17f
          }

          canvas.drawText("Page ${pageIdx + 1} of $totalPages • LEGEND", marginX, pageHeight - 28f, metaPaint)
          pdf.finishPage(page)
        }

        FileOutputStream(file).use { out -> pdf.writeTo(out) }
      } finally {
        runCatching { pdf.close() }
      }
      file.exists() && file.length() > 0L
    }.getOrDefault(false)

    if (!builtWithAndroidPdf) {
      writeMinimalValidPdf(file, title, wrappedLines, authorLabel)
    }
  }

  private fun writeMinimalValidPdf(file: File, title: String, lines: List<String>, authorLabel: String) {
    fun escapePdfText(s: String): String =
      s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

    val contentStream = buildString {
      appendLine("BT")
      appendLine("/F1 16 Tf")
      appendLine("42 790 Td")
      appendLine("(${escapePdfText(title.replace('_', ' ').take(55))}) Tj")
      appendLine("/F1 10 Tf")
      appendLine("0 -20 Td")
      appendLine("(${escapePdfText("Generated by $authorLabel")}) Tj")
      appendLine("/F1 11 Tf")
      appendLine("0 -12 Td")
      lines.take(40).forEach { line ->
        appendLine("0 -16 Td")
        appendLine("(${escapePdfText(line.take(86))}) Tj")
      }
      appendLine("ET")
    }

    val objs = listOf(
      "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
      "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
      "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
      "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
      "5 0 obj\n<< /Length ${contentStream.toByteArray().size} >>\nstream\n${contentStream}endstream\nendobj\n",
    )

    val out = StringBuilder("%PDF-1.4\n")
    val offsets = mutableListOf(0)
    objs.forEach { obj ->
      offsets.add(out.toString().toByteArray().size)
      out.append(obj)
    }
    val xrefPos = out.toString().toByteArray().size
    out.append("xref\n0 ${objs.size + 1}\n0000000000 65535 f \n")
    for (i in 1..objs.size) {
      out.append(String.format(Locale.US, "%010d 00000 n \n", offsets[i]))
    }
    out.append("trailer\n<< /Size ${objs.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
    file.writeText(out.toString())
  }

  private fun wrapTextToLines(text: String, paint: Paint, maxWidth: Float): List<String> {
    val result = mutableListOf<String>()
    val cleanLines = text.replace("\r\n", "\n").split('\n')
    for (rawLine in cleanLines) {
      if (rawLine.isBlank()) {
        result.add("")
        continue
      }
      val words = rawLine.split(' ')
      var current = StringBuilder()
      for (word in words) {
        val candidate = if (current.isEmpty()) word else "$current $word"
        val measured = runCatching { paint.measureText(candidate) }.getOrDefault(candidate.length * 6.5f)
        if (measured <= maxWidth || current.isEmpty()) {
          current = StringBuilder(candidate)
        } else {
          result.add(current.toString())
          current = StringBuilder(word)
        }
      }
      if (current.isNotEmpty()) result.add(current.toString())
    }
    return result.ifEmpty { listOf("Empty document.") }
  }

  private fun publishCopyToDownloadsBestEffort(file: File, mimeType: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !file.exists()) return
    runCatching {
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LEGEND")
      }
      val resolver = appContext.contentResolver
      val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
      resolver.openOutputStream(uri)?.use { out ->
        file.inputStream().use { input -> input.copyTo(out) }
      }
    }
  }

  fun deleteExport(localPath: String) {
    runCatching { File(localPath).delete() }
  }

  fun openExportExternal(context: Context, record: GeneratedFileRecord): Boolean {
    val file = File(record.localPath)
    if (!file.exists()) return false
    return runCatching {
      val ext = file.extension
      val fmt = ExportFileFormat.fromExtension(ext)
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, fmt.mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(Intent.createChooser(intent, "Open ${record.fileName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      true
    }.getOrDefault(false)
  }

  fun shareExport(context: Context, record: GeneratedFileRecord) {
    val file = File(record.localPath)
    if (!file.exists()) return
    val fmt = ExportFileFormat.fromExtension(file.extension)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = fmt.mimeType
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(Intent.createChooser(intent, "Share ${record.fileName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  private fun buildFileSystemPrompt(agent: AgentProfile, format: ExportFileFormat): String {
    val fmtGuide = when (format) {
      ExportFileFormat.PYTHON -> "Output ONLY clean, runnable Python source code without surrounding markdown code fences or prose."
      ExportFileFormat.KOTLIN -> "Output ONLY clean, idiomatic Kotlin source code without surrounding markdown code fences or prose."
      ExportFileFormat.JAVASCRIPT -> "Output ONLY clean JavaScript code without surrounding markdown code fences or prose."
      ExportFileFormat.JSON -> "Output ONLY valid formatted JSON without markdown code fences or prose."
      ExportFileFormat.HTML -> "Output ONLY a complete single-file HTML5 document with modern responsive CSS inside <style> and without markdown code fences."
      ExportFileFormat.CSV -> "Output ONLY valid CSV rows (first line header row, properly comma-separated) without markdown code fences."
      ExportFileFormat.PDF -> "Output well-structured, clean plain text sections with clear headings and bullet points suitable for a polished PDF document (do not use raw markdown asterisks like **)."
      ExportFileFormat.TEXT -> "Output clean, well-formatted plain text."
      ExportFileFormat.MARKDOWN -> "Output a clean, well-structured Markdown document with headings, lists, and tables where helpful."
      ExportFileFormat.MP4 -> "Output concise scene descriptions."
      ExportFileFormat.ZIP -> "Output a clean project bundle archive."
      ExportFileFormat.APK -> "Output Android APK package."
    }
    return "You are ${agent.name} generating a downloadable file for the user inside LEGEND.\n${agent.personality}\nStrict formatting rule: $fmtGuide"
  }

  private fun sanitizeContentForFormat(raw: String, format: ExportFileFormat, title: String): String {
    var trimmed = raw.trim()
    val codeFormats = setOf(
      ExportFileFormat.PYTHON,
      ExportFileFormat.KOTLIN,
      ExportFileFormat.JAVASCRIPT,
      ExportFileFormat.JSON,
      ExportFileFormat.HTML,
      ExportFileFormat.CSV,
    )
    if (format in codeFormats && trimmed.contains("```")) {
      val match = Regex("```[a-zA-Z0-9_-]*\\s*\\n([\\s\\S]*?)```").find(trimmed)
      if (match != null) {
        trimmed = match.groupValues[1].trim()
      } else {
        trimmed = trimmed.removePrefix("```").removeSuffix("```").trim()
      }
    }
    if (format == ExportFileFormat.PDF) {
      trimmed = trimmed.replace("**", "").replace("### ", "").replace("## ", "").replace("# ", "")
    }
    return trimmed.ifBlank { "Generated $title (${format.label})" }
  }

  private fun escapeHtml(raw: String): String =
    raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
