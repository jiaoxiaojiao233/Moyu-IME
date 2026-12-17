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
        val values=mapOf("quickClip" to "false","profiles" to JSONArray().put(profile.encode()).toString(),"text" to profile.id,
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
            waitFor("window"){host.hasWindowFocus()}
            if(mode!="scan"){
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
                ui { host.selectSample(false) }
                waitFor("selection"){question()?.text?.toString()=="合成选文"}
                check(buttonOnUi("替换原文")==false)
                click("提问")
                click("替换原文")
                waitFor("replace"){host.result=="B\n测试解析" && host.hasWindowFocus()}
                ui { host.selectSample(true) }
                waitFor("readonly"){question()!=null}
                click("提问")
                waitFor("copy"){button("复制")!=null}
                check(!buttonOnUi("替换原文"))
                click("关闭")
                waitFor("cancel"){host.hasWindowFocus() && host.result==null}
                check(test.requests.size==4)
                if(mode=="qa")return "$opens focus cycles, host unchanged, copy/return, quick opt-in, sensitive block, editable and readonly selection passed"
                ui {service.clear()}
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
    private fun button(s:String)=views().filterIsInstance<TextView>().firstOrNull {it.text.toString()==s}
    private fun waitFor(note:String,f:()->Boolean){
        repeat(160){if(ui(f))return;Thread.sleep(40)}
        error(note)
    }
    private fun click(s:String)=waitFor("button $s") {views().filterIsInstance<TextView>().firstOrNull {it.text.toString()==s && it.hasOnClickListeners()}?.performClick()==true}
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
            val report=when(mode){"chain","scan","qa"->chain();"ocr"->ocr();"shizuku","projection"->projection();else->error("Unknown test")}
            finish(Activity.RESULT_OK, Bundle().apply { putString("report",report) })
        } catch(e:Throwable){
            finish(Activity.RESULT_CANCELED,Bundle().apply { putString("failure",e.stackTraceToString().take(1000)) })
        }
    }
}
