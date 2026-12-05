package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CosmicMonoFontFamily
import com.example.ui.theme.LocalCosmicTheme

private sealed interface MdSegment {
  data class Prose(val text: String) : MdSegment
  data class CodeBlock(val language: String, val code: String) : MdSegment
  data class TableBlock(val rows: List<List<String>>) : MdSegment
  data class MathBlock(val expr: String) : MdSegment
}

@Composable
fun MarkdownRichContent(
  markdown: String,
  onOpenCodeAsArtifact: ((language: String, code: String) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  val clipboard = LocalClipboardManager.current
  val segments = parseMarkdownSegments(markdown)

  SelectionContainer(modifier = modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      segments.forEach { seg ->
        when (seg) {
          is MdSegment.CodeBlock -> {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(tokens.background.copy(alpha = 0.85f))
                .border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .background(tokens.surface)
                  .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = seg.language.ifBlank { "code" }.uppercase(),
                  style = MaterialTheme.typography.labelSmall,
                  color = tokens.primary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                  if (onOpenCodeAsArtifact != null) {
                    TextButton(onClick = { onOpenCodeAsArtifact(seg.language, seg.code) }) {
                      Icon(Icons.Default.Code, contentDescription = null)
                      Text(" Artifact", style = MaterialTheme.typography.labelSmall)
                    }
                  }
                  IconButton(onClick = { clipboard.setText(AnnotatedString(seg.code)) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy code", tint = tokens.icon)
                  }
                }
              }
              Text(
                text = seg.code,
                fontFamily = CosmicMonoFontFamily,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.tertiary,
                modifier = Modifier
                  .horizontalScroll(rememberScrollState())
                  .padding(12.dp),
              )
            }
          }
          is MdSegment.TableBlock -> {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
            ) {
              seg.rows.forEachIndexed { rIdx, row ->
                Row(
                  modifier = Modifier
                    .background(if (rIdx == 0) tokens.surface else tokens.card.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                  horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                  row.forEach { cell ->
                    Text(
                      text = cell,
                      style = if (rIdx == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                      color = if (rIdx == 0) tokens.primary else tokens.text,
                      modifier = Modifier.padding(end = 8.dp),
                    )
                  }
                }
                if (rIdx < seg.rows.lastIndex) HorizontalDivider(color = tokens.border.copy(alpha = 0.5f))
              }
            }
          }
          is MdSegment.MathBlock -> {
            Text(
              text = formatMathUnicode(seg.expr),
              fontFamily = FontFamily.Serif,
              fontStyle = FontStyle.Italic,
              style = MaterialTheme.typography.titleMedium,
              color = tokens.tertiary,
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(tokens.surface.copy(alpha = 0.7f))
                .padding(10.dp),
            )
          }
          is MdSegment.Prose -> {
            seg.text.lines().forEach { line ->
              when {
                line.startsWith("### ") -> Text(
                  text = renderInlineStyles(line.removePrefix("### "), tokens.primary),
                  style = MaterialTheme.typography.titleMedium,
                  color = tokens.text,
                )
                line.startsWith("## ") -> Text(
                  text = renderInlineStyles(line.removePrefix("## "), tokens.primary),
                  style = MaterialTheme.typography.titleLarge,
                  color = tokens.text,
                )
                line.startsWith("# ") -> Text(
                  text = renderInlineStyles(line.removePrefix("# "), tokens.primary),
                  style = MaterialTheme.typography.headlineMedium,
                  color = tokens.primary,
                )
                line.isNotBlank() -> Text(
                  text = renderInlineStyles(line, tokens.tertiary),
                  style = MaterialTheme.typography.bodyLarge,
                  color = tokens.text,
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun renderInlineStyles(line: String, codeColor: androidx.compose.ui.graphics.Color): AnnotatedString {
  return buildAnnotatedString {
    var i = 0
    while (i < line.length) {
      when {
        line.startsWith("**", i) -> {
          val end = line.indexOf("**", i + 2)
          if (end != -1) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
              append(line.substring(i + 2, end))
            }
            i = end + 2
          } else {
            append(line[i])
            i++
          }
        }
        line[i] == '`' -> {
          val end = line.indexOf('`', i + 1)
          if (end != -1) {
            withStyle(SpanStyle(fontFamily = CosmicMonoFontFamily, color = codeColor)) {
              append(line.substring(i + 1, end))
            }
            i = end + 1
          } else {
            append(line[i])
            i++
          }
        }
        else -> {
          append(line[i])
          i++
        }
      }
    }
  }
}

private fun formatMathUnicode(expr: String): String = expr
  .replace("\\alpha", "α").replace("\\beta", "β").replace("\\gamma", "γ")
  .replace("\\theta", "θ").replace("\\pi", "π").replace("\\sigma", "σ")
  .replace("\\sum", "∑").replace("\\int", "∫").replace("\\sqrt", "√")
  .replace("\\leq", "≤").replace("\\geq", "≥").replace("\\neq", "≠")
  .replace("\\times", "×").replace("\\cdot", "·").replace("\\infty", "∞")
  .replace("\\rightarrow", "→")

private fun parseMarkdownSegments(raw: String): List<MdSegment> {
  val out = mutableListOf<MdSegment>()
  val lines = raw.lines()
  var idx = 0
  val proseBuf = StringBuilder()

  fun flushProse() {
    val s = proseBuf.toString().trim()
    if (s.isNotEmpty()) out.add(MdSegment.Prose(s))
    proseBuf.clear()
  }

  while (idx < lines.size) {
    val line = lines[idx]
    when {
      line.trim().startsWith("```") -> {
        flushProse()
        val lang = line.trim().removePrefix("```").trim()
        idx++
        val codeBuf = StringBuilder()
        while (idx < lines.size && !lines[idx].trim().startsWith("```")) {
          codeBuf.appendLine(lines[idx])
          idx++
        }
        out.add(MdSegment.CodeBlock(lang, codeBuf.toString().trimEnd()))
        idx++
      }
      line.trim().startsWith("$$") -> {
        flushProse()
        val exprBuf = StringBuilder(line.trim().removePrefix("$$"))
        if (exprBuf.endsWith("$$") && exprBuf.length >= 2) {
          out.add(MdSegment.MathBlock(exprBuf.removeSuffix("$$").toString().trim()))
          idx++
        } else {
          idx++
          while (idx < lines.size && !lines[idx].trim().endsWith("$$")) {
            exprBuf.appendLine(lines[idx])
            idx++
          }
          if (idx < lines.size) exprBuf.append(lines[idx].trim().removeSuffix("$$"))
          out.add(MdSegment.MathBlock(exprBuf.toString().trim()))
          idx++
        }
      }
      line.trim().startsWith("|") && line.trim().endsWith("|") -> {
        flushProse()
        val rows = mutableListOf<List<String>>()
        while (idx < lines.size && lines[idx].trim().startsWith("|")) {
          val rowLine = lines[idx].trim()
          if (!rowLine.matches(Regex("^\\|[\\s:\\-|]+\\|$"))) {
            rows.add(rowLine.trim('|').split('|').map { it.trim() })
          }
          idx++
        }
        if (rows.isNotEmpty()) out.add(MdSegment.TableBlock(rows))
      }
      else -> {
        proseBuf.appendLine(line)
        idx++
      }
    }
  }
  flushProse()
  return out
}
