package com.molidx.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SkinLibraryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun newInstallUsesJasmineWithOrWithoutCore() {
        val fresh = Settings()
        assertTrue(fresh.dynamicSkin)
        assertEquals("jasmine", fresh.petModel)
        val inventory = migrateSkinLibrary(null, fresh, temp.root)
        assertEquals(SkinLibrary.BUILTIN_JASMINE, inventory.currentSkinId)
        val jasmine = inventory.entry(inventory.currentSkinId)!!
        assertTrue(jasmine.isBuiltin)
        assertFalse(jasmine.requiresCore)
        for (core in listOf(true, false)) {
            assertEquals("Live2D · 小茉莉", jasmine.displayName(core))
            assertEquals(fresh, inventory.applyTo(fresh, core))
        }
    }

    @Test fun upgradeClassicOnceThenRespectAnExplicitReturnToClassic() {
        val legacy = Settings(dynamicSkin = false, petModel = "")
        val saved = SkinLibraryCodec.decode("""{"currentSkinId":"builtin:classic","legacyMigrationComplete":true}""")
        val upgraded = migrateSkinLibrary(saved, legacy, temp.root)
        assertEquals(SkinLibrary.BUILTIN_JASMINE, upgraded.currentSkinId)
        assertEquals(SkinLibrary.BUILTIN_JASMINE, migrateSkinLibrary(null, legacy, temp.root).currentSkinId)
        val classic = upgraded.copy(currentSkinId = SkinLibrary.BUILTIN_CLASSIC)
        val persisted = SkinLibraryCodec.decode(SkinLibraryCodec.encode(classic))
        val reopened = migrateSkinLibrary(persisted, Settings(), temp.root)
        assertEquals(classic, reopened)
        assertEquals(legacy, reopened.applyTo(Settings(), coreAvailable = false))
    }

    @Test fun preserveBothDewVariantsWithOrWithoutAnInventory() {
        for ((id, key) in mapOf(SkinLibrary.BUILTIN_DEW to "dew", SkinLibrary.BUILTIN_LAYERED to "")) {
            val legacy = Settings(dynamicSkin = true, petModel = key)
            val saved = SkinLibrary(schemaVersion = 1, currentSkinId = id)
            val old = migrateSkinLibrary(saved, Settings(), temp.root)
            assertEquals(id, old.currentSkinId)
            assertEquals(id, migrateSkinLibrary(null, legacy, temp.root).currentSkinId)
            assertEquals(id, migrateSkinLibrary(SkinLibraryCodec.decode("{}"), legacy, temp.root).currentSkinId)
            assertEquals(legacy, old.applyTo(Settings(), coreAvailable = false))
        }
    }

    @Test fun preserveSettingsOnlyImportAndFallBackToJasmineOnlyWhenRemovingCurrent() {
        val name = temp.newFile("pet-custom.zip").apply { writeText("legacy model") }.name
        for (imported in listOf(name, "")) {
            val legacy = Settings(dynamicSkin = true, petModel = name, importedPet = imported)
            val library = migrateSkinLibrary(null, legacy, temp.root)
            val current = library.entry(library.currentSkinId)!!
            assertTrue(current.requiresCore)
            assertEquals(name, current.fileName)
            assertEquals(name, library.applyTo(Settings(), coreAvailable = true).petModel)
            val portable = library.applyTo(Settings(), coreAvailable = false)
            assertEquals(name, portable.importedPet)
            val reopened = migrateSkinLibrary(library.copy(schemaVersion = 1), portable, temp.root)
            assertEquals(library, reopened)
            assertEquals(SkinLibrary.BUILTIN_JASMINE, reopened.withoutImport(current.id).currentSkinId)
            val dew = reopened.copy(currentSkinId = SkinLibrary.BUILTIN_DEW)
            assertEquals(SkinLibrary.BUILTIN_DEW, dew.withoutImport(current.id).currentSkinId)
        }
    }

    @Test fun oldClassicUsesNewLabelWithoutRenamingImportsOrChangingSelection() {
        val classic = SkinEntry("builtin:classic", "经典 · 小茉莉", SkinEntry.TYPE_BUILTIN, "")
        val custom = classic.copy(id = "skin:user", type = SkinEntry.TYPE_LIVE2D, renderModel = "pet-test.zip")
        val library = SkinLibrary(currentSkinId = custom.id, skins = listOf(classic, custom))
        val saved = SkinLibraryCodec.decode(SkinLibraryCodec.encode(library))
        for (core in listOf(true, false)) {
            assertEquals("经典·小茉莉--初代皮肤", saved.entry(classic.id)!!.displayName(core))
            assertEquals(custom.name, saved.entry(saved.currentSkinId)!!.displayName(core))
        }
        assertEquals(library, saved)
    }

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
        val ids = setOf(SkinLibrary.BUILTIN_CLASSIC, SkinLibrary.BUILTIN_LAYERED, SkinLibrary.BUILTIN_DEW, SkinLibrary.BUILTIN_JASMINE)
        assertEquals(4, ids.size)
        assertFalse(ids.contains("经典 · 小茉莉"))
        assertTrue(SkinLibrary.BUILTIN_DEW.startsWith("builtin:"))
    }
}
