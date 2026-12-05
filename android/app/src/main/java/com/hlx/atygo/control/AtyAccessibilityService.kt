package com.hlx.atygo.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.InputMethod
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Base64
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi
import com.hlx.atygo.model.UiNodeRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

class AtyAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AtyAccessibilityService? = null
            private set

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        private val _imeAttached = MutableStateFlow(false)
        val imeAttached: StateFlow<Boolean> = _imeAttached.asStateFlow()

        @Volatile
        var currentForegroundPackage: String = ""
            private set

        private val nodeCache = ConcurrentHashMap<String, UiNodeRecord>()
        private val rawNodeBounds = ConcurrentHashMap<String, Rect>()

        fun getCachedNode(nodeId: String): UiNodeRecord? = nodeCache[nodeId]

        fun isPasswordInputType(inputType: Int): Boolean {
            val klass = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            if (klass == InputType.TYPE_CLASS_TEXT) {
                return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            }
            if (klass == InputType.TYPE_CLASS_NUMBER) {
                return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            return false
        }
    }

    @Volatile
    private var imeInstance: Any? = null

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private inner class AtyInputMethod(service: AccessibilityService) : InputMethod(service) {
        override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
            super.onStartInput(attribute, restarting)
            _imeAttached.value = true
        }

        override fun onFinishInput() {
            super.onFinishInput()
            _imeAttached.value = false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _running.value = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val info = serviceInfo
                if (info != null && (info.flags and AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR) == 0) {
                    info.flags = info.flags or AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR
                    serviceInfo = info
                }
            } catch (_: Throwable) {
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreateInputMethod(): InputMethod {
        val ime = AtyInputMethod(this)
        imeInstance = ime
        return ime
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            currentForegroundPackage = pkg
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        imeInstance = null
        _running.value = false
        _imeAttached.value = false
    }

    fun isImeSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun isImeConnectionActive(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val ime = (imeInstance as? InputMethod) ?: inputMethod ?: return false
        return ime.currentInputConnection != null && ime.currentInputStarted
    }

    fun dumpScreenTree(maxNodes: Int = 160, includeNonInteractive: Boolean = false): JSONObject {
        val root = rootInActiveWindow ?: return JSONObject()
            .put("package", currentForegroundPackage)
            .put("node_count", 0)
            .put("nodes", org.json.JSONArray())

        val pkg = root.packageName?.toString() ?: currentForegroundPackage
        if (pkg.isNotBlank()) currentForegroundPackage = pkg

        val collected = mutableListOf<UiNodeRecord>()
        nodeCache.clear()
        rawNodeBounds.clear()

        var seq = 1
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || collected.size >= maxNodes || depth > 28) return
            if (!node.isVisibleToUser) return

            val rect = Rect()
            node.getBoundsInScreen(rect)
            val validBounds = rect.width() > 0 && rect.height() > 0

            val isPass = node.isPassword
            val text = UiTreeSerializer.sanitizeText(node.text?.toString(), isPass)
            val desc = UiTreeSerializer.sanitizeText(node.contentDescription?.toString(), isPass)
            val keep = validBounds && UiTreeSerializer.shouldKeepNode(
                text = text,
                contentDesc = desc,
                clickable = node.isClickable,
                editable = node.isEditable,
                scrollable = node.isScrollable,
                includeNonInteractive = includeNonInteractive,
            )

            if (keep) {
                val id = "n${seq++}"
                val rec = UiNodeRecord(
                    nodeId = id,
                    className = node.className?.toString() ?: "",
                    text = text,
                    contentDesc = desc,
                    viewId = node.viewIdResourceName ?: "",
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                    clickable = node.isClickable,
                    editable = node.isEditable,
                    scrollable = node.isScrollable,
                    focused = node.isFocused,
                    password = isPass,
                )
                collected.add(rec)
                nodeCache[id] = rec
                rawNodeBounds[id] = Rect(rect)
            }

            for (i in 0 until node.childCount) {
                if (collected.size >= maxNodes) break
                val child = node.getChild(i)
                walk(child, depth + 1)
            }
        }

        walk(root, 0)

        val metrics = resources.displayMetrics
        return JSONObject()
            .put("package", pkg)
            .put("screen_width", metrics.widthPixels)
            .put("screen_height", metrics.heightPixels)
            .put("node_count", collected.size)
            .put("nodes", UiTreeSerializer.toJsonArray(collected))
    }

    fun findNodeByText(query: String): UiNodeRecord? {
        if (nodeCache.isEmpty()) {
            dumpScreenTree(200, false)
        }
        val q = query.trim().lowercase()
        val exact = nodeCache.values.firstOrNull {
            it.text.lowercase() == q || it.contentDesc.lowercase() == q
        }
        if (exact != null) return exact
        return nodeCache.values.firstOrNull {
            it.text.lowercase().contains(q) || it.contentDesc.lowercase().contains(q)
        }
    }

    suspend fun captureRawBitmap(): Result<Bitmap> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(UnsupportedOperationException("需要 Android 11+ 以支持无障碍原生截图"))
        }
        val deferred = CompletableDeferred<Result<Bitmap>>()
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    try {
                        val hwBuf = screenshot.hardwareBuffer
                        val cs = screenshot.colorSpace
                        val wrapped = Bitmap.wrapHardwareBuffer(hwBuf, cs)
                        hwBuf.close()
                        if (wrapped == null) {
                            deferred.complete(Result.failure(IllegalStateException("截图缓冲区解析失败")))
                            return
                        }
                        val swBitmap = wrapped.copy(Bitmap.Config.ARGB_8888, false)
                        wrapped.recycle()
                        deferred.complete(Result.success(swBitmap))
                    } catch (e: Exception) {
                        deferred.complete(Result.failure(e))
                    }
                }

                override fun onFailure(errorCode: Int) {
                    deferred.complete(Result.failure(IllegalStateException("系统截图失败 errorCode=$errorCode")))
                }
            }
        )
        return withTimeoutOrNull(12_000L) { deferred.await() }
            ?: Result.failure(IllegalStateException("系统截图超时"))
    }

    suspend fun takeScreenshotBase64(maxWidth: Int = 720, quality: Int = 75): Result<JSONObject> {
        val rawResult = captureRawBitmap()
        val swBitmap = rawResult.getOrElse { return Result.failure(it) }
        return try {
            val origW = swBitmap.width
            val origH = swBitmap.height
            val finalBmp = if (origW > maxWidth) {
                val targetH = (origH.toFloat() * maxWidth / origW).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(swBitmap, maxWidth, targetH, true).also {
                    swBitmap.recycle()
                }
            } else {
                swBitmap
            }

            val baos = ByteArrayOutputStream()
            finalBmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 95), baos)
            val bytes = baos.toByteArray()
            val outW = finalBmp.width
            val outH = finalBmp.height
            finalBmp.recycle()

            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            Result.success(
                JSONObject()
                    .put("package", currentForegroundPackage)
                    .put("mime_type", "image/jpeg")
                    .put("width", outW)
                    .put("height", outH)
                    .put("original_width", origW)
                    .put("original_height", origH)
                    .put("byte_size", bytes.size)
                    .put("image_base64", b64)
            )
        } catch (e: Exception) {
            if (!swBitmap.isRecycled) swBitmap.recycle()
            Result.failure(e)
        }
    }

    suspend fun performTap(x: Int, y: Int, longPress: Boolean = false): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val duration = if (longPress) 700L else 60L
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureAwait(gesture)
    }

    suspend fun performSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 350L): Boolean {
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(80L, 2000L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureAwait(gesture)
    }

    private suspend fun dispatchGestureAwait(gesture: GestureDescription): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    deferred.complete(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    deferred.complete(false)
                }
            },
            null,
        )
        if (!dispatched) return false
        return withTimeoutOrNull(8_000L) { deferred.await() } ?: false
    }

    /**
     * Upgrade 1: Try Android 13+ Accessibility InputMethod first (works in WeChat/WebView/custom inputs),
     * then fall back to AccessibilityNodeInfo ACTION_SET_TEXT.
     */
    fun performInputText(
        text: String,
        nodeId: String? = null,
        clearFirst: Boolean = false,
        submit: Boolean = false,
    ): Triple<Boolean, String, String> {
        val root = rootInActiveWindow
        val targetRect = if (!nodeId.isNullOrBlank()) rawNodeBounds[nodeId] else null

        var targetNode: AccessibilityNodeInfo? = null
        if (root != null && targetRect != null) {
            targetNode = findEditableAtRect(root, targetRect)
            targetNode?.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            targetNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        if (targetNode?.isPassword == true) {
            return Triple(false, "blocked", "PASSWORD_FIELD_PROTECTED")
        }

        // 1. Android 13+ Native Accessibility InputMethod path
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val ime = (imeInstance as? InputMethod) ?: inputMethod
            val ic = ime?.currentInputConnection
            if (ic != null && ime.currentInputStarted) {
                val editorInfo = ime.currentInputEditorInfo
                if (editorInfo != null && isPasswordInputType(editorInfo.inputType)) {
                    return Triple(false, "accessibility_ime", "PASSWORD_FIELD_PROTECTED")
                }
                try {
                    if (clearFirst) {
                        // Use in-order InputConnection deletion (not async KeyEvent) so DEL never races with commitText
                        ic.deleteSurroundingText(10000, 10000)
                    }
                    ic.commitText(text, 1, null)
                    if (submit) {
                        val actionId = (editorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
                        if (actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
                            ic.performEditorAction(actionId)
                        } else {
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                        }
                    }
                    return Triple(true, "accessibility_ime", "已通过 Android 13+ 无障碍输入法注入文本")
                } catch (_: Throwable) {
                    // Fall through to ACTION_SET_TEXT
                }
            }
        }

        // 2. Fallback: AccessibilityNodeInfo ACTION_SET_TEXT
        if (root == null) return Triple(false, "action_set_text", "无法获取当前窗口")
        if (targetNode == null) {
            targetNode = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        }
        if (targetNode == null) {
            targetNode = findFirstEditable(root)
        }
        if (targetNode == null) {
            return Triple(false, "action_set_text", "未找到可输入文本框，请先点击输入框获取焦点")
        }
        if (targetNode.isPassword) {
            return Triple(false, "action_set_text", "PASSWORD_FIELD_PROTECTED")
        }

        targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val finalText = if (clearFirst) {
            text
        } else {
            val existing = targetNode.text?.toString().orEmpty()
            if (existing.isEmpty() || existing == targetNode.hintText?.toString()) text else existing + text
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok && submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            targetNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return if (ok) {
            Triple(true, "action_set_text", "已通过无障碍节点注入文本")
        } else {
            Triple(false, "action_set_text", "控件拒绝了 ACTION_SET_TEXT")
        }
    }

    private fun findEditableAtRect(node: AccessibilityNodeInfo?, target: Rect): AccessibilityNodeInfo? {
        if (node == null) return null
        val r = Rect()
        node.getBoundsInScreen(r)
        if (node.isEditable && r == target) return node
        for (i in 0 until node.childCount) {
            val res = findEditableAtRect(node.getChild(i), target)
            if (res != null) return res
        }
        return null
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val res = findFirstEditable(node.getChild(i))
            if (res != null) return res
        }
        return null
    }

    fun performNavAction(action: String): Boolean {
        val code = when (action) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "lock_screen" -> GLOBAL_ACTION_LOCK_SCREEN
            else -> return false
        }
        return performGlobalAction(code)
    }
}
