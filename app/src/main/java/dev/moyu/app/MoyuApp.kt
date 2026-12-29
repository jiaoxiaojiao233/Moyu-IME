package dev.moyu.app

import android.app.Application
import android.content.*
import android.os.*
import android.widget.Toast
import dev.moyu.ai.*
import dev.moyu.capture.CaptureActivity
import dev.moyu.capture.DirectCaptureService
import java.io.DataInputStream
import dev.moyu.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.security.MessageDigest

open class MoyuApp:Application(),AppServices {
    private val panels=MutableStateFlow(false)
    override val panelVisible=panels.asStateFlow()
    private var count=0
    fun panelChanged(delta:Int){ count+=delta;panels.value=count>0 }
    fun selectionSession()=Coordinator(this,::client,true)
    override fun onCreate(){
        super.onCreate()
        if(getProcessName()==packageName) CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val dir=java.io.File(noBackupFilesDir,"rime-v2")
                if(dir.canonicalFile==dir && dir.isDirectory)
                    java.nio.file.Files.walk(dir.toPath()).use { paths ->
                        paths.sorted(Comparator.reverseOrder()).forEach { java.nio.file.Files.deleteIfExists(it) }
                    }
            }
        }
    }
    protected open fun client()=ChatClient()
    override val assistant:Coordinator by lazy { Coordinator(this, ::client) }
}

internal fun digest(text:String)=MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

fun Context.notice(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
class Coordinator(private val app:Application, factory:()->ChatClient,private val isolated:Boolean=false):Assistant {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    override val config:Settings=if(isolated) (app as MoyuApp).assistant.config else Settings(app)
    fun dispose(){clear();scope.cancel()}
    val secrets by lazy { SecureSecretStore(app) }
    private val client by lazy(factory)
    private val current=MutableStateFlow(AnswerState())
    override val state=current.asStateFlow()
    private var seq=0L
    private var active:Job?=null
    private var expiry:Job?=null
    private var last:QuestionInput?=null
    private var lastQuestionId=0L
    private var lastFromCapture=false
    private val captureAnswer=MutableStateFlow<AnswerState?>(null)
    val lastCaptureAnswer=captureAnswer.asStateFlow()
    private var captureAnswerExpiry:Job?=null
    private var retryHistory=listOf<Turn>()
    private var profileId=""
    private var modelOverride=""
    private val history=mutableListOf<Turn>()
    private val clipboard get()=app.getSystemService(ClipboardManager::class.java)
    private fun expire() {
        expiry?.cancel()
        expiry=scope.launch { delay(900000); clear() }
    }
    override fun clear(){
        cancel()
        history.clear();last=null;retryHistory=emptyList();profileId="";modelOverride=""
        current.value=AnswerState();expiry?.cancel()
        captureAnswerExpiry?.cancel()
        captureAnswer.value=null
    }
    override fun cancel(){
        seq++;active?.cancel();active=null
        control?.send(0,null);control=null
        releaseDirectCapture()
        if(current.value.busy) current.value=AnswerState("已取消","取消",request=current.value.request)
    }
    private fun error(s:String):Long {
        current.value=AnswerState(s,"!",reason=s)
        app.notice(s);return 0
    }
    override fun cycleModel():String {
        val profiles=config.profiles()
        if(profiles.isEmpty()) return "未配置"
        val i=profiles.indexOfFirst {it.id==modelOverride.ifEmpty {config["text"]} }
        val next=profiles[(i+1)%profiles.size]
        modelOverride=next.id
        return next.model.take(12)
    }
    override fun canRetry() = last != null && !current.value.busy && current.value.request == lastQuestionId
    override fun selected()=config.profiles().firstOrNull {it.id==modelOverride}?:config.active()
    override fun open(mode:String) {
        if(mode=="result" && android.provider.Settings.canDrawOverlays(app)){
            runCatching {
                app.startForegroundService(Intent(app,dev.moyu.overlay.BubbleService::class.java).setAction("answer"))
            }.onFailure {app.notice("无法显示只读浮层，请从首页查看回答")}
            return
        }
        if(mode=="result")app.notice("未授悬浮权限，使用普通回答页面")
        runCatching {app.startActivity(Intent(app,AssistantActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("mode",mode))}
            .onFailure {app.notice("请从墨蛟首页打开问答")}
    }
    private fun clip():String? = runCatching {
        val d=clipboard.primaryClip?:return null
        if(d.itemCount!=1 || d.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)==true) return null
        val s=d.getItemAt(0).text?.toString()?:return null
        if(!AssistantPolicy.canPrefill(s))return null
        s
    }.getOrNull()
    override fun askClipboard(quick:Boolean) {
        open(if(current.value.busy) "result" else if(quick) "quick" else "paste")
    }
    fun focusedClip()=clip()
    private fun write(text:String):Boolean = runCatching {
        if(text.toByteArray().size>256000) return false
        val d=ClipData.newPlainText("墨蛟",text)
        d.description.extras=PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true) }
        clipboard.setPrimaryClip(d);true
    }.getOrDefault(false)
    override fun copy():Boolean{
        val s=current.value
        if(!s.complete || s.text.isBlank())return false
        if(write(s.text))return true
        app.notice("复制失败，请手动选取")
        return false
    }
    override fun retry()=last?.let { start(it,true,fromCapture=lastFromCapture) }?:0L
    override fun submit(input:QuestionInput)=start(input,false)
    private fun start(q:QuestionInput,retry:Boolean,fromCapture:Boolean=false):Long {
        if(current.value.busy){app.notice("请先取消当前请求");return 0}
        if(q.text.isBlank() || q.text.length>64000) return error("问题为空或过长")
        if(!config.flag("consent")) return error("请在墨蛟首页确认模型发送说明")
        val turns=when {
            retry->retryHistory
            q.follow->history.toList()
            else->emptyList()
        }
        if(turns.sumOf {t->t.input.images.sumOf {it.size}}+q.images.sumOf {it.size}>16777216) return error("图片总量过大，请开启新会话")
        val visual=q.images.isNotEmpty() || turns.any {it.input.images.isNotEmpty()}
        val profile=if(visual) config.active(true) else selected()
        if(profile==null)return error(if(visual)"请配置视觉模型" else "请配置文本模型")
        if((turns.isNotEmpty()||retry) && profileId!=profile.id) return error("模型已切换，请清空会话后重新提问")
        if(!q.follow && !retry) history.clear()
        last=q;lastFromCapture=fromCapture;retryHistory=turns;profileId=profile.id
        expire()
        val clipStart=System.currentTimeMillis()
        val id=++seq
        lastQuestionId=id
        current.value=AnswerState("正在连接 · "+profile.name,"…",true,request=id)
        active=scope.launch {
            var partial=""
            try {
                val key=withContext(Dispatchers.IO){secrets.read(profile.id)}
                if(key==null) {error("请重新输入 API Key");return@launch}
                val raw=client.run(profile,key,q,turns) { fragment->
                    val view=if(profile.format=="text")fragment else Answers.preview(fragment)
                    scope.launch {
                        if(seq==id && current.value.busy) {
                            partial=view;current.value=AnswerState(view,"…",true,request=id)
                        }
                    }
                }
                if(id!=seq) return@launch
                val decision=withContext(Dispatchers.Default) {
                    if(profile.format=="text") Decision(raw,"查看") else Answers.decide(raw,{config["rule.$it"]},config.int("short",6))
                }
                if(id!=seq)return@launch
                history.clear(); history.addAll(turns);history.add(Turn(q,raw))
                while(history.size>10 || history.isNotEmpty() && history.sumOf {it.input.text.length+it.response.length}>48000) history.removeAt(0)
                var badge=decision.badge
                val toCopy=decision.copy
                if(!isolated && toCopy!=null && config.flag("auto")){
                    val safe=if(q.clipDigest!=null) clip()?.let(::digest)==q.clipDigest else
                        runCatching { clipboard.primaryClipDescription?.timestamp?.let {it in 1..clipStart} == true }.getOrDefault(false)
                    badge=if(safe && write(toCopy)) "已复制" else "点复制"
                }
                val completed=AnswerState(decision.full,badge,complete=true,request=id)
                if(fromCapture && completed.text.isNotBlank()){
                    captureAnswer.value=completed
                    captureAnswerExpiry?.cancel()
                    captureAnswerExpiry=scope.launch {
                        delay(900000)
                        captureAnswer.value=null
                    }
                }
                current.value=completed
                expire()
            }catch(e:CancellationException){ throw e }
            catch(e:Exception){
                if(id==seq){
                    val reason=when(e) {
                        is ChatFailure->e.message.orEmpty()
                        is java.io.IOException->"连接失败或超时，请检查网络与证书"
                        else->"返回格式异常，请检查协议和配置"
                    }
                    current.value=AnswerState(listOf(partial,reason).filter {it.isNotEmpty()}.joinToString("\n\n"),"!",request=id,reason=reason)
                }
            }
        }
        return id
    }
    private var control:ResultReceiver?=null
    private var directBinding:ServiceConnection?=null
    private fun releaseDirectCapture(){
        directBinding?.let { runCatching { app.unbindService(it) } }
        directBinding=null
    }
    var captureReport="暂无记录"
        private set
    override fun capture() {
        if(current.value.busy){app.notice("请先结束当前请求");return}
        if(!config.flag("consent")){error("请先确认模型发送说明");return}
        val id=++seq
        val ocr=config.flag("ocr",true)
        val profile=if(ocr)selected() else config.active(true)
        if(profile==null){error(if(ocr)"请设置文本模型" else "请设置视觉模型");return}
        val method=config["backend","Shizuku"]
        captureReport="$method · 尚未获得画面"
        current.value=AnswerState("准备截图","…",true,request=id)
        active=scope.launch {
            delay(120000)
            if(seq==id){this@Coordinator.cancel();error("截图超时，已停止")}
        }
        val receiver=object:ResultReceiver(Handler(Looper.getMainLooper())){
            override fun onReceiveResult(code:Int,b:Bundle?){
                val fd=b?.getParcelable("pipe",ParcelFileDescriptor::class.java)
                if(seq!=id){
                    fd?.close();b?.getParcelable("cancel",ResultReceiver::class.java)?.send(0,null);return
                }
                when(code){
                    12->captureReport="$method · "+b?.getString("summary").orEmpty()
                    10->{
                        control=b?.getParcelable("cancel",ResultReceiver::class.java)
                        current.value=current.value.copy(badge="截图")
                    }
                    11->current.value=current.value.copy(text=b?.getString("status").orEmpty())
                    0->{
                        active?.cancel();control=null;seq++
                        releaseDirectCapture()
                        val message=b?.getString("error")?:"截图已停止"
                        if(captureReport.endsWith("尚未获得画面")) captureReport="$method · $message"
                        current.value=AnswerState(message,if(message.startsWith("已暂存")) "+" else "AI")
                        app.notice(message)
                    }
                    1,2->{
                        if(fd==null)return
                        active?.cancel()
                        active=scope.launch {
                            try {
                                val blobs=withContext(Dispatchers.IO){
                                    DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(fd).buffered()).use { stream->
                                        var remaining=16777216
                                        val count=stream.readInt()
                                        require(count in 1..5)
                                        List(count){
                                            val len=stream.readInt()
                                            require(len in 1..remaining);remaining-=len
                                            ByteArray(len).also {stream.readFully(it)}
                                        }
                                    }
                                }
                                if(seq!=id)return@launch
                                control=null
                                releaseDirectCapture()
                                check((code==1)==ocr && profile==(if(ocr)selected() else config.active(true)))
                                current.value=AnswerState()
                                val question=if(ocr) QuestionInput(blobs.single().decodeToString())
                                    else QuestionInput("请按图片顺序回答其中的问题。",blobs)
                                start(question,retry=false,fromCapture=true)
                            } catch(_:Exception) {if(seq==id)error("截图传输中断或配置变化，未发送")}
                            finally {if(seq==id)releaseDirectCapture()}
                        }
                    }
                }
            }
        }
        val multi=config.flag("multi")
        val direct=config.flag("direct")
        val noWindow=method=="Shizuku" && direct && !multi
        val target=if(noWindow) DirectCaptureService::class.java else CaptureActivity::class.java
        val request=Intent(app,target).putExtra("receiver",receiver.remoteHandle())
            .putExtra("ocr",ocr).putExtra("backend",method)
            .putExtra("multi",multi).putExtra("direct",direct).putExtra("edge",config.int("edge",2048))
        try {
            if(noWindow){
                current.value=current.value.copy(badge="截图")
                val connection=object:ServiceConnection{
                    override fun onServiceConnected(name:ComponentName,binder:IBinder)=Unit
                    override fun onServiceDisconnected(name:ComponentName){
                        if(directBinding===this && seq==id){cancel();error("截图服务已断开，未发送")}
                    }
                    override fun onBindingDied(name:ComponentName)=onServiceDisconnected(name)
                }
                request.action="dev.moyu.capture.DIRECT_$id"
                directBinding=connection
                check(app.bindService(request,connection,Context.BIND_AUTO_CREATE))
            }else app.startActivity(request.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }catch(_:Exception){cancel();error("无法启动截图，请检查悬浮权限和服务状态")}
    }
    suspend fun models(profile:Profile,key:String)=client.models(profile,key)
    suspend fun test(profile:Profile,key:String):String {
        val raw=client.run(profile,key,QuestionInput("仅回答 OK"),test=true)
        return if(profile.format=="text" || Answers.decide(raw).valid) "连接成功" else "已连接，但未返回规定格式"
    }
}
