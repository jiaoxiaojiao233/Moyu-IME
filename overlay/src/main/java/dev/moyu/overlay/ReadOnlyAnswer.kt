package dev.moyu.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import dev.moyu.core.*

/** No editor, selection menu, clipboard action or focusable child is added here. */
internal class ReadOnlyAnswer(
    private val context:Context,
    private val manager:WindowManager,
    private val onClose:()->Unit,
    onEdit:()->Unit
){
    private fun px(n:Int)=(context.resources.displayMetrics.density*n).toInt()
    private val root=LinearLayout(context).apply{
        orientation=LinearLayout.VERTICAL
        isSaveEnabled=false
        contentDescription="墨蛟只读回答"
        setPadding(px(12),px(8),px(12),px(12))
    }
    private val header=LinearLayout(context).apply{gravity=Gravity.CENTER_VERTICAL}
    private val status=TextView(context).apply{textSize=13f}
    private val answer=TextView(context).apply{
        textSize=16f;isSaveEnabled=false
        setPadding(px(4),px(8),px(4),px(8))
        setLineSpacing(px(3).toFloat(),1f)
        setTextIsSelectable(false)
    }
    private val scroll=ScrollView(context)
    private val params=WindowManager.LayoutParams(1,1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,
        PixelFormat.TRANSLUCENT).apply{
        gravity=Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        title="墨蛟只读回答"
    }
    private var attached=false
    private val dark get()=when(context.assistant.config["theme"]){
        "深色"->true
        "浅色"->false
        else->context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
    }
    init{
        fun button(label:String,click:()->Unit)=TextView(context).apply{
            text=label;textSize=14f;gravity=Gravity.CENTER
            setPadding(px(9),px(10),px(9),px(10))
            setOnClickListener{click()}
            header.addView(this,-2,px(48))
        }
        header.addView(TextView(context).apply{
            text="只读回答";textSize=17f;setTypeface(null,Typeface.BOLD)
        },LinearLayout.LayoutParams(0,-2,1f))
        button("编辑追问",onEdit)
        button("收起",onClose)
        root.addView(header,-1,-2)
        root.addView(status,-1,-2)
        scroll.addView(answer,-1,-2)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        root.isFocusable=false
        root.descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        root.setOnApplyWindowInsetsListener{_,insets-> resize();insets}
        resize(false)
        manager.addView(root,params)
        attached=true
        render(context.assistant.state.value)
    }
    fun resize(update:Boolean=true){
        val old=listOf(params.width,params.height,params.x,params.y)
        val m=manager.currentWindowMetrics
        val b=m.windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        val width=(m.bounds.width()-b.left-b.right-px(16)).coerceAtLeast(1)
        val height=(m.bounds.height()-b.top-b.bottom-px(20)).coerceAtLeast(1)
        params.width=minOf(width,px(600))
        params.height=minOf(height,maxOf(px(160),height/2))
        params.x=(b.left-b.right)/2
        params.y=b.bottom+px(8)
        if(update && attached && old!=listOf(params.width,params.height,params.x,params.y))runCatching{manager.updateViewLayout(root,params)}.onFailure{onClose()}
    }
    fun render(s:AnswerState){
        val color=OverlayColor.from(context.assistant.config[OverlayColor.KEY])
        val ink=if(dark)0xffeef6f5.toInt() else 0xff182e30.toInt()
        for(i in 0 until header.childCount){
            val item=header.getChildAt(i) as TextView
            item.setTextColor(if(item.isClickable) color.accent(dark) else ink)
        }
        root.background=GradientDrawable().apply{
            cornerRadius=px(16).toFloat()
            setColor(color.surface(dark))
        }
        status.setTextColor(if(dark)0xffb0c6c6.toInt() else 0xff536d70.toInt())
        answer.setTextColor(ink)
        status.text=when{
            s.busy->"正在生成 · 可滚动查看"
            s.complete->"已完成 · 只读浮层不调用键盘"
            else->"需要输入时点「编辑追问」"
        }
        val text=s.text.ifBlank{"暂无回答"}
        if(answer.text.toString()!=text)answer.text=text
    }
    fun close(){
        if(attached){
            attached=false
            runCatching{manager.removeViewImmediate(root)}
        }
    }
}
