package com.example.ui.components

sealed interface RichBlock {
  data class TextBlock(val text: String) : RichBlock

  data class CodeBlock(val language: String, val code: String) : RichBlock {
    fun isRunnableWeb(): Boolean {
      val lang = language.lowercase().trim()
      if (lang in setOf("html", "htm", "xhtml", "svg")) return true
      if (lang in setOf("kotlin", "python", "py", "sql", "json", "bash", "sh", "yaml", "xml")) return false
      val low = code.lowercase()
      return low.contains("<!doctype html") ||
        low.contains("<html") ||
        low.contains("<svg") ||
        (low.contains("<style") && low.contains("<")) ||
        (low.contains("<div") && low.contains("</div>"))
    }
  }
}

/**
 * Splits fenced code blocks (and standalone HTML documents) into nested CodeBlocks
 * while keeping all normal response content as plain unformatted text.
 */
object RichMarkdownParser {
  fun parseBlocks(rawText: String): List<RichBlock> {
    if (rawText.isBlank()) return emptyList()
    val lines = rawText.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<RichBlock>()
    val textBuf = mutableListOf<String>()
    var i = 0

    fun flushText() {
      val combined = textBuf.joinToString("\n").trim()
      textBuf.clear()
      if (combined.isNotBlank()) {
        out.add(RichBlock.TextBlock(combined))
      }
    }

    while (i < lines.size) {
      val line = lines[i]
      val trimmed = line.trim()

      if (trimmed.startsWith("```")) {
        flushText()
        val lang = trimmed.removePrefix("```").trim().lowercase()
        val codeBuf = mutableListOf<String>()
        i++
        while (i < lines.size && !lines[i].trim().startsWith("```")) {
          codeBuf.add(lines[i])
          i++
        }
        if (i < lines.size) i++
        out.add(RichBlock.CodeBlock(language = lang, code = codeBuf.joinToString("\n")))
        continue
      }

      val trimmedLow = trimmed.lowercase()
      if (trimmedLow.startsWith("<!doctype html") || trimmedLow.startsWith("<html")) {
        flushText()
        val htmlBuf = mutableListOf(line)
        i++
        while (i < lines.size) {
          htmlBuf.add(lines[i])
          if (lines[i].lowercase().contains("</html>")) {
            i++
            break
          }
          i++
        }
        out.add(RichBlock.CodeBlock(language = "html", code = htmlBuf.joinToString("\n")))
        continue
      }

      textBuf.add(line)
      i++
    }
    flushText()
    return out
  }
}
