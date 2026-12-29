package dev.moyu.app.ime

import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.moyu.core.AnswerState
import dev.moyu.app.MoyuApp
import dev.moyu.app.R
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.*

class AnswerInsertService : InputMethodService() {
    private class Confirmation(
        val answer:AnswerState,val connection:InputConnection,val fromCapture:Boolean
    ){
        var parts=listOf<String>()
        var page=0
        var characters=0
    }

    private val assistant get()=(application as MoyuApp).assistant
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var answerUpdates: Job? = null
    private var allowedEditor = false
    private var selection = EditorSelection.UNKNOWN
    private var caret = -1
    private var confirmation: Confirmation? = null
    private var previewJob:Job?=null
    private var writing:Job?=null
    private var receipt:CompletableDeferred<Int>?=null
    private var feedback=""
    private lateinit var pages:LinearLayout
    private lateinit var previous:Button
    private lateinit var nextPage:Button
    private lateinit var onlyPage:CheckBox
    private lateinit var status: TextView
    private lateinit var excerpt: TextView
    private lateinit var scroll: ScrollView
    private lateinit var review: ImageButton
    private lateinit var reviewCapture: ImageButton
    private lateinit var insert: ImageButton
    private lateinit var keys: BasicKeys
    private lateinit var pinyinReadout:TextView
    private lateinit var candidates:LinearLayout
    private lateinit var candidateStrip:HorizontalScrollView
    private var pinyinEnabled=false
    private var pinyin:PinyinSession?=null
    private var pinyinFailed=false
    private var renderedWords:List<String> = emptyList()

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        clearConfirmation()
        if(::keys.isInitialized)keys.stopDelete()
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val ink = if (dark) 0xffeef6f5.toInt() else 0xff182e30.toInt()
        val muted = if (dark) 0xffb0c6c6.toInt() else 0xff536d70.toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, 0)
            setBackgroundColor(if (dark) 0xff213032.toInt() else 0xfff6faf9.toInt())
        }
        status = TextView(this).apply {
            setTextColor(muted)
            textSize = 13f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        layout.addView(status)
        excerpt = TextView(this).apply {
            setTextColor(ink)
            textSize = 15f
            setTextIsSelectable(false)
            isSaveEnabled = false
            setPadding(0, dp(4), 0, dp(4))
        }
        scroll = ScrollView(this).apply {
            addView(excerpt)
            visibility = View.GONE
        }
        layout.addView(scroll, -1, dp(if (resources.configuration.screenHeightDp < 460) 52 else 88))
        pages=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;visibility=View.GONE }
        fun pageButton(label:String,delta:Int)=Button(this).apply {
            text=label
            textSize=13f
            setTextColor(ink)
            setOnClickListener {
                val selected=confirmation ?: return@setOnClickListener
                val index=selected.page+delta
                if(index in selected.parts.indices){
                    selected.page=index
                    showPage(selected)
                }
            }
            pages.addView(this,LinearLayout.LayoutParams(0,dp(44),1f))
        }
        previous=pageButton("上一段",-1)
        nextPage=pageButton("下一段",1)
        onlyPage=CheckBox(this).apply {
            text="仅插本段"
            textSize=13f
            setTextColor(ink)
            isSaveEnabled=false
            setOnCheckedChangeListener { _,_->refresh() }
        }
        pages.addView(onlyPage,-2,dp(44))
        layout.addView(pages,-1,-2)
        val row=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        fun addAction(icon:Int,label:String,action:()->Unit):ImageButton=ImageButton(this).apply {
            contentDescription=label
            tooltipText=label
            setImageResource(icon)
            imageTintList=ColorStateList.valueOf(ink)
            background=RippleDrawable(ColorStateList.valueOf(0x3080aa9f),GradientDrawable().apply {
                setColor(if(dark)0xff344b4c.toInt() else 0xffdfeeea.toInt())
                cornerRadius=dp(8).toFloat()
            },null)
            scaleType=ImageView.ScaleType.CENTER
            setOnClickListener { action() }
            row.addView(this,LinearLayout.LayoutParams(0,dp(46),1f).apply {
                setMargins(dp(2),dp(2),dp(2),dp(2))
            })
        }
        review=addAction(R.drawable.ime_answer,"预览当前回答"){previewAnswer(false)}
        reviewCapture=addAction(R.drawable.ime_capture,"预览截图解析"){previewAnswer(true)}
        insert=addAction(R.drawable.ime_insert,"确认插入",::insertAnswer)
        addAction(R.drawable.ime_switch,"切回上一键盘") {
            stopPinyin()
            clearConfirmation()
            if (!switchToPreviousInputMethod()) {
                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            }
        }
        layout.addView(row)
        pinyinReadout=TextView(this).apply {
            textSize=13f
            setTextColor(muted)
            setSingleLine()
            ellipsize=TextUtils.TruncateAt.START
            setPadding(dp(4),0,dp(4),0)
            isSaveEnabled=false
        }
        layout.addView(pinyinReadout,-1,-2)
        candidates=LinearLayout(this)
        renderedWords=emptyList()
        candidateStrip=HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled=false
            addView(candidates,-2,-2)
        }
        layout.addView(candidateStrip,-1,-2)
        keys=BasicKeys(this,dark,
            send={ value->useEditor{connection->
                pinyin?.key(value) ?: connection.commitText(value,1)
            }},
            delete={repeating->useEditor{
                pinyin?.delete(repeating) ?: sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }},
            enter={useEditor{
                pinyin?.queueEnter() ?: sendEnter(it)
            }},
            toggleLanguage=::togglePinyin)
        layout.addView(keys,-1,-2)
        fitNavigationArea(layout)
        val updateNavigationArea=Runnable { if(layout.isAttachedToWindow)fitNavigationArea(layout) }
        layout.setOnApplyWindowInsetsListener { view,insets ->
            view.removeCallbacks(updateNavigationArea)
            view.post(updateNavigationArea)
            insets
        }
        layout.addOnLayoutChangeListener { view,_,_,_,_,_,_,_,_ ->
            view.removeCallbacks(updateNavigationArea)
            view.post(updateNavigationArea)
        }
        configureKeyboard(currentInputEditorInfo)
        refresh()
        return layout
    }

    private fun fitNavigationArea(view:View){
        val manager=window?.window?.windowManager ?: getSystemService(WindowManager::class.java)
        val metrics=manager.maximumWindowMetrics
        val types=WindowInsets.Type.navigationBars() or WindowInsets.Type.tappableElement()
        val displayNavigation=metrics.windowInsets.getInsetsIgnoringVisibility(types)
        val imeNavigation=view.rootWindowInsets?.getInsetsIgnoringVisibility(types)
        val bounds=metrics.bounds
        val position=IntArray(2)
        val laidOut=view.isAttachedToWindow && view.isLaidOut
        if(laidOut)view.getLocationOnScreen(position)
        // The IME navigation controls can occupy more space than the host navigation bar.
        // Subtract any space the system has already left outside the keyboard.
        val leftGap=if(laidOut)(position[0]-bounds.left).coerceAtLeast(0) else 0
        val rightGap=if(laidOut)(bounds.right-position[0]-view.width).coerceAtLeast(0) else 0
        val bottomGap=if(laidOut)(bounds.bottom-position[1]-view.height).coerceAtLeast(0) else 0
        val left=dp(12)+(maxOf(displayNavigation.left,imeNavigation?.left?:0)-leftGap).coerceAtLeast(0)
        val right=dp(12)+(maxOf(displayNavigation.right,imeNavigation?.right?:0)-rightGap).coerceAtLeast(0)
        val bottom=dp(6)+(maxOf(displayNavigation.bottom,imeNavigation?.bottom?:0)-bottomGap).coerceAtLeast(0)
        if(view.paddingLeft!=left || view.paddingRight!=right || view.paddingBottom!=bottom){
            view.setPadding(left,view.paddingTop,right,bottom)
        }
    }

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        if(::keys.isInitialized)keys.stopDelete()
        super.onStartInput(info, restarting)
        stopPinyin()
        allowedEditor = info?.let { isOrdinaryTextField(it.inputType) } ?: false
        selection = EditorSelection.from(info?.initialSelStart ?: -1, info?.initialSelEnd ?: -1)
        caret=if(selection==EditorSelection.CARET) info?.initialSelStart ?: -1 else -1
        clearConfirmation()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        configureKeyboard(info)
        if(pinyinEnabled && allowedEditor)startPinyin()
        answerUpdates?.cancel()
        answerUpdates = scope.launch {
            combine(assistant.state,assistant.lastCaptureAnswer){_,_->Unit}.collect { refresh() }
        }
        refresh()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int,
        newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val next = EditorSelection.from(newSelStart, newSelEnd)
        val position=if(next==EditorSelection.CARET)newSelStart else -1
        val changed=next!=selection
        if(!changed && position==caret)return
        caret=position
        selection = next
        receipt?.complete(position)
        // Dragging a selection must not resize the IME or disturb the host's handles.
        if (changed && confirmation != null) refresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if(::keys.isInitialized)keys.stopDelete()
        answerUpdates?.cancel()
        answerUpdates = null
        stopPinyin()
        clearConfirmation()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        allowedEditor = false
        selection = EditorSelection.UNKNOWN
        caret = -1
        if(::keys.isInitialized)keys.stopDelete()
        stopPinyin()
        clearConfirmation()
        super.onFinishInput()
    }

    override fun onDestroy() {
        if(::keys.isInitialized)keys.stopDelete()
        stopPinyin()
        clearConfirmation()
        scope.cancel()
        super.onDestroy()
    }

    private fun configureKeyboard(info:EditorInfo?){
        if(!::keys.isInitialized)return
        keys.configure(info?.inputType?:InputType.TYPE_NULL,allowedEditor)
        keys.setPinyin(pinyinEnabled && allowedEditor)
        renderPinyin()
    }

    private fun togglePinyin(){
        if(!allowedEditor)return
        clearConfirmation()
        pinyinEnabled=!pinyinEnabled
        pinyinFailed=false
        if(pinyinEnabled)startPinyin() else stopPinyin()
        keys.setPinyin(pinyinEnabled)
        renderPinyin()
    }

    private fun startPinyin(){
        val connection=currentInputConnection?:return
        if(pinyin!=null)return
        fun activeEditor()=allowedEditor && isInputViewShown && currentInputConnection===connection
        pinyin=PinyinSession(applicationContext,scope,
            changed=::renderPinyin,
            commit={if(activeEditor())connection.commitText(it,1)},
            backspace={if(activeEditor())sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)},
            onEditorEnter={if(activeEditor())sendEnter(connection)},
            unavailable={
                pinyin=null
                pinyinFailed=true
                pinyinEnabled=false
                keys.setPinyin(false)
                renderPinyin()
            })
        renderPinyin()
    }

    private fun stopPinyin(){
        val old=pinyin
        pinyin=null
        old?.close()
        renderPinyin()
    }

    private fun renderPinyin(){
        if(!::candidateStrip.isInitialized)return
        val session=pinyin
        pinyinReadout.text=when {
            session==null && pinyinFailed -> "拼音暂不可用，已切换到英文"
            session==null -> ""
            session.loading -> "正在加载离线拼音"
            else -> session.composition.display
        }
        pinyinReadout.visibility=if(pinyinReadout.text.isEmpty())View.GONE else View.VISIBLE
        val words=session?.composition?.words.orEmpty()
        if(words!=renderedWords){
            renderedWords=words
            candidates.removeAllViews()
            words.forEachIndexed {index,word->
                candidates.addView(Button(this).apply {
                    text=word
                    textSize=15f
                    minWidth=dp(44)
                    setPadding(dp(8),0,dp(8),0)
                    setOnClickListener {
                        if(pinyin===session && session?.loading==false)session.pick(index,word)
                    }
                },-2,dp(42))
            }
            candidateStrip.scrollTo(0,0)
        }
        candidateStrip.visibility=if(words.isEmpty())View.GONE else View.VISIBLE
        refresh()
    }

    private fun sendEnter(connection:InputConnection){
        if(!isInputViewShown || connection!==currentInputConnection)return
        val info=currentInputEditorInfo ?: return
        val action=info.imeOptions and EditorInfo.IME_MASK_ACTION
        val newline=info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION!=0 ||
            action==EditorInfo.IME_ACTION_NONE ||
            (action==EditorInfo.IME_ACTION_UNSPECIFIED && info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE!=0)
        val accepted=tryEditorAction {
            if(newline)connection.commitText("\n",1) else connection.performEditorAction(action)
        }
        if(!accepted && connection===currentInputConnection)report("输入框未响应回车，请重新点按输入框")
    }

    private fun useEditor(action:(InputConnection)->Unit){
        if(!isInputViewShown)return
        val connection=currentInputConnection?:return
        if(confirmation!=null || feedback.isNotEmpty())clearConfirmation()
        action(connection)
    }

    private fun answerFor(fromCapture:Boolean)=
        if(fromCapture)assistant.lastCaptureAnswer.value else assistant.state.value

    private fun previewAnswer(fromCapture:Boolean) {
        if(writing!=null)return
        clearConfirmation()
        val answer=answerFor(fromCapture)
        val connection=currentInputConnection
        if(!isInputViewShown || !allowedEditor || connection==null || pinyin?.composing==true ||
            answer==null || !hasAnswer(answer))return
        val selected=Confirmation(answer,connection,fromCapture)
        confirmation=selected
        onlyPage.isChecked=false
        refresh()
        previewJob=scope.launch {
            val (parts,characters)=withContext(Dispatchers.Default){
                answerParts(answer.text) to answer.text.codePointCount(0,answer.text.length)
            }
            if(confirmation!==selected)return@launch
            selected.parts=parts
            selected.characters=characters
            showPage(selected)
        }
    }

    private fun showPage(selected:Confirmation){
        excerpt.text=selected.parts[selected.page]
        scroll.visibility=View.VISIBLE
        scroll.scrollTo(0,0)
        pages.visibility=if(selected.parts.size>1)View.VISIBLE else View.GONE
        previous.isEnabled=selected.page>0
        nextPage.isEnabled=selected.page<selected.parts.lastIndex
        refresh()
    }

    private fun validTarget(selected:Confirmation)=
        confirmation===selected && isInputViewShown && allowedEditor &&
        selection==EditorSelection.CARET && pinyin?.composing!=true &&
        selected.connection===currentInputConnection && selected.answer===answerFor(selected.fromCapture)

    private fun insertAnswer() {
        val selected = confirmation ?: return
        if(writing!=null || selected.parts.isEmpty())return
        if(!validTarget(selected)){
            clearConfirmation()
            return
        }
        val parts=if(onlyPage.isChecked)listOf(selected.parts[selected.page]) else selected.parts
        scroll.visibility=View.GONE
        pages.visibility=View.GONE
        writing=scope.launch(start=CoroutineStart.LAZY){
            refresh()
            val message=writeParts(selected,parts)
            writing=null
            clearConfirmation()
            report(message)
        }
        writing?.start()
    }

    private suspend fun writeParts(selected:Confirmation,parts:List<String>):String {
        var expected=caret
        for((index,part) in parts.withIndex()){
            if(!validTarget(selected) || expected!=caret)return "输入位置已变化，已停止插入"
            if(parts.size>1)showStatus("正在插入第 ${index+1}/${parts.size} 段")
            val ack=CompletableDeferred<Int>()
            receipt=ack
            expected+=part.length
            if(!tryEditorAction {selected.connection.commitText(part,1)})
                return "输入框未接受本段，已停止，请核对内容"
            // commitText only confirms dispatch. Wait for the host's caret, without reading text.
            val actual=withTimeoutOrNull(1500L){ack.await()}
                ?: return "未收到光标反馈，已停止，请核对内容"
            receipt=null
            if(actual!=expected)return "光标位置不符，已停止，请检查字数限制或插入位置"
            if(index<parts.lastIndex)yield()
        }
        return "已提交，请检查输入框"
    }

    private fun hasAnswer(answer:AnswerState?) =
        answer!=null && answer.complete && !answer.busy && answer.text.isNotBlank()

    private fun clearConfirmation() {
        feedback=""
        previewJob?.cancel()
        previewJob=null
        writing?.cancel()
        writing=null
        receipt=null
        confirmation = null
        if (::excerpt.isInitialized) {
            excerpt.text = ""
            scroll.visibility = View.GONE
            pages.visibility = View.GONE
            refresh()
        }
    }

    private fun refresh() {
        if (!::insert.isInitialized) return
        val selected=confirmation
        if(selected!=null && selected.answer!==answerFor(selected.fromCapture)){
            val interrupted=writing!=null
            clearConfirmation()
            if(interrupted)report("回答已更新或失效，已停止插入，请核对内容")
            return
        }
        val canReview=allowedEditor && pinyin?.composing!=true && writing==null
        review.isEnabled=canReview && hasAnswer(answerFor(false))
        reviewCapture.isEnabled=canReview && hasAnswer(answerFor(true))
        insert.isEnabled=canReview && selection==EditorSelection.CARET && selected!=null && selected.parts.isNotEmpty()
        for(action in listOf(review,reviewCapture,insert))action.alpha=if(action.isEnabled)1f else .45f
        if(writing!=null)return
        showStatus(when {
            !allowedEditor -> "此输入框不支持文字回填"
            selected==null -> feedback
            selected.parts.isEmpty() -> "正在准备预览…"
            selection==EditorSelection.RANGE -> "已选中文字，点按插入位置后可回填"
            selection==EditorSelection.UNKNOWN -> "无法确认光标位置，请点按输入框"
            else -> {
                val source=if(selected.fromCapture) "截图解析" else "当前回答"
                val count=selected.parts.size
                if(count==1)"确认后插入完整$source（${selected.characters} 字符）"
                else {
                    val target=if(onlyPage.isChecked)"仅插本段" else "插入全文 ${selected.characters} 字符"
                    "$source · ${selected.page+1}/$count 段 · $target"
                }
            }
        })
    }

    private fun report(message:String){
        feedback=message
        showStatus(message)
    }

    private fun showStatus(message:String){
        if(status.text!=message)status.text=message
        status.visibility=if(message.isEmpty())View.GONE else View.VISIBLE
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    private fun isOrdinaryTextField(type: Int): Boolean {
        if (type and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        return when (type and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> false
            else -> true
        }
    }
}
