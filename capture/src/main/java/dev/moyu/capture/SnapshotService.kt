package dev.moyu.capture

import android.content.Context
import android.os.Binder
import android.os.ParcelFileDescriptor
import java.util.concurrent.*
import kotlin.system.exitProcess

/** Only the client UID can request one normal, unprivileged-display PNG. */
class SnapshotService(context:Context):ISnapshot.Stub() {
    private val client=context.packageManager.getApplicationInfo(context.packageName,0).uid
    private val timer=Executors.newSingleThreadScheduledExecutor()
    private var active:Process?=null
    private fun authorize(){
        check(android.os.Process.myUid()==2000 && Binder.getCallingUid()==client && client>=10000)
    }
    @Synchronized override fun take():ParcelFileDescriptor {
        authorize()
        check(active==null)
        val process=ProcessBuilder("/system/bin/screencap","-p")
            .redirectError(ProcessBuilder.Redirect.to(java.io.File("/dev/null"))).start()
        active=process
        val (reader,writer)=ParcelFileDescriptor.createReliablePipe()
        val deadline=timer.schedule({
            process.destroyForcibly()
            runCatching { writer.closeWithError("timeout") }
        },12,TimeUnit.SECONDS)
        Thread({
            try {
                val sink=ParcelFileDescriptor.AutoCloseOutputStream(writer)
                process.inputStream.use { input->
                    val buffer=ByteArray(65536)
                    var total=0
                    while(true){
                        val len=input.read(buffer)
                        if(len<0)break
                        total+=len;check(total<=32*1024*1024)
                        sink.write(buffer,0,len)
                    }
                    check(total>8 && process.waitFor()==0)
                }
                sink.close()
            }catch(_:Exception){runCatching {writer.closeWithError("capture failed")}}
            finally {
                deadline.cancel(false)
                process.destroyForcibly()
                synchronized(this){active=null}
            }
        },"moyu-frame").start()
        return reader
    }
    @Synchronized override fun cancel(){authorize();active?.destroyForcibly()}
    @Synchronized override fun destroy(){active?.destroyForcibly();timer.shutdownNow();exitProcess(0)}
}
