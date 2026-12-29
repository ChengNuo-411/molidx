package com.molidx.a11y

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.graphics.RectF
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.molidx.MainApp
import com.molidx.shared.isTermLike
import kotlin.coroutines.resume

/**
 * 无障碍服务：跨 App 读取选区文本（技术方案 §3 无障碍取词）。
 * - 监听选区变化事件 + 单击茉莉花时主动扫描当前窗口里的选区（兼容不发送选区事件的 App）。
 * - 默认「选中后点茉莉花才解释」(2C)，可开启 autoPopupOnSelection 自动弹卡。
 * - 选区内容仅在本机处理，只有查询的术语发给 DeepSeek。
 */
class MolidxAccessibilityService : AccessibilityService() {
    private var lastTerm: String? = null
    private var lastTime = 0L

    private data class Captured(val term: String, val context: String?)

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val container = MainApp.container(this)
        val settings = container.settings.current()
        if (!settings.selectionEnabled) return
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) return

        val selection = selectionFromEvent(event) ?: return
        handleSelection(selection, event.packageName?.toString(), settings.autoPopupOnSelection)
    }

    private fun handleSelection(sel: Captured, appName: String?, autoPopup: Boolean) {
        val now = System.currentTimeMillis()
        if (sel.term == lastTerm && now - lastTime < 800) return
        lastTerm = sel.term
        lastTime = now
        val bus = MainApp.container(this).bus
        bus.lastSelection = sel.term to sel.context
        bus.lastSelectionTime = now
        // 查词只在选区内进行：上下文也只用选区本身，不把整段聊天/正文带入
        bus.emit(com.molidx.AppBus.Event.SelectionCaptured(sel.term, sel.term, appName))
        if (autoPopup) {
            bus.emit(com.molidx.AppBus.Event.ExplainRequest(sel.term, sel.term))
        }
    }

    /** 事件里直接带选区：优先 source 节点，其次事件 text/fromIndex/toIndex */
    private fun selectionFromEvent(event: AccessibilityEvent): Captured? {
        val node = event.source
        try {
            val nodeText = node?.text?.toString()
            val eventText = event.text?.joinToString("")?.takeIf { it.isNotBlank() }
            val full = nodeText?.takeIf { it.isNotBlank() } ?: eventText ?: return null
            val ns = runCatching { node?.textSelectionStart ?: -1 }.getOrDefault(-1)
            val ne = runCatching { node?.textSelectionEnd ?: -1 }.getOrDefault(-1)
            val start: Int
            val end: Int
            when {
                ns in 0 until full.length && ne > ns && ne <= full.length -> {
                    start = ns
                    end = ne
                }
                event.fromIndex in 0 until full.length &&
                    event.toIndex > event.fromIndex && event.toIndex <= full.length -> {
                    start = event.fromIndex
                    end = event.toIndex
                }
                else -> {
                    // 部分 App 直接把选中的文本放进 event.text
                    if (nodeText.isNullOrBlank() && eventText != null && isTermLike(eventText)) {
                        return Captured(eventText.trim(), eventText.trim())
                    }
                    return null
                }
            }
            val selected = full.substring(start, end).trim()
            if (!isTermLike(selected)) return null
            return Captured(selected, extractContext(full, start, end))
        } finally {
            node?.recycle()
        }
    }

    /**
     * 单击茉莉花时主动向无障碍服务要一次当前选区。
     * 有些 App（如微信聊天文本）是自绘选区，未必发送 TYPE_VIEW_TEXT_SELECTION_CHANGED，
     * 但选区仍可能挂在当前窗口的某个节点上，这里遍历窗口树兜底。
     */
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
            val text = node.text?.toString()
            if (!text.isNullOrBlank()) {
                val s = runCatching { node.textSelectionStart }.getOrDefault(-1)
                val e = runCatching { node.textSelectionEnd }.getOrDefault(-1)
                if (s in 0 until text.length && e > s && e <= text.length) {
                    val selected = text.substring(s, e).trim()
                    if (isTermLike(selected)) {
                        return selected to extractContext(text, s, e)
                    }
                }
            }
            if (depth < 30) {
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { stack.add(it to depth + 1) }
                }
            }
        }
        return null
    }

    /** 取选区前后各约 60 字作为上下文（对应 CONTEXT_MAX_LEN=120） */
    private fun extractContext(text: String, start: Int, end: Int): String {
        val from = (start - 60).coerceAtLeast(0)
        val to = (end + 60).coerceAtMost(text.length)
        return text.substring(from, to).replace('\n', ' ').trim()
    }

    override fun onInterrupt() {}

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
