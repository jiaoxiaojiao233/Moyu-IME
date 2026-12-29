package dev.moyu.capture

import android.content.*
import android.graphics.*
import android.os.*
import android.content.pm.PackageManager
import kotlinx.coroutines.*
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

internal interface CaptureBackend {
    suspend fun capture():Bitmap
    fun close()
}

internal class ShizukuBackend(
    private val context:Context,
    private val allowPermissionPrompt:Boolean=true,
    private val status:(String)->Unit
):CaptureBackend {
    private val args=Shizuku.UserServiceArgs(ComponentName(context,SnapshotService::class.java))
        .daemon(false).processNameSuffix("frame").tag(context.packageName+".frame").version(1)
    private var connection:ServiceConnection?=null
    private var service:ISnapshot?=null
    private val available=CompletableDeferred<Unit>()
    private val received=Shizuku.OnBinderReceivedListener { available.complete(Unit) }
    private val death=Shizuku.OnBinderDeadListener { close() }
    private var bound:CompletableDeferred<ISnapshot>?=null
    private suspend fun authorize(){
        if(runCatching {context.packageManager.getPackageInfo("moe.shizuku.privileged.api",0)}.isFailure)
            error("未安装 Shizuku，请先通过官方渠道安装")
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(death)
        if(withTimeoutOrNull(2500){available.await()}==null || !Shizuku.pingBinder())
            error("Shizuku 未运行，请检查无线调试与配对")
        if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED) {
            check(allowPermissionPrompt) {"请在墨蛟的本地截图测试页完成 Shizuku 授权，未发送"}
            val granted=suspendCancellableCoroutine<Boolean> { c->
                lateinit var listener:Shizuku.OnRequestPermissionResultListener
                listener=Shizuku.OnRequestPermissionResultListener { code,result ->
                    if(code==72){
                        Shizuku.removeRequestPermissionResultListener(listener)
                        if(c.isActive)c.resume(result==PackageManager.PERMISSION_GRANTED)
                    }
                }
                Shizuku.addRequestPermissionResultListener(listener)
                c.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
                Shizuku.requestPermission(72)
            }
            check(granted) {"Shizuku 未授权"}
        }
        check(Shizuku.getUid()==2000) {"仅支持通过 ADB 启动的 Shizuku"}
    }
    private suspend fun connect():ISnapshot {
        repeat(2) {
            val waiting=CompletableDeferred<ISnapshot>()
            bound=waiting
            val callback=object:ServiceConnection {
                override fun onServiceConnected(n:ComponentName,b:IBinder) {waiting.complete(ISnapshot.Stub.asInterface(b))}
                override fun onServiceDisconnected(n:ComponentName) {waiting.completeExceptionally(IllegalStateException("截图服务已断开"))}
            }
            connection=callback
            Shizuku.bindUserService(args,callback)
            val result=withTimeoutOrNull(5500){waiting.await()}
            if(result!=null) return result
            runCatching {Shizuku.unbindUserService(args,callback,true)}
            connection=null
        }
        error("Shizuku 已授权，但截图服务绑定超时，请检查系统兼容性")
    }
    override suspend fun capture():Bitmap {
        status("正在检查 Shizuku")
        authorize()
        status("已授权，正在绑定截图服务")
        val remote=connect()
        service=remote
        status("正在获取单帧")
        delay(320)
        return withContext(Dispatchers.IO) {
            val bytes=ParcelFileDescriptor.AutoCloseInputStream(remote.take()).use { stream->
                val data=stream.readBytes()
                check(data.size in 9..33554432 && data.take(8)==listOf(-119,80,78,71,13,10,26,10).map {it.toByte()})
                data
            }
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            check(bounds.outWidth.toLong()*bounds.outHeight in 1..16000000L)
            BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:error("无法读取截图")
        }
    }
    override fun close(){
        Shizuku.removeBinderDeadListener(death)
        Shizuku.removeBinderReceivedListener(received)
        bound?.cancel()
        val s=service; service=null
        val c=connection;connection=null
        if(c!=null) Thread({
            runCatching {s?.cancel()}
            runCatching {Shizuku.unbindUserService(args,c,true)}
        },"unbind-frame").start()
    }
}
