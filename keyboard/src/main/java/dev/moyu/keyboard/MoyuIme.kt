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
    private val local=QuestionEditorTarget()
    private lateinit var inputHolder:FrameLayout
    private var questionWindow:QuestionWindow?=null
    private lateinit var board:KeyboardView
    private lateinit var root:LinearLayout
    private lateinit var toolbar:LinearLayout
    private lateinit var bar:HorizontalScrollView
    private var panel:AssistantPanel?=null
    private var ownEditor=false
    private var question:TextView?=null
    private var hostToken=0L
    private data class InputEvent(val binding:Long,val key:String,val version:Long)
    private var binding=0L
    private var version=0L
    private var lastBusy=0L
    private val events=Channel<InputEvent>(512)
    private lateinit var candidates:CandidateBar
    private lateinit var deck:FrameLayout
    private var expanded=false
    private var editing=false
    private var expandedPanel:ScrollView?=null
    private var editPanel:LinearLayout?=null
    private var expandedVersion=-1L
    private var idleSignature=""
    private var keyboardPrefs=KeyboardPreferences()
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
            for(event in events) {
                if(event.binding!=binding) continue
                if(event.key.startsWith("pick:") && event.version!=version) continue
                val stamp=session.token()
                try { handle(stamp,event.key) }
                catch(e:CancellationException){throw e}
                catch(_:Exception){ if(stamp==session.token()) { ready=false;reset();layer=Layer.EN;paintState();Toast.makeText(this@MoyuIme,"拼音暂不可用，已切换英文，可在工具栏重试",Toast.LENGTH_LONG).show() } }
                catch(_:LinkageError){ready=false;reset();layer=Layer.EN;paintState()}
            }
        }
        scope.launch { assistant.config.data.collect {
            keyboardPrefs=assistant.config.keyboard()
            panel?.refreshPreferences()
            syncNavigationSpace()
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
        val key=if(event.startsWith("candidate:")) {
            val index=event.substringAfter(':').toIntOrNull()?:return
            val word=composition.words.getOrNull(index)?:return
            "pick:${composition.offset+index}:$word"
        }else event
        if(!events.trySend(InputEvent(binding,key,version)).isSuccess && SystemClock.elapsedRealtime()-lastBusy>1500) {
            lastBusy=SystemClock.elapsedRealtime()
            Toast.makeText(this,"输入队列已满，本次按键未接收，请稍后重试",Toast.LENGTH_LONG).show()
        }
    }
    override fun onCreateInputView():View {
        questionWindow?.close();questionWindow=null
        if(localMode) {binding++;localMode=false;local.detach();reset()}
        idleSignature="";expandedPanel=null;editPanel=null;expandedVersion=-1L;expanded=false;editing=false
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
        // Both idle actions and composition occupy the same fixed-height slot.
        val top=FrameLayout(this)
        candidates=CandidateBar(this,::enqueue)
        top.addView(bar,FrameLayout.LayoutParams(-1,px(64)))
        top.addView(candidates,FrameLayout.LayoutParams(-1,px(64)))
        root.addView(top,-1,px(64))
        deck=FrameLayout(this)
        deck.addView(board,FrameLayout.LayoutParams(-1,-2))
        root.addView(deck)
        inputHolder=FrameLayout(this).apply {addView(root,FrameLayout.LayoutParams(-1,-2))}
        paintState()
        return inputHolder
    }
    // AI widgets and their text exist only while this input view is in local mode.
    private fun showPanel() {
        val fieldView=QuestionEditText(this)
        local.bind(fieldView)
        fieldView.onUserEdit={
            if(localMode) {binding++;reset();paintState()}
        }
        fieldView.onPasteCommand={enqueue("edit:paste")}
        question=fieldView
        val view=AssistantPanel(this,assistant,fieldView,
            onSend={ enqueue(if(it) "follow" else "ask") },
            onRetry={
                val sameHost=hostToken==hostId && insertedFor>0 && assistant.state.value.request==insertedFor
                val id=assistant.retry()
                insertedFor=if(sameHost) id else 0
            },
            onClear={binding++;assistant.clear();local.clear();reset();paintState()},
            onClose={enqueue("mode")},
            onPaste={enqueue("edit:paste")},
            onInsert={
                val s=assistant.state.value
                if(canInsert(s)) {
                    binding++;host?.commit(s.text);insertedFor=0;toggle()
                } else Toast.makeText(this,"当前输入框没有可插入的完整回答",Toast.LENGTH_SHORT).show()
            })
        panel=view
        root.addView(view,0,LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(px(6),px(6),px(6),0)
        })
    }
    private fun discardPanel() {
        questionWindow?.close();questionWindow=null
        local.detach()
        panel?.let { root.removeView(it) }
        panel=null
        question=null
    }
    private fun syncNavigationSpace(){
        if(!::root.isInitialized)return
        val bars=WindowInsets.Type.navigationBars()
        val actual=root.rootWindowInsets?.getInsetsIgnoringVisibility(bars)?.bottom?:0
        val metrics=getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
        val bottom=maxOf(actual,metrics.getInsetsIgnoringVisibility(bars).bottom,px(32))+px(keyboardPrefs.bottomInsetDp)
        if(root.paddingBottom!=bottom)root.setPadding(0,0,0,bottom)
    }
    private fun landscape()=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
    override fun onStartInput(attribute:EditorInfo?,restarting:Boolean) {
        super.onStartInput(attribute,restarting)
        binding++
        discardPanel()
        window.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        host?.endWord();hostId++
        val id=hostId
        ownEditor=attribute?.packageName==packageName && attribute.privateImeOptions==AssistantPanel.EDITOR_OPTION
        field=Field.parse(attribute?.inputType?:1,attribute?.imeOptions?:0)
        host=currentInputConnection?.let { ic->HostEditorTarget(ic,field.action,field.sensitive,attribute?.initialSelStart?:-1,attribute?.initialSelEnd?:-1) {
            hostId==id && ic===currentInputConnection
        } }
        localMode=false;local.clear();reset()
        val prefs=keyboardPrefs
        language=if(field.password || field.layer==Layer.EN)Layer.EN else if((if(prefs.rememberLanguage)prefs.lastLanguage else prefs.defaultLanguage)=="EN")Layer.EN else Layer.CN
        layer=if(field.layer==Layer.CN)language else field.layer
        paintState()
    }
    override fun onFinishInputView(finishingInput:Boolean) {
        if(::board.isInitialized)board.abort()
        discardPanel()
        window.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // Hiding the keyboard does not end the editor connection. Keep its composition and drain
        // already accepted events; a subsequent onStartInput invalidates them before a new target.
        if(finishingInput || localMode) {
            binding++;host?.endWord();localMode=false;reset();local.clear();session.switch(null)
        }
        super.onFinishInputView(finishingInput)
    }
    override fun onStartInputView(info:EditorInfo?,restarting:Boolean) {
        super.onStartInputView(info,restarting)
        syncNavigationSpace()
        if(session.target==null) {binding++;reset()}
        paintState()
    }
    override fun onFinishInput() {
        binding++
        discardPanel()
        hostId++;host=null;localMode=false;local.clear();reset()
        super.onFinishInput()
    }
    override fun onUpdateSelection(oldSelStart:Int,oldSelEnd:Int,newSelStart:Int,newSelEnd:Int,candidatesStart:Int,candidatesEnd:Int) {
        super.onUpdateSelection(oldSelStart,oldSelEnd,newSelStart,newSelEnd,candidatesStart,candidatesEnd)
        val own=host?.selectionChanged(newSelStart,newSelEnd)==true
        if(own)return
        if(localMode || composition.raw.isEmpty() || oldSelStart==newSelStart && oldSelEnd==newSelEnd)return
        val external=if(english.isNotEmpty()) candidatesStart<0 || newSelStart!=newSelEnd || newSelStart !in candidatesStart..candidatesEnd else true
        if(external) {host?.endWord();binding++;reset();paintState()}
    }
    override fun onDestroy() { questionWindow?.close();questionWindow=null;if(::board.isInitialized)board.abort();host?.endWord();scope.cancel();events.close();super.onDestroy() }
    private fun reset() {
        session.switch(if(localMode) local else host)
        engineId=counter.incrementAndGet()
        composition=Composition();english="";version++;expanded=false;editing=false
        lastShift=0L
        if(::board.isInitialized) {board.abort();board.caps=false;board.shifted=false}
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
        if(localMode) {
            val focusedWindow=QuestionWindow(inputHolder,root) {
                if(localMode) {binding++;toggle()}
            }
            questionWindow=focusedWindow
            try {focusedWindow.show(checkNotNull(question))}
            catch(_:RuntimeException) {
                binding++;localMode=false;discardPanel();reset();paintState()
                Toast.makeText(this,"问答窗口已关闭，请重新打开或从首页进入独立问答",Toast.LENGTH_LONG).show()
            }
        }
    }
    private fun renderDeck() {
        val height=board.measuredHeight.takeIf {it>0}?:px(board.heightDp)
        expandedPanel?.visibility=View.GONE
        editPanel?.visibility=View.GONE
        board.visibility=if(expanded || editing)View.GONE else View.VISIBLE
        if(expanded) {
            if(expandedPanel==null) {
                expandedPanel=ScrollView(this)
                deck.addView(expandedPanel,FrameLayout.LayoutParams(-1,height))
            }
            val p=expandedPanel!!;p.visibility=View.VISIBLE
            p.layoutParams.height=height
            if(expandedVersion!=version) {
                expandedVersion=version
                val column=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL}
                var row=line();column.addView(row)
                var used=0f
                val measure=android.graphics.Paint().apply {textSize=18*resources.displayMetrics.scaledDensity}
                val available=deck.width.takeIf {it>0}?:resources.displayMetrics.widthPixels
                composition.words.take(32).forEachIndexed {i,w->
                    val width=(measure.measureText(w)+px(28)).coerceAtLeast(px(52).toFloat()).coerceAtMost(available.toFloat())
                    if(used+width>available && used>0) {row=line();column.addView(row);used=0f}
                    val capturedVersion=version
                    val index=composition.offset+i
                    row.control(w){if(capturedVersion==version)enqueue("pick:$index:$w")}.apply {
                        textSize=18f
                        maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
                        layoutParams=LinearLayout.LayoutParams(width.toInt(),px(44))
                        if(i==0)setTextColor(0xff168c73.toInt())
                    }
                    used+=width
                }
                val actions=line()
                actions.control("上一页"){enqueue("prev")}
                if(composition.hasMore)actions.control("更多候选"){enqueue("next")}
                actions.control("收起"){enqueue("expand")};column.addView(actions)
                p.removeAllViews();p.addView(column);p.scrollTo(0,0)
            }
        }else if(editing) {
            if(editPanel==null) {
                editPanel=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL}
                for(items in listOf(listOf("←" to "left","→" to "right","行首" to "edit:home","行尾" to "edit:end"),
                    listOf("全选" to "edit:selectAll","复制" to "edit:copy","剪切" to "edit:cut"),
                    listOf("粘贴" to "edit:paste","删除" to "⌫","返回键盘" to "edit"))) {
                    val row=line()
                    items.forEach {(title,event)->row.control(title){enqueue(event)}.layoutParams=LinearLayout.LayoutParams(0,height/3,1f)}
                    editPanel!!.addView(row,LinearLayout.LayoutParams(-1,height/3))
                }
                deck.addView(editPanel,FrameLayout.LayoutParams(-1,height))
            }
            editPanel!!.visibility=View.VISIBLE
        }
        val desired=if(expanded || editing)height else -2
        if(deck.layoutParams.height!=desired) {deck.layoutParams.height=desired;deck.requestLayout()}
    }
    private fun paintState() {
        if(!::toolbar.isInitialized) return
        val cfg=keyboardPrefs
        board.dark=when(cfg.theme){
            "深色"->true;"浅色"->false
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
        }
        val nav=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.window?.insetsController?.let { c->
            if((c.systemBarsAppearance and nav!=0)==board.dark)
                c.setSystemBarsAppearance(if(board.dark)0 else nav,nav)
        }
        board.vibrate=cfg.vibrate;board.vibrationStrength=cfg.vibrationStrength
        board.fontSizeSp=cfg.fontSizeSp;board.gapDp=cfg.gapDp
        board.longPressMs=cfg.longPressMs;board.previewEnabled=cfg.preview && !field.sensitive
        board.sublabels=cfg.secondaryHints;board.numberRow=cfg.numberRow;board.spaceSwipe=cfg.spaceCursor
        val h=if((localMode || ownEditor) && (landscape() || resources.configuration.screenHeightDp<480)) 115 else if(landscape())cfg.landscapeHeightDp else cfg.heightDp
        if(board.heightDp!=h){board.heightDp=h;board.requestLayout()}
        root.setBackgroundColor(if(board.dark) 0xff171f24.toInt() else 0xffe5ebed.toInt())
        if(localMode && panel==null) showPanel()
        board.layer=layer;board.enter=if(localMode) "换行" else field.label
        board.extra=if(localMode) "" else field.extra
        board.invalidate()
        val state=composition
        candidates.visibility=if(state.raw.isNotEmpty())View.VISIBLE else View.GONE
        bar.visibility=if(state.raw.isEmpty())View.VISIBLE else View.GONE
        if(state.raw.isNotEmpty()) {
            candidates.render(state,board.dark,expanded)
        } else {
            expanded=false
            val signature="$localMode:${field.sensitive}:$ready:$layer:$editing:${board.dark}"
            if(signature!=idleSignature) {
            idleSignature=signature;toolbar.removeAllViews()
            if(!field.sensitive && !localMode) toolbar.control("AI") {enqueue("mode")}
            if(!ready && !field.sensitive) toolbar.control("拼音未就绪 · 英文可用"){enqueue("recover")}
            toolbar.control("←"){enqueue("left")}
            toolbar.control("→"){enqueue("right")}
            toolbar.control(if(editing)"键盘" else "编辑"){enqueue("edit")}
            if(!field.sensitive && !localMode) toolbar.control("剪贴提问"){
                assistant.askClipboard()
                if(assistant.state.value.busy) assistant.open("result")
            }
            toolbar.control("切换"){getSystemService(InputMethodManager::class.java).showInputMethodPicker()}
            toolbar.control("收起"){requestHideSelf(0)}
            }
        }
        renderDeck()
    }
    private suspend fun handle(stamp:Long,k:String) {
        val target=session.target?:return
        if(k!="⇧")lastShift=0L
        val engine=engineId
        suspend fun accept(s:Composition) {
            if(stamp!=session.token()) return
            composition=s
            version++
            if(s.output.isNotEmpty()) target.commit(s.output)
        }
        suspend fun finish(raw:Boolean=false) {
            val current=composition
            if(current.raw.isEmpty()) return
            if(english.isNotEmpty()){
                if(localMode) target.commit(english) else host?.endWord()
                english="";composition=Composition();return
            }
            accept(PinyinEngine.finish(engine,raw))
        }
        when {
            k=="recover" -> {ready=PinyinEngine.restart(applicationContext);if(stamp==session.token() && ready && !field.password && field.layer==Layer.CN){layer=Layer.CN;language=Layer.CN}}
            k=="mode" -> toggle()
            k=="expand" && composition.raw.isNotEmpty()-> {
                expanded=!expanded;editing=false;expandedVersion=-1L
                if(english.isEmpty() && ready)accept(PinyinEngine.run(engine,offset=composition.offset,limit=if(expanded)33 else 9))
            }
            k=="edit" -> {finish();editing=!editing;expanded=false;board.abort()}
            k.startsWith("edit:") -> {
                finish()
                if(stamp!=session.token())return
                val command=k.substringAfter(':')
                target.edit(command)
            }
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
            k=="next" || k=="prev" -> if(english.isEmpty())accept(PinyinEngine.run(engine,offset=(composition.offset+(if(k=="next")1 else -1)*(if(expanded)32 else 8)).coerceAtLeast(0),limit=if(expanded)33 else 9))
            k=="raw"->finish(true)
            (k=="left" || k=="right") && composition.raw.isNotEmpty() && english.isEmpty()->accept(PinyinEngine.run(engine,move=if(k=="left")-1 else 1))
            k=="空格" && composition.raw.isNotEmpty() && english.isEmpty() -> {
                if(composition.words.isNotEmpty())accept(PinyinEngine.run(engine,pick=composition.offset to composition.words.first())) else finish(true)
            }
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
                finish()
                if(stamp!=session.token()) return
                when(k) {
                    "ask","follow" -> if(localMode && local.text.isNotBlank() && !assistant.state.value.busy) {
                        insertedFor=assistant.submit(QuestionInput(local.text,follow=k=="follow"))
                        if(insertedFor>0) local.clear()
                    }
                    "123"->layer=Layer.NUMBER
                    "符"->layer=Layer.SYMBOL
                    "ABC"->layer=language
                    "中/英"->{ language=if(cn || field.password) Layer.EN else Layer.CN; layer=language
                        if(!localMode && !field.sensitive && keyboardPrefs.rememberLanguage)assistant.config.set("keyboard.lastLanguage",language.name)
                    }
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
        val words=if(s.isEmpty()) emptyList() else PinyinEngine.suggest(applicationContext,s.lowercase()).map {
            if(s.all(Char::isUpperCase) && (s.length>1 || board.caps))it.uppercase() else s+it.drop(s.length)
        }
        if(stamp==session.token()){english=s;composition=Composition(s,s,words,caret=s.length);version++}
    }
    companion object { private val counter=AtomicLong() }
}
