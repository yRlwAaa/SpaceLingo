package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.model.AppBackground
import com.yrlwa.spacelingo.model.AppFont
import com.yrlwa.spacelingo.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test
    fun unknownPreferenceKeysFallBackToDefaults() {
        assertEquals(AppFont.SYSTEM, AppFont.fromKey(null))
        assertEquals(AppFont.SYSTEM, AppFont.fromKey("unknown-font"))
        assertEquals(AppBackground.MIST, AppBackground.fromKey(null))
        assertEquals(AppBackground.MIST, AppBackground.fromKey("unknown-color"))
    }

    @Test
    fun preferenceStorageKeysRoundTrip() {
        AppFont.entries.forEach { option ->
            assertEquals(option, AppFont.fromKey(option.storageKey))
        }
        AppBackground.entries.forEach { option ->
            assertEquals(option, AppBackground.fromKey(option.storageKey))
        }
        assertEquals(AppFont.entries.size, AppFont.entries.map { it.storageKey }.toSet().size)
        assertEquals(AppBackground.entries.size, AppBackground.entries.map { it.storageKey }.toSet().size)
        assertTrue(AppBackground.entries.map { it.argb }.toSet().size == AppBackground.entries.size)
    }

    @Test
    fun newAppearanceSettingsDefaultToSystemFontAndMistBackground() {
        val settings = AppSettings()
        assertEquals(AppFont.SYSTEM, settings.fontOption)
        assertEquals(AppBackground.MIST, settings.background)
    }
}
