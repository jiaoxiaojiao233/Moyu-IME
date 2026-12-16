package dev.moyu.core

/** Only keyboard presentation and behavior; never contains entered text. */
data class KeyboardPreferences(
    val heightDp: Int = 224,
    val landscapeHeightDp: Int = 176,
    val fontSizeSp: Int = 21,
    val gapDp: Float = 2.5f,
    val bottomInsetDp: Int = 0,
    val theme: String = "跟随系统",
    val vibrate: Boolean = true,
    val vibrationStrength: Int = 40,
    val preview: Boolean = false,
    val longPressMs: Int = 450,
    val secondaryHints: Boolean = true,
    val numberRow: Boolean = false,
    val spaceCursor: Boolean = true,
    val defaultLanguage: String = "CN",
    val rememberLanguage: Boolean = true,
    val lastLanguage: String = "CN"
) {
    fun toMap(): Map<String, String> = mapOf(
        "height" to heightDp.toString(), "theme" to theme, "vibrate" to vibrate.toString(),
        "keyboard.landscapeHeight" to landscapeHeightDp.toString(),
        "keyboard.fontSize" to fontSizeSp.toString(), "keyboard.gap" to gapDp.toString(),
        "keyboard.bottomInset" to bottomInsetDp.toString(),
        "keyboard.vibrationStrength" to vibrationStrength.toString(),
        "keyboard.preview" to preview.toString(), "keyboard.longPressMs" to longPressMs.toString(),
        "keyboard.secondaryHints" to secondaryHints.toString(), "keyboard.numberRow" to numberRow.toString(),
        "keyboard.spaceCursor" to spaceCursor.toString(), "keyboard.defaultLanguage" to defaultLanguage,
        "keyboard.rememberLanguage" to rememberLanguage.toString(), "keyboard.lastLanguage" to lastLanguage
    )

    companion object {
        fun read(settings: Settings) = from(settings.data.value)
        fun from(values: Map<String, String>): KeyboardPreferences {
            val defaults = KeyboardPreferences()
            fun int(key: String, default: Int, min: Int, max: Int) =
                (values[key]?.toIntOrNull() ?: default).coerceIn(min, max)
            fun flag(key: String, default: Boolean) = values[key]?.toBooleanStrictOrNull() ?: default
            fun language(key: String) = values[key]?.takeIf { it == "CN" || it == "EN" } ?: "CN"
            return KeyboardPreferences(
                heightDp = int("height", defaults.heightDp, 160, 320),
                landscapeHeightDp = int("keyboard.landscapeHeight", defaults.landscapeHeightDp, 120, 240),
                fontSizeSp = int("keyboard.fontSize", defaults.fontSizeSp, 16, 28),
                gapDp = (values["keyboard.gap"]?.toFloatOrNull()?.takeIf { it.isFinite() }
                    ?: defaults.gapDp).coerceIn(0f, 8f),
                bottomInsetDp = int("keyboard.bottomInset", defaults.bottomInsetDp, 0, 48),
                theme = values["theme"]?.takeIf { it in listOf("跟随系统", "浅色", "深色") } ?: defaults.theme,
                vibrate = flag("vibrate", defaults.vibrate),
                vibrationStrength = int("keyboard.vibrationStrength", defaults.vibrationStrength, 0, 100),
                preview = flag("keyboard.preview", defaults.preview),
                longPressMs = int("keyboard.longPressMs", defaults.longPressMs, 250, 800),
                secondaryHints = flag("keyboard.secondaryHints", defaults.secondaryHints),
                numberRow = flag("keyboard.numberRow", defaults.numberRow),
                spaceCursor = flag("keyboard.spaceCursor", defaults.spaceCursor),
                defaultLanguage = language("keyboard.defaultLanguage"),
                rememberLanguage = flag("keyboard.rememberLanguage", defaults.rememberLanguage),
                lastLanguage = language("keyboard.lastLanguage")
            )
        }
    }
}

fun Settings.keyboard(): KeyboardPreferences = KeyboardPreferences.read(this)
