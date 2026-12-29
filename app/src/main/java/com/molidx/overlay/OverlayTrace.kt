package com.molidx.overlay

import android.os.SystemClock
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量浮窗诊断日志：记录触摸/手势/状态切换，设置页可一键复制给开发者定位问题。
 * 只保存在当前进程内存中，最多保留最近 200 条，不写磁盘、不联网。
 */
object OverlayTrace {
    private const val MAX = 200
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val lines = ArrayDeque<String>()

    @Synchronized
    fun log(message: String) {
        val line = "${fmt.format(Date(System.currentTimeMillis()))} [up=${SystemClock.uptimeMillis() % 100000}] $message"
        lines.addLast(line)
        while (lines.size > MAX) lines.removeFirst()
        Log.d("MolidxOverlay", message)
    }

    @Synchronized
    fun snapshot(): String = if (lines.isEmpty()) "" else lines.joinToString("\n")
}
