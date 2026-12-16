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
                type();waitFor("typed"){button("你好│")!=null}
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
    private fun waitFor(note:String,f:()->Boolean){
        repeat(160){if(ui(f))return;Thread.sleep(40)}
        error(note)
    }
    private fun click(s:String)=waitFor("button $s") {button(s)?.performClick()==true}
    private fun type(){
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
        click("你好")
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
            waitFor("local text $i"){button("你好│")!=null}
            click("关闭");waitFor("back $i"){button("AI")!=null}
            check(ui {host.field.text.toString()=="Host你好"})
        }
        ui {host.finish()}
        repeat(30){i->
            val a=startActivitySync(Intent(targetContext,AssistantActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor("open $i"){a.hasWindowFocus() && board()!=null && button("AI")==null}
            Thread.sleep(220)
            type()
            waitFor("input $i"){views().filterIsInstance<EditText>().any {it.text.toString()=="你好"}}
            ui {a.finish()}
            waitFor("finish $i"){a.isDestroyed}
        }
        return "host, 50 local round trips, 30 independent inputs"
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
            val report=when(mode){"panel"->panels();"chain","scan","qa"->chain();"ocr"->ocr();"shizuku","projection"->projection();else->ime()}
            finish(Activity.RESULT_OK, Bundle().apply { putString("report",report) })
        } catch(e:Throwable){
            finish(Activity.RESULT_CANCELED,Bundle().apply { putString("failure",e.stackTraceToString().take(1000)) })
        }
    }
}
