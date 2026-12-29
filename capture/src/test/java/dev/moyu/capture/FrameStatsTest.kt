package dev.moyu.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameStatsTest {
    private fun checkFrame(expected:FrameResult, background:Int, count:Int=0, stroke:Int=-1){
        val stats=FrameStats()
        stats.add(IntArray(100000){if(it<count)stroke else background})
        assertEquals(expected,stats.result())
    }
    @Test fun black()=checkFrame(FrameResult.DARK,0xff000000.toInt())
    @Test fun transparent()=checkFrame(FrameResult.DARK,0x00ffffff)
    @Test fun white()=checkFrame(FrameResult.FLAT,-1)
    @Test fun noise()=checkFrame(FrameResult.SPARSE,-1,1,0xff000000.toInt())
    @Test fun thinText()=checkFrame(FrameResult.CONTENT,-1,30,0xff000000.toInt())
    @Test fun tinyIndicator()=checkFrame(FrameResult.DARK,0xff000000.toInt(),60)
    @Test fun darkTheme()=checkFrame(FrameResult.CONTENT,0xff080808.toInt(),800)
}
