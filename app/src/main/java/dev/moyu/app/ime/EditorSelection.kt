package dev.moyu.app.ime

internal enum class EditorSelection {
    UNKNOWN, RANGE, CARET;

    companion object {
        fun from(start: Int, end: Int) = when {
            start < 0 || end < 0 -> UNKNOWN
            start == end -> CARET
            else -> RANGE
        }
    }
}
