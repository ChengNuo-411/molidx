package com.molidx.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeDefaultsTest {
    @Test fun newInstallUsesOpaqueJasmineGreenEverywhere() {
        val settings = Settings()
        val green = 0xFF2F8F6A.toInt()
        assertEquals(green, settings.jasmineThemeColor)
        assertEquals(green, settings.uiThemeColor)
        assertEquals(green, settings.overlayThemeColor)
        assertEquals(green, settings.effectiveOverlayColor)
    }

    @Test fun migrationRepairsOnlyTheOldDefaultAndIsIdempotent() {
        val repaired = ThemeDefaults.migrateColor(0x002F8F6A)
        assertEquals(0xFF2F8F6A.toInt(), repaired)
        assertEquals(repaired, ThemeDefaults.migrateColor(repaired))
        for (custom in listOf(0xFF1565C0.toInt(), 0x802F8F6A.toInt(), 0x002F8F6B, 0)) {
            assertEquals(custom, ThemeDefaults.migrateColor(custom))
        }
    }

    @Test fun overlayCanFollowRepairedUiOrKeepItsOwnColor() {
        val custom = 0xFFAD1457.toInt()
        val settings = Settings(
            uiThemeColor = ThemeDefaults.migrateColor(0x002F8F6A),
            overlayThemeColor = ThemeDefaults.migrateColor(custom),
        )
        assertEquals(0xFF2F8F6A.toInt(), settings.effectiveOverlayColor)
        assertEquals(custom, settings.copy(overlayFollowUiColor = false).effectiveOverlayColor)
        assertEquals(custom, Settings(uiThemeColor = custom).effectiveOverlayColor)
    }
}
