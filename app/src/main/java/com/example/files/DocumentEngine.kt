package com.example.files

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.model.GeneratedFileRecord
import java.io.File

enum class ExportFileFormat(val extension: String, val mimeType: String, val label: String) {
  MARKDOWN("md", "text/markdown", "Markdown (.md)"),
  TEXT("txt", "text/plain", "Plain Text (.txt)"),
  CSV("csv", "text/csv", "CSV Table (.csv)"),
  HTML("html", "text/html", "Web Report (.html)"),
}

class DocumentEngine(context: Context) {
  private val exportDir = File(context.applicationContext.filesDir, "exports").apply { mkdirs() }

  fun listSavedFiles(): List<GeneratedFileRecord> =
    exportDir.listFiles()
      ?.sortedByDescending { it.lastModified() }
      ?.map { f ->
        GeneratedFileRecord(
          id = f.name,
          fileName = f.name,
          formatLabel = f.extension.uppercase(),
          localPath = f.absolutePath,
          createdAtMs = f.lastModified(),
          sizeBytes = f.length(),
        )
      }
      ?: emptyList()

  fun saveExport(title: String, body: String, format: ExportFileFormat): GeneratedFileRecord {
    val safeName = title.lowercase()
      .replace(Regex("[^a-z0-9]+"), "_")
      .trim('_')
      .ifBlank { "cosmic_note" }
    val file = File(exportDir, "${safeName}_${System.currentTimeMillis() % 100000}.${format.extension}")
    val finalContent = when (format) {
      ExportFileFormat.HTML -> "<!DOCTYPE html><html><head><meta charset='utf-8'><title>$title</title></head><body><pre>${body.replace("<", "&lt;")}</pre></body></html>"
      ExportFileFormat.CSV -> if (body.contains(",")) body else "title,content\n\"${title.replace("\"", "\"\"")}\",\"${body.replace("\"", "\"\"")}\""
      else -> body
    }
    file.writeText(finalContent)
    return GeneratedFileRecord(
      id = file.name,
      fileName = file.name,
      formatLabel = format.label,
      localPath = file.absolutePath,
      createdAtMs = file.lastModified(),
      sizeBytes = file.length(),
    )
  }

  fun deleteExport(localPath: String) {
    runCatching { File(localPath).delete() }
  }

  fun shareExport(context: Context, record: GeneratedFileRecord) {
    val file = File(record.localPath)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "text/*"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(Intent.createChooser(intent, "Share ${record.fileName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}
