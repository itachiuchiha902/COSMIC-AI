package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.AiActivityState
import com.example.data.model.ArtifactItem
import com.example.data.model.ArtifactType
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.components.MarkdownRichContent
import com.example.ui.theme.LocalCosmicTheme

private data class BrowserTabState(
  val id: Long,
  val url: String,
  val title: String,
  val privateMode: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CosmicBrowserScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val currentUrl by viewModel.browserUrl.collectAsStateWithLifecycle()
  val pageTitle by viewModel.browserPageTitle.collectAsStateWithLifecycle()
  val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
  val history by viewModel.browserHistory.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()

  val tabs = remember {
    mutableStateListOf(BrowserTabState(id = 1L, url = currentUrl, title = "Android Dev"))
  }
  var activeTabIdx by remember { mutableIntStateOf(0) }
  var urlInput by remember(activeTabIdx) { mutableStateOf(tabs.getOrNull(activeTabIdx)?.url ?: currentUrl) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var loadProgress by remember { mutableIntStateOf(100) }
  var desktopMode by remember { mutableStateOf(false) }
  var showFindBar by remember { mutableStateOf(false) }
  var findQuery by remember { mutableStateOf("") }
  var showOverflowMenu by remember { mutableStateOf(false) }
  var showBookmarksDialog by remember { mutableStateOf(false) }
  var showHistoryDialog by remember { mutableStateOf(false) }

  // Dedicated AI Assistant sheet beside URL bar
  var showAiSheet by remember { mutableStateOf(false) }
  var aiQuestion by remember { mutableStateOf("") }
  var aiAnswer by remember { mutableStateOf("") }
  var speakAiResult by remember { mutableStateOf(false) }

  fun navigateToInput(raw: String) {
    val clean = raw.trim()
    val resolved = when {
      clean.startsWith("http://") || clean.startsWith("https://") -> clean
      clean.contains(".") && !clean.contains(" ") -> "https://$clean"
      else -> "https://duckduckgo.com/?q=${Uri.encode(clean)}"
    }
    urlInput = resolved
    tabs[activeTabIdx] = tabs[activeTabIdx].copy(url = resolved)
    webViewRef?.loadUrl(resolved)
  }

  fun extractDomAndAsk(taskPrompt: String) {
    val wv = webViewRef ?: return
    wv.evaluateJavascript("(function(){return document.body ? document.body.innerText.slice(0,12000) : '';})()") { jsText ->
      val bodyText = jsText.orEmpty().trim('"').replace("\\n", "\n")
      viewModel.setExtractedBrowserText(bodyText)
      viewModel.runQuickAiTask(
        systemPrompt = "You are Cosmic Browser AI Assistant. Analyze the active web page concisely.",
        userPrompt = "URL: $currentUrl\nTitle: $pageTitle\n\nTask: $taskPrompt\n\nPage Content:\n$bodyText",
        activity = AiActivityState.BROWSER,
        speakResponse = speakAiResult,
      ) { answer ->
        aiAnswer = answer
      }
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    val browserBg = prefs?.browserBackgroundUri.orEmpty()
    if (browserBg.isNotBlank()) {
      AsyncImage(
        model = ImageRequest.Builder(context).data(browserBg).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .alpha(0.20f),
      )
    }

    Scaffold(
      containerColor = Color.Transparent,
      topBar = {
        Column(modifier = Modifier.background(tokens.surface.copy(alpha = 0.94f))) {
          TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            navigationIcon = {
              IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text)
              }
            },
            title = {
              OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                singleLine = true,
                placeholder = { Text("Search or enter URL") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { navigateToInput(urlInput) }),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("browser_url_input"),
              )
            },
            actions = {
              // Dedicated AI Assistant icon beside URL bar
              IconButton(
                onClick = { showAiSheet = true },
                modifier = Modifier.testTag("browser_ai_assistant_button"),
              ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = "Web AI Assistant", tint = tokens.primary)
              }
              Box {
                IconButton(
                  onClick = { showOverflowMenu = true },
                  modifier = Modifier.testTag("browser_more_menu"),
                ) {
                  Icon(Icons.Default.MoreVert, contentDescription = "Browser menu", tint = tokens.text)
                }
                DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                  DropdownMenuItem(
                    text = { Text("Add as Widget") },
                    leadingIcon = { Icon(Icons.Default.Widgets, contentDescription = null) },
                    onClick = {
                      showOverflowMenu = false
                      viewModel.addUrlAsDashboardWidget(title = pageTitle, url = currentUrl, spanCols = 2)
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("Bookmarks (${bookmarks.size})") },
                    leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                    onClick = {
                      showOverflowMenu = false
                      showBookmarksDialog = true
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("History (${history.size})") },
                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                    onClick = {
                      showOverflowMenu = false
                      showHistoryDialog = true
                    },
                  )
                  DropdownMenuItem(
                    text = { Text(if (desktopMode) "Mobile Site Mode" else "Desktop Site Mode") },
                    leadingIcon = { Icon(Icons.Default.DesktopWindows, contentDescription = null) },
                    onClick = {
                      showOverflowMenu = false
                      desktopMode = !desktopMode
                      webViewRef?.settings?.userAgentString = if (desktopMode) {
                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36"
                      } else null
                      webViewRef?.reload()
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("Find in Page") },
                    leadingIcon = { Icon(Icons.Default.FindInPage, contentDescription = null) },
                    onClick = {
                      showOverflowMenu = false
                      showFindBar = !showFindBar
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("New Private Tab") },
                    leadingIcon = { Icon(Icons.Default.PrivacyTip, contentDescription = null) },
                    onClick = {
                      showOverflowMenu = false
                      tabs.add(BrowserTabState(System.currentTimeMillis(), "https://duckduckgo.com", "Private Tab", privateMode = true))
                      activeTabIdx = tabs.lastIndex
                      urlInput = tabs[activeTabIdx].url
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("Export Page Summary as PDF") },
                    onClick = {
                      showOverflowMenu = false
                      viewModel.generateRealDocument(pageTitle, "URL: $currentUrl\n\n$aiAnswer", ExportFileFormat.PDF)
                    },
                  )
                }
              }
            },
          )

          // Multi-tab strip + quick nav buttons
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(onClick = { webViewRef?.goBack() }, modifier = Modifier.size(34.dp)) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = tokens.icon)
            }
            IconButton(onClick = { webViewRef?.goForward() }, modifier = Modifier.size(34.dp)) {
              Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", tint = tokens.icon)
            }
            IconButton(onClick = { webViewRef?.reload() }, modifier = Modifier.size(34.dp)) {
              Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = tokens.icon)
            }
            IconButton(onClick = { navigateToInput("https://developer.android.com") }, modifier = Modifier.size(34.dp)) {
              Icon(Icons.Default.Home, contentDescription = "Browser Home", tint = tokens.icon)
            }
            val isBookmarked = bookmarks.any { it.url == currentUrl }
            IconButton(
              onClick = {
                val existing = bookmarks.firstOrNull { it.url == currentUrl }
                if (existing != null) viewModel.deleteBookmark(existing.id)
                else viewModel.addBookmark(pageTitle, currentUrl)
              },
              modifier = Modifier.size(34.dp),
            ) {
              Icon(
                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                contentDescription = "Toggle Bookmark",
                tint = if (isBookmarked) tokens.primary else tokens.icon,
              )
            }

            LazyRow(
              modifier = Modifier.weight(1f),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              itemsIndexed(tabs, key = { _, t -> t.id }) { idx, tab ->
                FilterChip(
                  selected = idx == activeTabIdx,
                  onClick = {
                    activeTabIdx = idx
                    urlInput = tab.url
                    webViewRef?.loadUrl(tab.url)
                  },
                  label = {
                    Text(
                      text = (if (tab.privateMode) "🔒 " else "") + tab.title.take(14),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                )
              }
              item {
                IconButton(onClick = {
                  tabs.add(BrowserTabState(System.currentTimeMillis(), "https://developer.android.com", "New Tab"))
                  activeTabIdx = tabs.lastIndex
                  urlInput = tabs[activeTabIdx].url
                }, modifier = Modifier.size(34.dp)) {
                  Icon(Icons.Default.Add, contentDescription = "New Tab", tint = tokens.primary)
                }
              }
            }
          }

          if (loadProgress < 100) {
            LinearProgressIndicator(
              progress = { loadProgress / 100f },
              modifier = Modifier.fillMaxWidth(),
              color = tokens.primary,
            )
          }

          AnimatedVisibility(visible = showFindBar) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = findQuery,
                onValueChange = {
                  findQuery = it
                  webViewRef?.findAllAsync(it)
                },
                placeholder = { Text("Find in page...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              IconButton(onClick = { webViewRef?.findNext(true) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next match")
              }
              IconButton(onClick = {
                showFindBar = false
                webViewRef?.clearMatches()
              }) {
                Icon(Icons.Default.Close, contentDescription = "Close find")
              }
            }
          }
        }
      },
    ) { innerPadding ->
      val currentTab = tabs.getOrNull(activeTabIdx)
      AndroidView(
        factory = { ctx ->
          WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            CookieManager.getInstance().setAcceptCookie(currentTab?.privateMode != true)
            webViewClient = object : WebViewClient() {
              override fun onPageFinished(view: WebView?, url: String?) {
                val u = url.orEmpty()
                val t = view?.title.orEmpty().ifBlank { "Web Page" }
                urlInput = u
                if (activeTabIdx in tabs.indices) {
                  tabs[activeTabIdx] = tabs[activeTabIdx].copy(url = u, title = t)
                }
                if (currentTab?.privateMode != true) {
                  viewModel.updateBrowserLocation(u, t)
                }
              }
            }
            webChromeClient = object : WebChromeClient() {
              override fun onProgressChanged(view: WebView?, newProgress: Int) {
                loadProgress = newProgress
              }
            }
            loadUrl(currentTab?.url ?: currentUrl)
            webViewRef = this
          }
        },
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      )
    }
  }

  if (showAiSheet) {
    AlertDialog(
      onDismissRequest = { showAiSheet = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tokens.primary)
          Text("Cosmic Browser AI")
        }
      },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(pageTitle, style = MaterialTheme.typography.labelLarge, color = tokens.primary)
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.VolumeUp, contentDescription = null, tint = tokens.icon)
              Spacer(Modifier.width(6.dp))
              Text("Read Answer Aloud", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = speakAiResult, onCheckedChange = { speakAiResult = it })
          }
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
              FilterChip(
                selected = false,
                onClick = { extractDomAndAsk("Summarize this page in crisp executive bullets.") },
                label = { Text("Summarize") },
              )
            }
            item {
              FilterChip(
                selected = false,
                onClick = { extractDomAndAsk("Explain the main concepts on this page simply.") },
                label = { Text("Explain") },
              )
            }
            item {
              FilterChip(
                selected = false,
                onClick = { extractDomAndAsk("Extract key structured facts, dates, prices, or links from this page.") },
                label = { Text("Extract Data") },
              )
            }
          }
          OutlinedTextField(
            value = aiQuestion,
            onValueChange = { aiQuestion = it },
            placeholder = { Text("Ask AI about this page...") },
            modifier = Modifier.fillMaxWidth(),
          )
          Button(
            onClick = { if (aiQuestion.isNotBlank()) extractDomAndAsk(aiQuestion) },
            modifier = Modifier.fillMaxWidth(),
          ) { Text("Analyze Page") }

          if (aiAnswer.isNotBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = tokens.card)) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MarkdownRichContent(markdown = aiAnswer)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OutlinedButton(onClick = {
                    viewModel.saveArtifact(
                      ArtifactItem(
                        title = "Web Note: ${pageTitle.take(28)}",
                        artifactType = ArtifactType.MARKDOWN.name,
                        language = "md",
                        content = "# $pageTitle\nSource: $currentUrl\n\n$aiAnswer",
                      ),
                      updateExistingVersion = false,
                    )
                  }) { Text("Save Artifact") }
                  OutlinedButton(onClick = {
                    viewModel.addUrlAsDashboardWidget(pageTitle, currentUrl, spanCols = 2)
                  }) { Text("Add Widget") }
                }
              }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showAiSheet = false }) { Text("Done") } },
    )
  }

  if (showBookmarksDialog) {
    AlertDialog(
      onDismissRequest = { showBookmarksDialog = false },
      title = { Text("Bookmarks") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          bookmarks.forEach { bm ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  showBookmarksDialog = false
                  navigateToInput(bm.url)
                }
                .padding(vertical = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(bm.title, style = MaterialTheme.typography.titleSmall)
                Text(bm.url, style = MaterialTheme.typography.labelSmall, color = tokens.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              TextButton(onClick = { viewModel.deleteBookmark(bm.id) }) { Text("Remove") }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showBookmarksDialog = false }) { Text("Close") } },
    )
  }

  if (showHistoryDialog) {
    AlertDialog(
      onDismissRequest = { showHistoryDialog = false },
      title = { Text("Browsing History") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          if (history.isEmpty()) Text("No history in this session yet.")
          history.forEach { url ->
            Text(
              text = url,
              style = MaterialTheme.typography.bodySmall,
              color = tokens.primary,
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  showHistoryDialog = false
                  navigateToInput(url)
                }
                .padding(vertical = 4.dp),
            )
          }
        }
      },
      confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("Close") } },
    )
  }
}
