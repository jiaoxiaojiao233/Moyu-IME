package dev.moyu.keyboard

import android.inputmethodservice.InputMethodService
import android.view.*
import android.view.inputmethod.*
import android.os.SystemClock
import android.graphics.Color
import android.content.res.Configuration
import android.widget.*
import dev.moyu.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.atomic.AtomicLong

class MoyuIme:InputMethodService() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val session=EditorSession()
    private var host:HostEditorTarget?=null
    private var field=Field.parse(1,0)
    private var hostId=0L
    private var insertedFor=0L
    private var localMode=false
    private var ready=false
    private var engineId=0L
    private var english=""
    private var composition=Composition()
    private var layer=Layer.CN
    private var language=Layer.CN
    private var lastShift=0L
    private val local=LocalEditorTarget { text,pos ->
        question?.text=if(text.isEmpty()) "" else text.take(pos)+"│"+text.drop(pos)
    }
    private lateinit var board:KeyboardView
    private lateinit var root:LinearLayout
    private lateinit var toolbar:LinearLayout
    private lateinit var bar:HorizontalScrollView
    private var panel:AssistantPanel?=null
    private var ownEditor=false
    private var question:TextView?=null
    private var hostToken=0L
    private val events=Channel<Pair<Long,String>>(128)
    private val dp get()=resources.displayMetrics.density
    private fun px(i:Int)=(i*dp).toInt()
    private val ink get()=if(board.dark) Color.WHITE else 0xff153d3a.toInt()

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            ready=PinyinEngine.start(applicationContext)
            paintState()
        }
        scope.launch {
            for((stamp,event) in events) {
                if(stamp!=session.token()) continue
                try { handle(stamp,event) }
                catch(e:CancellationException){throw e}
                catch(_:Exception){ if(stamp==session.token()) { reset();layer=Layer.EN;paintState() } }
                catch(_:LinkageError){ready=false;reset();paintState()}
            }
        }
        scope.launch { assistant.config.data.collect {
            panel?.refreshPreferences()
            paintState()
        } }
        scope.launch { assistant.state.collect { s ->
            panel?.render(s, canInsert(s))
        } }
    }
    override fun onEvaluateFullscreenMode()=false
    private fun line()=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
    private fun label(size:Float)=TextView(this).apply {
        textSize=size;setTextColor(ink);setPadding(px(10),px(4),px(10),px(4))
        isSaveEnabled=false
    }
    private fun LinearLayout.control(title:String,fn:()->Unit):TextView {
        val t=label(15f).apply {
            gravity=Gravity.CENTER; text=title;minWidth=px(40)
            setOnClickListener { fn() }
        }
        addView(t,-2,px(40))
        return t
    }
    private fun enqueue(event:String) {
        if(!events.trySend(session.token() to event).isSuccess)
            Toast.makeText(this,"输入繁忙，请稍后重试",Toast.LENGTH_SHORT).show()
    }
    override fun onCreateInputView():View {
        board=KeyboardView(this,::enqueue)
        root=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            // The IME decor consumes navigation insets before dispatch to our input view.
            setPadding(0,0,0,px(48))
            setOnApplyWindowInsetsListener { _, insets -> syncNavigationSpace();insets }
            post { syncNavigationSpace() }
        }
        panel=null
        question=null
        toolbar=line()
        bar=HorizontalScrollView(this).apply { addView(toolbar);isHorizontalScrollBarEnabled=false }
        root.addView(bar,-1,px(42))
        root.addView(board)
        paintState()
        return root
    }
    // AI widgets and their text exist only while this input view is in local mode.
    private fun showPanel() {
        val fieldView=TextView(this).apply { isFocusable=false }
        question=fieldView
        val view=AssistantPanel(this,assistant,fieldView,
            onSend={ enqueue(if(it) "follow" else "ask") },
            onRetry={
                val sameHost=hostToken==hostId && insertedFor>0 && assistant.state.value.request==insertedFor
                val id=assistant.retry()
                insertedFor=if(sameHost) id else 0
            },
            onClear={assistant.clear();local.clear();reset();paintState()},
            onClose={enqueue("mode")},
            onInsert={
                val s=assistant.state.value
                if(canInsert(s)) {
                    host?.commit(s.text);insertedFor=0;toggle()
                } else Toast.makeText(this,"当前输入框没有可插入的完整回答",Toast.LENGTH_SHORT).show()
            })
        panel=view
        root.addView(view,0,LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(px(6),px(6),px(6),0)
        })
    }
    private fun discardPanel() {
        panel?.let { root.removeView(it) }
        panel=null
        question=null
    }
    private fun syncNavigationSpace(){
        if(!::root.isInitialized)return
        val bars=WindowInsets.Type.navigationBars()
        val actual=root.rootWindowInsets?.getInsetsIgnoringVisibility(bars)?.bottom?:0
        val metrics=getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
        val bottom=maxOf(actual,metrics.getInsetsIgnoringVisibility(bars).bottom,px(32))
        if(root.paddingBottom!=bottom)root.setPadding(0,0,0,bottom)
    }
    private fun landscape()=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
    override fun onStartInput(attribute:EditorInfo?,restarting:Boolean) {
        super.onStartInput(attribute,restarting)
        discardPanel()
        window.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        hostId++
        val id=hostId
        ownEditor=attribute?.packageName==packageName && attribute.privateImeOptions==AssistantPanel.EDITOR_OPTION
        field=Field.parse(attribute?.inputType?:1,attribute?.imeOptions?:0)
        host=currentInputConnection?.let { ic->HostEditorTarget(ic,field.action,field.sensitive) {
            hostId==id && ic===currentInputConnection
        } }
        localMode=false;local.clear();reset()
        language=if(field.password || field.layer==Layer.EN) Layer.EN else Layer.CN
        layer=field.layer
        paintState()
    }
    override fun onFinishInputView(finishingInput:Boolean) {
        discardPanel()
        window.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        reset();local.clear();localMode=false;session.switch(null)
        super.onFinishInputView(finishingInput)
    }
    override fun onStartInputView(info:EditorInfo?,restarting:Boolean) {
        super.onStartInputView(info,restarting)
        syncNavigationSpace()
        reset();paintState()
    }
    override fun onFinishInput() {
        discardPanel()
        hostId++;host=null;localMode=false;local.clear();reset()
        super.onFinishInput()
    }
    override fun onDestroy() { scope.cancel();events.close();super.onDestroy() }
    private fun reset() {
        session.switch(if(localMode) local else host)
        engineId=counter.incrementAndGet()
        composition=Composition();english=""
        if(::board.isInitialized) {board.abort();board.caps=false;board.shifted=false}
        while(events.tryReceive().isSuccess) Unit
    }
    private fun canInsert(s: AnswerState) = localMode && host != null && s.complete &&
        insertedFor>0 && s.request==insertedFor && hostToken==hostId

    private fun toggle() {
        if(field.sensitive) return
        if(!localMode) host?.endWord()
        localMode=!localMode
        if(localMode) window.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if(localMode) {
            hostToken=hostId;insertedFor=0
        }else discardPanel()
        local.clear()
        layer=if(localMode) Layer.CN else field.layer
        language=if(layer==Layer.EN) Layer.EN else Layer.CN
        reset();paintState()
    }
    private fun paintState() {
        if(!::toolbar.isInitialized) return
        val cfg=assistant.config
        board.dark=when(cfg["theme"]){
            "深色"->true;"浅色"->false
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
        }
        val nav=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.window?.insetsController?.let { c->
            if((c.systemBarsAppearance and nav!=0)==board.dark)
                c.setSystemBarsAppearance(if(board.dark)0 else nav,nav)
        }
        board.vibrate=cfg.flag("vibrate",true)
        val h=if((localMode || ownEditor) && (landscape() || resources.configuration.screenHeightDp<480)) 115 else cfg.int("height",224).coerceIn(160,300)
        if(board.heightDp!=h){board.heightDp=h;board.requestLayout()}
        root.setBackgroundColor(if(board.dark) 0xff171f24.toInt() else 0xffe5ebed.toInt())
        if(localMode && panel==null) showPanel()
        board.layer=layer;board.enter=if(localMode) "换行" else field.label
        board.extra=if(localMode) "" else field.extra
        board.invalidate()
        toolbar.removeAllViews()
        if(!field.sensitive && !localMode) toolbar.control("AI") {enqueue("mode")}
        val state=composition
        if(state.raw.isNotEmpty()) {
            toolbar.control(state.display) {enqueue("raw")}
            if(state.offset>0) toolbar.control("‹"){enqueue("prev")}
            state.words.take(8).forEachIndexed { i,w->toolbar.control(w){enqueue("pick:"+ (i+state.offset)+":"+w)} }
            if(state.words.size>8) toolbar.control("›"){enqueue("next")}
        } else {
            if(!ready && layer==Layer.CN) toolbar.control("拼音未就绪 · 英文可用"){enqueue("中/英")}
            toolbar.control("←"){enqueue("left")}
            toolbar.control("→"){enqueue("right")}
            if(!field.sensitive && !localMode) toolbar.control("剪贴提问"){
                assistant.askClipboard()
                if(assistant.state.value.busy) assistant.open("result")
            }
            toolbar.control("切换"){getSystemService(InputMethodManager::class.java).showInputMethodPicker()}
            toolbar.control("收起"){requestHideSelf(0)}
        }
        bar.scrollTo(0,0)
    }
    private suspend fun handle(stamp:Long,k:String) {
        val target=session.target?:return
        val engine=engineId
        suspend fun accept(s:Composition) {
            if(stamp!=session.token()) return
            composition=s
            if(s.output.isNotEmpty()) target.commit(s.output)
        }
        suspend fun finish(raw:Boolean=false) {
            val current=composition
            if(current.raw.isEmpty()) return
            if(english.isNotEmpty()){
                if(localMode) target.commit(english) else host?.endWord()
                english="";composition=Composition();return
            }
            val selected=if(!raw && current.words.isNotEmpty())
                PinyinEngine.run(engine,pick=current.offset to current.words.first()) else null
            if(stamp!=session.token()) return
            target.commit(selected?.output?.ifEmpty {selected.preview.ifBlank {current.raw}}?:current.raw)
            accept(PinyinEngine.run(engine,reset=true))
        }
        when {
            k=="mode" -> toggle()
            k=="⌫" -> when {
                english.isNotEmpty()-> englishUpdate(english.dropLast(1),stamp)
                composition.raw.isNotEmpty()-> accept(PinyinEngine.run(engine,"\b"))
                else -> target.erase()
            }
            k.startsWith("pick:")->{
                val (_,index,w)=k.split(":",limit=3)
                if(english.isNotEmpty()){
                    if(w in composition.words){target.commit(w);english="";composition=Composition()}
                }else if(ready) accept(PinyinEngine.run(engine,pick=index.toInt() to w))
            }
            k=="next" || k=="prev" -> accept(PinyinEngine.run(engine,offset=(composition.offset+if(k=="next")8 else -8).coerceAtLeast(0)))
            k=="raw"->finish(true)
            k=="⇧" -> {
                val now=SystemClock.elapsedRealtime()
                board.caps=!board.caps && now-lastShift<350
                board.shifted=board.caps || !board.shifted
                lastShift=now
            }
            layer==Layer.CN && ready && k.length==1 && (k[0] in 'a'..'z'||k=="'"&&composition.raw.isNotEmpty()) ->
                accept(PinyinEngine.run(engine,k))
            layer==Layer.EN && k.length==1 && k[0] in 'a'..'z' -> {
                val letter=if(board.shifted) k.uppercase() else k
                board.shifted=board.caps
                if(field.sensitive || field.extra!="" || english.length>=40){finish();target.commit(letter)}
                else englishUpdate(english+letter,stamp)
            }
            else -> {
                val composing=composition.raw.isNotEmpty()
                val cn=layer==Layer.CN
                finish(k=="⏎")
                if(stamp!=session.token()) return
                when(k) {
                    "ask","follow" -> if(localMode && local.text.isNotBlank() && !assistant.state.value.busy) {
                        insertedFor=assistant.submit(QuestionInput(local.text,follow=k=="follow"))
                        if(insertedFor>0) local.clear()
                    }
                    "123"->layer=Layer.NUMBER
                    "符"->layer=Layer.SYMBOL
                    "ABC"->layer=language
                    "中/英"->{ language=if(cn || field.password) Layer.EN else Layer.CN; layer=language }
                    "left","right"->target.move(if(k=="left")-1 else 1)
                    "空格"->if(!cn || !composing) target.commit(" ")
                    "⏎"->if(!cn || !composing) target.enter()
                    else->target.commit(k)
                }
            }
        }
        if(stamp==session.token()) paintState()
    }
    private suspend fun englishUpdate(s:String,stamp:Long) {
        if(!localMode && stamp==session.token()) host?.setWord(s)
        val words=if(s.isEmpty()) emptyList() else PinyinEngine.suggest(applicationContext,s.lowercase())
        if(stamp==session.token()){english=s;composition=Composition(s,s,words)}
    }
    companion object { private val counter=AtomicLong() }
}
