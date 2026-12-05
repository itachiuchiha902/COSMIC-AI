package com.example.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class CosmicAccessibilityService : AccessibilityService() {

  override fun onServiceConnected() {
    super.onServiceConnected()
    AccessibilityBridge.onServiceConnected(this)
    inspectActiveWindow()
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    inspectActiveWindow()
  }

  override fun onInterrupt() {
    AccessibilityBridge.setPaused(true)
  }

  override fun onDestroy() {
    AccessibilityBridge.onServiceConnected(null)
    super.onDestroy()
  }

  fun inspectActiveWindow() {
    val root = rootInActiveWindow ?: return
    val pkg = root.packageName?.toString().orEmpty()
    val collected = mutableListOf<ScreenNodeInfo>()
    collectNodes(root, collected, maxNodes = 80)
    AccessibilityBridge.updateScreenSnapshot(pkg, collected)
  }

  private fun collectNodes(node: AccessibilityNodeInfo, out: MutableList<ScreenNodeInfo>, maxNodes: Int) {
    if (out.size >= maxNodes) return
    val text = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
    val rect = Rect()
    node.getBoundsInScreen(rect)
    if ((text.isNotEmpty() || node.isClickable || node.isEditable) && !rect.isEmpty) {
      out.add(
        ScreenNodeInfo(
          text = text.ifEmpty { node.className?.toString()?.substringAfterLast('.') ?: "Control" },
          className = node.className?.toString()?.substringAfterLast('.') ?: "",
          viewId = node.viewIdResourceName ?: "",
          clickable = node.isClickable,
          editable = node.isEditable,
          bounds = rect,
        ),
      )
    }
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      collectNodes(child, out, maxNodes)
    }
  }

  fun dispatchTap(x: Float, y: Float, label: String): Boolean {
    val path = Path().apply { moveTo(x, y) }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    val dispatched = dispatchGesture(
      gesture,
      object : GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) {
          AccessibilityBridge.logAction("TAP", "$label at (${x.toInt()}, ${y.toInt()})", true)
        }

        override fun onCancelled(gestureDescription: GestureDescription?) {
          AccessibilityBridge.logAction("TAP", "Cancelled $label", false)
        }
      },
      null,
    )
    return dispatched
  }

  fun dispatchScroll(forward: Boolean): Boolean {
    val path = Path().apply {
      if (forward) {
        moveTo(540f, 1450f)
        lineTo(540f, 550f)
      } else {
        moveTo(540f, 550f)
        lineTo(540f, 1450f)
      }
    }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 380L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    val ok = dispatchGesture(gesture, null, null)
    AccessibilityBridge.logAction("SCROLL", if (forward) "Scroll Down" else "Scroll Up", ok)
    return ok
  }

  fun inputText(text: String): Boolean {
    val root = rootInActiveWindow ?: return false
    val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findFirstEditable(root)
    if (focused == null) {
      AccessibilityBridge.logAction("TYPE", "No editable text field found", false)
      return false
    }
    val args = Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
    }
    val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    AccessibilityBridge.logAction("TYPE", "Entered ${text.take(32)}", ok)
    return ok
  }

  private fun findFirstEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    if (node.isEditable) return node
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val found = findFirstEditable(child)
      if (found != null) return found
    }
    return null
  }

  suspend fun captureScreenshotSuspend(): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    return suspendCancellableCoroutine { cont ->
      takeScreenshot(
        Display.DEFAULT_DISPLAY,
        mainExecutor,
        object : TakeScreenshotCallback {
          override fun onSuccess(screenshot: ScreenshotResult) {
            val bmp = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
              ?.copy(Bitmap.Config.ARGB_8888, false)
            screenshot.hardwareBuffer.close()
            AccessibilityBridge.logAction("SCREENSHOT", "Captured screen for AI vision", bmp != null)
            cont.resume(bmp)
          }

          override fun onFailure(errorCode: Int) {
            AccessibilityBridge.logAction("SCREENSHOT", "Failed with code $errorCode", false)
            cont.resume(null)
          }
        },
      )
    }
  }
}
