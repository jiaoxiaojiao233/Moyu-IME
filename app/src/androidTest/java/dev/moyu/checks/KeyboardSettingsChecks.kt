package dev.moyu.checks

import dev.moyu.core.KeyboardPreferences
import dev.moyu.core.Settings
import dev.moyu.core.keyboard

/** Call from a dedicated test runner, off the UI thread. Restores every touched value. */
object KeyboardSettingsChecks {
    suspend fun run(settings: Settings): String {
        settings.awaitReady()
        val initial = KeyboardPreferences().toMap().keys.associateWith { settings[it] }
        val unrelated = settings.data.value.filterKeys { it !in initial }
        val custom = KeyboardPreferences(heightDp = 280, landscapeHeightDp = 150,
            fontSizeSp = 25, gapDp = 4f, bottomInsetDp = 12, theme = "深色", vibrate = false,
            vibrationStrength = 75, preview = true, longPressMs = 700, secondaryHints = false,
            numberRow = true, spaceCursor = false, defaultLanguage = "EN", rememberLanguage = false,
            lastLanguage = "EN")
        try {
            settings.update(custom.toMap())
            check(settings.keyboard() == custom) { "Keyboard preference persistence failed" }
            settings.update(KeyboardPreferences().toMap())
            check(settings.keyboard() == KeyboardPreferences()) { "Keyboard reset failed" }
            check(unrelated.all { (key, value) -> settings[key] == value }) { "Reset changed unrelated settings" }
            return "16 keyboard settings persisted and restored; unrelated settings preserved"
        } finally {
            settings.update(initial)
        }
    }
}
