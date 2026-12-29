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
    private var attached=false
    private var hidden=false
    private var panel=false
    private var keyboardHeight=0
    private var answer:ReadOnlyAnswer?=null
    private var pendingAnswer=false
    private fun closeAnswer(){
        answer?.close()
        answer=null
        visibility()
    }
    private fun showAnswer(){
        if(panel || hidden){pendingAnswer=true;return}
        pendingAnswer=false
        if(answer!=null){closeAnswer();return}
        runCatching {
            answer=ReadOnlyAnswer(this,manager,onClose={closeAnswer()},onEdit={
                closeAnswer()
                assistant.open()
            })
            visibility()
        }.onFailure {
            android.util.Log.e("MoyuOverlay","Unable to attach read-only window",it)
            closeAnswer()
            Toast.makeText(this,"无法打开只读回答，请检查悬浮窗权限",Toast.LENGTH_SHORT).show()
        }
    }
    private fun visibility(){
        ball.visibility=if(panel || hidden || answer!=null) View.INVISIBLE else View.VISIBLE
    }
    private fun px(n:Int)=(resources.displayMetrics.density*n).toInt()
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(!::ball.isInitialized){stopSelf();return START_NOT_STICKY}
        when(intent?.action){
            "stop"->stopSelf()
            "answer"->showAnswer()
        }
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
            background=GradientDrawable().apply {cornerRadius=px(44).toFloat()}
            elevation=px(4).toFloat();isSingleLine=true;setPadding(px(6),0,px(6),0)
        }
        touch()
        ball.visibility=View.INVISIBLE
        ball.setOnApplyWindowInsetsListener { _,insets ->
            val height=insets.getInsets(WindowInsets.Type.ime()).bottom
            if(height!=keyboardHeight){keyboardHeight=height;update()}
            insets
        }
        ball.requestApplyInsets()
        scope.launch { (application as AppServices).panelVisible.collect { panel=it;if(panel)closeAnswer() else if(pendingAnswer)showAnswer();visibility() } }
        scope.launch { prefs.data.collect {
            val color=OverlayColor.from(it[OverlayColor.KEY])
            ball.setTextColor(color.foreground)
            (ball.background as GradientDrawable).apply {
                setColor(color.fill)
                setStroke(px(1),color.outline)
            }
            ratio=it["ratio"]?.toFloatOrNull()?.coerceIn(0f,1f)?:.36f
            right=prefs.flag("right",true)
            params.alpha=prefs.int("opacity",90).coerceIn(25,100)/100f
            update()
            answer?.resize()
            answer?.render(assistant.state.value)
        } }
        scope.launch { assistant.state.collect {
            reset?.cancel()
            hidden=it.busy && it.badge=="截图"
            if(hidden)closeAnswer()
            visibility()
            displayResult=!it.busy && it.badge!="AI"
            update()
            if(!hidden && pendingAnswer)showAnswer()
            answer?.render(it)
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
        val label=if(s.busy || displayResult) s.badge else ""
        ball.text=label
        ball.contentDescription=if(label.isEmpty())"墨蛟悬浮球" else "墨蛟悬浮球 · "+label
        val size=px(prefs.int("size",48).coerceIn(36,72))
        params.width=(ball.paint.measureText(label).toInt()+px(18)).coerceIn(size,maxOf(size,px(224)))
        params.height=size
        val (w,h)=bounds()
        params.x=if(right) w else 0
        params.y=(h*ratio).toInt()
        place()
    }
    private fun place(){
        // Every attached surface is protected, including idle and in-progress states.
        runCatching {
            if(attached && hidden){
                manager.removeViewImmediate(ball)
                attached=false
            }
            if(!hidden){
                if(attached) manager.updateViewLayout(ball,params)
                else {
                    manager.addView(ball,params)
                    attached=true
                    active.value=true
                    ball.requestApplyInsets()
                }
            }
        }.onFailure {stopSelf()}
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
            "最近回答","只读回答"->assistant.open("result")
            "复制"->assistant.copy()
            "关闭"->stopSelf()
        }
    }
    private fun touch(){
        var downX=0f;var downY=0f;var x=0;var y=0;var drag=false
        val slop=ViewConfiguration.get(this).scaledTouchSlop
        val gesture=GestureDetector(this,object:GestureDetector.SimpleOnGestureListener(){
            override fun onDown(e:MotionEvent)=true
            override fun onSingleTapConfirmed(e:MotionEvent):Boolean {dispatch("tap","只读回答");return true}
            override fun onDoubleTap(e:MotionEvent):Boolean {dispatch("double","剪贴板");return true}
            override fun onLongPress(e:MotionEvent){if(!drag)dispatch("long","截图")}
        })
        ball.setOnClickListener {dispatch("tap","只读回答")}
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
    override fun onConfigurationChanged(newConfig:Configuration){
        super.onConfigurationChanged(newConfig)
        update()
        answer?.resize()
        answer?.render(assistant.state.value)
    }
    override fun onDestroy(){
        if(::ball.isInitialized)closeAnswer()
        active.value=false
        scope.cancel()
        if(attached)runCatching {manager.removeViewImmediate(ball)}
        super.onDestroy()
    }
    companion object {
        private val active=MutableStateFlow(false)
        val runningState=active.asStateFlow()
        val running get()=active.value
    }
}
