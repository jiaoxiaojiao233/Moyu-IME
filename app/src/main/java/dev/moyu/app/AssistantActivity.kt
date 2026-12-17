package dev.moyu.app

import android.app.Activity
import android.os.Bundle
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import dev.moyu.core.QuestionInput
import android.content.Intent
import androidx.core.view.WindowInsetsAnimationCompat
import kotlinx.coroutines.*

class SelectionActivity : AssistantActivity()

open class AssistantActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val selection get() = this is SelectionActivity
    private val services get() = application as MoyuApp
    private val ai by lazy { if(selection) services.selectionSession() else services.assistant }
    private val mode get() = if(selection) "selection" else intent.getStringExtra("mode")
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private lateinit var input: EditText
    private var opened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(savedInstanceState!=null && !selection) opened=true
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val selected = if(selection) runCatching {
            require(intent.action==Intent.ACTION_PROCESS_TEXT && intent.type=="text/plain")
            intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
                ?.takeIf { it.isNotBlank() && it.length<=32000 }
        }.getOrNull() ?: run { finish();return } else null
        val editable=selection && callingActivity!=null &&
            !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY,true)
        val outer = FrameLayout(this).apply {
            setBackgroundColor(0x18081719)
            setOnClickListener { finish() }
            // A result opened from the bubble must not force the keyboard to appear.
            isFocusableInTouchMode = true
            requestFocus()
        }
        input = EditText(this).apply {
            if (mode == "paste" || mode=="quick") hint = "请手动粘贴并确认"
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions=imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters=arrayOf(android.text.InputFilter.LengthFilter(32000))
            if(selected!=null){setText(selected);setSelection(length())}
        }
        val panel = AssistantPanel(this, ai, input,
            onSend = { follow ->
                val text = input.text.toString()
                if (text.isNotBlank() && ai.submit(QuestionInput(text, follow = follow)) > 0)
                    input.text.clear()
            },
            onRetry = { ai.retry() },
            onClear = { ai.clear(); input.text.clear() },
            onClose = { finish() },
            onReturn = { if(ai.copy()) finish() },
            onReplace = if(!editable) null else ({
                val state=ai.state.value
                if(state.complete && state.text.isNotBlank() && state.text.length<=64000) {
                    setResult(RESULT_OK,Intent().putExtra(Intent.EXTRA_PROCESS_TEXT,state.text))
                    finish()
                } else notice("结果过长或未完成，请手动复制")
            })
        ).apply { elevation = dp(4).toFloat() }
        // Keep controls reachable even in a very small split-screen window.
        val viewport=android.widget.ScrollView(this).apply { addView(panel,-1,-2) }
        outer.addView(viewport, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(outer) { view, insets ->
            val edges = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(dp(6) + edges.left, edges.top, dp(6) + edges.right, edges.bottom + dp(6))
            insets
        }
        ViewCompat.setWindowInsetsAnimationCallback(outer,object:WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE){
            override fun onProgress(insets:WindowInsetsCompat,runningAnimations:MutableList<WindowInsetsAnimationCompat>):WindowInsetsCompat {
                val bottom=insets.getInsets(WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.systemBars()).bottom
                viewport.translationY=(outer.paddingBottom-dp(6)-bottom).toFloat()
                return insets
            }
            override fun onEnd(animation:WindowInsetsAnimationCompat){viewport.translationY=0f}
        })
        setContentView(outer)
        scope.launch { ai.config.awaitReady(); ai.config.data.collect { panel.refreshPreferences() } }
        scope.launch { ai.state.collect { panel.render(it) } }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || opened || mode == "result" || !::input.isInitialized) return
        opened = true

        if (mode == "paste" || mode=="quick") ai.focusedClip()?.let {
            input.setText(it)
            input.setSelection(input.length())
            if(mode=="quick" && ai.config.flag("quickClip") && hasWindowFocus() &&
                ai.submit(QuestionInput(it,clipDigest=digest(it)))>0) {
                input.text.clear()
                return
            }
        }
        input.requestFocus()
        WindowCompat.getInsetsController(window, input).show(WindowInsetsCompat.Type.ime())
    }

    override fun onStart(){super.onStart();services.panelChanged(1)}
    override fun onStop(){services.panelChanged(-1);super.onStop()}
    override fun onDestroy() {
        if(selection && ::input.isInitialized)ai.dispose()
        scope.cancel()
        super.onDestroy()
    }
}
