package com.example.files

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.model.PendingAttachment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class ExportFileFormat(val ext: String, val mimeType: String, val label: String) {
  PDF("pdf", "application/pdf", "PDF Document"),
  DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word (.docx)"),
  XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel (.xlsx)"),
  PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "PowerPoint (.pptx)"),
  CSV("csv", "text/csv", "CSV Spreadsheet"),
  JSON("json", "application/json", "JSON Data"),
  TXT("txt", "text/plain", "Plain Text"),
  MD("md", "text/markdown", "Markdown"),
  HTML("html", "text/html", "HTML Page"),
  ZIP("zip", "application/zip", "ZIP Archive"),
}

data class GeneratedFileRecord(
  val file: File,
  val format: ExportFileFormat,
  val sizeBytes: Long,
  val uri: Uri,
)

object DocumentEngine {

  fun generateRealFile(
    context: Context,
    title: String,
    content: String,
    format: ExportFileFormat,
  ): GeneratedFileRecord {
    val dir = File(context.filesDir, "generated").apply { mkdirs() }
    val safeName = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "cosmic_doc" }
    val outFile = File(dir, "${safeName}_${System.currentTimeMillis()}.${format.ext}")

    when (format) {
      ExportFileFormat.PDF -> writePdf(outFile, title, content)
      ExportFileFormat.DOCX -> writeDocx(outFile, title, content)
      ExportFileFormat.XLSX -> writeXlsx(outFile, title, content)
      ExportFileFormat.PPTX -> writePptx(outFile, title, content)
      ExportFileFormat.CSV -> outFile.writeText(toCsvText(content))
      ExportFileFormat.JSON -> outFile.writeText(
        org.json.JSONObject().put("title", title).put("content", content).toString(2),
      )
      ExportFileFormat.TXT -> outFile.writeText("$title\n\n$content")
      ExportFileFormat.MD -> outFile.writeText("# $title\n\n$content")
      ExportFileFormat.HTML -> outFile.writeText(wrapHtml(title, content))
      ExportFileFormat.ZIP -> writeZipBundle(outFile, safeName, title, content)
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    return GeneratedFileRecord(outFile, format, outFile.length(), uri)
  }

  fun shareFile(context: Context, record: GeneratedFileRecord) {
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = record.format.mimeType
      putExtra(Intent.EXTRA_STREAM, record.uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share ${record.file.name}"))
  }

  fun readAttachmentFromUri(context: Context, uri: Uri): PendingAttachment? {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri) ?: "application/octet-stream"
    var name = "attachment"
    var size = 0L
    resolver.query(uri, null, null, null, null)?.use { cursor ->
      val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
      val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
      if (cursor.moveToFirst()) {
        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
      }
    }

    if (mime.startsWith("image/")) {
      val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
      if (bytes.size > 19 * 1024 * 1024) return null
      val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
      return PendingAttachment(
        id = UUID.randomUUID().toString(),
        label = name,
        mimeType = mime,
        bitmap = bmp,
        byteSize = bytes.size.toLong(),
      )
    }

    val extracted = extractTextFromDocument(context, uri, name, mime)
    return PendingAttachment(
      id = UUID.randomUUID().toString(),
      label = name,
      mimeType = mime,
      textContent = extracted,
      byteSize = size,
    )
  }

  private fun extractTextFromDocument(context: Context, uri: Uri, name: String, mime: String): String {
    val lower = name.lowercase()
    return try {
      context.contentResolver.openInputStream(uri)?.use { input ->
        when {
          lower.endsWith(".docx") || lower.endsWith(".xlsx") || lower.endsWith(".pptx") -> {
            val sb = StringBuilder()
            ZipInputStream(input).use { zis ->
              var entry = zis.nextEntry
              while (entry != null) {
                if (entry.name.endsWith(".xml") &&
                  (entry.name.contains("document") || entry.name.contains("slide") || entry.name.contains("sheet") || entry.name.contains("sharedStrings"))
                ) {
                  val raw = zis.readBytes().toString(Charsets.UTF_8)
                  val stripped = raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                  if (stripped.isNotBlank()) sb.appendLine(stripped)
                }
                entry = zis.nextEntry
              }
            }
            sb.toString().ifBlank { "Extracted Office container ($name)." }
          }
          mime.startsWith("text/") || lower.endsWith(".json") || lower.endsWith(".csv") || lower.endsWith(".md") || lower.endsWith(".html") || lower.endsWith(".kt") || lower.endsWith(".py") || lower.endsWith(".js") -> {
            input.bufferedReader().readText().take(24000)
          }
          mime.startsWith("audio/") || mime.startsWith("video/") -> {
            "Media file attached: $name ($mime). Ready for metadata inspection and transcript/notes workflow."
          }
          else -> {
            val sample = input.readBytes()
            val ascii = sample.take(4000).map { b ->
              val c = b.toInt().toChar()
              if (c.isLetterOrDigit() || c == ' ' || c == '\n') c else ' '
            }.joinToString("").replace(Regex("\\s+"), " ").trim()
            "Binary document ($name, ${sample.size} bytes). Preview text: ${ascii.take(1000)}"
          }
        }
      }.orEmpty()
    } catch (e: Exception) {
      "Could not extract text from $name: ${e.message}"
    }
  }

  private fun writePdf(file: File, title: String, content: String) {
    val pdf = PdfDocument()
    val titlePaint = Paint().apply {
      color = Color.BLACK
      textSize = 18f
      isFakeBoldText = true
    }
    val bodyPaint = Paint().apply {
      color = Color.DKGRAY
      textSize = 11f
    }
    val lines = wrapLines(content, 78)
    val linesPerPage = 48
    var pageIdx = 0
    var cursor = 0
    while (cursor < lines.size || pageIdx == 0) {
      pageIdx++
      val pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageIdx).create()
      val page = pdf.startPage(pageInfo)
      val canvas = page.canvas
      var y = 52f
      if (pageIdx == 1) {
        canvas.drawText(title.take(60), 40f, y, titlePaint)
        y += 28f
      }
      val end = (cursor + linesPerPage).coerceAtMost(lines.size)
      for (i in cursor until end) {
        canvas.drawText(lines[i], 40f, y, bodyPaint)
        y += 15f
      }
      pdf.finishPage(page)
      cursor = end
      if (cursor >= lines.size) break
    }
    FileOutputStream(file).use { pdf.writeTo(it) }
    pdf.close()
  }

  private fun writeDocx(file: File, title: String, content: String) {
    val paras = (listOf(title) + content.lines()).joinToString("") { line ->
      "<w:p><w:r><w:t xml:space=\"preserve\">${escapeXml(line)}</w:t></w:r></w:p>"
    }
    val docXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paras<w:sectPr/></w:body></w:document>"""
    val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""
    val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
    writeZipEntries(file, mapOf("[Content_Types].xml" to contentTypes, "_rels/.rels" to rels, "word/document.xml" to docXml))
  }

  private fun writeXlsx(file: File, title: String, content: String) {
    val rows = (listOf(title) + content.lines().filter { it.isNotBlank() }).mapIndexed { idx, line ->
      val cells = line.split(",", "|", "\t").take(8).mapIndexed { cIdx, cell ->
        val col = ('A' + cIdx)
        """<c r="$col${idx + 1}" t="inlineStr"><is><t>${escapeXml(cell.trim())}</t></is></c>"""
      }.joinToString("")
      """<row r="${idx + 1}">$cells</row>"""
    }.joinToString("")
    val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$rows</sheetData></worksheet>"""
    val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="CosmicData" sheetId="1" r:id="rId1"/></sheets></workbook>"""
    val wbRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>"""
    val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
    val types = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
    writeZipEntries(
      file,
      mapOf(
        "[Content_Types].xml" to types,
        "_rels/.rels" to rels,
        "xl/workbook.xml" to workbookXml,
        "xl/_rels/workbook.xml.rels" to wbRels,
        "xl/worksheets/sheet1.xml" to sheetXml,
      ),
    )
  }

  private fun writePptx(file: File, title: String, content: String) {
    val slideText = escapeXml("$title\n\n${content.take(1800)}")
    val slideXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
  <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>
    <p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr/></p:nvSpPr>
      <p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:t>$slideText</a:t></a:r></a:p></p:txBody>
    </p:sp>
  </p:spTree></p:cSld>
</p:sld>"""
    val presXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst><p:sldSz cx="9144000" cy="6858000"/>
</p:presentation>"""
    val presRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/></Relationships>"""
    val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/></Relationships>"""
    val types = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  <Override PartName="/ppt/slides/slide1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>
</Types>"""
    writeZipEntries(
      file,
      mapOf(
        "[Content_Types].xml" to types,
        "_rels/.rels" to rels,
        "ppt/presentation.xml" to presXml,
        "ppt/_rels/presentation.xml.rels" to presRels,
        "ppt/slides/slide1.xml" to slideXml,
      ),
    )
  }

  private fun writeZipBundle(file: File, baseName: String, title: String, content: String) {
    writeZipEntries(
      file,
      mapOf(
        "$baseName.md" to "# $title\n\n$content",
        "$baseName.txt" to "$title\n\n$content",
        "metadata.json" to org.json.JSONObject().put("title", title).put("length", content.length).toString(2),
      ),
    )
  }

  private fun writeZipEntries(file: File, entries: Map<String, String>) {
    ZipOutputStream(FileOutputStream(file)).use { zos ->
      entries.forEach { (path, body) ->
        zos.putNextEntry(ZipEntry(path))
        zos.write(body.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
    }
  }

  private fun toCsvText(content: String): String =
    content.lines().joinToString("\n") { line ->
      if ("," in line) line else "\"${line.replace("\"", "\"\"")}\""
    }

  private fun wrapHtml(title: String, content: String): String = """<!DOCTYPE html>
<html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>${escapeXml(title)}</title>
<style>body{font-family:system-ui,sans-serif;background:#070916;color:#f1f5f9;padding:24px;line-height:1.6;}pre{background:#10152d;padding:12px;border-radius:8px;overflow:auto;}</style>
</head><body><h1>${escapeXml(title)}</h1><div>${escapeXml(content).replace("\n", "<br/>")}</div></body></html>"""

  private fun escapeXml(raw: String): String =
    raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

  private fun wrapLines(text: String, maxChars: Int): List<String> {
    val out = mutableListOf<String>()
    text.lines().forEach { line ->
      if (line.length <= maxChars) out.add(line)
      else {
        var idx = 0
        while (idx < line.length) {
          val end = (idx + maxChars).coerceAtMost(line.length)
          out.add(line.substring(idx, end))
          idx = end
        }
      }
    }
    return out
  }
}
