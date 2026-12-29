package dev.moyu.capture

import android.app.*
import dev.moyu.core.remoteHandle
import android.content.*
import android.graphics.*
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.*
import kotlinx.coroutines.*

/** Transient, non-exported host in :capture. No frames in Intents, saved state or files. */
class CaptureActivity:Activity() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val result by lazy {intent.getParcelableExtra("receiver",ResultReceiver::class.java)}
    private var backend:CaptureBackend?=null
    private var sent=false
    private var keep=false
    private var preview:CropView?=null
    private var busy=false
    private val test get()=intent.getBooleanExtra("diagnostic",false)
    private val direct get()=intent.getBooleanExtra("direct",false)
    private val local get()=intent.getBooleanExtra("ocr",true)
    private val multi get()=!test && intent.getBooleanExtra("multi",false)
    private val requestControl=object:ResultReceiver(Handler(Looper.getMainLooper())){
        override fun onReceiveResult(code:Int,b:Bundle?){if(!sent)end("已取消")}
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        if(savedInstanceState!=null || (result==null && !test)){finish();return}
        result?.send(10,Bundle().apply {putParcelable("cancel",requestControl.remoteHandle())})
        window.setBackgroundDrawableResource(android.R.color.transparent)
        if(test){
            val page=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
                setBackgroundColor(Color.WHITE)
            }
            page.addView(TextView(this).apply {
                setTextColor(Color.BLACK);textSize=22f;gravity=Gravity.CENTER
                text="墨蛟截图测试\n请选择正确答案\nA. 12   B. 34   C. 56   D. 78"
            })
            val method=intent.getStringExtra("backend")
            page.addView(Button(this).apply {
                text="用 $method 截取测试页"
                setOnClickListener { if(!busy)begin() }
            })
            page.addView(TextView(this).apply {
                setTextColor(Color.DKGRAY);gravity=Gravity.CENTER
                text="仅本机预览，不发送、不保存。\n全屏截图可能包含通知，请先收起。"
            })
            setContentView(page)
            return
        }
        begin()
    }
    private fun begin(){
        val method=intent.getStringExtra("backend")
        if(!multi || Holding.method!=method || Holding.local!=local) Holding.clear()
        Holding.method=method;Holding.local=local
        if(method=="Shizuku"){
            launchBackend(ShizukuBackend(this) { note->result?.send(11,Bundle().apply {putString("status",note)}) })
        }else if(multi && ProjectionService.current!=null) launchBackend(ProjectionService.current!!)
        else {
            AlertDialog.Builder(this).setTitle("使用系统投影截图")
                .setMessage("开始投影可能停止已有录屏或共享。"+if(multi)"多图会话将在空闲 60 秒后结束。" else "获取一帧后立即停止。")
                .setPositiveButton("继续"){_,_->runCatching {
                    startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(),88)
                }.onFailure {end("无法打开授权页面")}}
                .setNegativeButton("取消"){_,_->end("已取消")}.setOnCancelListener {end("已取消")}.show()
        }
    }
    @Deprecated("Uses platform projection grant")
    override fun onActivityResult(code:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(code,resultCode,data)
        if(code!=88 || resultCode!=RESULT_OK || data==null || sent){end("未获得投影授权");return}
        runTask {
            val waiting=CompletableDeferred<ProjectionService>()
            ProjectionService.waiting=waiting
            try {
                startForegroundService(Intent(this@CaptureActivity,ProjectionService::class.java).putExtra("authorization",data))
                backend=withTimeout(8000){waiting.await()}
                take()
            }finally {ProjectionService.waiting=null}
        }
    }
    private fun runTask(work:suspend ()->Unit) {
        if(busy || sent)return
        busy=true
        scope.launch {
            try {work()}
            catch(_:TimeoutCancellationException){end("获取截图超时")}
            catch(_:CancellationException){if(!isFinishing)end("操作已取消")}
            catch(_:LinkageError){end("本地组件无法加载")}
            catch(e:Exception){end(e.message?.takeIf {e is IllegalStateException && it.length<55 && it.any {ch->ch.code>255}}?:"截图不可用，请检查授权和服务状态")}
            finally {busy=false}
        }
    }
    private fun launchBackend(provider:CaptureBackend){
        backend=provider
        runTask { take() }
    }
    private suspend fun take(){
        // Allow the overlay removal and dialog dismissal to reach the compositor.
        repeat(2){ suspendCancellableCoroutine<Unit> { c ->
            window.decorView.postOnAnimation { if(c.isActive)c.resumeWith(Result.success(Unit)) }
        } }
        val bitmap=backend!!.capture()
        if(!multi || backend is ShizukuBackend) {backend?.close();backend=null}
        val verdict=withContext(Dispatchers.Default){FrameTools.inspect(bitmap,true)}
        ensureActiveTask()
        result?.send(12,Bundle().apply {
            putString("summary",bitmap.width.toString()+"×"+bitmap.height+" · "+verdict.message)
        })
        if(verdict!=FrameResult.CONTENT){
            bitmap.recycle()
            error(verdict.message)
        }
        if(direct && !multi && !test) {
            add(bitmap,Rect(0,0,bitmap.width,bitmap.height))
            deliver()
        }else show(bitmap)
    }
    private fun show(bitmap:Bitmap){
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val layout=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL;setBackgroundColor(0xff112222.toInt())
            setOnApplyWindowInsetsListener { v,i->
                val b=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left,b.top,b.right,b.bottom);i
            }
        }
        val header=TextView(this).apply {setPadding(22,18,22,18);textSize=16f;setTextColor(Color.WHITE)}
        val crop=CropView(this,bitmap);preview=crop
        layout.addView(header)
        layout.addView(crop,LinearLayout.LayoutParams(-1,0,1f))
        val list=LinearLayout(this)
        fun listPages(){
            header.text=if(test) "已获取有效单帧 · 仅本机测试" else "拖动框选，轻点恢复全图 · "+(if(local)"仅发送 OCR 文字" else "发送图片")+" · 已存 "+Holding.pages.size+" 张"
            list.removeAllViews()
            Holding.pages.forEachIndexed { i,_->
                list.addView(Button(this).apply {text="第 "+(i+1)+" 张 ↑";setOnClickListener {
                    if(!busy && i>0){java.util.Collections.swap(Holding.pages,i,i-1);listPages()}
                }})
                list.addView(Button(this).apply {text="删除";setOnClickListener {if(!busy){Holding.pages.removeAt(i);listPages()}}})
            }
        }
        listPages()
        layout.addView(HorizontalScrollView(this).apply {addView(list)})
        val row=LinearLayout(this)
        fun action(label:String,cb:()->Unit){row.addView(Button(this).apply {text=label;setOnClickListener {cb()}})}
        action("取消"){end("已取消")}
        if(test) action("测试离线识别"){runTask {
            header.text="正在识别测试页…"
            add(bitmap,crop.region())
            val pages=Holding.pages.toList()
            Holding.pages.clear()
            val text=withContext(Dispatchers.Default){FrameTools.ocr(applicationContext,pages)}
            header.text="本地结果 · "+text.take(100)
        }} else action("提交"){runTask {
            add(bitmap,crop.region());header.text="正在处理…";deliver()
        }}
        if(multi){
            action("再截一张"){runTask {
                if(Holding.pages.size>=4) {Toast.makeText(this@CaptureActivity,"最多 5 张，请提交或删除",Toast.LENGTH_SHORT).show();return@runTask}
                add(bitmap,crop.region())
                keep=true;Holding.arm()
                end("已暂存，60 秒内再次触发截图以添加")
            }}
            action("仅发已存"){if(Holding.pages.isNotEmpty())runTask {deliver()}}
        }
        layout.addView(HorizontalScrollView(this).apply { addView(row) })
        setContentView(layout)
    }
    private suspend fun add(source:Bitmap,rect:Rect){
        val data=withContext(Dispatchers.Default){
            val piece=Bitmap.createBitmap(source,rect.left,rect.top,rect.width(),rect.height())
            try {
                check(FrameTools.valid(piece)){"选区为空或不可用"}
                FrameTools.jpeg(piece,intent.getIntExtra("edge",2048).coerceIn(1024,4096))
            }finally {if(piece!==source)piece.recycle()}
        }
        check(Holding.pages.size<5 && Holding.pages.sumOf {it.size}+data.size<=16777216){"图片超出限制，请缩小选区"}
        Holding.pages.add(data)
    }
    private suspend fun deliver(){
        backend?.close();backend=null
        val pages=Holding.pages.toList()
        val chunks=if(local){
            result?.send(11,Bundle().apply {putString("status","本地 OCR")})
            val text=withContext(Dispatchers.Default){FrameTools.ocr(applicationContext,pages)}
            check(text.length<=60000){"识别文字过长，请分批提交"}
            listOf(text.toByteArray())
        }else pages
        ensureActiveTask()
        sendFrames(result,local,chunks)
        sent=true;finish()
    }
    private fun ensureActiveTask(){check(!isFinishing && !sent && scope.isActive)}
    private fun end(message:String){
        if(sent)return
        sent=true
        if(test) Toast.makeText(this,message,Toast.LENGTH_LONG).show()
        result?.send(0,Bundle().apply {putString("error",message)})
        finish()
    }
    override fun onDestroy(){
        if(!sent)end("截图已取消")
        if(!keep){backend?.close();Holding.clear()}
        preview=null;scope.cancel()
        super.onDestroy()
    }
    internal companion object {
        fun discardPendingCaptures()=Holding.clear()
    }
    private object Holding {
        val pages=mutableListOf<ByteArray>()
        var method:String?=null
        var local=false
        val handler=Handler(Looper.getMainLooper())
        private val expiry=Runnable {clear()}
        fun arm(){handler.removeCallbacks(expiry);handler.postDelayed(expiry,60000)}
        fun clear(){handler.removeCallbacks(expiry);pages.clear();ProjectionService.current?.close()}
    }
}
