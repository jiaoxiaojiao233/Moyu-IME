package dev.moyu.app.ime

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView

internal class BasicKeys(
    context:Context,
    private val dark:Boolean,
    private val send:(String)->Unit,
    private val delete:(Boolean)->Unit,
    private val enter:()->Unit,
    private val toggleLanguage:()->Unit
):LinearLayout(context) {
    private var symbols=false
    private var shifted=false
    private var numeric=false
    private var available=false
    private var languageAllowed=false
    private var pinyin=false
    private var deleteKey:BackspaceKey?=null

    fun stopDelete(){
        deleteKey?.stop()
    }

    fun setPinyin(enabled:Boolean){
        if(pinyin==enabled)return
        pinyin=enabled
        render()
    }

    init { orientation=VERTICAL }

    fun configure(inputType:Int,languageAllowed:Boolean){
        this.languageAllowed=languageAllowed
        val type=inputType and InputType.TYPE_MASK_CLASS
        numeric=type==InputType.TYPE_CLASS_NUMBER || type==InputType.TYPE_CLASS_PHONE ||
            type==InputType.TYPE_CLASS_DATETIME
        available=numeric || type==InputType.TYPE_CLASS_TEXT
        symbols=numeric
        shifted=false
        render()
    }

    private fun render(){
        stopDelete()
        deleteKey=null
        removeAllViews()
        visibility=if(available)VISIBLE else GONE
        if(!available)return

        if(numeric){
            for (digits in listOf("123","456","789")){
                row { digits.forEach { key(it.toString(),1f){send(it.toString())} } }
            }
            row {
                key("-",1f){send("-")}
                key("0",1f){send("0")}
                key(".",1f){send(".")}
                backspace()
                key("回车",1.3f,true,action=enter)
            }
            return
        }

        if(symbols){
            listOf("1234567890","@#%&*+-=/:","!?\"'()[],.").forEach { chars->
                row { chars.forEach { key(it.toString(),1f){send(it.toString())} } }
            }
        }else{
            letters("qwertyuiop")
            letters("asdfghjkl")
            row {
                key(if(shifted)"小写" else "大写",1.3f,true){shifted=!shifted;render()}
                "zxcvbnm".forEach { letter(it) }
                backspace()
            }
        }
        row {
            key(if(symbols)"ABC" else "123",1.3f,true){
                symbols=!symbols
                shifted=false
                render()
            }
            key("，",1f){send("，")}
            if(languageAllowed)key(if(pinyin)"英" else "中",1f,true,action=toggleLanguage)
            key("空格",3f){send(" ")}
            key("。",1f){send("。")}
            if(symbols)backspace()
            key("回车",1.3f,true,action=enter)
        }
    }

    private fun letters(chars:String)=row{ chars.forEach{letter(it)} }

    private fun LinearLayout.letter(c:Char){
        val label=(if(shifted)c.uppercaseChar() else c).toString()
        key(label,1f){
            send(label)
            if(shifted){
                shifted=false
                render()
            }
        }
    }

    private fun row(content:LinearLayout.()->Unit){
        addView(LinearLayout(context).apply {
            gravity=Gravity.CENTER
            content()
        },-1,-2)
    }

    private fun LinearLayout.backspace(){
        val button=BackspaceKey(context){delete(true)}
        deleteKey=button
        key("退格",1.3f,true,button){delete(false)}
    }

    private fun LinearLayout.key(label:String,weight:Float,command:Boolean=false,
                                 key:TextView=TextView(context),action:()->Unit){
        val fill=when {
            dark && command->0xff344b4c.toInt()
            dark->0xff2c3b40.toInt()
            command->0xffdfeeea.toInt()
            else->0xfffefefe.toInt()
        }
        key.apply{
            text=label
            gravity=Gravity.CENTER
            textSize=if(command)13f else 17f
            setSingleLine()
            setTextColor(if(dark)0xffeef6f5.toInt() else 0xff172d2f.toInt())
            background=RippleDrawable(ColorStateList.valueOf(if(dark)0x30ffffff else 0x22086359),GradientDrawable().apply {
                setColor(fill)
                cornerRadius=dp(6).toFloat()
            },null)
            setOnClickListener { action() }
        }
        addView(key,LayoutParams(0,dp(if(resources.configuration.screenHeightDp<440)34 else 42),weight).apply {
            val gap=dp(2)
            setMargins(gap,gap,gap,gap)
        })
    }

    private fun dp(value:Int)=(resources.displayMetrics.density*value).toInt()
}

// InputMethodService supplies a platform IME theme. Match the other native keys.
@android.annotation.SuppressLint("AppCompatCustomView")
private class BackspaceKey(context:Context,private val repeatDelete:()->Unit):TextView(context),Runnable {
    private var held=false
    private var repeated=false

    override fun run(){
        if(!held || !isShown || !isAttachedToWindow){stop();return}
        repeated=true
        repeatDelete()
        if(held)postDelayed(this,75L)
    }

    override fun onTouchEvent(event:MotionEvent):Boolean {
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN -> {
                stop()
                held=true
                repeated=false
                isPressed=true
                postDelayed(this,400L)
            }
            MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP -> {
                val inside=event.x>=0 && event.x<width && event.y>=0 && event.y<height
                if(held && (!inside || event.actionMasked==MotionEvent.ACTION_UP)){
                    stop()
                    if(inside && !repeated)performClick()
                }
            }
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN -> stop()
        }
        return true
    }

    override fun performClick()=super.performClick()

    fun stop(){
        held=false
        removeCallbacks(this)
        isPressed=false
    }

    override fun onDetachedFromWindow(){
        stop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible:Boolean){
        super.onVisibilityAggregated(isVisible)
        if(!isVisible)stop()
    }

    override fun onWindowFocusChanged(hasWindowFocus:Boolean){
        super.onWindowFocusChanged(hasWindowFocus)
        if(!hasWindowFocus)stop()
    }
}
