package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.brain.db.BrowserBookmarkEntity
import com.example.brain.db.BrowserDownloadEntity
import com.example.brain.db.BrowserHistoryEntity
import com.example.browser.BrowserAiQuickAction
import com.example.browser.BrowserAssistantMessage
import com.example.browser.BrowserBookmarkHistorySection
import com.example.browser.BrowserIntentRouter
import com.example.browser.BrowserTabState
import com.example.browser.BuiltInBrowserManager
import com.example.data.model.WorkspaceDrawerDest
import com.example.ui.CosmicViewModel
import com.example.ui.components.RichResponseFormatter
import com.example.ui.theme.CosmicThemeTokens
import com.example.ui.theme.LocalCosmicTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BuiltInBrowserScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val focusManager = LocalFocusManager.current

  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val tabs by viewModel.browserTabs.collectAsStateWithLifecycle()
  val activeTabId by viewModel.activeBrowserTabId.collectAsStateWithLifecycle()
  val bookmarks by viewModel.browserBookmarks.collectAsStateWithLifecycle()
  val history by viewModel.browserHistory.collectAsStateWithLifecycle()
  val downloads by viewModel.browserDownloads.collectAsStateWithLifecycle()
  val aiVisible by viewModel.browserAssistantVisible.collectAsStateWithLifecycle()
  val aiBusy by viewModel.browserAssistantBusy.collectAsStateWithLifecycle()
  val aiMessages by viewModel.browserAssistantMessages.collectAsStateWithLifecycle()
  val pendingDomJs by viewModel.pendingBrowserDomJs.collectAsStateWithLifecycle()

  val activeTab = remember(tabs, activeTabId) {
    tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
  }

  var addressInput by remember(activeTab?.id, activeTab?.url) {
    mutableStateOf(activeTab?.url.orEmpty())
  }
  var showOverflowMenu by remember { mutableStateOf(false) }
  var showTabsSheet by remember { mutableStateOf(false) }
  var showLibrarySheet by remember { mutableStateOf(false) }
  var librarySection by remember { mutableStateOf(BrowserBookmarkHistorySection.BOOKMARKS) }
  var aiPromptInput by remember { mutableStateOf("") }

  // Live WebView cache keyed by tab ID to preserve page state when switching tabs or returning from chat.
  val webViewPool = remember { mutableStateMapOf<String, WebView>() }

  LaunchedEffect(Unit) {
    if (tabs.isEmpty()) {
      viewModel.openInBuiltInBrowser()
    }
  }

  // Prune WebViews whose tabs have been closed
  LaunchedEffect(tabs) {
    val activeIds = tabs.map { it.id }.toSet()
    val orphanIds = webViewPool.keys.filter { it !in activeIds }
    orphanIds.forEach { orphanId ->
      webViewPool.remove(orphanId)?.let { wv ->
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.clearHistory()
        wv.destroy()
      }
    }
  }

  // Dispatch any requested DOM JS snippet from Browser AI Assistant to the active WebView
  LaunchedEffect(pendingDomJs, activeTab?.id) {
    val cmd = pendingDomJs ?: return@LaunchedEffect
    val currentId = activeTab?.id
    val wv = currentId?.let { webViewPool[it] }
    if (wv != null) {
      wv.evaluateJavascript(cmd.second) {
        wv.evaluateJavascript(BuiltInBrowserManager.DOM_EXTRACT_SCRIPT) { raw ->
          val (title, desc, bodyText) = BuiltInBrowserManager.parseDomExtractionJson(raw)
          if (currentId.isNotBlank()) {
            viewModel.updateBrowserExtractedPage(currentId, title, bodyText, desc)
          }
        }
      }
    }
    viewModel.consumePendingBrowserDomJs()
  }

  DisposableEffect(prefs.preserveBrowserSessions) {
    onDispose {
      if (!prefs.preserveBrowserSessions) {
        webViewPool.values.forEach { wv ->
          (wv.parent as? ViewGroup)?.removeView(wv)
          wv.stopLoading()
          wv.destroy()
        }
        webViewPool.clear()
      }
    }
  }

  BackHandler {
    val wv = activeTab?.id?.let { webViewPool[it] }
    when {
      aiVisible -> viewModel.closeBrowserAiAssistant()
      showTabsSheet -> showTabsSheet = false
      showLibrarySheet -> showLibrarySheet = false
      wv != null && wv.canGoBack() -> wv.goBack()
      else -> viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT)
    }
  }

  val isBookmarked = remember(activeTab?.url, bookmarks) {
    val currentUrl = activeTab?.url.orEmpty()
    currentUrl.isNotBlank() && bookmarks.any { it.url.equals(currentUrl, ignoreCase = true) }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(tokens.background)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    // 1. Top Header Bar: Drawer + Address/Search Bar + Dedicated AI Icon Beside It + Tabs + Menu
    Surface(
      color = tokens.surface,
      border = BorderStroke(1.dp, tokens.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier
              .size(48.dp)
              .testTag("browser_drawer_button"),
          ) {
            Icon(Icons.Default.Menu, contentDescription = "Open menu", tint = tokens.text)
          }

          // [ Search or enter website URL ]
          Surface(
            color = tokens.background,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(
              1.dp,
              if (activeTab?.isIncognito == true) tokens.tertiary else tokens.border,
            ),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = when {
                  activeTab?.isIncognito == true -> Icons.Default.VisibilityOff
                  activeTab?.url?.startsWith("https://") == true -> Icons.Default.Lock
                  else -> Icons.Default.WarningAmber
                },
                contentDescription = if (activeTab?.isIncognito == true) "Incognito tab" else "Connection status",
                tint = when {
                  activeTab?.isIncognito == true -> tokens.tertiary
                  activeTab?.url?.startsWith("https://") == true -> tokens.primary
                  else -> tokens.icon
                },
                modifier = Modifier.size(16.dp),
              )
              Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (addressInput.isEmpty()) {
                  Text(
                    text = "Search or enter website URL",
                    color = tokens.icon,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                BasicTextField(
                  value = addressInput,
                  onValueChange = { addressInput = it },
                  singleLine = true,
                  textStyle = MaterialTheme.typography.bodyMedium.copy(color = tokens.text),
                  cursorBrush = SolidColor(tokens.primary),
                  keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                  keyboardActions = KeyboardActions(
                    onSearch = {
                      focusManager.clearFocus()
                      viewModel.openInBuiltInBrowser(
                        urlOrQuery = addressInput,
                        openInNewTab = false,
                        incognito = activeTab?.isIncognito == true,
                        navigateToBrowser = false,
                      )
                    },
                  ),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("browser_url_input"),
                )
              }
              if (addressInput.isNotBlank()) {
                IconButton(
                  onClick = { addressInput = "" },
                  modifier = Modifier.size(28.dp),
                ) {
                  Icon(
                    Icons.Default.Close,
                    contentDescription = "Clear URL",
                    tint = tokens.icon,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
          }

          // [ AI Icon ] Directly beside the Search / URL bar
          Surface(
            color = tokens.primary.copy(alpha = 0.16f),
            shape = CircleShape,
            border = BorderStroke(1.dp, tokens.primary),
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .clickable { viewModel.openBrowserAiAssistant() }
              .testTag("browser_ai_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = "Open AI Browser Assistant",
                tint = tokens.primary,
                modifier = Modifier.size(22.dp),
              )
            }
          }

          // Tab Count Switcher Button
          Box(
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(12.dp))
              .clickable { showTabsSheet = true }
              .testTag("browser_tabs_button"),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier = Modifier
                .size(26.dp)
                .border(1.5.dp, tokens.text, RoundedCornerShape(6.dp)),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = tabs.size.coerceAtLeast(1).toString(),
                color = tokens.text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
              )
            }
          }

          // Overflow Menu (Incognito, Desktop Mode, Bookmarks, History, Downloads, Chat)
          Box {
            IconButton(
              onClick = { showOverflowMenu = true },
              modifier = Modifier
                .size(48.dp)
                .testTag("browser_more_button"),
            ) {
              Icon(Icons.Default.MoreVert, contentDescription = "Browser menu", tint = tokens.text)
            }
            DropdownMenu(
              expanded = showOverflowMenu,
              onDismissRequest = { showOverflowMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text("New Tab") },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  viewModel.createBrowserTab(incognito = false)
                },
              )
              DropdownMenuItem(
                text = { Text("New Incognito Tab") },
                leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  viewModel.createBrowserTab(incognito = true)
                },
              )
              DropdownMenuItem(
                text = {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Text("Desktop Site")
                    if (activeTab?.isDesktopMode == true) {
                      Icon(Icons.Default.Check, contentDescription = "Enabled", tint = tokens.primary, modifier = Modifier.size(16.dp))
                    }
                  }
                },
                leadingIcon = { Icon(Icons.Default.DesktopWindows, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  activeTab?.let { tab ->
                    viewModel.toggleBrowserDesktopMode(tab.id)
                    webViewPool[tab.id]?.let { wv ->
                      wv.settings.userAgentString = if (!tab.isDesktopMode) {
                        BuiltInBrowserManager.DESKTOP_USER_AGENT
                      } else {
                        WebSettings.getDefaultUserAgent(context)
                      }
                      wv.reload()
                    }
                  }
                },
              )
              DropdownMenuItem(
                text = { Text("Bookmarks") },
                leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  librarySection = BrowserBookmarkHistorySection.BOOKMARKS
                  showLibrarySheet = true
                },
              )
              DropdownMenuItem(
                text = { Text("History") },
                leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  librarySection = BrowserBookmarkHistorySection.HISTORY
                  showLibrarySheet = true
                },
              )
              DropdownMenuItem(
                text = { Text("Downloads (${downloads.size})") },
                leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  librarySection = BrowserBookmarkHistorySection.DOWNLOADS
                  showLibrarySheet = true
                },
              )
              HorizontalDivider()
              DropdownMenuItem(
                text = { Text("Back to AI Chat") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null) },
                onClick = {
                  showOverflowMenu = false
                  viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT)
                },
              )
            }
          }
        }

        if (activeTab?.isIncognito == true) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(tokens.tertiary.copy(alpha = 0.16f))
              .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = tokens.tertiary, modifier = Modifier.size(14.dp))
            Text(
              text = "Incognito Mode — browsing history and cookies are cleared on close",
              color = tokens.text,
              style = MaterialTheme.typography.labelSmall,
            )
          }
        }

        if (activeTab?.isLoading == true) {
          val p = activeTab.progress.coerceIn(0, 100) / 100f
          LinearProgressIndicator(
            progress = { p.coerceAtLeast(0.08f) },
            color = tokens.primary,
            trackColor = tokens.border,
            modifier = Modifier
              .fillMaxWidth()
              .height(3.dp)
              .testTag("browser_loading_bar"),
          )
        }
      }
    }

    // 2. Security Warning or Load Error Banner
    AnimatedVisibility(visible = activeTab?.sslWarning != null || activeTab?.errorMessage != null) {
      val warningText = activeTab?.sslWarning ?: activeTab?.errorMessage.orEmpty()
      Surface(
        color = tokens.quaternary.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, tokens.quaternary.copy(alpha = 0.55f)),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = if (activeTab?.sslWarning != null) Icons.Default.Security else Icons.Default.ErrorOutline,
            contentDescription = "Page notice",
            tint = tokens.quaternary,
          )
          Text(
            text = warningText,
            color = tokens.text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
          )
          TextButton(
            onClick = {
              activeTab?.id?.let { id ->
                viewModel.updateBrowserTabNavigation(
                  tabId = id,
                  clearError = true,
                  clearSslWarning = true,
                )
                webViewPool[id]?.reload()
              }
            },
          ) {
            Text("Retry")
          }
        }
      }
    }

    // 3. Live Native Android WebView Viewport
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .background(tokens.background),
    ) {
      val currentTab = activeTab
      if (currentTab != null) {
        AndroidView(
          modifier = Modifier
            .fillMaxSize()
            .testTag("browser_webview_host"),
          factory = { ctx ->
            val holder = android.widget.FrameLayout(ctx)
            holder
          },
          update = { container ->
            val targetUrl = currentTab.url
            val wv = webViewPool.getOrPut(currentTab.id) {
              createConfiguredWebView(
                context = container.context,
                tabId = currentTab.id,
                initialDesktop = currentTab.isDesktopMode,
                isIncognito = currentTab.isIncognito,
                viewModel = viewModel,
              )
            }
            if (container.childCount != 1 || container.getChildAt(0) !== wv) {
              (wv.parent as? ViewGroup)?.removeView(wv)
              container.removeAllViews()
              container.addView(
                wv,
                ViewGroup.LayoutParams(
                  ViewGroup.LayoutParams.MATCH_PARENT,
                  ViewGroup.LayoutParams.MATCH_PARENT,
                ),
              )
            }
            val wantedUa = if (currentTab.isDesktopMode) {
              BuiltInBrowserManager.DESKTOP_USER_AGENT
            } else {
              WebSettings.getDefaultUserAgent(container.context)
            }
            if (wv.settings.userAgentString != wantedUa) {
              wv.settings.userAgentString = wantedUa
            }
            val loadedTag = wv.getTag(TAB_LOADED_URL_TAG) as? String
            val normalizedWanted = BrowserIntentRouter.normalizeToWebUrl(
              targetUrl,
              prefs.resolvedSearchEngine(),
            )
            if (loadedTag != normalizedWanted) {
              wv.setTag(TAB_LOADED_URL_TAG, normalizedWanted)
              wv.loadUrl(normalizedWanted)
            }
          },
        )
      }
    }

    // 4. Bottom Browser Navigation Bar (Back, Forward, Refresh/Stop, Bookmark, AI, Library)
    Surface(
      color = tokens.surface,
      border = BorderStroke(1.dp, tokens.border),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = { activeTab?.id?.let { webViewPool[it]?.goBack() } },
          enabled = activeTab?.canGoBack == true,
          modifier = Modifier
            .size(48.dp)
            .testTag("browser_back_button"),
        ) {
          Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            tint = if (activeTab?.canGoBack == true) tokens.text else tokens.icon.copy(alpha = 0.4f),
          )
        }

        IconButton(
          onClick = { activeTab?.id?.let { webViewPool[it]?.goForward() } },
          enabled = activeTab?.canGoForward == true,
          modifier = Modifier
            .size(48.dp)
            .testTag("browser_forward_button"),
        ) {
          Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = "Forward",
            tint = if (activeTab?.canGoForward == true) tokens.text else tokens.icon.copy(alpha = 0.4f),
          )
        }

        IconButton(
          onClick = {
            activeTab?.let { tab ->
              val wv = webViewPool[tab.id]
              if (tab.isLoading) wv?.stopLoading() else wv?.reload()
            }
          },
          modifier = Modifier
            .size(48.dp)
            .testTag("browser_refresh_button"),
        ) {
          Icon(
            imageVector = if (activeTab?.isLoading == true) Icons.Default.Close else Icons.Default.Refresh,
            contentDescription = if (activeTab?.isLoading == true) "Stop loading" else "Refresh page",
            tint = tokens.text,
          )
        }

        IconButton(
          onClick = { viewModel.toggleBookmarkForActiveTab() },
          modifier = Modifier
            .size(48.dp)
            .testTag("browser_bookmark_button"),
        ) {
          Icon(
            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
            contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark page",
            tint = if (isBookmarked) tokens.primary else tokens.text,
          )
        }

        IconButton(
          onClick = {
            librarySection = BrowserBookmarkHistorySection.BOOKMARKS
            showLibrarySheet = true
          },
          modifier = Modifier
            .size(48.dp)
            .testTag("browser_library_button"),
        ) {
          Icon(Icons.Default.Bookmarks, contentDescription = "Bookmarks, History and Downloads", tint = tokens.text)
        }

        IconButton(
          onClick = { viewModel.navigateWorkspace(WorkspaceDrawerDest.CHAT) },
          modifier = Modifier
            .size(48.dp)
            .testTag("browser_return_chat_button"),
        ) {
          Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Return to AI Chat", tint = tokens.primary)
        }
      }
    }
  }

  // Tabs Manager Modal Sheet
  if (showTabsSheet) {
    ModalBottomSheet(
      onDismissRequest = { showTabsSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = tokens.surface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Browser Tabs (${tabs.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = {
                viewModel.createBrowserTab(incognito = true)
                showTabsSheet = false
              },
              modifier = Modifier.testTag("new_incognito_tab_button"),
            ) {
              Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Incognito")
            }
            Button(
              onClick = {
                viewModel.createBrowserTab(incognito = false)
                showTabsSheet = false
              },
              modifier = Modifier.testTag("new_browser_tab_button"),
            ) {
              Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("New Tab")
            }
          }
        }

        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(tabs, key = { it.id }) { tab ->
            val selected = tab.id == activeTab?.id
            Card(
              colors = CardDefaults.cardColors(
                containerColor = if (selected) tokens.primary.copy(alpha = 0.14f) else tokens.background,
              ),
              border = BorderStroke(1.dp, if (selected) tokens.primary else tokens.border),
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  viewModel.selectBrowserTab(tab.id)
                  showTabsSheet = false
                },
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Tab,
                  contentDescription = null,
                  tint = if (tab.isIncognito) tokens.tertiary else tokens.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = tab.title.ifBlank { "New Tab" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = tokens.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = tab.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.icon,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(
                  onClick = { viewModel.closeBrowserTab(tab.id) },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Default.Close, contentDescription = "Close tab", tint = tokens.icon)
                }
              }
            }
          }
        }
        Spacer(Modifier.height(10.dp))
      }
    }
  }

  // Bookmarks, History & Downloads Modal Sheet
  if (showLibrarySheet) {
    ModalBottomSheet(
      onDismissRequest = { showLibrarySheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = tokens.surface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val selectedIndex = when (librarySection) {
          BrowserBookmarkHistorySection.BOOKMARKS -> 0
          BrowserBookmarkHistorySection.HISTORY -> 1
          BrowserBookmarkHistorySection.DOWNLOADS -> 2
        }
        TabRow(selectedTabIndex = selectedIndex, containerColor = tokens.surface) {
          Tab(
            selected = selectedIndex == 0,
            onClick = { librarySection = BrowserBookmarkHistorySection.BOOKMARKS },
            text = { Text("Bookmarks (${bookmarks.size})", maxLines = 1) },
          )
          Tab(
            selected = selectedIndex == 1,
            onClick = { librarySection = BrowserBookmarkHistorySection.HISTORY },
            text = { Text("History (${history.size})", maxLines = 1) },
          )
          Tab(
            selected = selectedIndex == 2,
            onClick = { librarySection = BrowserBookmarkHistorySection.DOWNLOADS },
            text = { Text("Downloads (${downloads.size})", maxLines = 1) },
          )
        }

        when (librarySection) {
          BrowserBookmarkHistorySection.BOOKMARKS -> {
            if (bookmarks.isEmpty()) {
              Text(
                "No bookmarks yet. Tap the star icon below the webpage to bookmark a site.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.icon,
                modifier = Modifier.padding(vertical = 16.dp),
              )
            } else {
              LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                items(bookmarks, key = { it.id }) { bm ->
                  BrowserBookmarkRow(
                    bookmark = bm,
                    tokens = tokens,
                    onOpen = {
                      viewModel.openInBuiltInBrowser(bm.url, openInNewTab = false, navigateToBrowser = false)
                      showLibrarySheet = false
                    },
                    onDelete = { viewModel.removeBrowserBookmark(bm.id) },
                  )
                }
              }
            }
          }

          BrowserBookmarkHistorySection.HISTORY -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.End,
            ) {
              TextButton(
                onClick = { viewModel.clearBrowserHistory() },
                enabled = history.isNotEmpty(),
              ) {
                Text("Clear All History")
              }
            }
            if (history.isEmpty()) {
              Text(
                "Browsing history is empty.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.icon,
                modifier = Modifier.padding(vertical = 12.dp),
              )
            } else {
              LazyColumn(
                modifier = Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                items(history, key = { it.id }) { item ->
                  BrowserHistoryRow(
                    entry = item,
                    tokens = tokens,
                    onOpen = {
                      viewModel.openInBuiltInBrowser(item.url, openInNewTab = false, navigateToBrowser = false)
                      showLibrarySheet = false
                    },
                    onDelete = { viewModel.deleteBrowserHistory(item.id) },
                  )
                }
              }
            }
          }

          BrowserBookmarkHistorySection.DOWNLOADS -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.End,
            ) {
              TextButton(
                onClick = { viewModel.clearBrowserDownloads() },
                enabled = downloads.isNotEmpty(),
              ) {
                Text("Clear List")
              }
            }
            if (downloads.isEmpty()) {
              Text(
                "No browser downloads recorded yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.icon,
                modifier = Modifier.padding(vertical = 12.dp),
              )
            } else {
              LazyColumn(
                modifier = Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                items(downloads, key = { it.id }) { dl ->
                  BrowserDownloadRow(
                    download = dl,
                    tokens = tokens,
                    onDelete = { viewModel.deleteBrowserDownload(dl.id) },
                  )
                }
              }
            }
          }
        }
        Spacer(Modifier.height(10.dp))
      }
    }
  }

  // Integrated AI Browser Assistant Modal Sheet (triggered by AI icon beside URL bar)
  if (aiVisible) {
    ModalBottomSheet(
      onDismissRequest = { viewModel.closeBrowserAiAssistant() },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = tokens.surface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .imePadding()
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tokens.primary)
            Column {
              Text("LEGEND Browser Assistant", style = MaterialTheme.typography.titleMedium, color = tokens.text)
              Text(
                text = activeTab?.title?.ifBlank { activeTab.url }.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.icon,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          if (aiMessages.isNotEmpty()) {
            TextButton(onClick = { viewModel.clearBrowserAiMessages() }) {
              Text("Clear")
            }
          }
          IconButton(
            onClick = { viewModel.closeBrowserAiAssistant() },
            modifier = Modifier.size(48.dp),
          ) {
            Icon(Icons.Default.Close, contentDescription = "Close assistant", tint = tokens.icon)
          }
        }

        // Quick Action Bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          BrowserAiQuickAction.entries.forEach { action ->
            FilterChip(
              selected = false,
              enabled = !aiBusy,
              onClick = { viewModel.askBrowserAiAssistant("", quickAction = action) },
              label = { Text(action.label) },
              modifier = Modifier.testTag("browser_ai_quick_${action.name.lowercase()}"),
            )
          }
        }

        // Conversation List
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp, max = 340.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(vertical = 4.dp),
        ) {
          if (aiMessages.isEmpty()) {
            item {
              Surface(
                color = tokens.background,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Ask anything about this page, summarize or translate it, navigate to another site, or search the web using LEGEND's central AI Brain.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = tokens.icon,
                  modifier = Modifier.padding(14.dp),
                )
              }
            }
          }
          items(aiMessages, key = { it.id }) { msg ->
            BrowserAiMessageCard(
              msg = msg,
              tokens = tokens,
              onConfirmPending = { action ->
                viewModel.confirmBrowserPendingDomAction(msg.id, action)
              },
            )
          }
        }

        if (aiBusy) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = tokens.primary)
            Text("Analyzing webpage with LEGEND...", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
          }
        }

        // Prompt Input Row
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = aiPromptInput,
            onValueChange = { aiPromptInput = it },
            placeholder = { Text("Ask about this page, translate, or navigate...") },
            maxLines = 3,
            modifier = Modifier
              .weight(1f)
              .testTag("browser_ai_input"),
          )
          IconButton(
            onClick = {
              val q = aiPromptInput.trim()
              if (q.isNotBlank()) {
                aiPromptInput = ""
                viewModel.askBrowserAiAssistant(q)
              }
            },
            enabled = !aiBusy && aiPromptInput.isNotBlank(),
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .background(tokens.primary.copy(alpha = if (aiPromptInput.isNotBlank() && !aiBusy) 1f else 0.35f))
              .testTag("browser_ai_send"),
          ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send to browser assistant", tint = tokens.background)
          }
        }
        Spacer(Modifier.height(8.dp))
      }
    }
  }
}

private const val TAB_LOADED_URL_TAG = 0x7A11B001

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
  context: android.content.Context,
  tabId: String,
  initialDesktop: Boolean,
  isIncognito: Boolean,
  viewModel: CosmicViewModel,
): WebView {
  return WebView(context).apply {
    settings.apply {
      javaScriptEnabled = true
      domStorageEnabled = !isIncognito
      databaseEnabled = !isIncognito
      loadWithOverviewMode = true
      useWideViewPort = true
      builtInZoomControls = true
      displayZoomControls = false
      allowFileAccess = false
      allowContentAccess = false
      mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
      userAgentString = if (initialDesktop) {
        BuiltInBrowserManager.DESKTOP_USER_AGENT
      } else {
        WebSettings.getDefaultUserAgent(context)
      }
    }
    webChromeClient = object : WebChromeClient() {
      override fun onProgressChanged(view: WebView?, newProgress: Int) {
        viewModel.updateBrowserTabNavigation(
          tabId = tabId,
          progress = newProgress,
          isLoading = newProgress in 1..99,
        )
      }

      override fun onReceivedTitle(view: WebView?, title: String?) {
        if (!title.isNullOrBlank()) {
          viewModel.updateBrowserTabNavigation(tabId = tabId, title = title)
        }
      }
    }
    webViewClient = object : WebViewClient() {
      override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString().orEmpty()
        val scheme = request?.url?.scheme?.lowercase().orEmpty()
        // Block unsafe schemes inside the WebView
        if (scheme !in setOf("http", "https")) {
          return true
        }
        setTag(TAB_LOADED_URL_TAG, url)
        return false
      }

      override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        viewModel.updateBrowserTabNavigation(
          tabId = tabId,
          url = url,
          isLoading = true,
          progress = 15,
          canGoBack = view?.canGoBack() ?: false,
          canGoForward = view?.canGoForward() ?: false,
          clearError = true,
          clearSslWarning = true,
        )
      }

      override fun onPageFinished(view: WebView?, url: String?) {
        url?.let { setTag(TAB_LOADED_URL_TAG, it) }
        viewModel.updateBrowserTabNavigation(
          tabId = tabId,
          url = url,
          title = view?.title,
          isLoading = false,
          progress = 100,
          canGoBack = view?.canGoBack() ?: false,
          canGoForward = view?.canGoForward() ?: false,
          recordHistoryWhenFinished = !isIncognito,
        )
        view?.evaluateJavascript(BuiltInBrowserManager.DOM_EXTRACT_SCRIPT) { raw ->
          val (title, desc, bodyText) = BuiltInBrowserManager.parseDomExtractionJson(raw)
          viewModel.updateBrowserExtractedPage(tabId, title, bodyText, desc)
        }
      }

      override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?,
      ) {
        if (request?.isForMainFrame == true) {
          val desc = error?.description?.toString().orEmpty().ifBlank { "Unable to load webpage" }
          viewModel.updateBrowserTabNavigation(
            tabId = tabId,
            isLoading = false,
            errorMessage = "Page failed to load: $desc",
          )
        }
      }

      override fun onReceivedSslError(
        view: WebView?,
        handler: SslErrorHandler?,
        error: SslError?,
      ) {
        handler?.cancel()
        viewModel.updateBrowserTabNavigation(
          tabId = tabId,
          isLoading = false,
          sslWarning = "Blocked an untrusted SSL certificate for security.",
        )
      }
    }
    setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
      viewModel.enqueueBrowserDownload(
        url = url.orEmpty(),
        userAgent = userAgent.orEmpty(),
        contentDisposition = contentDisposition.orEmpty(),
        mimeType = mimeType.orEmpty(),
        contentLength = contentLength,
      )
    }
  }
}

@Composable
private fun BrowserBookmarkRow(
  bookmark: BrowserBookmarkEntity,
  tokens: CosmicThemeTokens,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = tokens.background),
    border = BorderStroke(1.dp, tokens.border),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onOpen),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(Icons.Default.Bookmark, contentDescription = null, tint = tokens.primary)
      Column(modifier = Modifier.weight(1f)) {
        Text(bookmark.title, style = MaterialTheme.typography.bodyMedium, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(bookmark.url, style = MaterialTheme.typography.bodySmall, color = tokens.icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
        Icon(Icons.Default.Delete, contentDescription = "Remove bookmark", tint = tokens.icon)
      }
    }
  }
}

@Composable
private fun BrowserHistoryRow(
  entry: BrowserHistoryEntity,
  tokens: CosmicThemeTokens,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
) {
  val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
  Card(
    colors = CardDefaults.cardColors(containerColor = tokens.background),
    border = BorderStroke(1.dp, tokens.border),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onOpen),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(Icons.Default.History, contentDescription = null, tint = tokens.icon)
      Column(modifier = Modifier.weight(1f)) {
        Text(entry.title, style = MaterialTheme.typography.bodyMedium, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = "${entry.url} • ${fmt.format(Date(entry.visitedAtMs))}",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.icon,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
        Icon(Icons.Default.Delete, contentDescription = "Delete history entry", tint = tokens.icon)
      }
    }
  }
}

@Composable
private fun BrowserDownloadRow(
  download: BrowserDownloadEntity,
  tokens: CosmicThemeTokens,
  onDelete: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = tokens.background),
    border = BorderStroke(1.dp, tokens.border),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(Icons.Default.Download, contentDescription = null, tint = tokens.tertiary)
      Column(modifier = Modifier.weight(1f)) {
        Text(download.fileName, style = MaterialTheme.typography.bodyMedium, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          text = "${download.status} • ${download.url}",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.icon,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
        Icon(Icons.Default.Delete, contentDescription = "Remove download entry", tint = tokens.icon)
      }
    }
  }
}

@Composable
private fun BrowserAiMessageCard(
  msg: BrowserAssistantMessage,
  tokens: CosmicThemeTokens,
  onConfirmPending: (com.example.browser.BrowserDomAction) -> Unit,
) {
  val bg = if (msg.isUser) tokens.primary.copy(alpha = 0.14f) else tokens.background
  val borderColor = if (msg.isUser) tokens.primary.copy(alpha = 0.45f) else tokens.border
  Surface(
    color = bg,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, borderColor),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (msg.isUser) {
        Text(text = msg.text, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
      } else {
        RichResponseFormatter(text = msg.text, tokens = tokens)
      }
      msg.pendingAction?.let { pending ->
        Button(
          onClick = { onConfirmPending(pending) },
          modifier = Modifier.testTag("browser_ai_confirm_action"),
        ) {
          Text("Confirm Action")
        }
      }
    }
  }
}
