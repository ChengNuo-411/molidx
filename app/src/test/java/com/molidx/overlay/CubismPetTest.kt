package com.molidx.overlay

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CubismPetTest {
    @Test fun coreCheckRejectsBlankFrozenAndCrossedEyeFrames() {
        val blank = IntArray(256 * 256)
        val rest = IntArray(blank.size) { if (it / 256 in 32..223 && it % 256 in 32..223) -1 else 0 }
        fun changed(x: Int, y: Int, n: Int) = rest.copyOf().apply {
            for (j in y until y + n) fill(0xff33aa77.toInt(), j * 256 + x, j * 256 + x + n)
        }
        val wink = changed(80, 96, 16)
        val mouth = changed(120, 128, 12)
        val turn = changed(90, 90, 35)
        verifyDewFrames(rest, wink, mouth, turn, rest)
        assertThrows(IllegalStateException::class.java) { verifyDewFrames(rest, blank, mouth, turn, rest) }
        assertThrows(IllegalStateException::class.java) { verifyDewFrames(rest, wink, rest, turn, rest) }
        assertThrows(IllegalStateException::class.java) { verifyDewFrames(rest, turn, mouth, turn, wink) }
        assertThrows(IllegalStateException::class.java) { verifyDewFrames(rest, changed(90, 94, 64), mouth, turn, rest) }
    }

    @Test fun coreCheckRejectsLowerRightCropEvenWhenPixelCountLooksValid() {
        val crop = IntArray(256 * 256) { if (it / 256 >= 120 && it % 256 >= 120) -1 else 0 }
        val failure = assertThrows(IllegalStateException::class.java) {
            verifyDewFrames(crop, crop, crop, crop, crop)
        }
        assertTrue(failure.message.orEmpty().contains("裁切"))
    }

    @Test fun actualDewMeshesStayCenteredWithDifferentCoreOrigins() {
        val layers = JSONObject(File("src/main/assets/dew-mesh.json").readText()).getJSONArray("layers")
        val visible = (0 until layers.length()).map { layers.getJSONObject(it) }
            .filter { it.getDouble("alpha") > 0 }.map { layer ->
                val a = layer.getJSONArray("base")
                FloatArray(a.length()) { a.getDouble(it).toFloat() }
            }
        for (origin in listOf(0f, 768f, 1536f)) {
            val core = visible.map { vertices ->
                FloatArray(vertices.size) { i ->
                    if (i % 2 == 0) (vertices[i] - origin) / 768f else (origin - vertices[i]) / 768f
                }
            }
            val view = CoreViewport(core, 1536f, 1536f, 768f, 384)
            val all = core.flatMap { src -> FloatArray(src.size).also { view.project(src, it) }.toList() }
            assertTrue(all.all { it in 10f..374f })
            for (axis in 0..1) {
                val coords = all.filterIndexed { index, _ -> index % 2 == axis }
                assertEquals(192f, (coords.max() + coords.min()) / 2, 0.01f)
                assertTrue(coords.max() - coords.min() > 275f)
            }
        }
    }

    @Test fun rectangularModelUsesOneStableScaleAcrossAnimationAndMasks() {
        val neutral = floatArrayOf(0f, 0f, 1f, -2f)
        val view = CoreViewport(listOf(neutral), 500f, 1000f, 500f, 400)
        val out = FloatArray(4)
        view.project(neutral, out)
        assertArrayEquals(floatArrayOf(110f, 20f, 290f, 380f), out, 0.01f)
        view.project(floatArrayOf(0.5f, -1f, 0.6f, -1.1f), out)
        assertArrayEquals(floatArrayOf(200f, 200f, 218f, 218f), out, 0.01f)
    }

    @Test fun packagedDewResourcesLoadThroughTheZipImporter() {
        val dir = File("../art/Live2D/Runtime")
        val zipFile = File.createTempFile("dew-runtime-", ".zip")
        try {
            ZipOutputStream(zipFile.outputStream()).use { zip ->
                for (file in dir.walkTopDown().filter { it.isFile }) {
                    zip.putNextEntry(ZipEntry(file.relativeTo(dir).invariantSeparatorsPath))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            ModelArchive(zipFile).use { model ->
                assertEquals("Dew.moc3", model.moc)
                assertArrayEquals(File(dir, model.moc).readBytes(), model.read(model.moc))
                assertEquals(listOf("Dew.2048/texture_00.png"), model.textures)
                val texture = model.textures.single()
                assertArrayEquals(File(dir, texture).readBytes(), model.read(texture))
            }
        } finally { zipFile.delete() }
    }

    @Test fun sampledCurvesUseNeutralAndMidpointWeights() {
        val eye = Control.ParamEyeLOpen
        assertEquals(1f, sampleWeight(eye, 0f, 0f), 0.001f)
        assertEquals(0f, sampleWeight(eye, 0f, 0.18f), 0.001f)
        assertEquals(1f, sampleWeight(eye, 0.18f, 0.18f), 0.001f)
        assertEquals(0f, sampleWeight(eye, 0.18f, 1f), 0.001f)
        assertEquals(0.5f, sampleWeight(Control.ParamAngleX, -30f, -15f), 0.001f)
        assertEquals(0f, sampleWeight(Control.ParamAngleX, -30f, 15f), 0.001f)
        for (i in 15..100) {
            val value = i / 100f
            val total = sampleWeight(Control.ParamMouthOpenY, 0.15f, value) +
                sampleWeight(Control.ParamMouthOpenY, 1f, value)
            assertEquals(1f, total, 0.001f)
        }
    }

    @Test fun pointerAndReplyDriveIndependentStandardParameters() {
        val rig = PetRig()
        val controls = PetParameters()
        rig.say("好", 0)
        rig.update(75, PetMotion.IDLE)
        controls.look(1.5f, -1.5f, 75)
        controls.update(rig, PetMotion.IDLE, 75)
        assertEquals(1f, controls[Control.ParamEyeBallX], 0.001f)
        assertTrue(controls[Control.ParamAngleY] < 0f)
        assertTrue(controls[Control.ParamMouthOpenY] > 0f)
        rig.update(3000, PetMotion.IDLE)
        controls.update(rig, PetMotion.IDLE, 3000)
        assertEquals(0f, controls[Control.ParamEyeBallX], 0.001f)
        assertEquals(0f, controls[Control.ParamMouthOpenY], 0.001f)
    }

    @Test fun greetingWinksOnceThenIdleLoopsAndSpeechHasPriority() {
        val tracks = DewTracks(File("src/main/assets/dew-tracks.json").readText())
        val params = PetParameters()
        tracks.apply(0, params, 1f)
        tracks.apply(800, params, 1f)
        assertEquals(0f, params[Control.ParamEyeLOpen], 0.001f)
        assertEquals(1f, params[Control.ParamEyeROpen], 0.001f)
        tracks.apply(3000, params, 1f)
        val initial = params.values.copyOf()
        tracks.apply(7000, params, 1f)
        assertArrayEquals(initial, params.values, 0.001f)
        val rig = PetRig()
        rig.say("呀", 7100)
        rig.update(7175, PetMotion.IDLE)
        params.update(rig, PetMotion.IDLE, 7175)
        tracks.apply(7175, params, params.idleWeight)
        assertEquals(rig.mouth, params[Control.ParamMouthOpenY], 0.001f)
    }

    @Test fun bakedGridAndAtlasMatchTheRuntimePackage() {
        val root = JSONObject(File("src/main/assets/dew-mesh.json").readText())
        val ids = root.getJSONArray("parameters")
        for (i in 0 until ids.length()) Control.valueOf(ids.getString(i))
        val layers = root.getJSONArray("layers")
        val order = mutableListOf<String>()
        for (i in 0 until layers.length()) {
            val layer = layers.getJSONObject(i)
            order += layer.getString("name")
            val grid = layer.getJSONArray("grid")
            val n = (grid.getInt(0) + 1) * (grid.getInt(1) + 1) * 2
            assertEquals(n, layer.getJSONArray("base").length())
            val rect = layer.getJSONArray("texture")
            for (axis in 0..1) assertTrue(rect.getInt(axis) >= 0 && rect.getInt(axis) + rect.getInt(axis + 2) <= 2048)
            val changes = layer.getJSONArray("changes")
            for (j in 0 until changes.length()) {
                val row = changes.getJSONArray(j)
                assertTrue(row.getInt(0) in 0 until ids.length())
                assertTrue(row.getJSONArray(3).length() in listOf(0, n))
            }
        }
        assertEquals(23, order.toSet().size)
        val i = order.indexOf("white_L")
        assertEquals(listOf("white_L", "white_R", "pupil_L", "pupil_R"), order.subList(i, i + 4))
    }

    private fun archive(moc: String, duplicate: Boolean = false): File {
        val path = File.createTempFile("dew", ".zip")
        ZipOutputStream(path.outputStream()).use { zip ->
            fun add(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            add("pet/dew.model3.json", """{"Version":3,"FileReferences":{"Moc":"$moc","Textures":["skin.png"]}}""")
            add("pet/$moc", "sample")
            add("pet/skin.png", "placeholder")
            if (duplicate) add("extra.model3.json", "{}")
        }
        return path
    }

    @Test fun archiveHandlesNestedModelsAndReadLimits() {
        val file = archive("dew.moc3")
        try {
            ModelArchive(file).use { bundle ->
                assertEquals("pet/dew.moc3", bundle.moc)
                assertEquals(listOf("pet/skin.png"), bundle.textures)
                assertThrows(IllegalArgumentException::class.java) { bundle.read(bundle.moc, 2) }
            }
        } finally { file.delete() }
    }

    @Test fun rejectsAmbiguousOrEscapingModelPaths() {
        for (file in listOf(archive("../dew.moc3"), archive("dew.moc3", duplicate = true))) {
            try {
                assertThrows(IllegalArgumentException::class.java) { ModelArchive(file).close() }
            } finally { file.delete() }
        }
    }
}
