package dev.moyu.app

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.*
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import dev.moyu.core.AnswerState
import dev.moyu.core.Assistant
import dev.moyu.overlay.OverlayColor
import kotlin.math.roundToInt

/** Both entry points use the same compact chrome and real editable question field. */
class AssistantPanel(
    context: Context,
    private val ai: Assistant,
    private val editor: EditText,
    onSend: (follow: Boolean) -> Unit,
    onRetry: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    onReturn: () -> Unit,
    onReplace: (() -> Unit)?,
    private val clipboardFree:Boolean=false,
    onCaptureReturn:(()->Unit)?=null
) : LinearLayout(context) {
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private val header = row()
    private val composer = row()
    private val model = action(header, "模型") {
        ai.cycleModel()
        updateModel()
    }
    private val captureRow = row()
    private val captureButton=onCaptureReturn?.let { action(captureRow,"回传上次截图解析",it) }
    private val results = row()
    private val copy = action(results, "复制") { ai.copy() }
    private val back = action(results,"复制并返回",onReturn)
    private val replace = onReplace?.let { action(results,"替换原文",it) }
    private val pasteButton: TextView
    private val retry = action(header, "重试", onRetry)
    private val stop = action(header, "停止", ai::cancel)
    private val clear = action(header, "清空", onClear)
    private val close = action(header, "关闭", onClose)
    private val answer = TextView(context).apply {
        isSaveEnabled = false
        setPadding(dp(6), dp(3), dp(6), dp(7))
        textSize = 15f
        setLineSpacing(dp(2).toFloat(), 1f)
        setTextIsSelectable(!clipboardFree)
    }
    private val response = row()
    private val shortWindow = resources.configuration.screenHeightDp < 480
    private val sideBySide = shortWindow && resources.configuration.screenWidthDp >= 600
    private val collapsed = dp(when { sideBySide -> 80; shortWindow -> 44; else -> 78 })
    private val expanded = dp((resources.configuration.screenHeightDp / 4).coerceIn(64, 196))
    private val scroll = object : ScrollView(context) {
        override fun onMeasure(w: Int, h: Int) {
            val cap = if (isExpanded) expanded else collapsed
            val limit = if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) cap
                else minOf(MeasureSpec.getSize(h), cap)
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
        }
    }
    private var isExpanded = false
    private val resize = action(response, "展开") {
        expand(!isExpanded)
    }
    private val follow: TextView
    private val ask: TextView
    private var theme: Pair<Boolean,OverlayColor>? = null
    private var latest = AnswerState()

    init {
        orientation = if (sideBySide) HORIZONTAL else VERTICAL
        isClickable = true
        isSaveEnabled = false
        setPadding(dp(8), 0, dp(8), dp(8))
        model.apply {
            layoutParams = LayoutParams(-2, dp(40))
            maxWidth=dp(112)
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.panel_model, 0, 0, 0)
            compoundDrawablePadding = dp(6)
        }
        val inputColumn = if (sideBySide) LinearLayout(context).also {
            it.orientation = VERTICAL
            addView(it, LayoutParams(0, -2, 1.1f))
        } else this
        fun actions(row:LinearLayout) = HorizontalScrollView(context).apply {
            isFillViewport=true
            addView(row)
        }
        inputColumn.addView(actions(header), -1, -2)
        scroll.addView(answer, -1, -2)
        response.addView(scroll, 0, LayoutParams(0, -2, 1f))
        if (sideBySide) {
            addView(response, LayoutParams(0, -2, 1f).apply { setMargins(dp(8), dp(4), 0, 0) })
        } else addView(response, -1, -2)
        resize.isVisible = false
        answer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            resize.isVisible = !sideBySide && answer.height > collapsed
        }
        editor.apply {
            isSaveEnabled = false
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
            if (hint.isNullOrBlank()) hint = "输入问题…"
            textSize = 16f
            minHeight = dp(42)
            maxLines = if (shortWindow) 1 else 2
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            background = null
            setPadding(dp(12), dp(6), dp(6), dp(6))
            doAfterTextChanged { updateClear() }
        }
        composer.addView(editor, LayoutParams(0, -2, 1f))
        pasteButton=action(composer,"粘贴") { editor.onTextContextMenuItem(android.R.id.paste) }
        pasteButton.isVisible=!clipboardFree
        follow = action(composer, "追问") { onSend(true) }
        ask = action(composer, "提问") { onSend(false) }.apply {
            layoutParams = LayoutParams(dp(60), dp(36)).apply { setMargins(dp(3), dp(4), dp(4), dp(4)) }
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        }
        inputColumn.addView(composer, -1, -2)
        inputColumn.addView(actions(results), -1, -2)
        if(captureButton!=null){
            captureButton.isEnabled=false
            inputColumn.addView(actions(captureRow),0,LayoutParams(-1,-2))
        }
        if(clipboardFree){
            inputColumn.addView(TextView(context).apply{
                text=if(onReplace!=null)"选文回传 · 替换所选文字，不使用剪贴板" else "宿主只读或不支持回传 · 可查看，无法替换"
                textSize=13f
                setPadding(dp(8),dp(4),dp(8),dp(4))
                setTextColor(0xff708078.toInt())
            },0,LayoutParams(-1,-2))
        }
        refreshPreferences()
        render(ai.state.value)
    }

    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun action(parent: LinearLayout, label: String, click: () -> Unit) =
        TextView(context).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            isSingleLine = true
            minWidth = dp(42)
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener { click() }
            parent.addView(this, -2, dp(40))
        }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun expand(value: Boolean) {
        isExpanded = value
        resize.text = if (value) "折叠" else "展开"
        scroll.requestLayout()
    }

    private fun updateModel() {
        val label = ai.selected()?.name
        model.text = label ?: "墨蛟 AI"
        model.contentDescription = "切换模型，" + (label ?: "未设置")
    }

    private fun updateClear() {
        clear.isVisible = !latest.busy && (latest.text.isNotEmpty() || editor.text.isNotEmpty())
    }

    fun refreshPreferences() {
        back.isVisible=!clipboardFree && ai.config.flag("returnAction",true)
        updateModel()
        val dark = when (ai.config["theme"]) {
            "深色" -> true
            "浅色" -> false
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val color = OverlayColor.from(ai.config[OverlayColor.KEY])
        val style = dark to color
        if (theme == style) return
        theme = style
        val ink = if (dark) 0xffeef6f5.toInt() else 0xff182e30.toInt()
        val muted = if (dark) 0xffb0c6c6.toInt() else 0xff536d70.toInt()
        val accent = color.accent(dark)
        background = rounded(color.surface(dark), 16)
        composer.background = rounded(if (dark) 0xff172225.toInt() else 0xffffffff.toInt(), 13)
            .apply { setStroke(dp(1), if (dark) 0xff405258.toInt() else 0xffd4e4e1.toInt()) }
        answer.setTextColor(ink)
        editor.setTextColor(ink)
        editor.setHintTextColor(muted)
        model.compoundDrawableTintList = ColorStateList.valueOf(accent)
        val ripple = ColorStateList.valueOf(if (dark) 0x30ffffff else 0x21086359)
        listOfNotNull(model, copy, back, replace, captureButton, pasteButton, retry, stop, clear, close, follow, resize).forEach {
            it.setTextColor(if (it == clear || it == close || it == retry) muted else accent)
            it.background = RippleDrawable(ripple, null, rounded(-1, 10))
        }
        stop.setTextColor(if (dark) 0xffffaba8.toInt() else 0xffb22d36.toInt())
        ask.background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), rounded(accent, 10), null)
        ask.setTextColor(if (dark) 0xff123c36.toInt() else -1)
    }

    fun enableCaptureReturn(enabled:Boolean){
        captureButton?.apply {
            isEnabled=enabled
            alpha=if(enabled) 1f else .5f
            text=if(enabled)"回传上次截图解析" else "暂无可回传的截图解析"
        }
    }

    fun render(state: AnswerState) {
        val changed = latest.request != state.request
        val followStream = latest.busy && !scroll.canScrollVertically(1)
        latest = state
        model.isEnabled = !state.busy
        copy.isVisible = state.complete && !clipboardFree
        results.isVisible = state.complete
        back.isVisible=!clipboardFree && ai.config.flag("returnAction",true)
        retry.isVisible = !state.busy && ai.canRetry()
        stop.isVisible = state.busy
        follow.isVisible = state.complete
        ask.isEnabled = !state.busy
        ask.alpha = if (state.busy) .5f else 1f
        updateClear()
        response.isVisible = state.text.isNotBlank()
        if (changed || !response.isVisible) {
            expand(response.isVisible && ai.config.flag("expandAnswers"))
            if (!response.isVisible) resize.isVisible = false
            scroll.scrollTo(0, 0)
        }
        if (answer.text.toString() != state.text) {
            answer.text = state.text
            if (followStream && state.busy && !changed) scroll.post {
                if (latest.busy && latest.request == state.request) scroll.scrollTo(0, answer.height)
            }
        }
    }
}
