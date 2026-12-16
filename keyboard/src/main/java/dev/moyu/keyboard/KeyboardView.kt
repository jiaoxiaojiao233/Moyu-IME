package dev.moyu.keyboard

// QWERTY row geometry derived from Vertick's WeikeKeyboardView. Independent actions and rendering.
import android.content.Context
import android.graphics.*
import android.view.*
import kotlin.math.*

class KeyboardView(ctx: Context, private val pressed:(String)->Unit):View(ctx) {
    var layer=Layer.CN
    var shifted=false
    var caps=false
    var extra=""
    var enter="换行"
    var dark=false
    var vibrate=true
    var heightDp=224
    private val d=resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
    private val controls=setOf("中/英","⇧","⌫","123","ABC","符")
    private data class Key(val touch:RectF,val key:String,val face:RectF)
    private val targets=ArrayList<Key>(42)
    private var layoutLayer:Layer?=null
    private var layoutExtra=""
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        layoutLayer=null
    }
    private var held:String?=null
    private val repeat=object:Runnable {
        override fun run() {
            if(held=="⌫") { pressed("⌫");postDelayed(this,65) }
        }
    }
    override fun onMeasure(w:Int,h:Int) {
        val maxH=resources.displayMetrics.heightPixels * .48f
        setMeasuredDimension(MeasureSpec.getSize(w),min(heightDp*d,maxH).roundToInt())
    }
    override fun onDraw(c:Canvas) {
        val bg=if(dark) 0xff171f24 else 0xffe5ebed
        c.drawColor(bg.toInt())
        val unit=height/4f
        if(layoutLayer!=layer || layoutExtra!=extra) rebuild(unit)
        for(i in targets.indices) {
            val (_,key,r)=targets[i]
            paint.color=when {
                held==key -> 0xff70beab
                key=="⏎" || key=="⇧" && shifted -> 0xff137263
                key in controls -> if(dark) 0xff445357 else 0xffc7d6d9
                dark->0xff2c363b
                else->0xffffffff
            }.toInt()
            c.drawRoundRect(r,7*d,7*d,paint)
            paint.color=if(dark || key=="⏎" || key=="⇧"&&shifted) Color.WHITE else 0xff12292d.toInt()
            val label=when(key) {
                "⏎" -> enter
                "⇧" -> if(caps) "⇪" else key
                "中/英" -> if(layer==Layer.CN) "英" else "中"
                else -> if(shifted) key.uppercase() else key
            }
            paint.textSize=min(if(label.length==1) 21*d else 15*d,unit*.47f)
            if(paint.measureText(label)>r.width()-4*d) paint.textSize*=max(.5f,(r.width()-4*d)/paint.measureText(label))
            c.drawText(label,r.centerX(),r.centerY()-(paint.descent()+paint.ascent())/2,paint)
        }
    }
    private fun rebuild(unit:Float) {
        layoutLayer=layer
        layoutExtra=extra
        targets.clear()
        fun row(i:Int,values:List<String>,inset:Float=0f,weights:List<Float> = List(values.size){1f}) {
            val step=(width-2*inset)/weights.sum()
            var x=inset
            for((j,key) in values.withIndex()) {
                val right=x+step*weights[j]
                val r=RectF(x,unit*i,right,unit*(i+1))
                targets.add(Key(RectF(r),key,r))
                r.inset(min(2.5f*d,r.width()*.07f),min(3*d,unit*.07f))
                x=right
            }
        }
        fun chars(s:String)=s.map { it.toString() }
        when(layer) {
            Layer.NUMBER,Layer.PHONE -> {
                row(0,listOf("1","2","3","⌫"))
                row(1,listOf("4","5","6",if(layer==Layer.PHONE) "+" else "-"))
                row(2,listOf("7","8","9",if(layer==Layer.PHONE) "#" else "符"))
                row(3,listOf("ABC","0",if(layer==Layer.PHONE) "*" else extra.ifEmpty { "." },"⏎"))
            }
            Layer.SYMBOL -> {
                row(0,chars("1234567890"))
                row(1,chars("!@#￥%&*()-"))
                row(2,chars("？；：、/‘’+=")+ "⌫")
                row(3,listOf("ABC","123","空格","，","。","⏎"),weights=listOf(1.6f,1.4f,2.8f,1f,1f,1.6f))
            }
            else -> {
                val edge=2*d
                val letterWidth=(width-2*edge)/10f
                row(0,chars("qwertyuiop"),edge)
                row(1,chars("asdfghjkl"),(width-9*letterWidth)/2)
                row(2,listOf(if(layer==Layer.CN) "'" else "⇧")+chars("zxcvbnm")+"⌫",edge,
                    listOf(1.5f)+List(7){1f}+1.5f)
                row(3,listOf("123","符","中/英",extra.ifEmpty {if(layer==Layer.CN)"，" else ","},
                    "空格",if(layer==Layer.CN)"。" else ".","⏎"),edge,listOf(1.35f,1f,1f,1f,3f,1f,1.65f))
            }
        }
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        val hit=targets.firstOrNull {it.touch.contains(e.x,e.y)}?.key
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held=hit
                if(vibrate && hit!=null) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if(hit=="⌫") { pressed(hit);postDelayed(repeat,400) }
            }
            MotionEvent.ACTION_MOVE -> if(held!="⌫") held=hit
            MotionEvent.ACTION_UP -> {
                if(hit!=null && held==hit && hit!="⌫") pressed(hit)
                performClick(); abort()
            }
            MotionEvent.ACTION_CANCEL -> abort()
        }
        invalidate()
        return true
    }
    fun abort() { held=null; removeCallbacks(repeat);invalidate() }
    override fun onDetachedFromWindow() { abort();super.onDetachedFromWindow() }
    override fun performClick():Boolean { super.performClick(); return true }
}
