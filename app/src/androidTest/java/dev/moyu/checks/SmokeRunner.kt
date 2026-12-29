package dev.moyu.checks

import android.app.*
import android.content.*
import android.graphics.*
import android.os.*
import android.view.*
import android.view.inspector.WindowInspector
import android.widget.*
import dev.moyu.app.*
import dev.moyu.capture.FrameTools
import dev.moyu.core.*
import java.util.concurrent.FutureTask
import kotlinx.coroutines.runBlocking
import dev.moyu.overlay.BubbleService
import dev.moyu.overlay.OverlayColor
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import dev.moyu.ai.ChatClient

class LocalApp: MoyuApp(){
    val requests=java.util.concurrent.CopyOnWriteArrayList<String>()
    @Volatile var markCaptureAnswers=false
    @Volatile var longExplanation:String?=null
    override fun client()=ChatClient(interceptor=Interceptor { chain->
        val request=chain.request()
        check(request.url.host=="test.invalid")
        val b=okio.Buffer()
        request.body!!.writeTo(b)
        requests.add(b.readUtf8())
        val explanation=longExplanation ?: if(markCaptureAnswers && requests.last().contains("data:image/jpeg"))"截图解析" else "测试解析"
        val answer="""{"version":1,"items":[{"order":1,"number":"","type":"single_choice","status":"answered","answer":"B","options":["B"],"explanation":"$explanation"}]}"""
        val event=JSONObject().put("choices",JSONArray().put(JSONObject()
            .put("delta",JSONObject().put("content",answer)).put("finish_reason","stop")))
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body("data: $event\n\ndata: [DONE]\n\n".toResponseBody("text/event-stream".toMediaType())).build()
    })
}

/** Dedicated blank emulator only. Never reads other apps' views. */
class SmokeRunner:Instrumentation() {
    private lateinit var mode:String
    private var opens=30
    override fun newApplication(cl:ClassLoader,name:String,ctx:Context):Application =
        if(name==MoyuApp::class.java.name) super.newApplication(cl,LocalApp::class.java.name,ctx)
        else super.newApplication(cl,name,ctx)
    private fun chain():String {
        val host=startActivitySync(Intent(targetContext,TestEditor::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TestEditor
        val test=host.application as LocalApp
        val service=test.assistant
        val prefs=service.config
        val profile=Profile("synthetic","local","https://test.invalid/v1","mock","","prompt",true,true,512,4,10)
        runBlocking { prefs.awaitReady() }
        check(prefs.profiles().isEmpty()){"Use a fresh test AVD"}
        val direct=mode in setOf("direct","directNoGrant","directOcr","captureReturn")
        test.markCaptureAnswers=mode=="captureReturn"
        val values=mapOf("long" to "截图","multi" to "false","auto" to "false","quickClip" to "false","profiles" to JSONArray().put(profile.encode()).toString(),"text" to profile.id,
            "visual" to profile.id,"consent" to "true","direct" to direct.toString(),"ocr" to (mode=="scan" || mode=="directOcr").toString(),"backend" to "Shizuku")
        val initial=values.keys.associateWith {prefs[it]}
        val bubble=Intent(host,BubbleService::class.java)
        val cb=host.getSystemService(ClipboardManager::class.java)
        var count=0
        fun verify(){
            count++
            waitFor("answer $count"){service.state.value.complete && service.state.value.badge=="B"}
            check(test.requests.size==count)
        }
        try {
            val value=java.util.UUID.randomUUID().toString()
            service.secrets.write(profile.id,value)
            check(service.secrets.read(profile.id)==value)
            runBlocking {prefs.update(values)}
            waitFor("window"){host.hasWindowFocus()}
            if(mode in setOf("insert","keyboardLayout")){
                ui { service.submit(QuestionInput("合成回填测试")) }
                verify()
                return checkAnswerInsert(host)
            }
            if(mode!="scan" && !direct){
                repeat(opens) {
                    ui { service.open() }
                    waitFor("focus"){question()!=null && !host.hasWindowFocus()}
                    ui { question()!!.setText("合成输入") }
                    if(it==opens-1){
                        click("提问");verify()
                        check(test.requests.single().contains("合成输入"))
                        click("复制并返回")
                    } else click("关闭")
                    waitFor("return"){host.hasWindowFocus() && host.field.text.toString()=="Host"}
                }
                check(ui {cb.primaryClip?.getItemAt(0)?.text.toString()=="B\n测试解析"})
                ui { service.clear()
                    cb.setPrimaryClip(ClipData.newPlainText("test","合成剪贴板"))
                    service.askClipboard(true)
                }
                waitFor("prefilled"){question()?.text?.toString()=="合成剪贴板"}
                check(test.requests.size==1)
                click("关闭")
                waitFor("returned"){host.hasWindowFocus()}
                runBlocking {prefs.update(mapOf("quickClip" to "true"))}
                ui { service.askClipboard(true) }
                verify()
                click("关闭")
                waitFor("returned"){host.hasWindowFocus()}
                ui {
                    cb.setPrimaryClip(ClipData.newPlainText("test","123456"))
                    service.askClipboard(true)
                }
                waitFor("sensitive"){question()?.length()==0}
                check(test.requests.size==2)
                click("关闭")
                waitFor("returned"){host.hasWindowFocus()}
                val marker="selection-marker"
                ui {cb.setPrimaryClip(ClipData.newPlainText("test",marker))}
                runBlocking{prefs.update(mapOf("auto" to "true"))}
                ui { host.selectSample(false) }
                waitFor("selection"){question()?.text?.toString()=="合成选文"}
                check(buttonOnUi("替换原文")==false)
                check(!buttonOnUi("复制") && !buttonOnUi("粘贴") && !buttonOnUi("复制并返回"))
                click("提问")
                click("替换原文")
                waitFor("replace"){host.result=="B\n测试解析" && host.hasWindowFocus()}
                check(ui{cb.primaryClip?.getItemAt(0)?.text.toString()==marker})
                ui { host.selectSample(true) }
                waitFor("readonly"){question()!=null}
                click("提问")
                waitFor("readonly answer"){button("B\n测试解析")!=null}
                check(!buttonOnUi("复制") && !buttonOnUi("复制并返回") && !buttonOnUi("粘贴"))
                check(!buttonOnUi("替换原文"))
                click("关闭")
                waitFor("cancel"){host.hasWindowFocus() && host.result==null}
                check(ui{cb.primaryClip?.getItemAt(0)?.text.toString()==marker})
                runBlocking{prefs.update(mapOf("auto" to "false"))}
                count+=2 // Both selection activities used independent sessions.
                check(test.requests.size==count)
                if(mode=="float"){
                    val before=ui{host.focusLosses}
                    repeat(3){
                        ui{service.open("result")}
                        waitFor("readonly float"){button("只读回答")!=null}
                        check(ui{host.hasWindowFocus() && host.focusLosses==before})
                        val flags=ui{WindowInspector.getGlobalWindowViews().first{it.contentDescription=="墨蛟只读回答"}.layoutParams as WindowManager.LayoutParams}.flags
                        check(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE!=0)
                        check(flags and WindowManager.LayoutParams.FLAG_SECURE!=0)
                        ui{check(question()==null)}
                        val point=ui{
                            val b=checkNotNull(button("收起"))
                            val xy=IntArray(2);b.getLocationOnScreen(xy)
                            Pair(xy[0]+b.width/2,xy[1]+b.height/2)
                        }
                        val now=SystemClock.uptimeMillis()
                        sendPointerSync(MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,point.first.toFloat(),point.second.toFloat(),0))
                        sendPointerSync(MotionEvent.obtain(now,now+50,MotionEvent.ACTION_UP,point.first.toFloat(),point.second.toFloat(),0))
                        waitFor("touch closed without focus loss"){button("只读回答")==null && host.hasWindowFocus() && host.focusLosses==before}
                    }
                    check(ui{cb.primaryClip?.getItemAt(0)?.text.toString()==marker})
                    ui{service.open("result")}
                    waitFor("float again"){button("编辑追问")!=null}
                    click("编辑追问")
                    waitFor("edit focus"){question()!=null && !host.hasWindowFocus()}
                    click("关闭")
                    waitFor("edit returned"){host.hasWindowFocus()}
                    return "3 readonly overlay cycles without host focus loss, explicit edit focus, selection clipboard unchanged with auto-copy enabled"
                }
                if(mode=="qa")return "$opens focus cycles, host unchanged, copy/return, quick opt-in, sensitive block, editable and readonly selection passed"
                ui {service.clear()}
            }
            ui {
                host.field.setText("测试图片 ABCD 12345")
                host.field.textSize=36f
                host.window.insetsController?.hide(WindowInsets.Type.ime())
            }
            val checkBubble=(mode=="chain" || direct) && android.provider.Settings.canDrawOverlays(host)
            fun overlay()=WindowInspector.getGlobalWindowViews().firstOrNull {
                (it.layoutParams as? WindowManager.LayoutParams)?.type==WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            fun secureBall()=(overlay()?.layoutParams as? WindowManager.LayoutParams)?.let {
                it.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            }
            fun idleBall()=secureBall()==true &&
                (overlay() as? TextView)?.text.isNullOrEmpty() &&
                overlay()?.contentDescription=="墨蛟悬浮球"
            if(checkBubble){
                ui {host.startForegroundService(bubble)}
                waitFor("protected idle bubble"){idleBall()}
            }
            Thread.sleep(700)
            if(direct){
                check(checkBubble){"overlay permission required"}
                fun holdBall(){
                    val point=ui{
                        val view=checkNotNull(overlay())
                        val xy=IntArray(2)
                        view.getLocationOnScreen(xy)
                        Pair(xy[0]+view.width/2,xy[1]+view.height/2)
                    }
                    val time=SystemClock.uptimeMillis()
                    for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
                        if(action==MotionEvent.ACTION_UP)Thread.sleep(650)
                        MotionEvent.obtain(time,SystemClock.uptimeMillis(),action,point.first.toFloat(),point.second.toFloat(),0).also {
                            sendPointerSync(it)
                            it.recycle()
                        }
                    }
                }
                val before=ui { host.focusLosses }
                if(mode=="directNoGrant"){
                    holdBall()
                    waitFor("no authorization prompt"){service.state.value.text.contains("完成 Shizuku 授权")}
                    check(test.requests.isEmpty())
                    check(ui {host.hasWindowFocus() && host.focusLosses==before})
                    return "no permission prompt, no focus loss, no request"
                }
                repeat(2){
                    ui{service.clear()}
                    waitFor("idle bubble"){idleBall()}
                    holdBall()
                    repeat(120){
                        if(!service.state.value.complete && !service.state.value.busy) {
                            val status=service.state.value.text
                            check(status.isEmpty()) {status}
                        }
                        if(!service.state.value.complete)Thread.sleep(50)
                    }
                    verify()
                    check(service.captureReport.contains("画面通过初检"))
                    check(test.requests.last().contains("data:image/jpeg;base64,")== (mode!="directOcr"))
                    check(ui {host.hasWindowFocus() && host.focusLosses==before})
                }
                if(mode=="captureReturn"){
                    check(service.lastCaptureAnswer.value?.text=="B\n截图解析")
                    ui { service.submit(QuestionInput("另一个合成测试问题")) }
                    verify()
                    check(service.state.value.text=="B\n测试解析")
                    val originalCount=test.requests.size
                    val marker="clip-capture-return-fixture"
                    ui {
                        cb.setPrimaryClip(ClipData.newPlainText("fixture",marker))
                        host.selectFixtureForCaptureReturn(true)
                    }
                    waitFor("readonly selection"){question()!=null}
                    check(!buttonOnUi("回传上次截图解析"))
                    click("关闭")
                    waitFor("readonly return"){host.hasWindowFocus()}
                    ui {host.selectFixtureForCaptureReturn(false)}
                    waitFor("screenshot selection option"){button("回传上次截图解析")?.isEnabled==true}
                    click("回传上次截图解析")
                    waitFor("capture preview"){
                        views().filterIsInstance<TextView>().any {it.text.startsWith("B\n截图解析")}
                    }
                    click("取消")
                    check(ui {host.field.text.toString()=="首占位尾"})
                    click("回传上次截图解析")
                    click("确认替换")
                    waitFor("screenshot substituted"){host.hasWindowFocus() && host.field.text.toString()=="首B\n截图解析尾"}
                    check(test.requests.size==originalCount)
                    check(ui {cb.primaryClip?.getItemAt(0)?.text.toString()==marker})
                    return "screenshot selection replaced with no clipboard write or model request; "+checkAnswerInsert(host,fromCapture=true)
                }
                ui {
                    service.clear()
                    host.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                waitFor("idle bubble on protected page"){idleBall()}
                holdBall()
                waitFor("protected frame rejected"){service.state.value.text.contains("画面接近全黑")}
                check(test.requests.size==2 && ui {host.hasWindowFocus() && host.focusLosses==before})
                return "two whole-screen requests without host focus loss; secure frame rejected without sending"
            }
            ui {service.capture()}
            check(captureLabel("提交",false,160)){"no preview"}
            if(checkBubble)check(ui {overlay()==null})
            check(service.captureReport.contains("画面通过初检"))
            check(captureLabel("提交",true))
            verify()
            if(checkBubble){
                waitFor("protected answer"){secureBall()==true && (overlay() as? TextView)?.text.toString()=="B"}
                Thread.sleep(9500)
                waitFor("idle after timeout"){idleBall()}
                ui {service.clear()}
                waitFor("idle after clear"){idleBall()}
            }
            check(test.requests.last().contains("data:image/jpeg;base64,")== (mode!="scan"))
            return "$mode passed, $count intercepted calls, protected blank idle/answer/timeout/clear=$checkBubble"
        } finally {
            ui {service.clear();host.stopService(bubble);host.finish()}
            service.secrets.write(profile.id,"")
            runBlocking {prefs.update(initial)}
        }
    }
    private fun pressAt(point:Point,duration:Long,slideOut:Boolean=false){
        val start=SystemClock.uptimeMillis()
        fun send(action:Int,x:Int){
            val event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x.toFloat(),point.y.toFloat(),0)
            try {sendPointerSync(event)} finally {event.recycle()}
        }
        send(MotionEvent.ACTION_DOWN,point.x)
        Thread.sleep(duration)
        if(slideOut){
            send(MotionEvent.ACTION_MOVE,1)
            Thread.sleep(500)
        }
        send(MotionEvent.ACTION_UP,if(slideOut)1 else point.x)
    }

    private fun deletePoint()=ui {
        val key=checkNotNull(button("退格"))
        val pos=IntArray(2)
        key.getLocationOnScreen(pos)
        Point(pos[0]+key.width/2,pos[1]+key.height/2)
    }

    private fun checkEditing(host:TestEditor){
        val field=host.field
        val seed="abcdef ghijkl mnopqr"
        ui {field.setText(seed);field.setSelection(3)}
        uiAutomation.waitForIdle(450,3000)
        val height=ui {checkNotNull(button("退格")).rootView.height}
        val word=ui {
            val pos=IntArray(2)
            field.getLocationOnScreen(pos)
            Point(pos[0]+field.totalPaddingLeft+field.layout.getPrimaryHorizontal(3).toInt()-field.scrollX,
                pos[1]+field.totalPaddingTop+field.lineHeight/2-field.scrollY)
        }
        pressAt(word,ViewConfiguration.getLongPressTimeout()+200L)
        waitFor("long press selects text"){field.hasSelection()}
        uiAutomation.waitForIdle(450,3000)
        ui {
            check(field.hasSelection() && field.text.toString()==seed)
            check(button("退格")!!.rootView.height==height)
            check(views().filterIsInstance<TextView>().none {
                it.text.contains("取消文字选区") || it.text.startsWith("已选中文字") || it.text.startsWith("无法确认光标")
            })
            field.setSelection(0,6)
        }
        pressAt(deletePoint(),60)
        waitFor("short press deletes just the selection"){field.text.toString()==seed.drop(6)}
        ui {field.setSelection(field.length())}
        pressAt(deletePoint(),670)
        waitFor("backspace repeats"){field.length() in 1..(seed.length-8)}
        Thread.sleep(150)
        val after=ui {field.text.toString()}
        Thread.sleep(350)
        check(ui {field.text.toString()==after})
        pressAt(deletePoint(),60,slideOut=true)
        check(ui {field.text.toString()==after})
    }

    private fun palette():String {
        val home=startActivitySync(Intent(targetContext,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val assistant=(home.application as LocalApp).assistant
        val prefs=assistant.config
        runBlocking { prefs.awaitReady() }
        val initial=prefs[OverlayColor.KEY]
        val saved=prefs[OverlayColor.LAST_CUSTOM]
        val bubble=Intent(home,BubbleService::class.java)
        fun fill(view:View?)=(view?.background as? android.graphics.drawable.GradientDrawable)?.color?.defaultColor
        fun ball()=WindowInspector.getGlobalWindowViews().firstOrNull { it.contentDescription=="墨蛟悬浮球" }
        try{
            val tile=home.packageManager.getServiceInfo(ComponentName(home,BubbleTileService::class.java),0)
            check(tile.loadLabel(home.packageManager)=="墨蛟")
            check(android.provider.Settings.canDrawOverlays(home))
            click("管理悬浮球")
            ui { home.startForegroundService(bubble) }
            waitFor("ball attached"){ball()!=null}
            for(color in OverlayColor.presets){
                ui { views().first {it.contentDescription==color.title}.performClick() }
                waitFor("saved swatch and live fill"){
                    prefs[OverlayColor.KEY]==color.name && fill(ball())==color.fill &&
                        views().single{it.contentDescription==color.title}.isSelected
                }
            }
            fun picker()=views().filterIsInstance<EditText>().firstOrNull {it.contentDescription=="十六进制色值"}
            fun openPicker(){
                ui { views().filterIsInstance<TextView>().single {it.isClickable && "自定义颜色" in it.text}.performClick() }
                waitFor("custom picker"){picker()!=null}
            }
            openPicker()
            ui { picker()!!.setText("#3Z4") }
            check(ui {button("应用颜色")?.isEnabled==false})
            ui { picker()!!.setText("abcdef") }
            waitFor("preview only"){
                fill(button("悬浮球预览"))==0xffabcdef.toInt() && fill(ball())==OverlayColor.presets.last().fill
            }
            click("取消")
            waitFor("cancel preserves preset"){picker()==null && prefs[OverlayColor.KEY]=="SLATE"}
            openPicker()
            ui {
                picker()!!.setText("#00ff44")
                val red=views().filterIsInstance<SeekBar>().single{it.contentDescription=="红色分量"}
                check(red.progress==0)
                red.progress=255
            }
            val custom=checkNotNull(OverlayColor.custom("#FFFF44"))
            waitFor("slider updates hex and preview"){
                picker()?.text.toString()==custom.name && fill(button("悬浮球预览"))==custom.fill
            }
            click("应用颜色")
            waitFor("light fill with black label"){
                prefs[OverlayColor.KEY]==custom.name && fill(ball())==custom.fill &&
                    (ball() as TextView).currentTextColor==Color.BLACK
            }
            ui { views().single {it.contentDescription=="墨绿"}.performClick() }
            waitFor("preset restores white label"){
                prefs[OverlayColor.KEY]=="JADE" && (ball() as TextView).currentTextColor==Color.WHITE
            }
            openPicker()
            check(ui {picker()?.text.toString()==custom.name && prefs[OverlayColor.LAST_CUSTOM]==custom.name})
            click("应用颜色")
            waitFor("restore custom"){fill(ball())==custom.fill}
            ui { home.stopService(bubble) }
            waitFor("ball removed"){!BubbleService.running}
            ui { assistant.open("result") }
            val dark=when(prefs["theme"]){
                "深色"->true
                "浅色"->false
                else->home.resources.configuration.isNightModeActive
            }
            waitFor("read-only surface"){
                fill(views().firstOrNull {it.contentDescription=="墨蛟只读回答"})==custom.surface(dark)
            }
            click("收起")
            waitFor("color retained after restart"){fill(ball())==custom.fill}
            ui { assistant.open() }
            waitFor("panel accent"){(button("粘贴") as? TextView)?.currentTextColor==custom.accent(dark)}
            click("关闭")
            return "six presets, custom hex, slider, cancel, validation, contrast, service restart, read-only and editor colors, tile label passed"
        }finally{
            ui {home.stopService(bubble);home.finish()}
            runBlocking {prefs.update(mapOf(OverlayColor.KEY to initial,OverlayColor.LAST_CUSTOM to saved))}
        }
    }

    private fun checkLongInsert(host:TestEditor){
        val app=host.application as LocalApp
        val field=host.field
        val explanation="字".repeat(477)+"🌊"+"长文测试".repeat(700)+"尾"
        val answer="B\n"+explanation
        app.longExplanation=explanation
        ui { app.assistant.submit(QuestionInput("合成长文")) }
        waitFor("long answer"){app.assistant.state.value.let {it.complete && it.text==answer}}
        app.longExplanation=null
        val requests=app.requests.size
        fun ready()=button("预览当前回答")?.isEnabled==true
        fun status(prefix:String)=views().filterIsInstance<TextView>().any {it.text.startsWith(prefix)}
        fun prepare(vararg filters:android.text.InputFilter){
            ui {
                field.filters=filters
                field.setText("")
                host.getSystemService(android.view.inputmethod.InputMethodManager::class.java).restartInput(field)
            }
            Thread.sleep(300)
            waitFor("empty editor"){ready() && field.length()==0}
            click("预览当前回答")
            waitFor("paged preview"){button("下一段")!=null && button("确认插入")?.isEnabled==true}
        }
        val sizes=mutableListOf<Int>()
        prepare(android.text.InputFilter {source,start,end,_,_,_->
            sizes.add(end-start)
            if(end-start>899)source.subSequence(start,start+899) else null
        })
        click("确认插入")
        waitFor("whole answer with per-call cap"){field.text.toString()==answer && ready()}
        check(ui { sizes.count{it>0}>1 && sizes.all {it<=480} })
        repeat(5){click("回车")}
        waitFor("newlines after insert"){field.text.toString()==answer+"\n".repeat(5)}
        prepare(android.text.InputFilter.LengthFilter(899))
        click("确认插入")
        waitFor("hard cap detected"){field.text.toString()==answer.take(899) && status("光标位置不符") && ready()}
        prepare(android.text.InputFilter.LengthFilter(0))
        click("确认插入")
        waitFor("no movement times out"){field.length()==0 && status("未收到光标反馈") && ready()}
        prepare()
        click("下一段")
        ui { (button("仅插本段") as CheckBox).performClick() }
        click("确认插入")
        waitFor("single page"){field.text.toString()==answer.substring(479,959) && ready()}
        prepare()
        click("回车")
        waitFor("enter dismisses preview"){field.text.toString()=="\n" && button("确认插入")?.isEnabled==false}
        click("中")
        click("n");click("i")
        waitFor("composition for enter"){button("你")!=null}
        click("回车")
        waitFor("raw pinyin on enter"){field.text.toString()=="\nni" && ready()}
        click("预览当前回答")
        waitFor("pinyin preview"){button("下一段")!=null}
        click("回车")
        waitFor("pinyin newline"){field.text.toString()=="\nni\n" && ready() && button("下一段")==null}
        repeat(20){click("回车")}
        waitFor("one newline per pinyin enter"){field.text.toString()=="\nni"+"\n".repeat(21) && ready()}
        click("英")
        check(app.requests.size==requests)
        prepare(android.text.InputFilter {_,start,end,_,_,_->
            if(end>start)app.assistant.clear()
            null
        })
        click("确认插入")
        waitFor("expiry during submission"){field.text.toString()==answer.take(479) && !ready()}
        Thread.sleep(150)
        ui {
            check(field.text.toString()==answer.take(479))
            field.filters=emptyArray()
        }
    }

    private fun checkAnswerInsert(host:TestEditor,fromCapture:Boolean=false):String {
        fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(
            uiAutomation.executeShellCommand(command)
        ).bufferedReader().use { it.readText().trim() }

        fun currentIme()=shell("settings get secure default_input_method")
        fun showKeyboard(){
            ui {
                host.field.requestFocus()
                host.window.insetsController?.show(WindowInsets.Type.ime())
            }
        }

        val previous=currentIme()
        val ime=targetContext.packageName+"/dev.moyu.app.ime.AnswerInsertService"
        check(previous.isNotBlank() && previous!="null" && previous!=ime)
        val wasEnabled=ime in shell("ime list -s").lines()
        val cb=host.getSystemService(ClipboardManager::class.java)
        val marker="synthetic-ime-marker"
        val sample="首尾"
        val answer=if(fromCapture)"B\n截图解析" else "B\n测试解析"
        val previewAction=if(fromCapture)"预览截图解析" else "预览当前回答"
        fun value()=host.field.text.toString()
        fun enabled(label:String)=button(label)?.isEnabled==true
        fun reportText(prefix:String)=views().filterIsInstance<TextView>().any {it.text.startsWith(prefix)}

        try {
            ui {
                host.field.inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                host.field.setText(sample)
                host.field.setSelection(1)
                cb.setPrimaryClip(ClipData.newPlainText("test",marker))
            }
            check("Error" !in shell("ime enable $ime"))
            check(currentIme()==previous){"enabling changed default input method"}
            check("Error" !in shell("ime set $ime"))
            showKeyboard()
            waitFor("preview"){enabled(previewAction) && value()==sample}
            check(!ui{reportText("回答工具") || reportText("暂无可回填的已完成回答")})
            // Wait for the accessibility window and screenshot compositor to settle.
            uiAutomation.waitForIdle(450,3000)
            val bottomKey=ui{checkNotNull(button("回车"))}
            // Insets and touchable bounds settle at the end of the system's IME animation.
            waitFor("last row outside system navigation"){
                val metrics=host.windowManager.maximumWindowMetrics
                val navigation=metrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement())
                val position=IntArray(2)
                bottomKey.getLocationOnScreen(position)
                bottomKey.height>0 && position[1]+bottomKey.height<=metrics.bounds.bottom-navigation.bottom
            }
            val geometry=ui{
                val window=bottomKey.rootView.layoutParams as WindowManager.LayoutParams
                check(window.type==WindowManager.LayoutParams.TYPE_INPUT_METHOD)
                check(window.flags and WindowManager.LayoutParams.FLAG_SECURE==0)
                val metrics=host.windowManager.maximumWindowMetrics
                val navigation=metrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement())
                val position=IntArray(2)
                bottomKey.getLocationOnScreen(position)
                val safeBottom=metrics.bounds.bottom-navigation.bottom
                val actualBottom=position[1]+bottomKey.height
                check(actualBottom<=safeBottom){"last row bottom "+actualBottom+" exceeds navigation limit "+safeBottom}
                val safeRight=metrics.bounds.right-navigation.right
                check(position[0]+bottomKey.width<=safeRight)
                Rect(position[0],position[1],position[0]+bottomKey.width,actualBottom)
            }
            val capture=checkNotNull(uiAutomation.takeScreenshot())
            try {
                val samples=listOf(1,2,3).map { column ->
                    capture.getPixel(geometry.left+geometry.width()*column/4,geometry.centerY())
                }
                check(samples.any {Color.red(it)+Color.green(it)+Color.blue(it)>20}){
                    "keyboard missing from screenshot: key=$geometry capture=${capture.width}x${capture.height}"
                }
            }finally{capture.recycle()}
            check(!buttonOnUi("确认插入") || !ui{enabled("确认插入")})
            if(mode in setOf("insert","keyboardLayout")){
                click("大写")
                click("H")
                click("i")
                click("空格")
                click("123")
                click("2")
                waitFor("latin and digit keys"){value()=="首Hi 2尾"}
                click("退格")
                waitFor("backspace"){value()=="首Hi 尾"}
                click("3")
                click("ABC")
                click("。")
                waitFor("punctuation"){value()=="首Hi 3。尾"}
                val enterPoint=ui{
                    val key=checkNotNull(button("回车"))
                    val position=IntArray(2)
                    key.getLocationOnScreen(position)
                    Pair(position[0]+key.width/2,position[1]+key.height-4)
                }
                val eventTime=SystemClock.uptimeMillis()
                for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
                    MotionEvent.obtain(eventTime,SystemClock.uptimeMillis(),action,
                        enterPoint.first.toFloat(),enterPoint.second.toFloat(),0).also {
                        sendPointerSync(it)
                        it.recycle()
                    }
                }
                waitFor("symbols and newline"){value()=="首Hi 3。\n尾"}
                click(previewAction)
                waitFor("ready to confirm"){enabled("确认插入")}
                click("a")
                waitFor("normal typing cleared pending insert"){!enabled("确认插入") && value()=="首Hi 3。\na尾"}
                checkEditing(host)
                ui {
                    host.field.setText(sample)
                    host.field.setSelection(1)
                    host.getSystemService(android.view.inputmethod.InputMethodManager::class.java).restartInput(host.field)
                }
                // Wait for the synthetic editor reset and its asynchronous IME restart.
                Thread.sleep(400)
                waitFor("test cursor restored"){value()==sample && enabled(previewAction)}
                check(ui{button(previewAction) is ImageButton})
                if(mode=="insert"){
                    click("中")
                    for(ch in "nihao")click(ch.toString())
                    waitFor("offline pinyin candidate"){button("你好")!=null}
                    check(ui {value()==sample && !enabled(previewAction)})
                    click("你好")
                    waitFor("pinyin committed"){value()=="首你好尾" && enabled(previewAction)}
                    click("n")
                    click("i")
                    waitFor("second composition"){button("你")!=null}
                    pressAt(deletePoint(),60)
                    waitFor("delete edits composition first"){
                        value()=="首你好尾" && !enabled(previewAction) &&
                            views().filterIsInstance<TextView>().any { !it.isClickable && it.text.toString()=="n" }
                    }
                    click("i")
                    waitFor("pinyin restored"){button("你")!=null}
                    pressAt(deletePoint(),690)
                    waitFor("hold clears pinyin before deleting host text"){
                        enabled(previewAction) && value() in setOf("首你尾","首尾","尾")
                    }
                    click("n")
                    click("i")
                    waitFor("composition before restart"){button("你")!=null}
                    ui{
                        host.field.setText(sample)
                        host.field.setSelection(1)
                        host.getSystemService(android.view.inputmethod.InputMethodManager::class.java).restartInput(host.field)
                    }
                    waitFor("restart drops prior composition"){button("你")==null && value()==sample}
                    click("英")
                    waitFor("latin keyboard restored"){button("中")!=null && enabled(previewAction)}
                }
            }
            click(previewAction)
            waitFor("confirm only at cursor"){enabled("确认插入")}
            check(ui{value()==sample})
            ui {host.field.setSelection(0,1)}
            waitFor("selection blocks insertion"){!enabled("确认插入") && reportText("已选中文字")}
            check(ui{value()==sample})
            ui {host.field.setSelection(1)}
            waitFor("cursor enables insertion"){enabled("确认插入")}
            click("确认插入")
            waitFor("text inserted at cursor"){value()=="首"+answer+"尾" && !enabled("确认插入")}
            check(ui{cb.primaryClip?.getItemAt(0)?.text.toString()==marker})
            click(previewAction)
            ui {(host.application as LocalApp).assistant.clear()}
            waitFor("expired answer clears confirmation"){!enabled("确认插入") && !enabled(previewAction)}
            check(ui{value()=="首"+answer+"尾" && !reportText("暂无可回填的已完成回答")})
            if(mode=="insert")checkLongInsert(host)
            // Password fields should remain blocked even when a completed answer is available.
            val app=host.application as LocalApp
            ui { app.assistant.submit(QuestionInput("合成回填测试二")) }
            waitFor("second answer"){app.assistant.state.value.complete}
            ui {
                host.field.inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                host.field.setText("mock")
                host.field.setSelection(2)
                host.getSystemService(android.view.inputmethod.InputMethodManager::class.java).restartInput(host.field)
            }
            waitFor("password blocked"){reportText("此输入框不支持") && !enabled("预览当前回答")}
            check(ui{value()=="mock" && cb.primaryClip?.getItemAt(0)?.text.toString()==marker})
            if(mode=="insert"){
                click("x")
                waitFor("ordinary password key"){value()=="moxck"}
            }
            click("切回上一键盘")
            repeat(40){
                if(currentIme()==previous){
                    val pinyin=if(mode=="insert")"; native pinyin, long answer, per-call and total caps, page selection and enter passed" else ""
                    val editing=if(!fromCapture)"; long-press selection, short/repeat/slide-out delete passed" else ""
                    return "keyboard captured; last row clear and physically tappable; cursor insertion passed; clipboard unchanged; selection, stale answer and password protected; previous IME restored"+editing+pinyin
                }
                Thread.sleep(100)
            }
            error("did not switch back to $previous")
        } finally {
            if(currentIme()!=previous)shell("ime set $previous")
            if(!wasEnabled)shell("ime disable $ime")
        }
    }

    override fun onCreate(arguments:Bundle?) {
        super.onCreate(arguments)
        mode=arguments?.getString("check")?:"qa"
        opens=(arguments?.getString("opens")?.toIntOrNull()?:1).coerceIn(1,100)
        start()
    }
    private fun <T> ui(f:()->T):T {
        val t=FutureTask(f)
        runOnMainSync(t)
        return t.get()
    }
    private fun View.walk():Sequence<View> = sequence {
        if(!isShown)return@sequence
        yield(this@walk)
        if(this@walk is ViewGroup)for(i in 0 until childCount)yieldAll(getChildAt(i).walk())
    }
    private fun views()=WindowInspector.getGlobalWindowViews().asSequence().flatMap {it.walk()}
    private fun question()=views().filterIsInstance<EditText>().firstOrNull {it.hasWindowFocus() && it.hasFocus() && it.hint!=null}
    private fun buttonOnUi(label:String)=ui {button(label)!=null}
    private fun View.hasLabel(label:String)=(this as? TextView)?.text?.toString()==label ||
        (this is ImageButton && contentDescription?.toString()==label)
    private fun button(s:String)=views().firstOrNull {it.hasLabel(s)}
    private fun waitFor(note:String,f:()->Boolean){
        repeat(160){if(ui(f))return;Thread.sleep(40)}
        error(note)
    }
    private fun click(s:String)=waitFor("button $s") {views().firstOrNull {it.hasLabel(s) && it.hasOnClickListeners()}?.performClick()==true}
    // CaptureActivity is in :capture. Test framework only, inspect our own test page.
    private fun captureLabel(name:String,click:Boolean=false,attempts:Int=100):Boolean{
        repeat(attempts){
            val root=uiAutomation.rootInActiveWindow
            if(root!=null && root.packageName?.toString()==targetContext.packageName){
                val node=root.findAccessibilityNodeInfosByText(name).firstOrNull {it.text?.toString()?.equals(name,true)==true}
                if(node!=null && (!click || node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)))return true
            }
            Thread.sleep(80)
        }
        return false
    }
    private fun projection():String {
        val host=startActivitySync(Intent(targetContext,TestEditor::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TestEditor
        waitFor("focus"){host.hasWindowFocus()}
        ui { host.startActivity(Intent(host,dev.moyu.capture.CaptureActivity::class.java)
            .putExtra("diagnostic",true).putExtra("backend",if(mode=="shizuku")"Shizuku" else "系统投影")) }
        if(mode=="shizuku"){
            val elapsed=mutableListOf<Long>()
            repeat(30){
                check(captureLabel("用 SHIZUKU 截取测试页")){"page $it"}
                val start=SystemClock.elapsedRealtime()
                check(captureLabel("用 SHIZUKU 截取测试页",true))
                check(captureLabel("已获取有效单帧 · 仅本机测试")){"preview $it"}
                elapsed+=SystemClock.elapsedRealtime()-start
                check(captureLabel("取消",true))
                waitFor("back"){host.hasWindowFocus()}
                if(it!=29)ui { host.startActivity(Intent(host,dev.moyu.capture.CaptureActivity::class.java)
                    .putExtra("diagnostic",true).putExtra("backend","Shizuku")) }
            }
            ui {host.finish()}
            return "30 Shizuku previews p95_ms="+elapsed.sorted()[28]
        }
        check(captureLabel("用 系统投影 截取测试页",true))
        repeat(900) {
            if(captureLabel("已获取有效单帧 · 仅本机测试",false,1)) return "projection preview"
            Thread.sleep(100)
        }
        error("no frame within 90s")
    }
    private fun ocr():String{
        val bmp=Bitmap.createBitmap(992,320,Bitmap.Config.ARGB_8888)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val c=Canvas(bmp)
        val durations=mutableListOf<Long>()
        var hits=0;var options=0
        val prompts=listOf("请选择正确答案","测试中文输入法","识别图片中的文字","离线处理不联网","今天的天气如何")
        check(!FrameTools.valid(bmp))
        repeat(100){i->
            val prompt=prompts[i%5]
            val dark=i%2==1
            c.drawColor(if(dark) Color.BLACK else Color.WHITE)
            paint.color=if(dark) Color.WHITE else Color.BLACK
            paint.textSize=24f+(i/10)*3f
            c.drawText("$i. $prompt",52f,84f,paint)
            c.drawText("A. 12    B. 34    C. 56    D. 78",52f,194f,paint)
            val frame=FrameTools.jpeg(bmp,1024)
            val start=SystemClock.elapsedRealtime()
            val text=runCatching {FrameTools.ocr(targetContext,listOf(frame))}.getOrDefault("").filterNot {it.isWhitespace()}
            durations+=SystemClock.elapsedRealtime()-start
            if(prompt in text)hits++
            if("ABCD".all {it in text})options++
        }
        bmp.recycle()
        return "100 synthetic frames, whole titles=$hits, all ABCD=$options, p95_ms="+durations.sorted()[94]
    }
    /** Touch the signed build through Android's accessibility testing API on the dedicated emulator. */
    private fun releasePinyin():String{
        val packageName="dev.moyu.ime"
        val serviceInfo=uiAutomation.serviceInfo
        serviceInfo.flags=serviceInfo.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        uiAutomation.serviceInfo=serviceInfo
        fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(
            uiAutomation.executeShellCommand(command)
        ).bufferedReader().use { it.readText().trim() }
        fun search(node:android.view.accessibility.AccessibilityNodeInfo?,label:String,editorOnly:Boolean):android.view.accessibility.AccessibilityNodeInfo?{
            if(node==null || node.packageName?.toString()!=packageName)return null
            if((!editorOnly || node.className?.toString()=="android.widget.EditText") &&
                (node.text?.toString()==label || node.contentDescription?.toString()==label))return node
            for(i in 0 until node.childCount)search(node.getChild(i),label,editorOnly)?.let{return it}
            return null
        }
        fun find(label:String,editorOnly:Boolean=false):android.view.accessibility.AccessibilityNodeInfo{
            repeat(80){
                for(window in uiAutomation.windows)search(window.root,label,editorOnly)?.let{return it}
                Thread.sleep(100)
            }
            error("signed UI missing "+label)
        }
        fun tap(label:String){
            val node=find(label)
            check(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)){
                "signed UI action declined for "+label
            }
        }
        val previous=shell("settings get secure default_input_method")
        val ime=packageName+"/dev.moyu.app.ime.AnswerInsertService"
        val restore=if(previous==ime)"com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME" else previous
        try{
            shell("am force-stop "+packageName)
            shell("ime enable "+ime)
            shell("ime set "+ime)
            shell("am start -W -n "+packageName+"/dev.moyu.app.MainActivity")
            tap("开始提问")
            find("预览当前回答")
            val windowLabels=uiAutomation.windows.mapNotNull{it.root}
            check(windowLabels.none{search(it,"回答工具",false)!=null})
            check(windowLabels.none{search(it,"暂无可回填的已完成回答（上限 64000 字符）",false)!=null})
            tap("中")
            find("英")
            for(c in "nihao")tap(c.toString())
            tap("你好")
            find("你好",editorOnly=true)
            tap("回车")
            tap("。")
            find("你好\n。",editorOnly=true)
            tap("切回上一键盘")
            check(shell("settings get secure default_input_method")!=ime)
            return "signed build native Pinyin lookup, candidate touch and idle Chinese enter passed"
        }finally {
            shell("ime set "+restore)
            shell("ime disable "+ime)
        }
    }
    override fun onStart(){
        try{
            check(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk"))
            val report=when(mode){"chain","scan","qa","float","direct","directNoGrant","directOcr","insert","keyboardLayout","captureReturn"->chain();"palette"->palette();"ocr"->ocr();"releasePinyin"->releasePinyin();"shizuku","projection"->projection();else->error("Unknown test")}
            finish(Activity.RESULT_OK, Bundle().apply { putString("report",report) })
        } catch(e:Throwable){
            finish(Activity.RESULT_CANCELED,Bundle().apply { putString("failure",e.stackTraceToString().take(1000)) })
        }
    }
}
