package dev.moyu.capture

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.ResultReceiver
import kotlinx.coroutines.*
import java.io.DataOutputStream

/** Bound to one explicit single-frame request. This service never displays a window. */
class DirectCaptureService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val requests=mutableMapOf<String,Job>()

    override fun onBind(intent:Intent):IBinder {
        val token=intent.action ?: return Binder()
        val receiver=intent.getParcelableExtra("receiver",ResultReceiver::class.java) ?: return Binder()
        val local=intent.getBooleanExtra("ocr",true)
        val edge=intent.getIntExtra("edge",2048).coerceIn(1024,4096)
        requests.values.forEach { it.cancel() }
        requests[token]=scope.launch {
            try {
                CaptureActivity.discardPendingCaptures()
                val backend=ShizukuBackend(applicationContext,allowPermissionPrompt=false) { status->
                    receiver.send(11,Bundle().apply {putString("status",status)})
                }
                val frame=try { backend.capture() } finally { backend.close() }
                val bytes=try {
                    val verdict=withContext(Dispatchers.Default){FrameTools.inspect(frame,true)}
                    receiver.send(12,Bundle().apply {
                        putString("summary",frame.width.toString()+"×"+frame.height+" · "+verdict.message)
                    })
                    check(verdict==FrameResult.CONTENT){verdict.message}
                    withContext(Dispatchers.Default){FrameTools.jpeg(frame,edge)}
                } finally {frame.recycle()}
                check(bytes.size<=16777216){"图片超出限制，请改用预览缩小选区"}
                val chunks=if(local){
                    receiver.send(11,Bundle().apply {putString("status","本地 OCR")})
                    val text=withContext(Dispatchers.Default){FrameTools.ocr(applicationContext,listOf(bytes))}
                    check(text.length<=60000){"识别文字过长，请改用预览缩小选区"}
                    listOf(text.toByteArray())
                }else listOf(bytes)
                ensureActive()
                sendFrames(receiver,local,chunks)
            }catch(e:CancellationException){throw e}
            catch(_:LinkageError){sendError(receiver,"本地组件无法加载，未发送")}
            catch(e:Exception){
                val message=e.message?.takeIf {e is IllegalStateException && it.length<80 && it.any {c->c.code>255}}
                sendError(receiver,message?:"截图不可用，请检查 Shizuku 服务和授权")
            }
        }
        return Binder()
    }

    private fun sendError(receiver:ResultReceiver,message:String){
        receiver.send(0,Bundle().apply {putString("error",message)})
    }

    override fun onUnbind(intent:Intent):Boolean {
        requests.remove(intent.action)?.cancel()
        return false
    }

    override fun onDestroy(){
        scope.cancel()
        super.onDestroy()
    }
}

internal suspend fun sendFrames(receiver:ResultReceiver?,local:Boolean,chunks:List<ByteArray>){
    val (read,write)=ParcelFileDescriptor.createReliablePipe()
    try {
        try {
            receiver?.send(if(local)1 else 2,Bundle().apply {putParcelable("pipe",read)})
        }finally{read.close()}
        withContext(Dispatchers.IO){
            DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(write).buffered()).use { out->
                out.writeInt(chunks.size)
                for(bytes in chunks){
                    out.writeInt(bytes.size)
                    out.write(bytes)
                }
            }
        }
    }finally{runCatching{write.close()}}
}
