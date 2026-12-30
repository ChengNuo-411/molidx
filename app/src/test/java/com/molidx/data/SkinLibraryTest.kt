package com.molidx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinLibraryTest {
    @Test fun codecRoundTripsStableIdAndMetadata() {
        val source = SkinLibrary(
            currentSkinId = "skin:abc",
            skins = listOf(
                SkinEntry(SkinLibrary.BUILTIN_CLASSIC, "经典 · 小茉莉", SkinEntry.TYPE_BUILTIN, ""),
                SkinEntry(
                    id = "skin:abc", name = "小狐狸", type = SkinEntry.TYPE_LIVE2D,
                    renderModel = "pet-a.zip", fileName = "pet-a.zip", sizeBytes = 1234,
                    importedAt = 99, favorite = true, author = "作者", version = "1.0",
                    description = "测试", contentHash = "abc", packageId = "fox",
                ),
            ),
            legacyMigrationComplete = true,
        )
        val decoded = SkinLibraryCodec.decode(SkinLibraryCodec.encode(source))
        assertEquals(source, decoded)
    }

    @Test fun decodeDropsDuplicateIdsAndClampsUnsafeQuota() {
        val raw = """{"schemaVersion":1,"currentSkinId":"skin:x","quotaBytes":1,"skins":[{"id":"skin:x","name":"A","type":"live2d","renderModel":"pet-a.zip"},{"id":"skin:x","name":"B","type":"live2d","renderModel":"pet-b.zip"}]}"""
        val decoded = SkinLibraryCodec.decode(raw)
        assertEquals(1, decoded.skins.size)
        assertEquals("A", decoded.skins.single().name)
        assertEquals(16L * 1024 * 1024, decoded.quotaBytes)
    }

    @Test fun builtinIdsAreIndependentFromDisplayNames() {
        val ids = setOf(SkinLibrary.BUILTIN_CLASSIC, SkinLibrary.BUILTIN_LAYERED, SkinLibrary.BUILTIN_DEW)
        assertEquals(3, ids.size)
        assertFalse(ids.contains("经典 · 小茉莉"))
        assertTrue(SkinLibrary.BUILTIN_DEW.startsWith("builtin:"))
    }
}
