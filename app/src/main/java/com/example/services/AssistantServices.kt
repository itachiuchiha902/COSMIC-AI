package com.example.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class TouchVisualPoint(
  val xPx: Float,
  val yPx: Float,
  val label: String,
  val timestampMs: Long = System.currentTimeMillis(),
)

data class ScreenNodeInfo(
  val index: Int,
  val windowTitle: String,
  val packageName: String,
  val text: String,
  val contentDesc: String,
  val hintText: String,
  val stateText: String,
  val viewId: String,
  val className: String,
  val clickable: Boolean,
  val editable: Boolean,
  val scrollable: Boolean,
  val checked: Boolean?,
  val selected: Boolean,
  val enabled: Boolean,
  val bounds: Rect,
)

data class ScreenSnapshot(
  val packageName: String,
  val windowCount: Int,
  val nodes: List<ScreenNodeInfo>,
  val promptSummary: String,
  val capturedAtMs: Long = System.currentTimeMillis(),
)

object AccessibilityBridge {
  private val _connected = MutableStateFlow(false)
  val connected: StateFlow<Boolean> = _connected.asStateFlow()

  private val _touchVisual = MutableStateFlow<TouchVisualPoint?>(null)
  val touchVisual: StateFlow<TouchVisualPoint?> = _touchVisual.asStateFlow()

  private val _latestSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
  val latestSnapshot: StateFlow<ScreenSnapshot?> = _latestSnapshot.asStateFlow()

  private val _latestExternalSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
  val latestExternalSnapshot: StateFlow<ScreenSnapshot?> = _latestExternalSnapshot.asStateFlow()

  private val lastNodesByIndex = ConcurrentHashMap<Int, ScreenNodeInfo>()
  private val lastNodesByBounds = ConcurrentHashMap<Int, AccessibilityNodeInfo>()

  @Volatile
  private var serviceRef: CosmicAccessibilityService? = null

  @Volatile
  private var stopRequested = false

  @Volatile
  private var lastAutoCaptureMs = 0L

  fun attach(service: CosmicAccessibilityService) {
    serviceRef = service
    _connected.value = true
    refreshSnapshotThrottled(force = true)
  }

  fun detach() {
    serviceRef = null
    _connected.value = false
    lastNodesByIndex.clear()
    lastNodesByBounds.clear()
  }

  fun isAccessibilityEnabledInSystem(context: Context): Boolean {
    if (_connected.value && serviceRef != null) return true
    val enabledServices = runCatching {
      Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    }.getOrNull().orEmpty()
    val expected = ComponentName(context, CosmicAccessibilityService::class.java).flattenToString()
    val shortExpected = ComponentName(context, CosmicAccessibilityService::class.java).flattenToShortString()
    return enabledServices.split(':').any { entry ->
      entry.equals(expected, ignoreCase = true) ||
        entry.equals(shortExpected, ignoreCase = true) ||
        entry.endsWith("/${CosmicAccessibilityService::class.java.name}", ignoreCase = true)
    }
  }

  fun resetStopFlag() {
    stopRequested = false
  }

  fun isStopRequested(): Boolean = stopRequested

  fun emergencyStop() {
    stopRequested = true
  }

  fun onAccessibilityWindowEvent() {
    refreshSnapshotThrottled(force = false)
  }

  fun refreshSnapshotNow(): ScreenSnapshot? = dumpScreenSnapshot(skipOwnOverlay = true)

  fun getBestScreenSnapshot(preferExternal: Boolean = true): ScreenSnapshot? {
    val svc = serviceRef ?: return _latestExternalSnapshot.value ?: _latestSnapshot.value
    val ownPkg = svc.packageName
    val fresh = dumpScreenSnapshot(skipOwnOverlay = true)
    if (fresh != null && (!preferExternal || (fresh.packageName.isNotBlank() && fresh.packageName != ownPkg))) {
      return fresh
    }
    val ext = _latestExternalSnapshot.value
    val recentExternal = ext != null && (System.currentTimeMillis() - ext.capturedAtMs) < 120_000L
    return if (preferExternal && recentExternal) ext else (fresh ?: _latestSnapshot.value)
  }

  private fun refreshSnapshotThrottled(force: Boolean) {
    val now = System.currentTimeMillis()
    if (!force && now - lastAutoCaptureMs < 350L) return
    lastAutoCaptureMs = now
    runCatching {
      dumpScreenSnapshot(skipOwnOverlay = true)
    }
  }

  fun dumpScreenSnapshot(skipOwnOverlay: Boolean = true): ScreenSnapshot? {
    val svc = serviceRef ?: return null
    val ownPkg = svc.packageName
    val collected = mutableListOf<ScreenNodeInfo>()
    lastNodesByIndex.clear()
    lastNodesByBounds.clear()

    val windowRoots = collectReadableRoots(svc, ownPkg, skipOwnOverlay)
    if (windowRoots.isEmpty()) {
      return null
    }

    val seenBoundsKeys = HashSet<String>(200)
    var primaryPackage = ""

    for ((winLabel, root) in windowRoots) {
      val winPkg = root.packageName?.toString()?.trim().orEmpty()
      if (primaryPackage.isBlank() && winPkg.isNotBlank() && (!skipOwnOverlay || winPkg != ownPkg)) {
        primaryPackage = winPkg
      }

      val windowNodes = mutableListOf<ScreenNodeInfo>()
      fun walk(node: AccessibilityNodeInfo?, depth: Int) {
        if (node == null || depth > 42 || (collected.size + windowNodes.size) >= 180) return
        val visible = runCatching { node.isVisibleToUser }.getOrDefault(true)
        if (!visible) return

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() > 3 && bounds.height() > 3) {
          val isPwd = node.isPassword
          val txt = if (isPwd) "[protected password]" else node.text?.toString()?.trim().orEmpty()
          val desc = if (isPwd) "" else node.contentDescription?.toString()?.trim().orEmpty()
          val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isPwd) {
            node.hintText?.toString()?.trim().orEmpty()
          } else ""
          val stateDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.stateDescription?.toString()?.trim().orEmpty()
          } else ""
          val vid = node.viewIdResourceName?.substringAfterLast("/")?.trim().orEmpty()
          val cls = node.className?.toString()?.substringAfterLast(".")?.trim().orEmpty()

          val hasLabel = txt.isNotBlank() || desc.isNotBlank() || hint.isNotBlank() || stateDesc.isNotBlank()
          val isInteractive = node.isClickable || node.isEditable || node.isScrollable || node.isCheckable
          val meaningful = (hasLabel || isInteractive) &&
            !(cls in listOf("FrameLayout", "LinearLayout", "RelativeLayout", "ConstraintLayout", "ViewGroup", "View") && !hasLabel && !node.isClickable && !node.isScrollable)

          if (meaningful) {
            val dedupKey = "${bounds.left}:${bounds.top}:${bounds.right}:${bounds.bottom}:${txt.take(20)}:${desc.take(20)}"
            if (seenBoundsKeys.add(dedupKey)) {
              val checkedState = if (node.isCheckable) node.isChecked else null
              val info = ScreenNodeInfo(
                index = 0, // assigned after spatial sort
                windowTitle = winLabel,
                packageName = winPkg,
                text = txt.take(140),
                contentDesc = desc.take(120),
                hintText = hint.take(60),
                stateText = stateDesc.take(40),
                viewId = vid.take(40),
                className = cls.take(30),
                clickable = node.isClickable,
                editable = node.isEditable,
                scrollable = node.isScrollable,
                checked = checkedState,
                selected = node.isSelected,
                enabled = node.isEnabled,
                bounds = bounds,
              )
              windowNodes.add(info)
            }
          }
        }

        for (i in 0 until node.childCount) {
          val child = node.getChild(i) ?: continue
          walk(child, depth + 1)
          if ((collected.size + windowNodes.size) >= 180) break
        }
      }

      walk(root, 0)

      // Sort spatially top-to-bottom (row quantized by 18px), then left-to-right
      windowNodes.sortWith(compareBy<ScreenNodeInfo> { it.bounds.top / 18 }.thenBy { it.bounds.left })
      collected.addAll(windowNodes)
      if (collected.size >= 180) break
    }

    val indexedNodes = collected.mapIndexed { i, n ->
      val idx = i + 1
      val updated = n.copy(index = idx)
      lastNodesByIndex[idx] = updated
      updated
    }

    if (primaryPackage.isBlank()) {
      primaryPackage = indexedNodes.firstOrNull { it.packageName.isNotBlank() }?.packageName.orEmpty()
    }

    val summary = buildString {
      appendLine("Active App Package: ${primaryPackage.ifBlank { "unknown" }}")
      appendLine("Scanned Windows: ${windowRoots.size} | Detected Elements: ${indexedNodes.size}")
      if (indexedNodes.isEmpty()) {
        appendLine("(No readable UI elements exposed on current screen.)")
      } else {
        var lastWindow = ""
        indexedNodes.forEach { n ->
          if (n.windowTitle.isNotBlank() && n.windowTitle != lastWindow) {
            lastWindow = n.windowTitle
            appendLine("--- Window: $lastWindow (${n.packageName}) ---")
          }
          val flags = buildList {
            if (n.clickable) add("tap")
            if (n.editable) add("input")
            if (n.scrollable) add("scroll")
            if (n.checked != null) add(if (n.checked) "checked" else "unchecked")
            if (n.selected) add("selected")
            if (!n.enabled) add("disabled")
          }.joinToString(",")
          val label = listOfNotNull(
            n.text.takeIf { it.isNotBlank() },
            n.contentDesc.takeIf { it.isNotBlank() && it != n.text }?.let { "desc:$it" },
            n.hintText.takeIf { it.isNotBlank() && it != n.text }?.let { "hint:$it" },
            n.stateText.takeIf { it.isNotBlank() }?.let { "state:$it" },
            n.viewId.takeIf { it.isNotBlank() && n.text.isBlank() && n.contentDesc.isBlank() }?.let { "#$it" },
          ).joinToString(" | ")
          appendLine("[${n.index}] (${n.className}${if (flags.isNotBlank()) " $flags" else ""}) $label @(${n.bounds.centerX()},${n.bounds.centerY()})")
        }
      }
    }

    val snapshot = ScreenSnapshot(
      packageName = primaryPackage,
      windowCount = windowRoots.size,
      nodes = indexedNodes,
      promptSummary = summary,
    )
    _latestSnapshot.value = snapshot
    if (primaryPackage.isNotBlank() && primaryPackage != ownPkg && indexedNodes.isNotEmpty()) {
      _latestExternalSnapshot.value = snapshot
    }
    return snapshot
  }

  private fun collectReadableRoots(
    svc: CosmicAccessibilityService,
    ownPkg: String,
    skipOwnOverlay: Boolean,
  ): List<Pair<String, AccessibilityNodeInfo>> {
    val roots = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
    val windows = runCatching { svc.windows }.getOrNull().orEmpty()

    // Prefer real foreground app windows & system dialogs, skipping COSMIC overlay windows if underlying app exists
    val sortedWindows = windows.sortedWith(
      compareBy<AccessibilityWindowInfo> {
        when (it.type) {
          AccessibilityWindowInfo.TYPE_APPLICATION -> 0
          AccessibilityWindowInfo.TYPE_SYSTEM -> 1
          AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER -> 2
          else -> 3
        }
      }.thenByDescending { it.isFocused || it.isActive },
    )

    val hasExternalApp = sortedWindows.any { w ->
      val p = runCatching { w.root?.packageName?.toString() }.getOrNull().orEmpty()
      p.isNotBlank() && p != ownPkg && w.type == AccessibilityWindowInfo.TYPE_APPLICATION
    }

    for (win in sortedWindows) {
      val r = runCatching { win.root }.getOrNull() ?: continue
      val pkg = r.packageName?.toString().orEmpty()
      val isOwnFloatingOverlay = skipOwnOverlay &&
        pkg == ownPkg &&
        (win.type != AccessibilityWindowInfo.TYPE_APPLICATION || hasExternalApp)
      if (isOwnFloatingOverlay) continue
      val title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        win.title?.toString()?.takeIf { it.isNotBlank() }
      } else null
      val label = title ?: when (win.type) {
        AccessibilityWindowInfo.TYPE_APPLICATION -> "App Screen"
        AccessibilityWindowInfo.TYPE_SYSTEM -> "System Window"
        AccessibilityWindowInfo.TYPE_INPUT_METHOD -> "Keyboard"
        AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY -> "Overlay"
        else -> "Window"
      }
      roots.add(label to r)
    }

    if (roots.isEmpty()) {
      val fallbackRoot = runCatching { svc.rootInActiveWindow }.getOrNull()
      if (fallbackRoot != null) {
        roots.add("Active Window" to fallbackRoot)
      }
    }

    return roots
  }

  suspend fun takeScreenCaptureBase64(): String? {
    val svc = serviceRef ?: return null
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

    val bitmap = withTimeoutOrNull(2400L) {
      suspendCancellableCoroutine<Bitmap?> { cont ->
        runCatching {
          svc.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            ContextCompat.getMainExecutor(svc),
            object : AccessibilityService.TakeScreenshotCallback {
              override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                val bmp = runCatching {
                  val hw = screenshot.hardwareBuffer
                  val colorSpace = screenshot.colorSpace
                  val wrapped = Bitmap.wrapHardwareBuffer(hw, colorSpace)
                  val sw = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                  wrapped?.recycle()
                  hw.close()
                  sw
                }.getOrNull()
                if (cont.isActive) cont.resume(bmp)
              }

              override fun onFailure(errorCode: Int) {
                if (cont.isActive) cont.resume(null)
              }
            },
          )
        }.onFailure {
          if (cont.isActive) cont.resume(null)
        }
      }
    } ?: return null

    return withContext(Dispatchers.IO) {
      runCatching {
        val maxDim = 960
        val scale = if (bitmap.width > maxDim || bitmap.height > maxDim) {
          minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
        } else 1f
        val finalBmp = if (scale < 0.99f) {
          Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
          ).also { bitmap.recycle() }
        } else bitmap

        val baos = ByteArrayOutputStream()
        finalBmp.compress(Bitmap.CompressFormat.JPEG, 74, baos)
        finalBmp.recycle()
        Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
      }.getOrNull()
    }
  }

  private val mainHandler = Handler(Looper.getMainLooper())

  fun performBack(): Boolean = serviceRef?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) == true
  fun performHome(): Boolean = serviceRef?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) == true
  fun performRecents(): Boolean = serviceRef?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) == true
  fun openNotifications(): Boolean = serviceRef?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) == true

  fun tapNodeByIndex(index: Int): Boolean {
    val info = lastNodesByIndex[index] ?: return false
    return tapNodeInfo(info)
  }

  fun tapNodeInfo(info: ScreenNodeInfo): Boolean {
    val svc = serviceRef ?: return false
    val label = info.text.ifBlank { info.contentDesc }.ifBlank { info.hintText }.ifBlank { "Node ${info.index}" }
    val roots = collectReadableRoots(svc, svc.packageName, skipOwnOverlay = true)
    for ((_, root) in roots) {
      val hit = findNodeMatchingBounds(root, info.bounds)
      if (hit != null) {
        var cur: AccessibilityNodeInfo? = hit
        while (cur != null) {
          if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            _touchVisual.value = TouchVisualPoint(info.bounds.centerX().toFloat(), info.bounds.centerY().toFloat(), label.take(24))
            return true
          }
          cur = cur.parent
        }
      }
    }
    return tapCoordinates(info.bounds.centerX().toFloat(), info.bounds.centerY().toFloat(), label)
  }

  fun tapPercentCoordinates(xPercent: Float, yPercent: Float, label: String = "Tap"): Boolean {
    val svc = serviceRef ?: return false
    val dm = svc.resources.displayMetrics
    val xPx = (dm.widthPixels * (xPercent.coerceIn(1f, 99f) / 100f))
    val yPx = (dm.heightPixels * (yPercent.coerceIn(1f, 99f) / 100f))
    return tapCoordinates(xPx, yPx, label)
  }

  fun tapCoordinates(xPx: Float, yPx: Float, label: String = "Tap"): Boolean {
    val svc = serviceRef ?: return false
    val dm = svc.resources.displayMetrics
    val safeX = xPx.coerceIn(2f, (dm.widthPixels - 2).toFloat().coerceAtLeast(2f))
    val safeY = yPx.coerceIn(2f, (dm.heightPixels - 2).toFloat().coerceAtLeast(2f))
    val path = Path().apply { moveTo(safeX, safeY) }
    _touchVisual.value = TouchVisualPoint(safeX, safeY, label.take(24))
    val stroke = GestureDescription.StrokeDescription(path, 0L, 70L)
    return dispatchGestureWithPassthrough(svc, GestureDescription.Builder().addStroke(stroke).build())
  }

  private fun dispatchGestureWithPassthrough(
    svc: CosmicAccessibilityService,
    gesture: GestureDescription,
  ): Boolean {
    OverlayStateBridge.setAutomationPassthrough(true)
    val dispatched = svc.dispatchGesture(
      gesture,
      object : AccessibilityService.GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) {
          OverlayStateBridge.setAutomationPassthrough(false)
        }

        override fun onCancelled(gestureDescription: GestureDescription?) {
          OverlayStateBridge.setAutomationPassthrough(false)
        }
      },
      mainHandler,
    )
    if (!dispatched) {
      OverlayStateBridge.setAutomationPassthrough(false)
    } else {
      mainHandler.postDelayed({ OverlayStateBridge.setAutomationPassthrough(false) }, 450L)
    }
    return dispatched
  }

  fun typeTextIntoNode(index: Int?, query: String, textToType: String): Boolean {
    val info = index?.let { lastNodesByIndex[it] }
    return typeTextIntoTarget(info, query, textToType, sendAfter = false)
  }

  fun typeTextIntoTarget(
    nodeInfo: ScreenNodeInfo?,
    query: String,
    textToType: String,
    sendAfter: Boolean = false,
  ): Boolean {
    val svc = serviceRef ?: return false
    val roots = collectReadableRoots(svc, svc.packageName, skipOwnOverlay = true)
    var targetNode: AccessibilityNodeInfo? = null
    for ((_, root) in roots) {
      if (nodeInfo != null) {
        targetNode = findNodeMatchingBounds(root, nodeInfo.bounds)
      }
      if (targetNode == null && query.isNotBlank()) {
        targetNode = findNodeByText(root, query, preferEditable = true)
      }
      if (targetNode == null) {
        targetNode = findFirstEditableNode(root)
      }
      if (targetNode != null) break
    }
    if (targetNode == null) return false

    val b = Rect()
    targetNode.getBoundsInScreen(b)
    _touchVisual.value = TouchVisualPoint(b.centerX().toFloat(), b.centerY().toFloat(), "Type: ${textToType.take(18)}")
    targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    val args = Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, textToType)
    }
    val typed = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

    if (sendAfter) {
      var sent = false
      for ((_, root) in collectReadableRoots(svc, svc.packageName, skipOwnOverlay = true)) {
        val sendBtn = findSendButtonNode(root)
        if (sendBtn != null) {
          var cur: AccessibilityNodeInfo? = sendBtn
          while (cur != null) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
              sent = true
              break
            }
            cur = cur.parent
          }
          if (!sent) {
            val sb = Rect()
            sendBtn.getBoundsInScreen(sb)
            sent = tapCoordinates(sb.centerX().toFloat(), sb.centerY().toFloat(), "Send")
          }
          if (sent) break
        }
      }
      if (!sent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching { targetNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) }
      }
    }
    return typed
  }

  fun scrollDown(): Boolean {
    val svc = serviceRef ?: return false
    val dm = svc.resources.displayMetrics
    val x = dm.widthPixels * 0.5f
    val path = Path().apply {
      moveTo(x, dm.heightPixels * 0.72f)
      lineTo(x, dm.heightPixels * 0.28f)
    }
    _touchVisual.value = TouchVisualPoint(x, dm.heightPixels * 0.5f, "Scroll Down")
    val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
    return dispatchGestureWithPassthrough(svc, GestureDescription.Builder().addStroke(stroke).build())
  }

  fun scrollUp(): Boolean {
    val svc = serviceRef ?: return false
    val dm = svc.resources.displayMetrics
    val x = dm.widthPixels * 0.5f
    val path = Path().apply {
      moveTo(x, dm.heightPixels * 0.30f)
      lineTo(x, dm.heightPixels * 0.74f)
    }
    _touchVisual.value = TouchVisualPoint(x, dm.heightPixels * 0.5f, "Scroll Up")
    val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
    return dispatchGestureWithPassthrough(svc, GestureDescription.Builder().addStroke(stroke).build())
  }

  fun swipeHorizontal(leftToRight: Boolean): Boolean {
    val svc = serviceRef ?: return false
    val dm = svc.resources.displayMetrics
    val y = dm.heightPixels * 0.5f
    val startX = if (leftToRight) dm.widthPixels * 0.16f else dm.widthPixels * 0.84f
    val endX = if (leftToRight) dm.widthPixels * 0.84f else dm.widthPixels * 0.16f
    val path = Path().apply {
      moveTo(startX, y)
      lineTo(endX, y)
    }
    _touchVisual.value = TouchVisualPoint(endX, y, if (leftToRight) "Swipe Right" else "Swipe Left")
    val stroke = GestureDescription.StrokeDescription(path, 0L, 240L)
    return dispatchGestureWithPassthrough(svc, GestureDescription.Builder().addStroke(stroke).build())
  }

  fun tapNodeContaining(query: String): Boolean {
    val svc = serviceRef ?: return false
    val cleanQuery = query.trim()
    if (cleanQuery.isBlank()) return false
    val roots = collectReadableRoots(svc, svc.packageName, skipOwnOverlay = true)
    var target: AccessibilityNodeInfo? = null
    for ((_, root) in roots) {
      target = findNodeByText(root, cleanQuery, preferEditable = false)
      if (target != null) break
    }
    if (target == null) {
      val tokens = cleanQuery.split(Regex("\\s+")).filter { it.length >= 3 }
      for (tok in tokens) {
        for ((_, root) in roots) {
          target = findNodeByText(root, tok, preferEditable = false)
          if (target != null) break
        }
        if (target != null) break
      }
    }
    if (target == null) return false

    val b = Rect()
    target.getBoundsInScreen(b)
    _touchVisual.value = TouchVisualPoint(b.centerX().toFloat(), b.centerY().toFloat(), "Tap $cleanQuery")
    var current: AccessibilityNodeInfo? = target
    while (current != null) {
      if (current.isClickable) {
        if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
      }
      current = current.parent
    }
    return tapCoordinates(b.centerX().toFloat(), b.centerY().toFloat(), cleanQuery)
  }

  private fun findSendButtonNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    val sendLabels = listOf("send", "reply", "post", "submit", "भेजें", "भेजो", "ارسال", "إرسال", "enviar", "envoyer")
    val vid = root.viewIdResourceName?.lowercase().orEmpty()
    val txt = root.text?.toString()?.lowercase().orEmpty()
    val desc = root.contentDescription?.toString()?.lowercase().orEmpty()
    if (root.isClickable && (
        vid.contains("send") ||
        sendLabels.any { txt == it || desc == it || desc.startsWith("$it ") }
      )
    ) {
      return root
    }
    for (i in 0 until root.childCount) {
      val child = root.getChild(i) ?: continue
      val hit = findSendButtonNode(child)
      if (hit != null) return hit
    }
    return null
  }

  private fun findNodeMatchingBounds(node: AccessibilityNodeInfo, targetBounds: Rect): AccessibilityNodeInfo? {
    val b = Rect()
    node.getBoundsInScreen(b)
    if (b == targetBounds) return node
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val hit = findNodeMatchingBounds(child, targetBounds)
      if (hit != null) return hit
    }
    return null
  }

  private fun findFirstEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    if (node.isEditable && runCatching { node.isVisibleToUser }.getOrDefault(true)) return node
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val hit = findFirstEditableNode(child)
      if (hit != null) return hit
    }
    return null
  }

  private fun findNodeByText(
    node: AccessibilityNodeInfo,
    query: String,
    preferEditable: Boolean,
  ): AccessibilityNodeInfo? {
    val txt = node.text?.toString().orEmpty()
    val desc = node.contentDescription?.toString().orEmpty()
    val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString().orEmpty() else ""
    val vid = node.viewIdResourceName?.substringAfterLast("/")?.orEmpty().orEmpty()
    val matches = txt.contains(query, ignoreCase = true) ||
      desc.contains(query, ignoreCase = true) ||
      hint.contains(query, ignoreCase = true) ||
      vid.contains(query, ignoreCase = true)
    if (matches && (!preferEditable || node.isEditable)) {
      return node
    }
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val match = findNodeByText(child, query, preferEditable)
      if (match != null) return match
    }
    if (matches) return node
    return null
  }
}

class CosmicAccessibilityService : AccessibilityService() {
  override fun onServiceConnected() {
    super.onServiceConnected()
    AccessibilityBridge.attach(this)
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    AccessibilityBridge.onAccessibilityWindowEvent()
  }

  override fun onInterrupt() {}

  override fun onUnbind(intent: Intent?): Boolean {
    AccessibilityBridge.detach()
    return super.onUnbind(intent)
  }
}

class CosmicVoiceForegroundService : Service() {
  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    ensureChannel()
    val pendingIntent = PendingIntent.getActivity(
      this,
      102,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_cosmic_orb_notif)
      .setContentTitle("COSMIC AI Voice Active")
      .setContentText("Always-on voice & barge-in interruption ready.")
      .setOngoing(true)
      .setContentIntent(pendingIntent)
      .build()
    startForeground(NOTIF_ID, notification)
    return START_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(NotificationManager::class.java) ?: return
      if (nm.getNotificationChannel(CHANNEL_ID) == null) {
        nm.createNotificationChannel(
          NotificationChannel(
            CHANNEL_ID,
            "COSMIC Continuous Voice",
            NotificationManager.IMPORTANCE_LOW,
          ),
        )
      }
    }
  }

  companion object {
    private const val CHANNEL_ID = "cosmic_voice_fgs"
    private const val NOTIF_ID = 4102
  }
}
