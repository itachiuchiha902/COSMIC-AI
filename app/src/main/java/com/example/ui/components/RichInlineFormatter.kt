package com.example.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.example.ui.theme.CosmicThemeTokens

private val bareUrlRegex = Regex("https?://[^\\s<>()\\[\\]\"']+|www\\.[^\\s<>()\\[\\]\"']+")

/**
 * Renders plain text with clickable URLs colored in the active theme's primary color
 * (no #, *, **, ***, ~~, or other markdown text formatting).
 */
fun buildRichInlineAnnotatedString(
  raw: String,
  tokens: CosmicThemeTokens,
): AnnotatedString = buildAnnotatedString {
  var cursor = 0
  for (match in bareUrlRegex.findAll(raw)) {
    val start = match.range.first
    if (start > 0 && raw[start - 1].isLetterOrDigit()) continue
    if (start > cursor) {
      append(raw.substring(cursor, start))
    }
    val cleanUrl = match.value.trimEnd('.', ',', ';', ':', '!', '?')
    val fullUrl = if (cleanUrl.startsWith("www.", ignoreCase = true)) "https://$cleanUrl" else cleanUrl
    withLink(
      LinkAnnotation.Url(
        url = fullUrl,
        styles = TextLinkStyles(
          style = SpanStyle(
            color = tokens.primary,
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline,
          ),
        ),
      ),
    ) {
      append(cleanUrl)
    }
    cursor = start + cleanUrl.length
  }
  if (cursor < raw.length) {
    append(raw.substring(cursor))
  }
}
