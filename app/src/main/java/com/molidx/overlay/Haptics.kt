package com.molidx.overlay

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 统一震感反馈：不同手势/状态给不同触感，增强桌宠与浮窗的「手感」。
 * 静默失败（无震动硬件或权限被拒不影响功能）。
 */
object Haptics {
    private fun vibrator(context: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private fun pulse(context: Context, effect: VibrationEffect?) {
        val v = vibrator(context) ?: return
        if (!v.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && effect != null) {
                v.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(15L)
            }
        }
    }

    private fun oneShot(ms: Long, amp: Int): VibrationEffect? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) VibrationEffect.createOneShot(ms, amp) else null

    private fun waveform(timings: LongArray, amplitudes: IntArray): VibrationEffect? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) VibrationEffect.createWaveform(timings, amplitudes, -1) else null

    /** 单点：轻触 */
    fun tap(context: Context) = pulse(context, oneShot(12, 45))

    /** 双击进入截图：两段短促确认感 */
    fun doubleTap(context: Context) = pulse(context, waveform(longArrayOf(0, 18, 45, 22), intArrayOf(0, 90, 0, 130)))

    /** 长按切隐形轮廓：柔和一下 */
    fun longPress(context: Context) = pulse(context, oneShot(28, 70))

    /** 桌宠变身/收起：由强到弱的涟漪 */
    fun morph(context: Context) = pulse(context, waveform(longArrayOf(0, 16, 30, 16, 50, 12), intArrayOf(0, 120, 0, 80, 0, 45)))

    /** 水滴选择：果冻轻弹 */
    fun droplet(context: Context) = pulse(context, waveform(longArrayOf(0, 14, 26, 10), intArrayOf(0, 100, 0, 60)))

    /** 吸边吸附：极轻一下 */
    fun snap(context: Context) = pulse(context, oneShot(9, 30))

    /** 结果就绪：轻快双点 */
    fun done(context: Context) = pulse(context, waveform(longArrayOf(0, 12, 40, 18), intArrayOf(0, 70, 0, 110)))

    /** 错误/取消：短沉一下 */
    fun error(context: Context) = pulse(context, oneShot(40, 90))

    /** 待机动作开始：几乎察觉不到的呼吸感 */
    fun idleMotion(context: Context) = pulse(context, oneShot(8, 22))

    /** 哼歌被发现、害羞脸红：轻快的两下心跳 */
    fun shy(context: Context) = pulse(context, waveform(longArrayOf(0, 14, 90, 14), intArrayOf(0, 55, 0, 75)))
}
