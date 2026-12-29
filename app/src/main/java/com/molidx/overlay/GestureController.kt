package com.molidx.overlay

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * 手势仲裁：单击 / 双击 / 长按 / 拖动互斥，避免长按与拖动、双击与单击冲突。
 * - DOWN 启动 350ms 长按计时器
 * - 位移 > touchSlop(8dp 量级) 取消长按转拖动
 * - UP 时若距上次 tap < 340ms 判双击，否则延迟确认单击
 */
class GestureController(
    context: Context,
    private val onGesture: (Gesture) -> Unit,
    private val onDrag: (dx: Int, dy: Int) -> Unit,
    private val onDragEnd: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    // 浮窗很小，过大的系统 touchSlop 会把正常的点按误判成拖动；限制在 8dp~16dp 之间
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        .coerceIn((8 * density).toInt(), (16 * density).toInt())
    private val longPressMs = 350L
    private val doubleTapMs = 300L

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var longPressFired = false
    private var lastTapTime = 0L
    private var pendingSingle: Runnable? = null

    private val longPressRunnable = Runnable {
        if (!dragging) {
            longPressFired = true
            cancelPendingSingle()
            lastTapTime = 0L
            OverlayTrace.log("LONG_PRESS fired")
            onGesture(Gesture.LONG_PRESS)
        }
    }

    private fun cancelPendingSingle() {
        pendingSingle?.let { handler.removeCallbacks(it) }
        pendingSingle = null
    }

    fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                lastX = event.rawX
                lastY = event.rawY
                dragging = false
                longPressFired = false
                OverlayTrace.log("DOWN raw=(${event.rawX.toInt()},${event.rawY.toInt()}) local=(${event.x.toInt()},${event.y.toInt()}) slop=$touchSlop")
                handler.removeCallbacks(longPressRunnable)
                handler.postDelayed(longPressRunnable, longPressMs)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dxTotal = abs(event.rawX - downX)
                val dyTotal = abs(event.rawY - downY)
                if (!dragging && (dxTotal > touchSlop || dyTotal > touchSlop)) {
                    dragging = true
                    longPressFired = true // 拖动后不再触发长按
                    cancelPendingSingle()
                    lastTapTime = 0L
                    OverlayTrace.log("DRAG start dx=$dxTotal dy=$dyTotal")
                    handler.removeCallbacks(longPressRunnable)
                }
                if (dragging) {
                    onDrag((event.rawX - lastX).toInt(), (event.rawY - lastY).toInt())
                    lastX = event.rawX
                    lastY = event.rawY
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val action = if (event.actionMasked == MotionEvent.ACTION_UP) "UP" else "CANCEL"
                handler.removeCallbacks(longPressRunnable)
                if (dragging) {
                    OverlayTrace.log("$action end-drag")
                    onDragEnd()
                    return true
                }
                if (longPressFired) {
                    OverlayTrace.log("$action after-longpress")
                    return true
                }

                // 单击延迟 doubleTapMs 再派发，避免双击时先触发一次单击：
                // - 两次抬起间隔 < doubleTapMs：取消待派发的单击，只发 DOUBLE_TAP；
                // - 超时没有第二次抬起：发 SINGLE_TAP。
                // ACTION_CANCEL 且未拖动、未长按时同样视为一次点按，
                // 兼容部分 ROM 在透明/小浮窗上把抬手取消成 CANCEL 的情况。
                val now = SystemClock.uptimeMillis()
                val tapDelta = now - lastTapTime
                OverlayTrace.log("$action tapDelta=$tapDelta")
                if (lastTapTime != 0L && tapDelta < doubleTapMs) {
                    lastTapTime = 0L
                    cancelPendingSingle()
                    OverlayTrace.log("GESTURE DOUBLE_TAP")
                    onGesture(Gesture.DOUBLE_TAP)
                } else {
                    lastTapTime = now
                    cancelPendingSingle()
                    val single = Runnable {
                        pendingSingle = null
                        if (!dragging && !longPressFired) {
                            OverlayTrace.log("GESTURE SINGLE_TAP")
                            onGesture(Gesture.SINGLE_TAP)
                        }
                    }
                    pendingSingle = single
                    handler.postDelayed(single, doubleTapMs)
                }
                return true
            }
        }
        return false
    }

    fun cancelPending() {
        handler.removeCallbacks(longPressRunnable)
        cancelPendingSingle()
        dragging = false
        longPressFired = false
        lastTapTime = 0L
    }
}
