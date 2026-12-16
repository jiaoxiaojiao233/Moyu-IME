package dev.moyu.core

import org.junit.Assert.*
import org.junit.Test

class KeyboardPreferencesTest {
    @Test fun defaultsAndLegacySettingsRemainCompatible() {
        assertEquals(KeyboardPreferences(), KeyboardPreferences.from(emptyMap()))
        val old = KeyboardPreferences.from(mapOf("height" to "260", "theme" to "深色", "vibrate" to "false"))
        assertEquals(260, old.heightDp)
        assertEquals("深色", old.theme)
        assertFalse(old.vibrate)
        assertEquals(176, old.landscapeHeightDp)
    }

    @Test fun allKeyboardOptionsRoundTripAndRestoreWithoutTouchingOtherSettings() {
        val custom = KeyboardPreferences(278, 140, 25, 4f, 18, "浅色", false, 70,
            true, 650, false, true, false, "EN", false, "EN")
        assertEquals(custom, KeyboardPreferences.from(custom.toMap()))
        val combined = mapOf("profiles" to "synthetic", "backend" to "Shizuku") + custom.toMap()
        val reset = combined + KeyboardPreferences().toMap()
        assertEquals(KeyboardPreferences(), KeyboardPreferences.from(reset))
        assertEquals("synthetic", reset["profiles"])
        assertEquals("Shizuku", reset["backend"])
    }

    @Test fun corruptAndOutOfRangeSettingsCannotBreakGeometryOrTimers() {
        val result = KeyboardPreferences.from(mapOf("height" to "-9", "keyboard.landscapeHeight" to "9000",
            "keyboard.fontSize" to "bad", "keyboard.gap" to "NaN", "keyboard.longPressMs" to "0",
            "keyboard.bottomInset" to "500", "keyboard.vibrationStrength" to "-1",
            "keyboard.defaultLanguage" to "unknown", "keyboard.preview" to "maybe", "theme" to "unknown"))
        assertEquals(160, result.heightDp)
        assertEquals(240, result.landscapeHeightDp)
        assertEquals(21, result.fontSizeSp)
        assertEquals(2.5f, result.gapDp)
        assertEquals(250, result.longPressMs)
        assertEquals(48, result.bottomInsetDp)
        assertEquals(0, result.vibrationStrength)
        assertEquals("CN", result.defaultLanguage)
        assertFalse(result.preview)
        assertEquals("跟随系统", result.theme)
    }
}
