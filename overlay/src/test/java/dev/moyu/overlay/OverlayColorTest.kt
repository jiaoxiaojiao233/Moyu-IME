package dev.moyu.overlay

import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class OverlayColorTest {
    @Test fun keepsBeta11PreferenceNames(){
        val names=listOf("JADE","BLUE","VIOLET","ROSE","AMBER","SLATE")
        assertEquals(names,OverlayColor.presets.map {it.name})
        names.forEach { assertEquals(it,OverlayColor.from(it).name) }
    }

    @Test fun canonicalOpaqueHex(){
        val color=OverlayColor.custom("  #01bf0a  ")!!
        assertEquals(0xff01bf0a.toInt(),color.fill)
        assertEquals("#01BF0A",color.name)
        assertEquals(color,OverlayColor.from("01BF0a"))
        assertEquals(color,OverlayColor.from(color.name))
    }

    @Test fun invalidInputDoesNotProduceACustomColor(){
        for(value in listOf(null,"","#ABC","12345G","##123456","+FF123","#11223344","12 345")){
            assertNull(OverlayColor.custom(value))
            assertEquals("JADE",OverlayColor.from(value).name)
        }
    }

    private fun contrast(a:Int,b:Int):Double{
        fun luminance(rgb:Int):Double{
            fun channel(shift:Int):Double{
                val v=(rgb shr shift and 255)/255.0
                return if(v<=0.04045)v/12.92 else ((v+0.055)/1.055).pow(2.4)
            }
            return 0.2126*channel(16)+0.7152*channel(8)+0.0722*channel(0)
        }
        val x=luminance(a)
        val y=luminance(b)
        return (maxOf(x,y)+0.05)/(minOf(x,y)+0.05)
    }

    @Test fun opaqueLabelAndPanelContrast(){
        val levels=0..255 step 17
        for(r in levels)for(g in levels)for(b in levels){
            val rgb=(r shl 16) or (g shl 8) or b
            val color=OverlayColor.custom(OverlayColor.hex(rgb))!!
            assertEquals(rgb,color.fill and 0xffffff)
            assertTrue(color.name,contrast(color.fill,color.foreground)>=4.5)
            for(dark in listOf(false,true)){
                val accent=color.accent(dark)
                val surface=color.surface(dark)
                assertTrue(color.name,contrast(accent,surface)>=4.5)
                assertTrue(color.name,contrast(accent,if(dark)0xff123c36.toInt() else -1)>=4.5)
                assertTrue(color.name,contrast(surface,if(dark)0xffb0c6c6.toInt() else 0xff536d70.toInt())>=4.5)
            }
        }
    }
}
