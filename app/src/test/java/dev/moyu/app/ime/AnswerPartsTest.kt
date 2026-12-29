package dev.moyu.app.ime

import org.junit.Assert.*
import org.junit.Test

class AnswerPartsTest {
    @Test fun completeAnswersRoundTripAcrossOldBoundaries(){
        for(length in listOf(1,479,480,481,600,898,899,900,901,4096,64001,512000)){
            val input="文".repeat(length)
            val parts=answerParts(input)
            assertTrue(parts.all { it.length in 1..480 })
            assertEquals(input,parts.joinToString(""))
        }
    }

    @Test fun keepPairsMarksAndLineBreaksTogether(){
        for(cluster in listOf("🌊","e\u0301","\r\n")){
            val prefix="字".repeat(479)
            val parts=answerParts(prefix+cluster+"尾")
            assertEquals(listOf(prefix,cluster+"尾"),parts)
        }
    }

    @Test fun oversizedClusterStillMakesProgress(){
        val input="a"+"\u0301".repeat(1250)
        val parts=answerParts(input)
        assertTrue(parts.all { it.length in 1..480 })
        assertEquals(input,parts.joinToString(""))
    }

    @Test fun unavailableEditorIsNeverRetried(){
        var calls=0
        assertFalse(tryEditorAction { calls++;error("closed editor") })
        assertEquals(1,calls)
        assertFalse(tryEditorAction { false })
        assertTrue(tryEditorAction { true })
    }
}
