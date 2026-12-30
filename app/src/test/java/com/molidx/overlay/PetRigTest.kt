package com.molidx.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PetRigTest {
    private val rig = PetRig()

    @Test fun blinkReopensAndBreathingLoops() {
        rig.update(850, PetMotion.IDLE)
        assertEquals(1f, rig.breath, 0.001f)
        assertEquals(1f, rig.eyes, 0f)
        rig.update(2150, PetMotion.IDLE)
        assertEquals(0f, rig.eyes, 0f)
        rig.update(2550, PetMotion.IDLE)
        assertEquals(1f, rig.eyes, 0f)
        assertEquals(-1f, rig.breath, 0.001f)
    }

    @Test fun dragLagsThenReboundsAndSettles() {
        rig.update(0, PetMotion.IDLE)
        rig.drag(28f, 19f)
        rig.update(80, PetMotion.IDLE)
        assertTrue(rig.sway > 0f && rig.bounce < 0f)
        for (t in 96L..480L step 16) rig.update(t, PetMotion.IDLE)
        assertTrue(rig.sway < 0f)
        for (t in 496L..3000L step 16) rig.update(t, PetMotion.IDLE)
        assertTrue(abs(rig.sway) < 0.001f && abs(rig.bounce) < 0.001f)
    }

    @Test fun replyPausesForPunctuationAndStopsImmediatelyOnCancel() {
        rig.say("你，好", 500)
        rig.update(575, PetMotion.IDLE)
        assertTrue(rig.mouth > 0.5f)
        rig.update(725, PetMotion.IDLE)
        assertTrue(rig.speaking)
        assertEquals(0f, rig.mouth, 0f)
        rig.update(875, PetMotion.IDLE)
        assertTrue(rig.mouth > 0.5f)
        rig.say("", 880)
        rig.update(881, PetMotion.IDLE)
        assertFalse(rig.speaking)
        assertEquals(0f, rig.mouth, 0f)
    }

    @Test fun voiceFollowsPlaybackEvenWithoutWordMarkers() {
        rig.say("好", 0, withVoice = true)
        rig.update(375, PetMotion.IDLE)
        assertTrue(rig.speaking && rig.mouth > 0f)
        rig.say("", 380)
        rig.update(400, PetMotion.IDLE)
        assertFalse(rig.speaking)
        rig.say("好", 500, withVoice = true)
        rig.update(120500, PetMotion.IDLE)
        assertFalse(rig.speaking)
    }

    @Test fun speechOverridesIdleAndResumesAfterwards() {
        rig.update(0, PetMotion.RUB_EYES)
        rig.update(800, PetMotion.RUB_EYES)
        assertTrue(rig.rubbing > 0.8f)
        rig.say("呀", 800)
        rig.update(875, PetMotion.RUB_EYES)
        assertEquals(0f, rig.rubbing, 0f)
        assertTrue(rig.mouth > 0f)
        rig.update(950, PetMotion.RUB_EYES)
        assertFalse(rig.speaking)
        assertTrue(rig.rubbing > 0.8f)
    }

    @Test fun extremeDragAndFrameGapsStayBounded() {
        var t = 0L
        for (motion in PetMotion.entries) {
            repeat(300) { i ->
                rig.drag(10000f, -10000f)
                t += if (i % 17 == 0) 120000 else 16
                rig.update(t, motion)
                assertTrue(rig.eyes in 0f..1f && rig.mouth in 0f..1f)
                assertTrue(rig.sway in -1f..1f && rig.bounce in -1f..1f)
            }
        }
    }
}
