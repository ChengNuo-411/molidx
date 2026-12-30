package com.molidx.overlay

import kotlin.math.sin

/** Shared standard Cubism controls. Screen-space left/right match the source artwork. */
internal enum class Control {
    ParamAngleX,
    ParamAngleY,
    ParamBreath,
    ParamEyeLOpen,
    ParamEyeROpen,
    ParamEyeBallX,
    ParamEyeBallY,
    ParamMouthOpenY,
    ParamMouthForm,
    ParamRub,
    ParamCheek,
    ParamHairSide,
    ParamHairBack,
    ParamHairFront,
    ParamSprout,
    ParamBell,
    ParamAngleZ,
    ParamBodyAngleZ,
}

internal class PetParameters {
    val values = FloatArray(Control.entries.size)
    operator fun get(key: Control) = values[key.ordinal]
    private operator fun set(key: Control, value: Float) { values[key.ordinal] = value }
    private var focusTime = -5000L
    var idleWeight = 1f
        private set
    private var focusX = 0f
    private var focusY = 0f

    fun look(x: Float, y: Float, now: Long) {
        focusX = x.coerceIn(-1f, 1f)
        focusY = y.coerceIn(-1f, 1f)
        focusTime = now
    }

    fun update(rig: PetRig, motion: PetMotion, now: Long) {
        val focus = (1f - (now - focusTime - 420) / 650f).coerceIn(0f, 1f)
        idleWeight = if (rig.speaking || motion != PetMotion.IDLE) 0f else
            (1f - maxOf(focus, kotlin.math.abs(rig.sway) * 3f, kotlin.math.abs(rig.bounce) * 3f)).coerceIn(0f, 1f)
        val drift = sin((now % 6000) * (2 * Math.PI / 6000)).toFloat()
        val x = (focusX * focus + rig.sway * 0.65f + drift * 0.36f * (1f - focus)).coerceIn(-1f, 1f)
        val y = (focusY * focus + rig.bounce + 0.18f * rig.breath).coerceIn(-1f, 1f)
        this[Control.ParamAngleX] = 23f * x
        this[Control.ParamAngleY] = 17f * y
        this[Control.ParamAngleZ] = rig.tilt / 0.7f
        this[Control.ParamBodyAngleZ] = rig.sway * 4f + drift * 1.6f
        this[Control.ParamEyeBallX] = x
        this[Control.ParamEyeBallY] = y
        this[Control.ParamEyeLOpen] = rig.eyes
        this[Control.ParamEyeROpen] = rig.eyes
        this[Control.ParamMouthOpenY] = rig.mouth
        this[Control.ParamMouthForm] = if (rig.speaking) 0.4f else if (motion.sleepy) -0.55f else 0.15f
        this[Control.ParamRub] = rig.rubbing
        this[Control.ParamCheek] = if (motion.blush && !rig.speaking) 1f else 0f
        this[Control.ParamBreath] = 0.5f + 0.5f * rig.breath
        val swing = (rig.sway * 0.84f + rig.tilt * 0.04f).coerceIn(-1f, 1f)
        this[Control.ParamHairSide] = swing
        this[Control.ParamHairBack] = swing * 0.92f - 0.06f * rig.breath
        this[Control.ParamHairFront] = swing * 0.7f
        this[Control.ParamSprout] = -swing * 0.85f
        this[Control.ParamBell] = swing
    }
}

/** Weight of a non-neutral sample. Endpoints are measured from the editor, not a MOC parser. */
internal fun sampleWeight(key: Control, at: Float, v: Float): Float {
    val w = when (key) {
        Control.ParamEyeLOpen, Control.ParamEyeROpen -> when {
            at == 0f -> 1f - v / 0.18f
            v <= 0.18f -> v / 0.18f
            else -> (1f - v) / 0.82f
        }
        Control.ParamMouthOpenY, Control.ParamRub -> {
            val mid = if (key == Control.ParamRub) 0.5f else 0.15f
            when {
                at == 1f -> (v - mid) / (1f - mid)
                v <= mid -> v / mid
                else -> (1f - v) / (1f - mid)
            }
        }
        else -> v / at
    }
    return w.coerceIn(0f, 1f)
}
