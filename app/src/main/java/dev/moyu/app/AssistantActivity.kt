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
import dev.moyu.keyboard.AssistantPanel
import kotlinx.coroutines.*

class AssistantActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ai get() = (application as MoyuApp).assistant
    private val mode get() = intent.getStringExtra("mode")
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private lateinit var input: EditText
    private var opened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val outer = FrameLayout(this).apply {
            setBackgroundColor(0x18081719)
            setOnClickListener { finish() }
            // A result opened from the bubble must not force the keyboard to appear.
            isFocusableInTouchMode = true
            requestFocus()
        }
        input = EditText(this).apply {
            if (mode == "paste") hint = "请手动粘贴并确认"
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            privateImeOptions = AssistantPanel.EDITOR_OPTION
        }
        val panel = AssistantPanel(this, ai, input,
            onSend = { follow ->
                val text = input.text.toString()
                if (text.isNotBlank() && ai.submit(QuestionInput(text, follow = follow)) > 0)
                    input.text.clear()
            },
            onRetry = { ai.retry() },
            onClear = { ai.clear(); input.text.clear() },
            onClose = { finish() }
        ).apply { elevation = dp(4).toFloat() }
        outer.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(outer) { view, insets ->
            val edges = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(dp(6) + edges.left, edges.top, dp(6) + edges.right, edges.bottom + dp(6))
            insets
        }
        setContentView(outer)
        scope.launch { ai.config.data.collect { panel.refreshPreferences() } }
        scope.launch { ai.state.collect { panel.render(it) } }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || opened || mode == "result" || !::input.isInitialized) return
        opened = true
        if (mode == "paste") ai.focusedClip()?.let {
            input.setText(it)
            input.setSelection(input.length())
        }
        input.requestFocus()
        WindowCompat.getInsetsController(window, input).show(WindowInsetsCompat.Type.ime())
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
