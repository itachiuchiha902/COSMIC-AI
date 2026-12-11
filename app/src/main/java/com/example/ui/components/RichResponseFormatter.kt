package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.CosmicThemeTokens
import kotlinx.coroutines.delay

@Composable
fun RichResponseFormatter(
  text: String,
  tokens: CosmicThemeTokens,
  modifier: Modifier = Modifier,
) {
  val blocks = remember(text) { RichMarkdownParser.parseBlocks(text) }
  val inAppUrlHandler = LocalInAppUrlHandler.current

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    blocks.forEach { block ->
      when (block) {
        is RichBlock.TextBlock -> {
          Text(
            text = buildRichInlineAnnotatedString(block.text, tokens, onOpenUrl = inAppUrlHandler),
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.text,
          )
        }
        is RichBlock.CodeBlock -> RichCodeBlockCard(block = block, tokens = tokens)
      }
    }
  }
}

@Composable
private fun RichCodeBlockCard(
  block: RichBlock.CodeBlock,
  tokens: CosmicThemeTokens,
) {
  val clipboard = LocalClipboardManager.current
  val canRun = remember(block.language, block.code) { block.isRunnableWeb() }
  var showLiveRun by remember { mutableStateOf(false) }
  var expandedPreview by remember { mutableStateOf(false) }
  var copied by remember { mutableStateOf(false) }
  LaunchedEffect(copied) {
    if (copied) {
      delay(1600)
      copied = false
    }
  }

  val codeBg = Color(0xFF0D1117)
  val headerBg = Color(0xFF161B22)
  Surface(
    color = if (showLiveRun) tokens.background else codeBg,
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, tokens.primary.copy(alpha = 0.42f), RoundedCornerShape(14.dp)),
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(headerBg)
          .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Default.Code, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(15.dp))
          Text(
            text = block.language.ifBlank { if (canRun) "HTML" else "CODE" }.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFE6EDF3),
            fontWeight = FontWeight.Bold,
          )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (canRun) {
            Surface(
              color = tokens.primary.copy(alpha = 0.22f),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier
                .border(1.dp, tokens.primary.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                .clickable { showLiveRun = !showLiveRun }
                .testTag(if (showLiveRun) "view_code_toggle_button" else "run_code_toggle_button"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = if (showLiveRun) Icons.Default.Code else Icons.Default.PlayArrow,
                  contentDescription = if (showLiveRun) "View Code" else "Run Code",
                  tint = Color.White,
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  text = if (showLiveRun) "Code" else "Run",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
          if (showLiveRun) {
            IconButton(
              onClick = { expandedPreview = !expandedPreview },
              modifier = Modifier.size(28.dp),
            ) {
              Icon(
                imageVector = Icons.Default.OpenInFull,
                contentDescription = "Resize preview",
                tint = Color(0xFF94A3B8),
                modifier = Modifier.size(14.dp),
              )
            }
          }
          Surface(
            color = Color(0xFF21262D),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .border(1.dp, Color(0xFF30363D), RoundedCornerShape(8.dp))
              .clickable {
                clipboard.setText(AnnotatedString(block.code))
                copied = true
              }
              .testTag("copy_code_block_button"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                contentDescription = if (copied) "Copied" else "Copy code",
                tint = if (copied) Color(0xFF34D399) else Color(0xFFE6EDF3),
                modifier = Modifier.size(13.dp),
              )
              Text(
                text = if (copied) "Copied" else "Copy",
                style = MaterialTheme.typography.labelSmall,
                color = if (copied) Color(0xFF34D399) else Color(0xFFE6EDF3),
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }
      }

      if (showLiveRun && canRun) {
        EmbeddedHtmlPreviewViewport(
          htmlContent = normalizeRunnableHtml(block.code),
          modifier = Modifier
            .fillMaxWidth()
            .height(if (expandedPreview) 360.dp else 230.dp),
        )
      } else {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
        ) {
          Text(
            text = block.code,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = Color(0xFFD1D9E0),
          )
        }
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EmbeddedHtmlPreviewViewport(
  htmlContent: String,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.background(Color.White)) {
    AndroidView(
      modifier = Modifier.fillMaxSize(),
      factory = { ctx ->
        WebView(ctx).apply {
          settings.javaScriptEnabled = true
          settings.domStorageEnabled = true
          settings.allowFileAccess = false
          settings.allowContentAccess = false
          webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
              val scheme = request?.url?.scheme?.lowercase().orEmpty()
              return scheme !in setOf("http", "https", "about", "data")
            }
          }
          loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
        }
      },
      update = { webView ->
        if (webView.tag != htmlContent) {
          webView.tag = htmlContent
          webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
        }
      },
    )
  }
}

private fun normalizeRunnableHtml(raw: String): String {
  val low = raw.lowercase()
  if (low.contains("<html") || low.contains("<!doctype html")) return raw
  return """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
      <style>
        body { margin: 0; padding: 14px; font-family: system-ui, -apple-system, sans-serif; background: #0D1117; color: #F8FAFC; }
        svg { max-width: 100%; height: auto; }
      </style>
    </head>
    <body>$raw</body>
    </html>
  """.trimIndent()
}
