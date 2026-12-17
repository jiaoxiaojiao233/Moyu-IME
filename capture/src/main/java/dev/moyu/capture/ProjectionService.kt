package dev.moyu.capture

import android.app.*
import android.content.*
import android.graphics.*
import android.hardware.display.*
import android.media.ImageReader
import android.media.projection.*
import android.os.*
import android.view.WindowManager
import kotlinx.coroutines.*

/** Runs entirely in :capture. Each consent constructs exactly one display. */
class ProjectionService:Service(),CaptureBackend {
    private val handler=Handler(Looper.getMainLooper())
    private val idle=Runnable {close()}
    private var projection:MediaProjection?=null
    private var display:VirtualDisplay?=null
    private var reader:ImageReader?=null
    private var frame:CompletableDeferred<Bitmap>?=null
    private var w=0
    private var h=0
    private var sampling=false
    private val callback=object:MediaProjection.Callback(){
        override fun onStop(){close()}
        override fun onCapturedContentResize(width:Int,height:Int){
            if(width<=0 || height<=0 || w==width && h==height)return
            if(width.toLong()*height>16000000){close();return}
            w=width;h=height
            runCatching {
                detach()
                display?.resize(w,h,resources.configuration.densityDpi)
                if(frame!=null && !sampling)attach()
            }.onFailure {close()}
        }
    }
    override fun onBind(intent:Intent?)=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="stop" || intent==null) {close();return START_NOT_STICKY}
        try {
            val data=intent.getParcelableExtra("authorization",Intent::class.java)?:error("授权失效")
            val channel="projection"
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel,"屏幕截图",NotificationManager.IMPORTANCE_LOW))
            val stop=PendingIntent.getService(this,6,Intent(this,javaClass).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
            startForeground(23,Notification.Builder(this,channel).setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("墨蛟 · 屏幕投影").setContentText("点击结束授权").setContentIntent(stop).setOngoing(true).build(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            val p=getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK,data)?:error("投影不可用")
            projection=p
            p.registerCallback(callback,handler)
            val bounds=getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            w=bounds.width();h=bounds.height()
            display=p.createVirtualDisplay("Moyu",w,h,resources.configuration.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,null,null,handler)?:error("无法创建显示")
            current=this
            waiting?.complete(this)
            handler.postDelayed(idle,60000)
        } catch(_:Exception) {
            waiting?.completeExceptionally(IllegalStateException("无法启动系统投影"))
            close()
        }
        return START_NOT_STICKY
    }
    override suspend fun capture():Bitmap {
        check(current===this && frame==null)
        handler.removeCallbacks(idle)
        delay(350)
        val result=CompletableDeferred<Bitmap>()
        frame=result
        try {
            attach()
            return withTimeout(5000){result.await()}
        } finally {
            result.cancel();frame=null;detach()
            if(current===this)handler.postDelayed(idle,60000)
        }
    }
    private fun attach(){
        val pending=frame?:return
        check(w.toLong()*h in 1..16000000L)
        val source=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2)
        reader=source
        source.setOnImageAvailableListener({ r->
            if(reader!==r || sampling || !pending.isActive)return@setOnImageAvailableListener
            try {
                val image=r.acquireLatestImage()?:return@setOnImageAvailableListener
                sampling=true
                image.use {
                    val plane=it.planes[0]
                    val width=it.width;val height=it.height
                    check(plane.pixelStride==4 && plane.rowStride>=width*4)
                    val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                    val input=plane.buffer
                    if(plane.rowStride==width*4) bitmap.copyPixelsFromBuffer(input)
                    else {
                        val packed=java.nio.ByteBuffer.allocateDirect(width*height*4)
                        repeat(height){ row->
                            val start=row*plane.rowStride
                            input.limit(start+width*4);input.position(start)
                            packed.put(input)
                        }
                        packed.flip();bitmap.copyPixelsFromBuffer(packed)
                    }
                    handler.post { if(!pending.complete(bitmap)) bitmap.recycle() }
                }
            }catch(_:Exception){pending.completeExceptionally(IllegalStateException("读取屏幕失败"))}
            finally {sampling=false}
        },handler)
        display?.surface=source.surface
    }
    private fun detach(){
        runCatching {display?.surface=null}
        reader?.close();reader=null
    }
    private fun dispose(){
        handler.removeCallbacks(idle)
        frame?.completeExceptionally(IllegalStateException("投影已结束"))
        frame=null;detach()
        display?.release();display=null
        val p=projection;projection=null
        runCatching {p?.unregisterCallback(callback);p?.stop()}
        if(current===this)current=null
    }
    override fun close(){dispose();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
    override fun onDestroy(){dispose();super.onDestroy()}
    companion object {
        internal var current:ProjectionService?=null
        internal var waiting:CompletableDeferred<ProjectionService>?=null
    }
}
