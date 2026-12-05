package com.unimate.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeTest {
    @Test
    fun storedValuesDecodeToTheirCorrespondingModes() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromPreference("system"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromPreference("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromPreference("dark"))
    }

    @Test
    fun missingValueUsesSystemAppearance() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromPreference(null))
    }

    @Test
    fun unknownValueUsesSystemAppearance() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromPreference("future_mode"))
    }
}
