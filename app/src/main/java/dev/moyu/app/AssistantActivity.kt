package dev.moyu.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import androidx.core.view.*
import dev.moyu.core.*
import kotlinx.coroutines.*

class AssistantActivity:Activity() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val ai get()=(application as MoyuApp).assistant
    private val mode get()=intent.getStringExtra("mode")
    private fun dp(n:Int)=(resources.displayMetrics.density*n).toInt()
    private lateinit var input:EditText
    private var pasted=false
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val outer=FrameLayout(this).apply { setBackgroundColor(0x48081719); setOnClickListener { finish() } }
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL;isClickable=true
            setPadding(dp(14),dp(14),dp(14),dp(12))
            background=GradientDrawable().apply { cornerRadius=dp(24).toFloat();setColor(0xffedf6f4.toInt()) }
        }
        val title=TextView(this).apply {
            text="墨语   /   "+(ai.selected()?.name?:"尚未设置模型")+"      ×"
            setTextColor(0xff136456.toInt());textSize=18f;setOnClickListener {finish()}
        }
        panel.addView(title)
        val answer=TextView(this).apply {
            textSize=16f;setTextIsSelectable(true);setTextColor(0xff193735.toInt())
            isSaveEnabled=false;setPadding(0,dp(10),0,dp(8))
        }
        panel.addView(ScrollView(this).apply {addView(answer)},LinearLayout.LayoutParams(-1,0,1f))
        input=EditText(this).apply {
            hint=if(mode=="paste") "请手动粘贴并确认" else "输入问题…"
            setTextColor(Color.BLACK);setHintTextColor(0xff617673.toInt());maxLines=3;isSaveEnabled=false
            importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
            imeOptions=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        panel.addView(input)
        val row=LinearLayout(this)
        fun action(label:String,cb:()->Unit){row.addView(Button(this).apply {
            text=label;minWidth=dp(58);minimumWidth=dp(58);setOnClickListener{cb()}
        })}
        fun send(follow:Boolean) {
            if(input.text.isNotBlank() && ai.submit(QuestionInput(input.text.toString(),follow=follow))>0) input.text.clear()
        }
        action("提问"){send(false)};action("追问"){send(true)}
        action("复制"){ai.copy()};action("停止"){ai.cancel()};action("重试"){ai.retry()}
        action("模型"){title.text="墨语   /   "+ai.cycleModel()+"     ×"}
        action("清空"){ai.clear();input.text.clear()}
        action("关闭"){finish()}
        panel.addView(HorizontalScrollView(this).apply {addView(row)})
        outer.addView(panel,FrameLayout.LayoutParams(-1,(resources.displayMetrics.heightPixels*.64).toInt(),Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(outer){ view, insets->
            val b=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(dp(8)+b.left,b.top,dp(8)+b.right,dp(8)+b.bottom)
            panel.layoutParams=panel.layoutParams.apply { height=(resources.displayMetrics.heightPixels-b.top-b.bottom-dp(24)).coerceIn(dp(120),dp(490)) }
            insets
        }
        setContentView(outer)
        scope.launch { ai.state.collect { answer.text=it.text.ifEmpty {"提问会发送到你选择的模型。"} } }
    }
    override fun onWindowFocusChanged(hasFocus:Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if(!hasFocus || mode=="result" || !::input.isInitialized)return
        if(mode=="paste" && !pasted) { pasted=true;ai.focusedClip()?.let {input.setText(it)} }
        input.requestFocus()
        WindowCompat.getInsetsController(window,input).show(WindowInsetsCompat.Type.ime())
    }
    override fun onDestroy(){scope.cancel();super.onDestroy()}
}
