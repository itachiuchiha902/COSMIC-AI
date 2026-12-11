package com.example.brain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import com.example.data.model.PendingAttachment
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MultimodalAnalysisSummary(
  val combinedContext: String,
  val attachmentCount: Int,
  val detectedKinds: List<String>,
)

class MultimodalIntelligenceEngine(context: Context) {
  private val appContext = context.applicationContext

  suspend fun analyzeAttachments(attachments: List<PendingAttachment>): MultimodalAnalysisSummary =
    withContext(Dispatchers.IO) {
      if (attachments.isEmpty()) {
        return@withContext MultimodalAnalysisSummary("", 0, emptyList())
      }

      val notes = mutableListOf<String>()
      val kinds = mutableListOf<String>()

      for (att in attachments.take(5)) {
        val mime = att.mimeType.lowercase(Locale.ROOT)
        val ext = att.displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when {
          mime.startsWith("image/") || ext in listOf("png", "jpg", "jpeg", "webp") -> {
            kinds.add("image")
            notes.add(analyzeImage(att))
          }
          mime == "application/pdf" || ext == "pdf" -> {
            kinds.add("pdf")
            notes.add(analyzePdf(att))
          }
          ext in listOf("docx", "xlsx", "pptx") -> {
            kinds.add(ext)
            notes.add(analyzeOfficeXml(att, ext))
          }
          mime.startsWith("video/") || mime.startsWith("audio/") || ext in listOf("mp4", "mov", "mkv", "mp3", "wav", "m4a") -> {
            kinds.add("media")
            notes.add(analyzeAudioVideo(att))
          }
          mime.startsWith("text/") || ext in listOf("txt", "md", "csv", "json", "kt", "py", "js", "html", "xml") -> {
            kinds.add("text")
            notes.add(analyzeTextLike(att))
          }
          else -> {
            kinds.add("binary")
            notes.add("Attached file: ${att.displayName} (${att.mimeType})")
          }
        }
      }

      MultimodalAnalysisSummary(
        combinedContext = notes.joinToString("\n\n").take(6000),
        attachmentCount = attachments.size,
        detectedKinds = kinds.distinct(),
      )
    }

  private fun openUriStream(uriStr: String): InputStream? {
    val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return null
    return runCatching { appContext.contentResolver.openInputStream(uri) }.getOrNull()
  }

  private fun analyzeImage(att: PendingAttachment): String {
    var width = 0
    var height = 0
    var avgLuma = -1
    runCatching {
      openUriStream(att.localUri)?.use { stream ->
        val bmp = BitmapFactory.decodeStream(stream)
        if (bmp != null) {
          width = bmp.width
          height = bmp.height
          avgLuma = computeAverageLuminance(bmp)
          bmp.recycle()
        }
      }
    }
    val dims = if (width > 0 && height > 0) "${width}x${height}px" else "image preview ready"
    val tone = when {
      avgLuma < 0 -> ""
      avgLuma < 75 -> " • Dark scene (luma $avgLuma/255)"
      avgLuma > 180 -> " • Bright scene (luma $avgLuma/255)"
      else -> " • Balanced lighting (luma $avgLuma/255)"
    }
    return "Image '${att.displayName}': $dims$tone (${att.mimeType})"
  }

  private fun computeAverageLuminance(bmp: Bitmap): Int {
    val stepX = (bmp.width / 16).coerceAtLeast(1)
    val stepY = (bmp.height / 16).coerceAtLeast(1)
    var sum = 0L
    var count = 0
    var y = 0
    while (y < bmp.height) {
      var x = 0
      while (x < bmp.width) {
        val px = bmp.getPixel(x, y)
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        sum += ((r * 299 + g * 587 + b * 114) / 1000)
        count++
        x += stepX
      }
      y += stepY
    }
    return if (count == 0) 128 else (sum / count).toInt()
  }

  private fun analyzePdf(att: PendingAttachment): String {
    val uri = runCatching { Uri.parse(att.localUri) }.getOrNull()
      ?: return "PDF '${att.displayName}': unable to open URI."
    return runCatching {
      appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
        PdfRenderer(pfd).use { renderer ->
          val pageCount = renderer.pageCount
          val firstSize = if (pageCount > 0) {
            renderer.openPage(0).use { p -> "${p.width}x${p.height}pt" }
          } else "0pt"
          "PDF '${att.displayName}': $pageCount page(s), first page size $firstSize."
        }
      } ?: "PDF '${att.displayName}': descriptor unavailable."
    }.getOrElse {
      "PDF '${att.displayName}': attached (${att.mimeType})."
    }
  }

  private fun analyzeOfficeXml(att: PendingAttachment, ext: String): String {
    val extracted = StringBuilder()
    runCatching {
      openUriStream(att.localUri)?.use { stream ->
        ZipInputStream(stream).use { zip ->
          var entry = zip.nextEntry
          while (entry != null) {
            val name = entry.name
            val matches = when (ext) {
              "docx" -> name == "word/document.xml"
              "xlsx" -> name == "xl/sharedStrings.xml"
              "pptx" -> name.startsWith("ppt/slides/slide") && name.endsWith(".xml")
              else -> false
            }
            if (matches) {
              val rawXml = zip.bufferedReader().readText().take(48_000)
              val stripped = rawXml.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
              if (stripped.isNotBlank()) extracted.appendLine(stripped.take(1200))
            }
            zip.closeEntry()
            entry = zip.nextEntry
          }
        }
      }
    }
    val text = extracted.toString().trim()
    return if (text.isNotBlank()) {
      "${ext.uppercase(Locale.ROOT)} '${att.displayName}' extracted text:\n${text.take(1500)}"
    } else {
      "${ext.uppercase(Locale.ROOT)} '${att.displayName}': attached ($ext archive)."
    }
  }

  private fun analyzeAudioVideo(att: PendingAttachment): String {
    val uri = runCatching { Uri.parse(att.localUri) }.getOrNull() ?: return "Media '${att.displayName}'"
    return runCatching {
      val retriever = MediaMetadataRetriever()
      try {
        retriever.setDataSource(appContext, uri)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).orEmpty()
        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).orEmpty()
        val durSec = durationMs / 1000L
        val res = if (w.isNotBlank() && h.isNotBlank()) " • ${w}x${h}" else ""
        "Media '${att.displayName}': ${durSec}s duration$res (${att.mimeType})"
      } finally {
        runCatching { retriever.release() }
      }
    }.getOrElse {
      "Media '${att.displayName}' (${att.mimeType})"
    }
  }

  private fun analyzeTextLike(att: PendingAttachment): String {
    val text = runCatching {
      openUriStream(att.localUri)?.bufferedReader()?.use { it.readText().take(2400) }
    }.getOrNull().orEmpty()
    if (text.isBlank()) return "Text file '${att.displayName}' (${att.mimeType})"
    val lines = text.lines()
    return "File '${att.displayName}' (${lines.size}+ lines preview):\n${text.take(1400)}"
  }

  fun encodeBitmapPreviewBase64(bitmap: Bitmap): String {
    val baos = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 75, baos)
    return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
  }
}
