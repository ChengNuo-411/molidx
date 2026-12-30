package com.molidx.overlay

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** One reusable pose per view. All animation times are monotonic milliseconds. */
internal class PetRig {
    var breath = 0f; private set
    var eyes = 1f; private set
    var mouth = 0f; private set
    var sway = 0f; private set
    var bounce = 0f; private set
    var tilt = 0f; private set
    var rubbing = 0f; private set
    var speaking = false; private set

    private var lastTime = -1L
    private var velocity = 0f
    private var liftVelocity = 0f
    private var speechStart = 0L
    private var speech = ""
    private var voiced = false
    private var motionStart = 0L
    private var previous = PetMotion.IDLE

    fun drag(dxDp: Float, dyDp: Float) {
        velocity = (velocity + dxDp * 0.72f).coerceIn(-19f, 19f)
        liftVelocity = (liftVelocity - dyDp * 0.6f).coerceIn(-16f, 16f)
    }

    fun say(text: String, now: Long, withVoice: Boolean = false) {
        voiced = withVoice && text.isNotEmpty()
        speech = text.take(if (voiced) 240 else 120)
        speechStart = now
    }

    private fun lips(now: Long): Float {
        val elapsed = (now - speechStart).coerceAtLeast(0)
        val index = elapsed / 150
        // Engines without word markers still provide start/done. Bound stale callbacks.
        speaking = index < speech.length || (voiced && elapsed < 120_000)
        if (!speaking) {
            voiced = false
            speech = ""
            return 0f
        }
        val c = speech.getOrNull(index.toInt()) ?: '啊'
        if (c.isWhitespace() || c in "，。！？；：、,.!?;:…") return 0f
        val amplitude = 0.64f + (c.code % 5) * 0.09f
        return amplitude * sin(PI * (elapsed % 150) / 150).toFloat()
    }

    fun update(now: Long, motion: PetMotion) {
        if (motion != previous) {
            previous = motion
            motionStart = now
        }
        // Substeps keep the damped spring stable during dropped frames.
        var remaining = if (lastTime < 0) 0f else (now - lastTime).coerceIn(0, 80) / 1000f
        lastTime = now
        while (remaining > 0f) {
            val dt = min(remaining, 0.008f)
            velocity -= (110f * sway + 8f * velocity) * dt
            liftVelocity -= (160f * bounce + 11f * liftVelocity) * dt
            sway = (sway + velocity * dt).coerceIn(-1f, 1f)
            bounce = (bounce + liftVelocity * dt).coerceIn(-1f, 1f)
            remaining -= dt
        }
        breath = sin(2 * PI * (now % 3400) / 3400).toFloat()
        val blinkTime = now % 10200
        val distance = minOf(abs(blinkTime - 2150), abs(blinkTime - 6060), abs(blinkTime - 6420))
        eyes = ((distance - 20) / 94f).coerceIn(0f, 1f)
        mouth = lips(now)
        val age = (now - motionStart).coerceAtLeast(0)
        val blend = (min(age, motion.holdMs - age) / 260f).coerceIn(0f, 1f)
        val wave = sin(2 * PI * (age % 1650) / 1650).toFloat()
        tilt = 2.2f * sin(2 * PI * (now % 5300) / 5300).toFloat() + sway * 5f
        rubbing = 0f
        if (speaking) return
        when (motion) {
            PetMotion.YAWN -> {
                val strength = sin(PI * (age.toDouble() / motion.holdMs).coerceIn(0.0, 1.0)).toFloat()
                eyes *= (1f - 1.5f * strength).coerceAtLeast(0f)
                mouth = strength
                tilt -= 6f * strength
            }
            PetMotion.RUB_EYES -> {
                rubbing = blend * (0.95f + 0.05f * sin(age * 0.024f))
                eyes *= 1f - blend
                tilt += 6f * blend
            }
            PetMotion.HUMMING -> {
                mouth = (0.45f + 0.35f * wave) * blend
                tilt += motion.sway * wave * blend
            }
            PetMotion.SHY -> {
                tilt -= 7f * blend
                eyes *= 1f - blend
            }
            PetMotion.IDLE -> Unit
        }
        tilt = tilt.coerceIn(-9f, 9f)
    }
}
