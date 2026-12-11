package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Html
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AppBuilderProject
import com.example.data.model.BuilderAgentTestReport
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BuilderLivePreviewTab(
  project: AppBuilderProject,
  viewModel: CosmicViewModel,
) {
  val tokens = LocalCosmicTheme.current
  var reloadTick by remember { mutableIntStateOf(0) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  val consoleErrors = remember(project.id, reloadTick) { mutableStateListOf<String>() }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Toolbar
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Button(
        onClick = {
          val wv = webViewRef
          if (wv != null && project.previewHtml.isNotBlank()) {
            wv.evaluateJavascript(
              """
              (function(){
                var b = document.querySelectorAll('button,a,[role=button]').length;
                var inp = document.querySelectorAll('input,select,textarea').length;
                var txt = (document.body && document.body.innerText) ? document.body.innerText.trim().length : 0;
                return JSON.stringify({buttons:b, inputs:inp, textLen:txt});
              })();
              """.trimIndent(),
            ) { res ->
              val clean = res?.trim()?.removePrefix("\"")?.removeSuffix("\"")?.replace("\\\"", "\"")
              val domObj = runCatching { JSONObject(clean ?: "{}") }.getOrElse { JSONObject() }
              val merged = JSONObject().apply {
                put("buttons", domObj.optInt("buttons", 0))
                put("inputs", domObj.optInt("inputs", 0))
                put("textLen", domObj.optInt("textLen", 0))
                put("errors", JSONArray(consoleErrors.toList()))
              }
              viewModel.reportBuilderWebViewRuntimeAudit(merged.toString())
            }
          } else {
            viewModel.runBuilderStaticTests()
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = tokens.tertiary, contentColor = tokens.background),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.testTag("builder_run_live_test_btn"),
      ) {
        Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text("Test App Live", style = MaterialTheme.typography.labelLarge)
      }

      OutlinedButton(
        onClick = { viewModel.exportBuilderStandaloneHtml() },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier.testTag("builder_export_html_btn"),
      ) {
        Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text("Export HTML", style = MaterialTheme.typography.labelMedium)
      }

      Spacer(Modifier.weight(1f))

      IconButton(
        onClick = { reloadTick++ },
        modifier = Modifier.testTag("builder_reload_preview_btn"),
      ) {
        Icon(Icons.Default.Refresh, contentDescription = "Reload preview", tint = tokens.primary)
      }
    }

    // Latest Self-Test Report Summary
    project.lastTestReport?.let { rep ->
      BuilderTestReportBanner(report = rep)
    }

    // Simulated Mobile Phone Device Frame
    if (project.previewHtml.isBlank()) {
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .background(tokens.surface, RoundedCornerShape(20.dp))
          .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          "Ask any agent in the Chat tab to build an Android or Web app — live interactive preview will render here!",
          color = tokens.icon,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(24.dp),
        )
      }
    } else {
      Surface(
        shape = RoundedCornerShape(26.dp),
        color = Color(0xFF050811),
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .border(2.dp, tokens.primary.copy(alpha = 0.55f), RoundedCornerShape(26.dp))
          .padding(6.dp),
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          // Top phone status bezel
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              project.name,
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFF94A3B8),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Box(
              modifier = Modifier
                .width(52.dp)
                .height(6.dp)
                .background(Color(0xFF1E293B), RoundedCornerShape(99.dp)),
            )
            Text(
              if (consoleErrors.isEmpty()) "OK" else "${consoleErrors.size} err",
              style = MaterialTheme.typography.labelSmall,
              color = if (consoleErrors.isEmpty()) Color(0xFF2DD4BF) else Color(0xFFF43F5E),
            )
          }

          key(project.id, project.previewHtml, reloadTick) {
            AndroidView(
              factory = { ctx ->
                WebView(ctx).apply {
                  settings.javaScriptEnabled = true
                  settings.domStorageEnabled = true
                  settings.useWideViewPort = true
                  settings.loadWithOverviewMode = true
                  webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                  }
                  webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                      if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        consoleErrors.add(consoleMessage.message().orEmpty())
                      }
                      return super.onConsoleMessage(consoleMessage)
                    }
                  }
                  loadDataWithBaseURL("https://cosmic.local/", project.previewHtml, "text/html", "UTF-8", null)
                  webViewRef = this
                }
              },
              update = { wv -> webViewRef = wv },
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)),
            )
          }
        }
      }
    }
  }
}

@Composable
fun BuilderTestReportBanner(report: BuilderAgentTestReport) {
  val tokens = LocalCosmicTheme.current
  var expanded by remember { mutableStateOf(false) }
  val accent = if (report.passed) tokens.tertiary else tokens.quaternary

  Card(
    colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.12f)),
    shape = RoundedCornerShape(14.dp),
    onClick = { expanded = !expanded },
    modifier = Modifier
      .fillMaxWidth()
      .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
      .testTag("builder_test_report_card"),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
          if (report.passed) Icons.Default.CheckCircle else Icons.Default.Error,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(18.dp),
        )
        Text(
          "Agent Verification: ${report.scoreLabel}",
          style = MaterialTheme.typography.labelLarge,
          color = tokens.text,
          modifier = Modifier.weight(1f),
        )
        Text(if (expanded) "Hide" else "Details", style = MaterialTheme.typography.labelSmall, color = accent)
      }
      if (expanded) {
        report.checks.forEach { line ->
          Text(line, style = MaterialTheme.typography.bodySmall, color = tokens.text)
        }
      }
    }
  }
}

@Composable
fun BuilderCodeBrowserTab(project: AppBuilderProject) {
  val context = LocalContext.current
  val tokens = LocalCosmicTheme.current
  val files = project.files
  var selectedPath by remember(project.id, files.size) {
    mutableStateOf(
      files.firstOrNull { it.path.endsWith("MainActivity.kt") }?.path
        ?: files.firstOrNull()?.path.orEmpty(),
    )
  }
  val activeFile = remember(files, selectedPath) {
    files.firstOrNull { it.path == selectedPath } ?: files.firstOrNull()
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (files.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(tokens.surface, RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center,
      ) {
        Text("No generated source files yet.", color = tokens.icon)
      }
      return
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      files.forEach { file ->
        val shortName = file.path.substringAfterLast('/')
        FilterChip(
          selected = file.path == activeFile?.path,
          onClick = { selectedPath = file.path },
          leadingIcon = { Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(15.dp)) },
          label = { Text(shortName, maxLines = 1) },
        )
      }
    }

    activeFile?.let { file ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          file.path,
          style = MaterialTheme.typography.labelMedium,
          color = tokens.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = {
          val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
          cm.setPrimaryClip(ClipData.newPlainText(file.path, file.content))
        }) {
          Icon(Icons.Default.ContentCopy, contentDescription = "Copy file source", tint = tokens.primary)
        }
      }

      Surface(
        color = Color(0xFF070B14),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
      ) {
        Text(
          text = file.content,
          color = Color(0xFFE2E8F0),
          fontFamily = FontFamily.Monospace,
          fontSize = 12.sp,
          lineHeight = 17.sp,
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
        )
      }
    }
  }
}

@Composable
fun BuilderExportApkTab(
  project: AppBuilderProject,
  apkBusy: Boolean,
  apkLog: String?,
  viewModel: CosmicViewModel,
) {
  val tokens = LocalCosmicTheme.current
  var tokenInput by remember { mutableStateOf(viewModel.getSavedGitHubApkToken()) }
  var repoInput by remember { mutableStateOf(viewModel.getSavedGitHubRepoName()) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Instant ZIP & HTML Exports
    Card(
      colors = CardDefaults.cardColors(containerColor = tokens.surface),
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .fillMaxWidth()
        .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Instant Exports (Downloads & Vault)", style = MaterialTheme.typography.titleMedium, color = tokens.text, fontWeight = FontWeight.SemiBold)
        Text(
          "Export full Android Studio Gradle project (.zip) ready to compile or standalone mobile Web App (.html).",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.icon,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = { viewModel.exportBuilderProjectZip() },
            colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
            modifier = Modifier
              .weight(1f)
              .testTag("builder_export_zip_btn"),
          ) {
            Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Project .ZIP")
          }
          OutlinedButton(
            onClick = { viewModel.exportBuilderStandaloneHtml() },
            modifier = Modifier
              .weight(1f)
              .testTag("builder_export_html_btn"),
          ) {
            Icon(Icons.Default.Html, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Web .HTML")
          }
        }
        if (project.exportedZipPath.isNotBlank() && File(project.exportedZipPath).exists()) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              "Saved: ${File(project.exportedZipPath).name}",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.tertiary,
              modifier = Modifier.weight(1f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            OutlinedButton(onClick = {
              val f = File(project.exportedZipPath)
              viewModel.shareFileByPath(f.absolutePath, f.name)
            }) {
              Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
              Spacer(Modifier.width(4.dp))
              Text("Share .ZIP")
            }
          }
        }
      }
    }

    // Cloud Real .APK Builder Card
    Card(
      colors = CardDefaults.cardColors(containerColor = tokens.surface),
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .fillMaxWidth()
        .border(1.dp, tokens.secondary.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Default.Android, contentDescription = null, tint = tokens.tertiary)
          Text("Real Android .APK Cloud Compiler", style = MaterialTheme.typography.titleMedium, color = tokens.text, fontWeight = FontWeight.SemiBold)
        }
        Text(
          "Compiles your agent's Jetpack Compose source via GitHub Actions and downloads a ready-to-install .apk straight to Downloads/LEGEND.",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.icon,
        )

        OutlinedTextField(
          value = tokenInput,
          onValueChange = { tokenInput = it },
          label = { Text("GitHub Personal Access Token (repo + workflow)") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("builder_github_pat_input"),
        )
        OutlinedTextField(
          value = repoInput,
          onValueChange = { repoInput = it },
          label = { Text("Target GitHub Repo (auto-created if missing)") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("builder_github_repo_input"),
        )

        Button(
          onClick = { viewModel.buildRealApkOnGitHub(tokenInput, repoInput) },
          enabled = !apkBusy,
          colors = ButtonDefaults.buttonColors(containerColor = tokens.tertiary, contentColor = tokens.background),
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("builder_compile_apk_btn"),
        ) {
          if (apkBusy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = tokens.background)
            Spacer(Modifier.width(8.dp))
            Text("Building .APK in Cloud...")
          } else {
            Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Compile Installable .APK Now")
          }
        }

        if (!apkLog.isNullOrBlank()) {
          Surface(
            color = tokens.background,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .border(1.dp, tokens.border, RoundedCornerShape(10.dp)),
          ) {
            Text(
              apkLog,
              style = MaterialTheme.typography.bodySmall,
              color = tokens.primary,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        if (project.builtApkPath.isNotBlank() && File(project.builtApkPath).exists()) {
          val apkFile = File(project.builtApkPath)
          Surface(
            color = tokens.tertiary.copy(alpha = 0.14f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("APK Ready: ${apkFile.name}", style = MaterialTheme.typography.labelLarge, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${apkFile.length() / 1024} KB • Downloads/LEGEND", style = MaterialTheme.typography.labelSmall, color = tokens.tertiary)
              }
              OutlinedButton(onClick = {
                viewModel.openOrPlayFilePath(apkFile.absolutePath, apkFile.name, "application/vnd.android.package-archive")
              }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Open")
              }
              IconButton(onClick = { viewModel.shareFileByPath(apkFile.absolutePath, apkFile.name) }) {
                Icon(Icons.Default.Share, contentDescription = "Share APK", tint = tokens.primary)
              }
            }
          }
        }
      }
    }
  }
}
