package com.molidx.a11y

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.graphics.RectF
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.molidx.AppBus
import com.molidx.MainApp
import com.molidx.overlay.JasmineState
import com.molidx.shared.isTermLike
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.resume

/** 索引以 UTF-16 为单位。节点与事件的文本可能不同，不把一方的索引套到另一份文本上。 */
internal fun selectedTerm(
    nodeText: String?, nodeStart: Int, nodeEnd: Int,
    eventText: String? = null, fromIndex: Int = -1, toIndex: Int = -1,
): String? {
    if (fromIndex >= 0 && fromIndex == toIndex) return null
    fun slice(text: String?, a: Int, b: Int): String? {
        if (text == null || a == b || a !in 0..text.length || b !in 0..text.length) return null
        val start = minOf(a, b)
        val end = maxOf(a, b)
        // 不截断 emoji 或扩展汉字的代理对。
        if (text[start].isLowSurrogate() || text[end - 1].isHighSurrogate()) return null
        return text.substring(start, end).trim()
    }

    val selected = slice(nodeText, nodeStart, nodeEnd)
        ?: slice(eventText?.takeIf { it.isNotBlank() } ?: nodeText, fromIndex, toIndex)
    return selected?.takeIf { isTermLike(it) }
}

internal fun allowsSelection(packageName: String?, ownPackage: String, password: Boolean, editable: Boolean) =
    !packageName.isNullOrBlank() && packageName != ownPackage && !password && !editable

internal fun allowsAutoLookup(overlayRunning: Boolean, state: JasmineState) =
    overlayRunning && (state == JasmineState.DEFAULT || state == JasmineState.PET_CHAT)

/** 只保留最后一次拖选；取消、服务销毁与正常结束都要释放用于复查的节点。 */
internal class SelectionDebouncer(
    private val scope: CoroutineScope,
    private val canSend: () -> Boolean,
    private val send: (String) -> Unit,
) {
    private var pending: Job? = null

    fun cancel() {
        pending?.cancel()
        pending = null
    }

    fun submit(term: String, stillSelected: () -> Boolean, release: () -> Unit) {
        cancel()
        pending = scope.launch {
            delay(500)
            if (canSend() && stillSelected()) send(term)
        }.also { job -> job.invokeOnCompletion { release() } }
    }
}

/** 仅监听系统报告的选区变化；自动解释默认关闭，启用后只发送选中的词。 */
class MolidxAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var lastTerm: String? = null
    private var lastTime = 0L
    private val autoLookup = SelectionDebouncer(scope, ::canAutoLookup) { term ->
        val now = android.os.SystemClock.elapsedRealtime()
        if (term != lastTerm || now - lastTime >= 800) {
            lastTerm = term
            lastTime = now
            MainApp.container(this).bus.emit(AppBus.Event.ExplainRequest(term, term))
        }
    }

    private fun canAutoLookup(): Boolean {
        if (instance !== this) return false
        val container = MainApp.container(this)
        val settings = container.settings.current()
        val bus = container.bus
        return settings.selectionEnabled && settings.autoPopupOnSelection &&
            allowsAutoLookup(bus.overlayRunning.value, bus.jasmineState.value)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        autoLookup.cancel()
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) return
        // 收到光标移动、取消选区或受保护控件的事件时，之前的选区也已过期。
        autoLookup.cancel()
        if (!canAutoLookup()) return
        val appName = event.packageName?.toString() ?: return
        val windowId = event.windowId
        if (windowId < 0) return
        if (!allowsSelection(appName, packageName, event.isPassword, event.className?.endsWith("EditText") == true)) return

        // 没有 source 就无法排除输入框，不能仅凭 event.text 自动提交。
        val node = runCatching { event.source }.getOrNull() ?: return
        val term = runCatching {
            if (!node.isEligible(appName, windowId)) null else selectedTerm(
                node.text?.toString(), node.textSelectionStart, node.textSelectionEnd,
                event.text?.singleOrNull()?.toString(), event.fromIndex, event.toIndex,
            )
        }.getOrNull()
        if (term == null) {
            node.recycle()
            return
        }
        autoLookup.submit(term, stillSelected = {
            runCatching {
                isActiveWindow(appName, windowId) && node.refresh() && node.isEligible(appName, windowId) &&
                    selectedTerm(node.text?.toString(), node.textSelectionStart, node.textSelectionEnd) == term
            }.getOrDefault(false)
        }, release = { node.recycle() })
    }

    private fun AccessibilityNodeInfo.isEligible(appName: String, id: Int): Boolean =
        windowId == id && packageName?.toString() == appName && isVisibleToUser &&
            allowsSelection(appName, this@MolidxAccessibilityService.packageName, isPassword, isEditable)

    private fun isActiveWindow(appName: String, id: Int): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            root.windowId == id && root.packageName?.toString() == appName
        } finally {
            root.recycle()
        }
    }

    /** 按需读取当前选区；自动解释不会主动遍历窗口，也不调用复制工具条。 */
    fun readCurrentSelection(): Pair<String, String?>? {
        val roots = ArrayList<AccessibilityNodeInfo>()
        runCatching { rootInActiveWindow }.getOrNull()?.let { roots.add(it) }
        runCatching { rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
            .getOrNull()?.let { if (roots.isNotEmpty()) roots.add(0, it) }
        runCatching { windows }.getOrNull()?.forEach { w ->
            runCatching { w.root }.getOrNull()?.let { roots.add(it) }
        }
        for (root in roots) {
            val found = searchTree(root)
            if (found != null) return found
        }
        return null
    }

    /**
     * 兜底取词：微信等 App 的选区不挂在无障碍节点上，但选区工具条（复制/转发/收藏…）
     * 是可点击的原生控件。这里找到「复制」按钮并点击，把选中文字复制到剪贴板，
     * 再由透明的 ClipboardCaptureActivity 读取并解释。
     */
    fun copySelectionFromToolbar(): Boolean {
        val roots = ArrayList<AccessibilityNodeInfo>()
        runCatching { windows }.getOrNull()?.forEach { w ->
            runCatching { w.root }.getOrNull()?.let { roots.add(it) }
        }
        runCatching { rootInActiveWindow }.getOrNull()?.let { roots.add(it) }
        for (root in roots) {
            val node = findCopyAction(root)
            if (node != null) {
                val clicked = runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                if (clicked) return true
            }
        }
        return false
    }

    private fun findCopyAction(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.add(root to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited < 800) {
            val (node, depth) = stack.removeLast()
            visited++
            if (node.packageName?.toString() == packageName) continue
            val label = (node.text?.toString() ?: node.contentDescription?.toString())?.trim().orEmpty()
            if (label.length in 1..6 && (label == "复制" || label == "拷贝" || label == "複製" ||
                    label.equals("copy", ignoreCase = true))) {
                var cur: AccessibilityNodeInfo? = node
                var hops = 0
                while (cur != null && hops < 4) {
                    if (cur.isClickable) return cur
                    cur = cur.parent
                    hops++
                }
                if (node.isClickable || node.isEnabled) return node
            }
            if (depth < 30) {
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it to depth + 1) }
                }
            }
        }
        return null
    }

    private fun searchTree(root: AccessibilityNodeInfo): Pair<String, String?>? {
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.add(root to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited < 800) {
            val (node, depth) = stack.removeLast()
            visited++
            // 跳过本应用自己的浮窗/卡片
            if (node.packageName?.toString() == packageName) continue
            val text = if (node.isPassword || node.isEditable) null else node.text?.toString()
            if (!text.isNullOrBlank()) {
                val s = runCatching { node.textSelectionStart }.getOrDefault(-1)
                val e = runCatching { node.textSelectionEnd }.getOrDefault(-1)
                selectedTerm(text, s, e)?.let { return it to it }
            }
            if (depth < 30) {
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it to depth + 1) }
                }
            }
        }
        return null
    }

    override fun onInterrupt() {
        autoLookup.cancel()
    }

    /**
     * Android 11+ 无障碍截图：不需要 MediaProjection 授权，不会每次弹出录屏/投屏确认，
     * 也不会把主界面带到前台。系统限制最快约 1 秒一次，间隔太短时自动重试一次。
     */
    private suspend fun takeScreenBitmap(): android.graphics.Bitmap? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return null
        var attempt = 0
        while (attempt < 2) {
            val bitmap = takeScreenOnce()
            if (bitmap != null) return bitmap
            attempt++
            if (attempt < 2) kotlinx.coroutines.delay(1100)
        }
        return null
    }

    private suspend fun takeScreenOnce(): android.graphics.Bitmap? =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    android.view.Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            var bitmap: android.graphics.Bitmap? = null
                            try {
                                val hardware = android.graphics.Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                bitmap = hardware?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                            } catch (_: Throwable) {
                                bitmap = null
                            } finally {
                                runCatching { buffer.close() }
                            }
                            if (cont.isActive) cont.resume(bitmap) else bitmap?.recycle()
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                )
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(null)
            }
        }

    /** 收集当前屏幕上可见文字节点的屏幕坐标框，供框选时磁吸贴合文字/气泡边界 */
    fun collectTextBounds(): List<RectF> {
        val dm = resources.displayMetrics
        val minSize = 4f * dm.density
        val roots = ArrayList<AccessibilityNodeInfo>()
        runCatching { windows }.getOrNull()?.forEach { win ->
            win.root?.let { roots.add(it) }
        }
        rootInActiveWindow?.let { root ->
            if (roots.none { it === root }) roots.add(root)
        }
        val result = ArrayList<RectF>()
        val seen = HashSet<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        var visited = 0
        for (root in roots) {
            queue.clear()
            queue.add(root)
            while (queue.isNotEmpty() && visited < 1200) {
                val node = queue.removeFirst()
                visited++
                val pkg = node.packageName?.toString()
                if (pkg != packageName && pkg != "com.android.systemui") {
                    if (node.isVisibleToUser) {
                        val hasText = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
                        if (hasText) {
                            val b = Rect()
                            node.getBoundsInScreen(b)
                            if (b.width() >= minSize && b.height() >= minSize &&
                                b.width() < dm.widthPixels * 0.95f && b.height() < dm.heightPixels * 0.8f
                            ) {
                                val key = "${b.left},${b.top},${b.right},${b.bottom}"
                                if (seen.add(key)) result.add(RectF(b))
                            }
                        }
                    }
                    for (i in 0 until node.childCount) {
                        node.getChild(i)?.let { queue.add(it) }
                    }
                }
            }
        }
        return result.take(300)
    }

    companion object {
        @Volatile
        var instance: MolidxAccessibilityService? = null
            private set

        /** 读取当前屏幕文字节点边界（失败返回空，不影响框选主流程） */
        fun currentTextBounds(): List<RectF> =
            runCatching { instance?.collectTextBounds() }.getOrNull() ?: emptyList()

        fun canTakeScreenshot(): Boolean =
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && instance != null

        suspend fun captureScreenBitmap(): android.graphics.Bitmap? = instance?.takeScreenBitmap()

        fun isEnabled(context: android.content.Context): Boolean {
            val enabled = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            val name = "${context.packageName}/${MolidxAccessibilityService::class.java.name}"
            return enabled.split(':').any { it.equals(name, ignoreCase = true) }
        }
    }
}
