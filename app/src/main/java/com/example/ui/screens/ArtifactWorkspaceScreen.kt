package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ArtifactItem
import com.example.data.model.ArtifactType
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.theme.CosmicMonoFontFamily
import com.example.ui.theme.LocalCosmicTheme

private enum class ArtifactViewMode { PREVIEW, SOURCE, SPLIT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtifactWorkspaceScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val artifacts by viewModel.artifacts.collectAsStateWithLifecycle()
  val activeId by viewModel.activeArtifactId.collectAsStateWithLifecycle()

  val current = remember(artifacts, activeId) {
    artifacts.firstOrNull { it.id == activeId } ?: artifacts.firstOrNull()
  }

  var viewMode by remember { mutableStateOf(ArtifactViewMode.SPLIT) }
  var fullScreen by remember { mutableStateOf(false) }
  var draftTitle by remember(current?.id) { mutableStateOf(current?.title ?: "Cosmic Interactive Widget") }
  var draftCode by remember(current?.id, current?.versionNumber) { mutableStateOf(current?.content ?: defaultStarterHtml()) }
  var draftType by remember(current?.id) { mutableStateOf(current?.resolvedType() ?: ArtifactType.HTML) }
  var aiEditPrompt by remember { mutableStateOf("") }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var showRenameDialog by remember { mutableStateOf(false) }

  LaunchedEffect(current?.id) {
    if (current != null) {
      draftTitle = current.title
      draftCode = current.content
      draftType = current.resolvedType()
    }
  }

  BackHandler(enabled = fullScreen) {
    fullScreen = false
  }

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      if (!fullScreen) {
        TopAppBar(
          colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
          navigationIcon = {
            IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text) }
          },
          title = {
            Column {
              Text(draftTitle, style = MaterialTheme.typography.titleMedium, color = tokens.text, maxLines = 1)
              Text(
                "${draftType.label} • v${current?.versionNumber ?: 1}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.primary,
              )
            }
          },
          actions = {
            IconButton(onClick = { showRenameDialog = true }) {
              Icon(Icons.Default.Edit, contentDescription = "Rename artifact", tint = tokens.icon)
            }
            IconButton(onClick = { showHistoryDialog = true }) {
              Icon(Icons.Default.History, contentDescription = "Version history", tint = tokens.icon)
            }
            IconButton(onClick = {
              val item = (current ?: ArtifactItem(title = draftTitle, artifactType = draftType.name, content = draftCode))
                .copy(title = draftTitle, artifactType = draftType.name, content = draftCode)
              viewModel.saveArtifact(item, updateExistingVersion = current != null)
            }) {
              Icon(Icons.Default.Save, contentDescription = "Save artifact", tint = tokens.primary)
            }
            IconButton(onClick = { fullScreen = true }) {
              Icon(Icons.Default.Fullscreen, contentDescription = "Fullscreen preview", tint = tokens.icon)
            }
          },
        )
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(if (fullScreen) 4.dp else 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (!fullScreen) {
        // Saved artifacts switcher + New Artifact
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          item {
            FilterChip(
              selected = false,
              onClick = {
                viewModel.saveArtifact(
                  ArtifactItem(
                    title = "New Cosmic App",
                    artifactType = ArtifactType.HTML.name,
                    language = "html",
                    content = defaultStarterHtml(),
                  ),
                  updateExistingVersion = false,
                )
              },
              label = { Text("+ New Artifact") },
              leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
          }
          items(artifacts, key = { it.id }) { art ->
            FilterChip(
              selected = art.id == current?.id,
              onClick = { viewModel.openArtifact(art.id) },
              label = { Text("${art.title} (v${art.versionNumber})") },
            )
          }
        }

        // View mode & Actions toolbar
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
              selected = viewMode == ArtifactViewMode.PREVIEW,
              onClick = { viewMode = ArtifactViewMode.PREVIEW },
              label = { Text("Preview") },
              leadingIcon = { Icon(Icons.Default.Preview, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
            FilterChip(
              selected = viewMode == ArtifactViewMode.SOURCE,
              onClick = { viewMode = ArtifactViewMode.SOURCE },
              label = { Text("Source") },
              leadingIcon = { Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
            FilterChip(
              selected = viewMode == ArtifactViewMode.SPLIT,
              onClick = { viewMode = ArtifactViewMode.SPLIT },
              label = { Text("Split") },
              leadingIcon = { Icon(Icons.Default.Splitscreen, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
          }
          Row {
            if (current != null) {
              IconButton(onClick = { viewModel.duplicateArtifact(current) }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate artifact", tint = tokens.icon)
              }
              IconButton(onClick = {
                val fmt = when (draftType) {
                  ArtifactType.MARKDOWN -> ExportFileFormat.MD
                  ArtifactType.HTML, ArtifactType.CHART, ArtifactType.REPORT -> ExportFileFormat.HTML
                  else -> ExportFileFormat.TXT
                }
                viewModel.generateRealDocument(draftTitle, draftCode, fmt)
              }) {
                Icon(Icons.Default.Share, contentDescription = "Export artifact file", tint = tokens.primary)
              }
              IconButton(onClick = { viewModel.deleteArtifact(current.id) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete artifact", tint = tokens.quaternary)
              }
            }
          }
        }
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          IconButton(onClick = { fullScreen = false }) {
            Icon(Icons.Default.FullscreenExit, contentDescription = "Exit fullscreen", tint = tokens.primary)
          }
        }
      }

      // Main Preview / Source / Split Sandbox Area
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .clip(RoundedCornerShape(18.dp))
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        when {
          fullScreen || viewMode == ArtifactViewMode.PREVIEW -> {
            ArtifactSandboxWebView(htmlContent = wrapArtifactForSandbox(draftType, draftTitle, draftCode))
          }
          viewMode == ArtifactViewMode.SOURCE -> {
            OutlinedTextField(
              value = draftCode,
              onValueChange = { draftCode = it },
              textStyle = TextStyle(fontFamily = CosmicMonoFontFamily, fontSize = 13.sp, color = tokens.tertiary),
              modifier = Modifier
                .fillMaxSize()
                .background(tokens.background),
            )
          }
          else -> {
            Column(modifier = Modifier.fillMaxSize()) {
              Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                ArtifactSandboxWebView(htmlContent = wrapArtifactForSandbox(draftType, draftTitle, draftCode))
              }
              OutlinedTextField(
                value = draftCode,
                onValueChange = { draftCode = it },
                textStyle = TextStyle(fontFamily = CosmicMonoFontFamily, fontSize = 12.sp, color = tokens.tertiary),
                modifier = Modifier
                  .weight(1f)
                  .fillMaxWidth()
                  .background(tokens.background),
              )
            }
          }
        }
      }

      if (!fullScreen) {
        // Edit existing artifact with AI prompt bar (never replaces unrelated versions)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = aiEditPrompt,
            onValueChange = { aiEditPrompt = it },
            placeholder = { Text("Ask AI to modify this artifact (keeps version history)...") },
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("artifact_ai_edit_input"),
          )
          Button(
            onClick = {
              val instr = aiEditPrompt.trim()
              if (instr.isNotBlank()) {
                aiEditPrompt = ""
                val target = (current ?: ArtifactItem(title = draftTitle, artifactType = draftType.name, content = draftCode))
                  .copy(title = draftTitle, artifactType = draftType.name, content = draftCode)
                viewModel.refineArtifactWithAi(target, instr)
              }
            },
            modifier = Modifier.testTag("artifact_ai_apply_button"),
          ) {
            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Edit")
          }
        }
      }
    }
  }

  if (showRenameDialog) {
    var tempTitle by remember { mutableStateOf(draftTitle) }
    AlertDialog(
      onDismissRequest = { showRenameDialog = false },
      title = { Text("Rename Artifact") },
      text = { OutlinedTextField(value = tempTitle, onValueChange = { tempTitle = it }, singleLine = true) },
      confirmButton = {
        Button(onClick = {
          draftTitle = tempTitle.ifBlank { draftTitle }
          current?.let { viewModel.saveArtifact(it.copy(title = draftTitle), updateExistingVersion = false) }
          showRenameDialog = false
        }) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } },
    )
  }

  if (showHistoryDialog) {
    val history = current?.versionHistory.orEmpty()
    AlertDialog(
      onDismissRequest = { showHistoryDialog = false },
      title = { Text("Version History (${history.size} snapshots)") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          if (history.isEmpty()) {
            Text("No previous versions yet. Saving or editing with AI creates restore snapshots.")
          } else {
            history.forEachIndexed { idx, snap ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("Snapshot v${idx + 1} (${snap.length} chars)", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                  draftCode = snap
                  showHistoryDialog = false
                }) { Text("Restore") }
              }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("Close") } },
    )
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ArtifactSandboxWebView(htmlContent: String) {
  AndroidView(
    factory = { ctx ->
      WebView(ctx).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webViewClient = WebViewClient()
        loadDataWithBaseURL("https://cosmic.sandbox.local/", htmlContent, "text/html", "utf-8", null)
      }
    },
    update = { webView ->
      if (webView.tag != htmlContent) {
        webView.tag = htmlContent
        webView.loadDataWithBaseURL("https://cosmic.sandbox.local/", htmlContent, "text/html", "utf-8", null)
      }
    },
    modifier = Modifier.fillMaxSize(),
  )
}

private fun wrapArtifactForSandbox(type: ArtifactType, title: String, code: String): String {
  val trimmed = code.trim()
  if (trimmed.startsWith("<!DOCTYPE", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
    return trimmed
  }
  return when (type) {
    ArtifactType.SVG -> """<!DOCTYPE html><html><body style="margin:0;background:#070916;display:flex;align-items:center;justify-content:center;min-height:100vh;">$trimmed</body></html>"""
    ArtifactType.MARKDOWN -> """<!DOCTYPE html><html><body style="background:#070916;color:#f1f5f9;font-family:sans-serif;padding:20px;line-height:1.6;"><h2>$title</h2><pre style="white-space:pre-wrap;font-family:inherit;">${trimmed.replace("<", "&lt;")}</pre></body></html>"""
    ArtifactType.REACT -> """<!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
<style>body{background:#070916;color:#f1f5f9;font-family:system-ui,sans-serif;padding:16px;}pre{background:#10152d;padding:12px;border-radius:12px;overflow:auto;color:#22d3ee;}</style>
</head><body><h3>$title (React Component Source)</h3><div id="root"></div><pre>${trimmed.replace("<", "&lt;")}</pre></body></html>"""
    else -> """<!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
<style>body{background:#070916;color:#f1f5f9;font-family:system-ui,sans-serif;padding:18px;}pre{background:#10152d;padding:14px;border-radius:12px;overflow:auto;color:#38bdf8;}</style>
</head><body><h3>$title</h3><pre>${trimmed.replace("<", "&lt;")}</pre></body></html>"""
  }
}

private fun defaultStarterHtml(): String = """<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<style>
  body { margin:0; font-family: system-ui, sans-serif; background: radial-gradient(circle at top, #171e3e, #070916); color:#f1f5f9; display:flex; align-items:center; justify-content:center; min-height:100vh; }
  .card { background: rgba(16,21,45,0.88); border:1px solid #38bdf8; border-radius:20px; padding:24px; max-width:340px; text-align:center; box-shadow:0 0 32px rgba(56,189,248,0.25); }
  button { background: linear-gradient(90deg,#38bdf8,#a855f7); border:none; color:#04111e; font-weight:700; padding:10px 18px; border-radius:12px; cursor:pointer; margin-top:12px; }
</style>
</head>
<body>
  <div class="card">
    <h2>Cosmic Live Sandbox</h2>
    <p id="status">Interactive HTML/JS/CSS & Chart runtime active.</p>
    <button onclick="pulse()">Trigger Pulse (<span id="cnt">0</span>)</button>
  </div>
  <script>
    let n = 0;
    function pulse() {
      n++;
      document.getElementById('cnt').innerText = n;
      document.getElementById('status').innerText = 'Telemetry cycle #' + n + ' synchronized.';
    }
  </script>
</body>
</html>"""
