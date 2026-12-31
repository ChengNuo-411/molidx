package com.molidx.overlay

import java.io.File
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class JasminePlaybackTest {
    private val tracks = DewTracks(File("../art/Jasmine/Runtime/jasmine-tracks.json").readText())
    private val rig = PetRig()
    private val p = PetParameters()

    private fun frame(t: Long, motion: PetMotion = PetMotion.IDLE) {
        rig.update(t, motion)
        p.update(rig, motion, t)
        tracks.apply(t, p, p.idleWeight, motion, rig.speaking)
    }

    @Test fun transitionsStayContinuousThroughTouchesAndInterruptions() {
        val last = FloatArray(p.values.size)
        val peak = FloatArray(last.size)
        var hair = 0f
        for (t in 0L..23000L step 16) {
            val motion = when (t) {
                in 5600L until 7008L -> PetMotion.HUMMING
                in 7008L until 10816L -> PetMotion.SHY
                in 12800L until 15904L -> PetMotion.RUB_EYES
                else -> PetMotion.IDLE
            }
            if (t == 3104L || t == 17408L) p.look(-0.9f, 0.7f, t)
            if (t == 3408L || t == 17712L) tracks.wink(t)
            if (t == 7808L) rig.say("你好，茉莉", t)
            if (t in 13120L..15120L || t in 18304L..20800L) {
                rig.drag(6f * sin(t * 0.009f), 2f * sin(t * 0.005f))
            }
            frame(t, motion)
            if (t > 0) for (i in peak.indices) peak[i] = maxOf(peak[i], abs(p.values[i] - last[i]))
            p.values.copyInto(last)
            if (t in 13120L..15120L) hair += abs(p[Control.ParamHairBack])
        }
        assertTrue(peak[Control.ParamAngleX.ordinal] < 3f)
        assertTrue(peak[Control.ParamAngleY.ordinal] < 3f)
        assertTrue(peak[Control.ParamAngleZ.ordinal] < 2f)
        assertTrue(peak[Control.ParamSprout.ordinal] < 0.17f)
        assertTrue(peak[Control.ParamLift.ordinal] < 0.12f)
        assertTrue(peak[Control.ParamRub.ordinal] < 0.12f)
        assertTrue(hair > 20f)
    }

    @Test fun greetingAndLoopSeamsDoNotHoldTheNeutralPoseTwice() {
        frame(0)
        for (boundary in listOf(2000L, 17800L, 33600L)) {
            frame(boundary - 33)
            val before = p.values.copyOf()
            frame(boundary)
            val delta = before.indices.maxOf { abs(p.values[it] - before[it]) }
            assertTrue("seam at $boundary: $delta", delta in 0.001f..0.6f)
        }
    }

    @Test fun streamKeepsSyllablePhaseAndDoesNotReplayFinalText() {
        rig.reply("你", 0)
        frame(0)
        rig.reply("你好", 40)
        rig.reply("你好，", 80)
        frame(90)
        assertTrue(p[Control.ParamMouthOpenY] >= 0.8f)
        rig.reply("你好，呀", 120)
        frame(270)
        assertTrue(p[Control.ParamMouthOpenY] >= 0.8f)
        frame(450)
        assertTrue(rig.speaking)
        assertEquals(0f, p[Control.ParamMouthOpenY], 0.001f)
        frame(630)
        assertTrue(p[Control.ParamMouthOpenY] >= 0.8f)
        frame(730)
        rig.reply("你好，呀", 750)
        frame(840)
        assertFalse(rig.speaking)
        rig.reply("你好，呀！哈", 900)
        frame(900)
        frame(1170)
        assertTrue(p[Control.ParamMouthOpenY] >= 0.8f)
    }

    @Test fun shortReplyWaitsForFirstDrawAndErrorsStopSpeech() {
        rig.reply("好", 0)
        frame(1200)
        frame(1290)
        assertTrue(p[Control.ParamMouthOpenY] >= 0.8f)
        rig.say("", 1300)
        frame(1310)
        assertFalse(rig.speaking)
        rig.reply("好", 1400)
        frame(1400)
        frame(1490)
        assertTrue(rig.speaking && p[Control.ParamMouthOpenY] >= 0.8f)
    }

    @Test fun replyingWhileRubbingDoesNotDropTheArmOrOverrideTheMouth() {
        frame(0, PetMotion.RUB_EYES)
        frame(1480, PetMotion.RUB_EYES)
        val arm = p[Control.ParamRub]
        assertTrue(arm > 0.7f)
        rig.reply("你好", 1490)
        frame(1490, PetMotion.RUB_EYES)
        assertEquals(arm, p[Control.ParamRub], 0.04f)
        frame(1580, PetMotion.RUB_EYES)
        assertTrue(p[Control.ParamRub] > 0.7f && p[Control.ParamMouthOpenY] > 0.8f)
    }

    @Test fun flowerMotionIsStableAcrossTouchBatchingAndFrameRates() {
        fun drag(step: Int, chunks: Int): PetRig {
            val r = PetRig()
            r.update(0, PetMotion.IDLE)
            for (t in step..320 step step) {
                repeat(chunks) { r.drag(0.26f * step / chunks, 0.06f * step / chunks) }
                r.update(t.toLong(), PetMotion.IDLE)
            }
            return r
        }
        val reference = drag(16, 1)
        assertTrue(reference.sway > 0.6f && reference.flower < -0.4f)
        for (step in listOf(8, 16, 32)) {
            val r = drag(step, 4)
            assertEquals(reference.sway, r.sway, 0.01f)
            assertEquals(reference.flower, r.flower, 0.01f)
            for (t in 336L..2100L step 16) r.update(t, PetMotion.IDLE)
            assertEquals(0f, r.flower, 0.001f)
        }
    }
}
