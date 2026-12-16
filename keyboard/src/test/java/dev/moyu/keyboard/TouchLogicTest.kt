package dev.moyu.keyboard

import org.junit.Assert.*
import org.junit.Test

class TouchLogicTest {
    @Test fun spaceTapDoesNotMove() {
        val drag=SpaceDrag(12f);drag.start(100f)
        assertEquals(0,drag.move(106f));assertFalse(drag.dragging)
    }
    @Test fun spaceDragUsesDistanceAndReversal() {
        val drag=SpaceDrag(12f);drag.start(100f)
        assertEquals(1,drag.move(113f));assertTrue(drag.dragging)
        assertEquals(2,drag.move(137f))
        assertEquals(0,drag.move(138f))
        assertEquals(-2,drag.move(113f))
        assertEquals(-2,drag.move(87f))
        assertTrue(drag.dragging)
        drag.start(50f);assertFalse(drag.dragging)
        assertEquals(0,drag.move(50f))
    }
    @Test fun longPressMappingsAreExplicitAndComplete() {
        assertEquals("1234567890","qwertyuiop".map {KeyAlternates.forKey(it.toString())}.joinToString(""))
        for(c in 'a'..'z') assertNotNull(KeyAlternates.forKey(c.toString()))
        assertNull(KeyAlternates.forKey("⌫"));assertNull(KeyAlternates.forKey("空格"))
    }
    @Test fun repeatAcceleratesWithBoundedRate() {
        assertEquals(85L,KeyAlternates.repeatDelay(0))
        assertEquals(60L,KeyAlternates.repeatDelay(10))
        assertEquals(40L,KeyAlternates.repeatDelay(30))
        repeat(100000) {assertTrue(KeyAlternates.repeatDelay(it)>=40L)}
    }
    @Test fun gestureStressReturnsExactlyDistanceSteps() {
        val drag=SpaceDrag(12f)
        repeat(1000) {
            drag.start(0f)
            var total=0
            repeat(100) {i->total+=drag.move(i.toFloat())}
            assertEquals(8,total)
            total+=drag.move(0f);assertEquals(0,total)
        }
    }
}
