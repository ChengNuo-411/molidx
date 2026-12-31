package com.molidx.overlay

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class JasmineModelTest {
    @Test fun recordedActionsTakeOverWithoutOverwritingLiveSpeech() {
        val data = File("../art/Jasmine/Runtime/jasmine-tracks.json").readText()
        val tracks = DewTracks(data)
        val p = PetParameters()
        val rig = PetRig()
        var time = 0L
        for ((motion, key) in listOf(PetMotion.SHY to Control.ParamLift, PetMotion.YAWN to Control.ParamMouthOpenY,
            PetMotion.RUB_EYES to Control.ParamRub, PetMotion.HUMMING to Control.ParamMouthOpenY)) {
            var peak = 0f
            for (offset in 0L until motion.holdMs step 40L) {
                p.values.fill(0f)
                tracks.apply(time + offset, p, 0f, motion)
                peak = maxOf(peak, p[key])
            }
            assertTrue("$motion has no recorded response", peak > 0.2f)
            time += motion.holdMs
        }
        tracks.apply(time, p, 1f)
        tracks.wink(time)
        var maxDifference = 0f
        for (offset in 0L..2100L step 30L) {
            p.update(rig, PetMotion.IDLE, time + offset)
            tracks.apply(time + offset, p, 1f)
            maxDifference = maxOf(maxDifference, kotlin.math.abs(p[Control.ParamEyeLOpen] - p[Control.ParamEyeROpen]))
        }
        assertTrue(maxDifference > 0.75f)
        p.values[Control.ParamMouthOpenY.ordinal] = 0.37f
        tracks.apply(time + 2150, p, 1f, PetMotion.SHY, speaking = true)
        assertEquals(0.37f, p[Control.ParamMouthOpenY], 0f)
    }

    @Test fun trackLoopsOnlyTheDeclaredIdleFramesAndResetsLiftWhenInterrupted() {
        val track = DewTracks("""{"ids":["ParamLift"],"intro":1,"loop":3,"frames":[[0.8],[0.1],[0.4],[0.7]]}""")
        val params = PetParameters()
        fun value(time: Long): Float {
            track.apply(time, params, 1f)
            return params[Control.ParamLift]
        }
        assertEquals(0.8f, value(1000), 0.001f)
        assertEquals(0.7f, value(1100), 0.001f)
        assertEquals(0.52f, value(1110), 0.001f) // 30% from the last frame to the first idle frame
        assertEquals(0.25f, value(1150), 0.001f)
        assertEquals(value(1150), value(1250), 0.001f)
        params.look(1f, 0f, 1300)
        params.update(PetRig(), PetMotion.IDLE, 1300)
        track.apply(1300, params, params.idleWeight)
        assertEquals(0f, params[Control.ParamLift], 0f)
        assertThrows(IllegalArgumentException::class.java) {
            DewTracks("""{"ids":["ParamLift"],"intro":1,"loop":0,"frames":[[0.1]]}""")
        }
    }

    @Test fun signedRotationsLiftAndRubUseIndependentKeyWeights() {
        for (key in listOf(Control.ParamAngleZ, Control.ParamBodyAngleZ)) {
            assertEquals(0.5f, sampleWeight(key, 10f, 5f), 0.001f)
            assertEquals(0f, sampleWeight(key, -10f, 5f), 0.001f)
            assertEquals(0.5f, sampleWeight(key, -10f, -5f), 0.001f)
        }
        assertEquals(0.7f, sampleWeight(Control.ParamLift, 1f, 0.7f), 0.001f)
        assertEquals(0.5f, sampleWeight(Control.ParamRub, 0.5f, 0.75f), 0.001f)
        assertEquals(0.5f, sampleWeight(Control.ParamRub, 1f, 0.75f), 0.001f)
    }

    @Test fun jasmineCoreAndMeshUseTheSamePackagedAtlasAndControls() {
        val model = requireNotNull(BuiltinModel.fromKey("jasmine"))
        val runtime = File("../art/Jasmine/Runtime")
        val refs = JSONObject(File(runtime, model.manifest).readText()).getJSONObject("FileReferences")
        assertEquals("Jasmine.moc3", refs.getString("Moc"))
        assertTrue(File(runtime, refs.getString("Moc")).length() > 0)
        val mesh = JSONObject(File(runtime, model.mesh).readText())
        assertEquals(2048, mesh.getInt("size"))
        val atlas = mesh.optString("atlas", model.defaultAtlas)
        assertEquals(atlas, refs.getJSONArray("Textures").getString(0))
        val side = File(runtime, atlas).inputStream().buffered().use { stream ->
            val header = java.io.DataInputStream(stream)
            assertEquals(16, header.skipBytes(16))
            val width = header.readInt()
            assertEquals(width, header.readInt())
            assertTrue(width == 2048 || width == 4096)
            width
        }
        val params = mesh.getJSONArray("parameters")
        val keys = List(params.length()) { Control.valueOf(params.getString(it)) }
        assertTrue(Control.ParamLift in keys)
        val array = mesh.getJSONArray("layers")
        val layers = List(array.length()) { array.getJSONObject(it) }
        for ((i, layer) in layers.withIndex()) {
            assertFalse(layer.optBoolean("head", false))
            val rect = layer.getJSONArray("texture")
            for (axis in 0..1) {
                val start = rect.getInt(axis)
                assertTrue(start >= 0 && rect.getInt(axis + 2) in 1..(side - start))
            }
            val grid = layer.getJSONArray("grid")
            val n = (grid.getInt(0) + 1) * (grid.getInt(1) + 1) * 2
            assertEquals(n, layer.getJSONArray("base").length())
            val changes = layer.getJSONArray("changes")
            for (j in 0 until changes.length()) {
                val row = changes.getJSONArray(j)
                val key = keys[row.getInt(0)]
                val at = row.getDouble(1).toFloat()
                assertEquals(1f, sampleWeight(key, at, at), 0.001f)
                assertTrue(row.getJSONArray(3).length() in listOf(0, n))
            }
            if (!layer.isNull("mask") && layer.getString("mask").isNotBlank()) {
                assertEquals(layer.getString("mask"), layers[i - 1].getString("name"))
            }
        }
        for (eye in listOf("L", "R")) {
            val pupil = layers.single { it.getString("name") == "pupil_$eye" }
            assertEquals("white_$eye", pupil.getString("mask"))
        }
        val tracks = DewTracks(File(runtime, model.tracks).readText())
        val paramsAtStart = PetParameters()
        tracks.apply(0, paramsAtStart, 1f)
        assertTrue(paramsAtStart.values.all { it.isFinite() })
    }
}
