package dev.moyu.overlay

import kotlin.math.pow

data class OverlayColor private constructor(
    val name:String, val title:String, private val rgb:Int, private val light:Int,
    private val day:Int, private val night:Int, private val dayAccent:Int=rgb
) {

    val fill=opaque(rgb)
    val foreground=if(luminance(fill)>.179) BLACK else WHITE
    val outline=if(foreground==WHITE)opaque(light) else mix(fill,BLACK,40)
    fun accent(dark:Boolean)=opaque(if(dark)light else dayAccent)
    fun surface(dark:Boolean)=opaque(if(dark)night else day)

    companion object {
        const val KEY="overlayColor"
        const val LAST_CUSTOM="lastCustomOverlayColor"
        private const val BLACK=-0x1000000
        private const val WHITE=-1
        private val hexPattern=Regex("[0-9a-fA-F]{6}")
        val presets=listOf(
            OverlayColor("JADE","墨绿",0x116557,0x89e1cc,0xf6faf9,0x243034),
            OverlayColor("BLUE","海蓝",0x24599b,0x9fcaff,0xf3f7ff,0x202c40),
            OverlayColor("VIOLET","藤紫",0x6946a1,0xceb3ff,0xf9f5ff,0x30283e),
            OverlayColor("ROSE","玫红",0x9d365d,0xffafc9,0xfff5f8,0x3a2530),
            OverlayColor("AMBER","琥珀",0x965014,0xffc48a,0xfff8ef,0x362b21),
            OverlayColor("SLATE","石墨",0x404b5b,0xc6d1e1,0xf6f7fa,0x262c34)
        )
        fun from(value:String?)=presets.firstOrNull { it.name==value } ?: custom(value) ?: presets.first()
        fun hex(color:Int)="#"+(color and 0xffffff).toString(16).padStart(6,'0').uppercase()
        fun custom(value:String?):OverlayColor? {
            val digits=value?.trim()?.removePrefix("#") ?: return null
            if(!hexPattern.matches(digits))return null
            val rgb=digits.toInt(16)
            // Preserve the exact fill. Only adapt the surrounding surfaces and action text.
            val darkAccent=mix(rgb,BLACK,(0..100 step 10).first { luminance(mix(rgb,BLACK,it))<=.14 })
            val lightAccent=mix(rgb,WHITE,(0..100 step 10).first { luminance(mix(rgb,WHITE,it))>=.50 })
            return OverlayColor(hex(rgb),"自定义颜色",rgb,lightAccent,
                mix(WHITE,rgb,5),mix(0x1f242a,rgb,10),darkAccent)
        }

        private fun opaque(rgb:Int)=rgb or BLACK
        private fun mix(a:Int,b:Int,percent:Int):Int {
            fun channel(shift:Int)=(((a ushr shift and 255)*(100-percent)+
                (b ushr shift and 255)*percent+50)/100) shl shift
            return opaque(channel(16) or channel(8) or channel(0))
        }
        private fun luminance(rgb:Int):Double {
            fun linear(shift:Int):Double {
                val c=(rgb ushr shift and 255)/255.0
                return if(c<=.04045)c/12.92 else ((c+.055)/1.055).pow(2.4)
            }
            return .2126*linear(16)+.7152*linear(8)+.0722*linear(0)
        }
    }
}
