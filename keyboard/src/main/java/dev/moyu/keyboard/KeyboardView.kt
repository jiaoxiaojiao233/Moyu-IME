package dev.moyu.keyboard

// QWERTY geometry derived from Vertick's WeikeKeyboardView; independent rendering and gestures.
import android.content.Context
import android.graphics.*
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.SparseArray
import android.view.*
import kotlin.math.*

class KeyboardView(ctx:Context,private val pressed:(String)->Unit):View(ctx) {
    var layer=Layer.CN
    var shifted=false
    var caps=false
    var extra=""
    var enter="换行"
    var dark=false
    var vibrate=true
    var heightDp=224
    var fontSizeSp=21
    var gapDp=2.5f
    var longPressMs=400
    var previewEnabled=false
    var sublabels=true
    var numberRow=false
    var spaceSwipe=true
    var vibrationStrength=35
    private val d=resources.displayMetrics.density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
    private val vibrator=ctx.getSystemService(Vibrator::class.java)
    private var effectStrength=-1
    private var effect:VibrationEffect?=null
    private val controls=setOf("中/英","⇧","⌫","123","ABC","符","更多")
    private data class Key(val touch:RectF,val key:String,val face:RectF,val upper:String=key.uppercase())
    private inner class Finger(val id:Int,var key:Key?,x:Float) {
        val initial=key
        val drag=SpaceDrag(12*d).apply { start(x) }
        var consumed=false
        var repeats=0
        val repeatGate=RepeatGate()
        val timer=object:Runnable {
            override fun run() {
                if(!repeatGate.active || fingers[id]!==this@Finger || key!==initial || consumed && initial?.key!="⌫") return
                if(initial?.key=="⌫") {
                    pressed("⌫");repeats++;postDelayed(this,KeyAlternates.repeatDelay(repeats))
                } else initial?.key?.let(KeyAlternates::forKey)?.let {
                    consumed=true;pressed(it);feedback();invalidate()
                }
            }
        }
    }
    private val fingers=SparseArray<Finger>()
    private val targets=ArrayList<Key>(60)
    private var layoutLayer:Layer?=null
    private var layoutExtra=""
    private var layoutNumber=false
    private var layoutGap=-1f
    private var symbolPage=0
    private var systemHaptics=true
    private val bubble=RectF()
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) { abort();layoutLayer=null }
    override fun onMeasure(w:Int,h:Int) {
        val maxH=resources.displayMetrics.heightPixels*.48f
        setMeasuredDimension(MeasureSpec.getSize(w),min(heightDp*d,maxH).roundToInt())
    }
    private fun ensureLayout() {
        if(layoutLayer!=layer || layoutExtra!=extra || layoutNumber!=numberRow || layoutGap!=gapDp) {
            abort();rebuild()
        }
    }
    override fun onDraw(c:Canvas) {
        ensureLayout()
        c.drawColor((if(dark) 0xff171f24 else 0xffe5ebed).toInt())
        for(i in targets.indices) {
            val (_,key,r)=targets[i]
            var held=false
            for(j in 0 until fingers.size()) if(fingers.valueAt(j).key===targets[i]) {held=true;break}
            paint.color=when {
                held -> 0xff70beab
                key=="⏎" || key=="⇧" && shifted -> 0xff137263
                key in controls -> if(dark) 0xff445357 else 0xffc7d6d9
                dark -> 0xff2c363b
                else -> 0xffffffff
            }.toInt()
            c.drawRoundRect(r,5*d,5*d,paint)
            paint.color=if(dark || key=="⏎" || key=="⇧"&&shifted) Color.WHITE else 0xff12292d.toInt()
            val label=when(key) {
                "⏎" -> enter
                "⇧" -> if(caps) "⇪" else key
                "left" -> "←"
                "right" -> "→"
                "中/英" -> if(layer==Layer.CN) "英" else "中"
                else -> if(shifted) targets[i].upper else key
            }
            paint.textSize=min(if(label.length==1) fontSizeSp*resources.displayMetrics.scaledDensity else 15*d,r.height()*.52f)
            if(paint.measureText(label)>r.width()-4*d) paint.textSize*=max(.5f,(r.width()-4*d)/paint.measureText(label))
            c.drawText(label,r.centerX(),r.centerY()-(paint.descent()+paint.ascent())/2,paint)
            if(sublabels && (layer==Layer.CN || layer==Layer.EN)) KeyAlternates.forKey(key)?.let {
                paint.textSize=9*d
                paint.color=(if(dark) 0xffa1bcb5 else 0xff627d75).toInt()
                c.drawText(it,r.right-7*d,r.top+10*d,paint)
            }
        }
        if(previewEnabled) for(i in 0 until fingers.size()) {
            val f=fingers.valueAt(i)
            val k=f.key?:continue
            if(k.key.length!=1 || f.consumed) continue
            val center=k.face.centerX().coerceIn(24*d,max(24*d,width-24*d))
            val top=max(0f,k.face.top-44*d)
            bubble.set(center-23*d,top,center+23*d,top+40*d)
            paint.color=0xff137263.toInt();c.drawRoundRect(bubble,5*d,5*d,paint)
            paint.color=Color.WHITE;paint.textSize=28*d
            c.drawText(if(shifted)k.upper else k.key,center,bubble.centerY()-(paint.ascent()+paint.descent())/2,paint)
        }
    }
    private fun rebuild() {
        layoutLayer=layer;layoutExtra=extra;layoutNumber=numberRow;layoutGap=gapDp
        targets.clear()
        val letters=layer==Layer.CN || layer==Layer.EN
        val offset=if(numberRow && letters)1 else 0
        val unit=height/(4f+offset)
        fun row(i:Int,values:List<String>,inset:Float=0f,weights:List<Float> = List(values.size){1f},absolute:Boolean=false) {
            val step=(width-2*inset)/weights.sum()
            var x=inset
            val y=(i+if(absolute)0 else offset)*unit
            for((j,key) in values.withIndex()) {
                val right=x+step*weights[j]
                val touch=RectF(if(j==0)0f else x,y,if(j==values.lastIndex)width.toFloat() else right,y+unit)
                val face=RectF(x,y,right,y+unit).apply { inset(min(gapDp.coerceIn(0f,6f)*d,width()*.15f),min(3*d,unit*.07f)) }
                targets.add(Key(touch,key,face));x=right
            }
        }
        fun chars(s:String)=s.map { it.toString() }
        if(offset==1) row(0,chars("1234567890"),absolute=true)
        when(layer) {
            Layer.PHONE -> {
                row(0,listOf("1","2","3","⌫"))
                row(1,listOf("4","5","6","+"))
                row(2,listOf("7","8","9","#"))
                row(3,listOf("ABC","0","*","⏎"))
            }
            Layer.NUMBER -> {
                row(0,listOf("1","2","3","⌫"))
                row(1,listOf("4","5","6",if('-' in extra) "-" else "符"))
                row(2,listOf("7","8","9",when {'.' in extra -> ".";'/' in extra -> "/";else -> "left"}))
                row(3,listOf("ABC","0",if(':' in extra) ":" else "right","⏎"))
            }
            Layer.SYMBOL -> {
                if(symbolPage==0) {
                    row(0,chars("1234567890"))
                    row(1,chars("!@#￥%&*()-"))
                    row(2,chars("？；：、/‘’+=")+"⌫")
                } else {
                    row(0,chars("()[]{}<>《》"))
                    row(1,chars("「」【】“”\"'`~"))
                    row(2,chars("_\\|^$€£…·")+"⌫")
                }
                row(3,listOf("ABC","更多","空格","，","。","⏎"),weights=listOf(1.6f,1.4f,2.8f,1f,1f,1.6f))
            }
            else -> {
                val edge=2*d
                val letterWidth=(width-2*edge)/10f
                row(0,chars("qwertyuiop"),edge)
                row(1,chars("asdfghjkl"),(width-9*letterWidth)/2)
                row(2,listOf(if(layer==Layer.CN) "'" else "⇧")+chars("zxcvbnm")+"⌫",edge,listOf(1.5f)+List(7){1f}+1.5f)
                row(3,listOf("123","符","中/英",extra.ifEmpty {if(layer==Layer.CN)"，" else ","},"空格",if(layer==Layer.CN)"。" else ".","⏎"),edge,listOf(1.35f,1f,1f,1f,3f,1f,1.65f))
            }
        }
    }
    private fun hit(x:Float,y:Float)=targets.firstOrNull { it.touch.contains(x,y) }
    private fun feedback() {
        if(!vibrate || vibrationStrength<=0 || !isHapticFeedbackEnabled) return
        if(!systemHaptics)return
        if(vibrationStrength!=effectStrength) {
            effectStrength=vibrationStrength
            effect=VibrationEffect.createOneShot(9,(effectStrength.coerceIn(1,100)*255/100).coerceAtLeast(1))
        }
        if(vibrator?.hasVibrator()==true) vibrator.vibrate(effect) else performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        ensureLayout()
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
                if(e.actionMasked==MotionEvent.ACTION_DOWN)abort()
                val index=e.actionIndex
                val id=e.getPointerId(index)
                val f=Finger(id,hit(e.getX(index),e.getY(index)),e.getX(index))
                fingers.put(id,f)
                if(f.key!=null) feedback()
                when {
                    f.key?.key=="⌫" -> {pressed("⌫");postDelayed(f.timer,longPressMs.coerceIn(200,1000).toLong())}
                    f.key?.key?.let(KeyAlternates::forKey)!=null && (layer==Layer.CN || layer==Layer.EN) -> postDelayed(f.timer,longPressMs.coerceIn(200,1000).toLong())
                }
            }
            MotionEvent.ACTION_MOVE -> for(i in 0 until e.pointerCount) {
                val f=fingers[e.getPointerId(i)]?:continue
                if(spaceSwipe && f.initial?.key=="空格") {
                    val delta=f.drag.move(e.getX(i))
                    if(f.drag.dragging) {
                        f.consumed=true;f.repeatGate.cancel();removeCallbacks(f.timer)
                        repeat(abs(delta).coerceAtMost(64)) {pressed(if(delta<0) "left" else "right")}
                    }
                } else {
                    val next=hit(e.getX(i),e.getY(i))
                    if(next!==f.key) {
                        f.repeatGate.cancel();removeCallbacks(f.timer)
                        // Backspace never becomes a letter after an immediate delete.
                        if(f.initial?.key=="⌫") f.consumed=true
                        f.key=next
                    }
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> {
                val i=e.actionIndex
                val f=fingers[e.getPointerId(i)]
                if(f!=null) {
                    f.repeatGate.cancel();removeCallbacks(f.timer)
                    val key=hit(e.getX(i),e.getY(i))
                    if(spaceSwipe && f.initial?.key=="空格") {
                        val delta=f.drag.move(e.getX(i))
                        if(f.drag.dragging) {
                            f.consumed=true
                            repeat(abs(delta).coerceAtMost(64)) {pressed(if(delta<0) "left" else "right")}
                        }
                    }
                    if(!f.consumed && key===f.key && !(key?.key=="⌫" && f.initial?.key=="⌫")) key?.let {
                        if(it.key=="更多") {symbolPage=1-symbolPage;layoutLayer=null} else pressed(it.key)
                    }
                    fingers.remove(f.id)
                }
                if(e.actionMasked==MotionEvent.ACTION_UP) {performClick();abort()}
            }
            MotionEvent.ACTION_CANCEL -> abort()
        }
        invalidate()
        return true
    }
    fun abort() {
        for(i in 0 until fingers.size()) {
            fingers.valueAt(i).repeatGate.cancel();removeCallbacks(fingers.valueAt(i).timer)
        }
        fingers.clear();invalidate()
    }
    override fun onWindowVisibilityChanged(visibility:Int) {
        if(visibility!=VISIBLE)abort()
        else systemHaptics=Settings.System.getInt(context.contentResolver,Settings.System.HAPTIC_FEEDBACK_ENABLED,1)!=0
        super.onWindowVisibilityChanged(visibility)
    }
    override fun onWindowFocusChanged(hasWindowFocus:Boolean) {
        if(!hasWindowFocus)abort()
        super.onWindowFocusChanged(hasWindowFocus)
    }
    override fun onDetachedFromWindow() {abort();super.onDetachedFromWindow()}
    override fun performClick():Boolean {super.performClick();return true}
}
