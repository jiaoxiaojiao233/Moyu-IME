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
import dev.moyu.keyboard.KeyboardView
import dev.moyu.keyboard.AssistantPanel
import dev.moyu.core.*
import java.util.concurrent.FutureTask
import kotlinx.coroutines.runBlocking
import dev.moyu.overlay.BubbleService
import org.json.JSONArray
import org.json.JSONObject
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import dev.moyu.ai.ChatClient

class LocalApp: MoyuApp(){
    val requests=java.util.concurrent.CopyOnWriteArrayList<String>()
    override fun client()=ChatClient(interceptor=Interceptor { chain->
        val request=chain.request()
        check(request.url.host=="test.invalid")
        val b=okio.Buffer()
        request.body!!.writeTo(b)
        requests.add(b.readUtf8())
        val answer="""{"version":1,"items":[{"order":1,"number":"","type":"single_choice","status":"answered","answer":"B","options":["B"],"explanation":"测试解析"}]}"""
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
        val values=mapOf("profiles" to JSONArray().put(profile.encode()).toString(),"text" to profile.id,
            "visual" to profile.id,"consent" to "true","direct" to "false","ocr" to (mode=="scan").toString(),"backend" to "Shizuku")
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
            waitFor("window"){host.hasWindowFocus() && board()!=null}
            if(mode!="scan"){
                waitFor("ready"){button("拼音未就绪 · 英文可用")==null && button("AI")!=null}
                click("AI");waitFor("editing"){button("关闭")!=null}
                type();waitFor("typed"){question()?.text?.toString()=="你好"}
                click("提问");verify()
                check(test.requests.last().contains("你好"))
                waitFor("actions"){button("追问")!=null && button("重试")!=null && button("插入")!=null}
                click("插入")
                waitFor("insert"){host.field.text.toString()=="HostB\n测试解析"}
                if(mode=="qa")return "Chinese input, mock answer, actions and insert passed, $count intercepted call"
                ui {
                    service.clear()
                    cb.setPrimaryClip(ClipData.newPlainText("test","剪贴板测试数据"))
                    host.startForegroundService(bubble)
                }
                waitFor("bubble"){BubbleService.running}
                ui {host.moveTaskToBack(true)}
                waitFor("no focus"){!host.hasWindowFocus()}
                Thread.sleep(550)
                ui {service.askClipboard()}
                verify()
                check(test.requests.last().contains("剪贴板测试数据"))
                ui {service.copy()}
                check(ui {cb.primaryClip?.getItemAt(0)?.text.toString()=="B\n测试解析"})
                ui {service.clear();host.stopService(bubble)}
                waitFor("bubble stopped"){!BubbleService.running}
                ui {host.getSystemService(ActivityManager::class.java).appTasks.first {it.taskInfo?.taskId==host.taskId}.moveToFront()}
                waitFor("focus again"){host.hasWindowFocus()}
            }
            ui {
                host.field.setText("测试图片 ABCD 12345")
                host.field.textSize=36f
                host.window.insetsController?.hide(WindowInsets.Type.ime())
            }
            Thread.sleep(700)
            ui {service.capture()}
            check(captureLabel("提交",true,160)){"no preview"}
            verify()
            check(test.requests.last().contains("data:image/jpeg;base64,")== (mode!="scan"))
            return "$mode passed, $count intercepted calls"
        } finally {
            ui {service.clear();host.stopService(bubble);host.finish()}
            service.secrets.write(profile.id,"")
            runBlocking {prefs.update(initial)}
        }
    }
    override fun onCreate(arguments:Bundle?) {
        super.onCreate(arguments)
        mode=arguments?.getString("check")?:"ime"
        opens=(arguments?.getString("opens")?.toIntOrNull()?:30).coerceIn(1,100)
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
    private fun board()=views().filterIsInstance<KeyboardView>().firstOrNull {it.height>0}
    private fun button(s:String)=views().filterIsInstance<TextView>().firstOrNull {it.text.toString()==s}
    private fun question()=views().filterIsInstance<dev.moyu.keyboard.QuestionEditText>().singleOrNull()
    private fun waitFor(note:String,f:()->Boolean){
        repeat(160){if(ui(f))return;Thread.sleep(40)}
        error(note+" visible="+ui {views().filterIsInstance<TextView>().map {it.text.toString().take(60)}.toList().take(45)}+" boards="+ui {WindowInspector.getGlobalWindowViews().flatMap {v->v.walk().filterIsInstance<KeyboardView>().map {"${it.width}x${it.height}/${it.visibility}"}.toList()}})
    }
    private fun click(s:String)=waitFor("button $s") {views().filterIsInstance<TextView>().firstOrNull {it.text.toString()==s && it.hasOnClickListeners()}?.performClick()==true}
    private fun compose(){
        for((x,y) in listOf(.70f to .625f,.75f to .125f,.60f to .375f,.10f to .375f,.85f to .125f)){
            ui {
                val k=checkNotNull(board())
                val now=SystemClock.uptimeMillis()
                for(a in 0..1) {
                    val e=MotionEvent.obtain(now,now,a,x*k.width,y*k.height,0)
                    k.dispatchTouchEvent(e);e.recycle()
                }
            }
        }
        waitFor("composition"){button("ni hao")!=null && button("你好")!=null}
    }
    private fun type(){compose();click("你好")}
    private fun focusPaste():String {
        val host=startActivitySync(Intent(targetContext,TestEditor::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TestEditor
        val cb=host.getSystemService(ClipboardManager::class.java)
        try {
            waitFor("focus test ready"){host.hasWindowFocus() && board()!=null && button("AI")!=null && button("拼音未就绪 · 英文可用")==null}
            ui {cb.setPrimaryClip(ClipData.newPlainText("synthetic","合成剪贴板😀"))}
            click("AI")
            waitFor("real question focus"){question()?.hasFocus()==true && question()?.hasWindowFocus()==true && !host.field.hasWindowFocus()}
            check(ui {question()!!.text.isEmpty() && host.field.text.toString()=="Host"})
            click("粘贴");waitFor("explicit paste"){question()?.text?.toString()=="合成剪贴板😀"}
            ui {cb.setPrimaryClip(ClipData.newPlainText("synthetic","替换"));question()!!.setSelection(0,2)
                check(question()!!.onTextContextMenuItem(android.R.id.paste))}
            waitFor("native paste selection"){question()?.text?.toString()=="替换剪贴板😀"}
            ui {question()!!.setSelection(0,2);check(question()!!.onTextContextMenuItem(android.R.id.copy))
                check(cb.primaryClip!!.getItemAt(0).text.toString()=="替换")
                check(question()!!.onTextContextMenuItem(android.R.id.cut))}
            waitFor("native cut"){question()?.text?.toString()=="剪贴板😀"}
            click("清空");waitFor("clear question"){question()?.text?.isEmpty()==true}
            type();waitFor("Chinese question"){question()?.text?.toString()=="你好"}
            ui {question()!!.setSelection(1);cb.setPrimaryClip(ClipData.newPlainText("synthetic","X"))
                question()!!.onTextContextMenuItem(android.R.id.paste)}
            waitFor("middle paste"){question()?.text?.toString()=="你X好"}
            click("清空");compose();click("粘贴")
            waitFor("composition then paste exactly once"){question()?.text?.toString()=="你好X"}
            check(ui {host.field.text.toString()=="Host"})
            click("关闭");waitFor("host focus restored"){question()==null && host.field.hasWindowFocus() && button("AI")!=null}
            type();waitFor("host typing restored"){host.field.text.toString()=="Host你好"}
            repeat(30) {i->
                click("AI");waitFor("focus round $i"){question()?.hasWindowFocus()==true && !host.field.hasWindowFocus()}
                check(ui {question()!!.text.isEmpty()})
                click("关闭");waitFor("restore round $i"){host.field.hasWindowFocus() && button("AI")!=null}
                check(ui {host.field.text.toString()=="Host你好"})
            }
            click("AI");waitFor("before back"){question()?.hasWindowFocus()==true}
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitFor("back restores host"){question()==null && host.field.hasWindowFocus() && button("AI")!=null}
            click("AI");waitFor("before target change"){question()?.hasWindowFocus()==true}
            val other=startActivitySync(Intent(targetContext,TestEditor::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)) as TestEditor
            try {
                waitFor("new editor clears question"){other.hasWindowFocus() && question()==null && button("AI")!=null}
                type();waitFor("new editor typing"){other.field.text.toString()=="Host你好"}
                check(ui {host.field.text.toString()=="Host你好"})
            }finally {ui {other.finish()}}
            return "PASS real AI editor/window focus, host focus loss/restore, no automatic clipboard read, explicit paste, native copy/cut/selection/paste, middle paste, Chinese composition+paste once, 30 focus cycles, Back and target change cleanup, zero host miswrites"
        }finally {ui {host.finish()}}
    }
    private fun panels():String {
        val host=startActivitySync(Intent(targetContext,TestEditor::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TestEditor
        val ai=(host.application as LocalApp).assistant
        val prefs=ai.config
        runBlocking { prefs.awaitReady() }
        check(prefs.profiles().isEmpty()) { "Test requires an empty AVD" }
        val density=host.resources.displayMetrics.density
        val short=host.resources.configuration.screenHeightDp<480
        fun panel()=views().filterIsInstance<AssistantPanel>().singleOrNull()
        fun heights():List<Int>{
            waitFor("panel and keyboard"){(panel()?.height?:0)>0 && board()!=null}
            Thread.sleep(450)
            val p=ui{checkNotNull(panel())}
            fun height():Int=ui {
                val pos=IntArray(2)
                val keys=IntArray(2)
                p.getLocationOnScreen(pos)
                board()!!.getLocationOnScreen(keys)
                check(pos[1]>=0 && pos[1]+p.height<=keys[1]){"Panel hidden by keyboard"}
                check(button("关闭")!=null && button("提问")!=null)
                (p.height/density+.5f).toInt()
            }
            val empty=height()
            check(empty<=100){"idle $empty"}
            val long=AnswerState((1..16).joinToString("\n"){"样例第 $it 行"},complete=true,request=1)
            ui {p.render(long)}
            if(short && host.resources.configuration.screenWidthDp>=600){
                waitFor("side by side"){button("追问")!=null && p.walk().filterIsInstance<ScrollView>().any {it.canScrollVertically(1)}}
                check(height()==empty && ui {button("展开")==null})
                ui {p.render(AnswerState())}
                return listOf(empty,empty)
            }
            waitFor("expand action"){button("展开")!=null}
            val compact=height()
            check(compact in (empty+1)..(empty+if(short)45 else 80))
            click("展开")
            waitFor("expanded"){button("折叠")!=null && p.height>compact*density}
            val expanded=height()
            click("折叠")
            waitFor("fold"){button("展开")!=null && p.height<=compact*density+1}
            ui {p.render(AnswerState("等待中",busy=true,request=2))}
            waitFor("stop"){button("停止")!=null && button("复制")==null}
            ui {p.render(AnswerState())}
            waitFor("empty"){button("停止")==null && p.height<=empty*density+1}
            return listOf(empty,compact,expanded)
        }
        try {
            waitFor("input ready"){board()!=null && button("AI")!=null}
            Thread.sleep(500)
            click("AI")
            val ime=heights()
            click("关闭")
            waitFor("return"){button("AI")!=null && host.field.text.toString()=="Host"}
            val screen=startActivitySync(Intent(targetContext,AssistantActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor("standalone focus"){screen.hasWindowFocus() && button("AI")==null}
            val standalone=heights()
            check(ime==standalone){"IME $ime, Activity $standalone"}
            click("关闭")
            waitFor("closed"){screen.isDestroyed}
            return "matched idle, compact, optional expanded dp = $ime"
        } finally {ui {host.finish()}}
    }
    private fun ime():String{
        val host=startActivitySync(Intent(targetContext,TestEditor::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TestEditor
        Thread.sleep(600)
        ui {host.window.insetsController?.show(WindowInsets.Type.ime())}
        waitFor("boot") {host.hasWindowFocus() && board()!=null && button("AI")!=null && button("拼音未就绪 · 英文可用")==null}
        type()
        Thread.sleep(300)
        check(ui{host.field.text.toString()=="Host你好"}) { "host length="+ui {host.field.length()} }
        waitFor("host commit"){host.field.text.toString()=="Host你好"}
        repeat(50) { i->
            click("AI");waitFor("local $i"){button("关闭")!=null}
            type()
            waitFor("local text $i"){question()?.text?.toString()=="你好"}
            click("关闭");waitFor("back $i"){button("AI")!=null}
            check(ui {host.field.text.toString()=="Host你好"})
        }
        ui {host.finish()}
        repeat(opens){i->
            val a=startActivitySync(Intent(targetContext,AssistantActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor("open $i"){board()!=null && button("AI")==null && !a.isDestroyed}
            Thread.sleep(220)
            type()
            waitFor("input $i"){views().filterIsInstance<EditText>().any {it.text.toString()=="你好"}}
            ui {a.finish()}
            waitFor("finish $i"){a.isDestroyed}
        }
        return "host, 50 local round trips, $opens independent inputs"
    }
    private fun keyboard():String {
        val host=startActivitySync(Intent(targetContext,TestEditor::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TestEditor
        val prefs=(host.application as LocalApp).assistant.config
        runBlocking {prefs.awaitReady()}
        fun tap(x:Float,y:Float) = ui {
            val k=checkNotNull(board())
            val now=SystemClock.uptimeMillis()
            for(a in 0..1){val e=MotionEvent.obtain(now,now,a,k.width*x,k.height*y,0);k.dispatchTouchEvent(e);e.recycle()}
        }
        fun letters(s:String) {
            for(ch in s) {
                val rows=listOf("qwertyuiop","asdfghjkl","zxcvbnm")
                val row=rows.indexOfFirst {ch in it};check(row>=0)
                val col=rows[row].indexOf(ch)
                tap((if(row==0).05f else if(row==1).10f else .20f)+.10f*col,.125f+.25f*row)
            }
        }
        fun restart(input:Int,options:Int=0) {
            ui {host.field.setText("");host.field.inputType=input;host.field.imeOptions=options
                host.field.requestFocus();host.getSystemService(android.view.inputmethod.InputMethodManager::class.java).restartInput(host.field)}
            Thread.sleep(180)
        }
        val before=prefs.keyboard()
        try {
            runBlocking {prefs.update(before.copy(numberRow=false,rememberLanguage=false,defaultLanguage="CN").toMap())}
            waitFor("keyboard ready"){board()!=null && button("AI")!=null && button("拼音未就绪 · 英文可用")==null}
            letters("nihao");waitFor("candidate"){button("你好")!=null && button("ni hao")!=null}
            click("展开");waitFor("expanded"){button("收起")!=null}
            click("你好");waitFor("selected"){host.field.text.toString()=="Host你好"}
            letters("nihao");waitFor("before hide"){button("ni hao")!=null}
            ui {host.window.insetsController?.hide(WindowInsets.Type.ime())}
            waitFor("hidden"){board()==null}
            ui {host.window.insetsController?.show(WindowInsets.Type.ime())}
            waitFor("composition restored"){board()!=null && button("ni hao")!=null}
            click("原文");waitFor("hide raw"){host.field.text.toString()=="Host你好nihao"}
            ui {host.field.setText("Host你好");host.field.setSelection(host.field.length())}
            Thread.sleep(120)
            letters("nihao");waitFor("raw available"){button("原文")!=null && button("ni hao")!=null};click("原文")
            waitFor("raw commit"){host.field.text.toString()=="Host你好nihao"}
            tap(.32f,.875f);waitFor("english"){board()?.layer==dev.moyu.keyboard.Layer.EN}
            tap(.075f,.625f);letters("a");tap(.55f,.875f)
            waitFor("single uppercase"){host.field.text.toString()=="Host你好nihaoA "}
            tap(.075f,.625f);tap(.075f,.625f);letters("bc");tap(.55f,.875f)
            waitFor("caps"){host.field.text.toString()=="Host你好nihaoA BC "}
            click("编辑");waitFor("edit tools"){button("行首")!=null};click("全选");click("删除")
            waitFor("selection delete"){host.field.text.isEmpty()};click("返回键盘")
            ui {host.field.setText("X👩‍💻");host.field.setSelection(host.field.length())}
            Thread.sleep(150);tap(.925f,.625f)
            waitFor("emoji delete"){host.field.text.toString()=="X"}
            for((input,expected) in listOf(129 to dev.moyu.keyboard.Layer.EN,18 to dev.moyu.keyboard.Layer.NUMBER,
                3 to dev.moyu.keyboard.Layer.PHONE,8194 to dev.moyu.keyboard.Layer.NUMBER,33 to dev.moyu.keyboard.Layer.EN,
                17 to dev.moyu.keyboard.Layer.EN,1 to dev.moyu.keyboard.Layer.CN)) {
                restart(input);waitFor("field $input"){board()?.layer==expected}
                if(input==129 || input==18)check(ui {button("AI")==null && button("剪贴提问")==null})
            }
            // Sequential queued mode changes must not drain later valid keys.
            repeat(200) {tap(.32f,.875f)}
            letters("nihao");waitFor("rapid switch recovery"){button("你好")!=null && button("ni hao")!=null}
            click("你好");waitFor("rapid result"){host.field.text.toString()=="你好"}
            repeat(100) {i->
                click("AI");waitFor("AI $i"){button("关闭")!=null}
                letters("nihao");waitFor("AI candidate $i"){button("你好")!=null && button("ni hao")!=null};click("你好")
                waitFor("AI isolated $i"){question()?.text?.toString()=="你好"};click("关闭")
                waitFor("host $i"){button("AI")!=null};check(ui {host.field.text.toString()=="你好"})
            }
            return "candidate expansion/raw, hide/reopen composition, uppercase/caps, edit selection, Emoji, 7 editor fields, 200 queued language changes, 200 AI transitions passed (programmatic dispatch)"
        }finally {runBlocking{prefs.update(before.toMap())};ui {host.finish()}}
    }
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
    override fun onStart(){
        try{
            check(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk"))
            val report=when(mode){"focus"->focusPaste();"touch"->Alpha03TouchChecks.run(this);"keyboard"->keyboard();"engine"->Alpha03EngineChecks.run(targetContext);"settings"->runBlocking {KeyboardSettingsChecks.run((targetContext.applicationContext as LocalApp).assistant.config)};"panel"->panels();"chain","scan","qa"->chain();"ocr"->ocr();"shizuku","projection"->projection();else->ime()}
            finish(Activity.RESULT_OK, Bundle().apply { putString("report",report) })
        } catch(e:Throwable){
            finish(Activity.RESULT_CANCELED,Bundle().apply { putString("failure",e.stackTraceToString().take(1000)) })
        }
    }
}
