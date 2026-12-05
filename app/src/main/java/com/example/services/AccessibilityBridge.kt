package com.example.services

import android.graphics.Bitmap
import android.graphics.Rect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScreenNodeInfo(
  val text: String,
  val className: String,
  val viewId: String,
  val clickable: Boolean,
  val editable: Boolean,
  val bounds: Rect,
)

data class DeviceActionLog(
  val timestampMs: Long,
  val actionType: String,
  val detail: String,
  val success: Boolean,
)

enum class TouchVisualType {
  CURSOR_MOVE,
  TAP_RIPPLE,
  SCROLL_SWIPE,
  TYPING,
}

data class TouchVisualEvent(
  val id: Long = System.currentTimeMillis(),
  val type: TouchVisualType,
  val x: Float,
  val y: Float,
  val label: String = "",
)

object AccessibilityBridge {
  private val _isConnected = MutableStateFlow(false)
  val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

  private val _isPaused = MutableStateFlow(false)
  val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

  private val _emergencyStopped = MutableStateFlow(false)
  val emergencyStopped: StateFlow<Boolean> = _emergencyStopped.asStateFlow()

  private val _currentPackage = MutableStateFlow("")
  val currentPackage: StateFlow<String> = _currentPackage.asStateFlow()

  private val _detectedNodes = MutableStateFlow<List<ScreenNodeInfo>>(emptyList())
  val detectedNodes: StateFlow<List<ScreenNodeInfo>> = _detectedNodes.asStateFlow()

  private val _actionHistory = MutableStateFlow<List<DeviceActionLog>>(emptyList())
  val actionHistory: StateFlow<List<DeviceActionLog>> = _actionHistory.asStateFlow()

  private val _touchVisual = MutableStateFlow<TouchVisualEvent?>(null)
  val touchVisual: StateFlow<TouchVisualEvent?> = _touchVisual.asStateFlow()

  @Volatile
  internal var serviceRef: CosmicAccessibilityService? = null

  fun onServiceConnected(service: CosmicAccessibilityService?) {
    serviceRef = service
    _isConnected.value = service != null
  }

  fun updateScreenSnapshot(packageName: String, nodes: List<ScreenNodeInfo>) {
    _currentPackage.value = packageName
    _detectedNodes.value = nodes
  }

  fun setPaused(paused: Boolean) {
    _isPaused.value = paused
    logAction("CONTROL", if (paused) "Automation paused" else "Automation resumed", true)
  }

  fun emergencyStop() {
    _emergencyStopped.value = true
    _isPaused.value = true
    _touchVisual.value = null
    logAction("EMERGENCY_STOP", "Stopped all pending phone control actions", true)
  }

  fun resetStopFlag() {
    _emergencyStopped.value = false
    _isPaused.value = false
  }

  fun emitVisual(event: TouchVisualEvent?) {
    _touchVisual.value = event
  }

  fun logAction(type: String, detail: String, success: Boolean) {
    val entry = DeviceActionLog(System.currentTimeMillis(), type, detail, success)
    _actionHistory.value = (listOf(entry) + _actionHistory.value).take(40)
  }

  fun refreshScreenTree(): List<ScreenNodeInfo> {
    serviceRef?.inspectActiveWindow()
    return _detectedNodes.value
  }

  fun tapAt(x: Float, y: Float, label: String = "Tap"): Boolean {
    if (_emergencyStopped.value || _isPaused.value) return false
    val svc = serviceRef ?: return false
    emitVisual(TouchVisualEvent(type = TouchVisualType.TAP_RIPPLE, x = x, y = y, label = label))
    return svc.dispatchTap(x, y, label)
  }

  fun tapNodeMatching(query: String): Boolean {
    if (_emergencyStopped.value || _isPaused.value) return false
    val svc = serviceRef ?: return false
    val match = _detectedNodes.value.firstOrNull {
      it.text.contains(query, ignoreCase = true) || it.viewId.contains(query, ignoreCase = true)
    } ?: return false
    val cx = match.bounds.exactCenterX()
    val cy = match.bounds.exactCenterY()
    emitVisual(TouchVisualEvent(type = TouchVisualType.TAP_RIPPLE, x = cx, y = cy, label = "Tap ${match.text}"))
    return svc.dispatchTap(cx, cy, match.text)
  }

  fun typeIntoFocusedOrFirstField(text: String): Boolean {
    if (_emergencyStopped.value || _isPaused.value) return false
    val svc = serviceRef ?: return false
    val target = _detectedNodes.value.firstOrNull { it.editable }
    val x = target?.bounds?.exactCenterX() ?: 540f
    val y = target?.bounds?.exactCenterY() ?: 900f
    emitVisual(TouchVisualEvent(type = TouchVisualType.TYPING, x = x, y = y, label = "Typing..."))
    return svc.inputText(text)
  }

  fun scrollScreen(forward: Boolean): Boolean {
    if (_emergencyStopped.value || _isPaused.value) return false
    val svc = serviceRef ?: return false
    emitVisual(
      TouchVisualEvent(
        type = TouchVisualType.SCROLL_SWIPE,
        x = 540f,
        y = if (forward) 1400f else 600f,
        label = if (forward) "Scroll Down" else "Scroll Up",
      ),
    )
    return svc.dispatchScroll(forward)
  }

  fun navigateGlobal(globalAction: Int, label: String): Boolean {
    if (_emergencyStopped.value || _isPaused.value) return false
    val svc = serviceRef ?: return false
    val ok = svc.performGlobalAction(globalAction)
    logAction("GLOBAL", label, ok)
    return ok
  }

  suspend fun captureScreenBitmap(): Bitmap? {
    val svc = serviceRef ?: return null
    return svc.captureScreenshotSuspend()
  }
}
