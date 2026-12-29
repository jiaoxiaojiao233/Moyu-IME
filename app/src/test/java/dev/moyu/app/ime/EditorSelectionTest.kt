package dev.moyu.app.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorSelectionTest {
    @Test fun onlyKnownCollapsedPositionsAllowInsertion() {
        assertEquals(EditorSelection.CARET, EditorSelection.from(0, 0))
        assertEquals(EditorSelection.CARET, EditorSelection.from(12, 12))
        assertEquals(EditorSelection.RANGE, EditorSelection.from(1, 4))
        assertEquals(EditorSelection.RANGE, EditorSelection.from(4, 1))
        assertEquals(EditorSelection.UNKNOWN, EditorSelection.from(-1, -1))
        assertEquals(EditorSelection.UNKNOWN, EditorSelection.from(-1, 2))
        assertEquals(EditorSelection.UNKNOWN, EditorSelection.from(2, -1))
    }
}
