package dev.moyu.overlay

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.*
import android.widget.*
import dev.moyu.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class BubbleService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val manager by lazy {getSystemService(WindowManager::class.java)}
    private val prefs get()=assistant.config
    private val params=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT)
        .apply {gravity=Gravity.TOP or Gravity.LEFT}
    private lateinit var ball:TextView
    private var right=true
    private var ratio=.36f
    private var displayResult=false
    private var reset:Job?=null
    private var hidden=false
    private var panel=false
    private var keyboardHeight=0
    private fun visibility(){
        ball.visibility=if(hidden || panel) View.INVISIBLE else View.VISIBLE
    }
    private fun px(n:Int)=(resources.displayMetrics.density*n).toInt()
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="stop")stopSelf()
        return START_NOT_STICKY
    }
    override fun onCreate(){
        super.onCreate()
        if(!android.provider.Settings.canDrawOverlays(this)){stopSelf();return}
        val channel="bubble"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel,"悬浮问答",NotificationManager.IMPORTANCE_LOW))
        val exit=PendingIntent.getService(this,5,Intent(this,javaClass).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
        startForeground(21,Notification.Builder(this,channel).setContentTitle("墨蛟悬浮球已开启")
            .setContentText("点此关闭悬浮球").setContentIntent(exit)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setOngoing(true).build())
        ball=TextView(this).apply {
            gravity=Gravity.CENTER;setTextColor(Color.WHITE);textSize=16f
            background=GradientDrawable().apply {cornerRadius=px(44).toFloat();setColor(0xff116557.toInt());setStroke(px(1),0xffb1e2cc.toInt())}
            elevation=px(4).toFloat();isSingleLine=true;setPadding(px(6),0,px(6),0)
        }
        touch()
        try { manager.addView(ball,params) }catch(_:Exception){stopSelf();return}
        running=true
        ball.setOnApplyWindowInsetsListener { _,insets ->
            val height=insets.getInsets(WindowInsets.Type.ime()).bottom
            if(height!=keyboardHeight){keyboardHeight=height;update()}
            insets
        }
        ball.requestApplyInsets()
        scope.launch { (application as AppServices).panelVisible.collect { panel=it;visibility() } }
        scope.launch { prefs.data.collect {
            ratio=it["ratio"]?.toFloatOrNull()?.coerceIn(0f,1f)?:.36f
            right=prefs.flag("right",true)
            params.alpha=prefs.int("opacity",90).coerceIn(25,100)/100f
            update()
        } }
        scope.launch { assistant.state.collect {
            reset?.cancel()
            hidden=it.busy && it.badge=="截图"
            visibility()
            displayResult=!it.busy && it.badge!="AI"
            update()
            if(displayResult) reset=scope.launch {delay(9000);displayResult=false;update()}
        } }
    }
    private fun bounds():Pair<Int,Int> {
        val m=manager.currentWindowMetrics
        val b=m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val bottom=AssistantPolicy.bottomInset(b.bottom,keyboardHeight,
            px(prefs.int("dock",0).coerceIn(0,480)),prefs.flag("avoidIme",true))
        return (m.bounds.width()-b.left-b.right-params.width).coerceAtLeast(0) to
            (m.bounds.height()-b.top-bottom-params.height).coerceAtLeast(1)
    }
    private fun update(){
        if(!::ball.isInitialized)return
        val s=assistant.state.value
        val label=if(s.busy || displayResult) s.badge else "AI"
        ball.text=label
        val size=px(prefs.int("size",48).coerceIn(36,72))
        params.width=(ball.paint.measureText(label).toInt()+px(18)).coerceIn(size,maxOf(size,px(224)))
        params.height=size
        val (w,h)=bounds()
        params.x=if(right) w else 0
        params.y=(h*ratio).toInt()
        place()
    }
    private fun place(){
        runCatching {manager.updateViewLayout(ball,params)}.onFailure {stopSelf()}
    }
    private fun dispatch(gesture:String,default:String){
        if(hidden)return
        if(assistant.state.value.busy) {
            if(gesture=="long")assistant.cancel() else assistant.open("result")
            return
        }
        if(gesture=="tap" && displayResult){assistant.open("result");return}
        when(prefs[gesture,default]){
            "提问"->assistant.open()
            "剪贴板"->assistant.askClipboard(gesture=="double")
            "截图"->assistant.capture()
            "最近回答"->assistant.open("result")
            "复制"->assistant.copy()
            "关闭"->stopSelf()
        }
    }
    private fun touch(){
        var downX=0f;var downY=0f;var x=0;var y=0;var drag=false
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        val gesture=GestureDetector(this,object:GestureDetector.SimpleOnGestureListener(){
            override fun onDown(e:MotionEvent)=true
            override fun onSingleTapConfirmed(e:MotionEvent):Boolean {dispatch("tap","提问");return true}
            override fun onDoubleTap(e:MotionEvent):Boolean {dispatch("double","剪贴板");return true}
            override fun onLongPress(e:MotionEvent){if(!drag)dispatch("long","截图")}
        })
        ball.setOnClickListener {dispatch("tap","提问")}
        ball.setOnTouchListener { _,e->
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN->{ downX=e.rawX;downY=e.rawY;x=params.x;y=params.y;drag=false }
                MotionEvent.ACTION_MOVE->{
                    val dx=(e.rawX-downX).toInt();val dy=(e.rawY-downY).toInt()
                    if(drag || dx*dx+dy*dy>slop*slop) {
                        drag=true
                        val (w,h)=bounds()
                        params.x=(x+dx).coerceIn(0,w);params.y=(y+dy).coerceIn(0,h);place()
                    }
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->if(drag){
                    val (w,h)=bounds()
                    ratio=params.y.toFloat()/h;right=params.x>w/2
                    scope.launch { prefs.update(mapOf("ratio" to ratio.toString(),"right" to right.toString())) }
                    update()
                }
            }
            gesture.onTouchEvent(e)
            true
        }
    }
    override fun onConfigurationChanged(newConfig:Configuration){super.onConfigurationChanged(newConfig);update()}
    override fun onDestroy(){
        running=false
        scope.cancel()
        if(::ball.isInitialized)runCatching {manager.removeViewImmediate(ball)}
        super.onDestroy()
    }
    companion object { var running=false;private set }
}
