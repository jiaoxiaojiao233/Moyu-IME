package dev.moyu.core

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

data class QuestionInput(
    val text: String,
    val images: List<ByteArray> = emptyList(),
    val follow: Boolean = false,
    val clipDigest: String? = null
)
data class AnswerState(
    val text: String = "", val badge: String = "AI",
    val busy: Boolean = false, val complete: Boolean = false,
    val request: Long = 0, val reason: String = ""
)

interface Assistant {
    val state: StateFlow<AnswerState>
    val config: Settings
    fun submit(input: QuestionInput): Long
    fun retry(): Long
    fun cancel()
    fun clear()
    fun copy(): Boolean
    fun askClipboard(quick: Boolean = false)
    fun open(mode: String = "ask")
    fun capture()
    fun cycleModel(): String
    fun selected(): Profile?
    fun canRetry(): Boolean
}
interface AppServices {
    val assistant: Assistant
    val panelVisible: StateFlow<Boolean>
}
val Context.assistant: Assistant get() = (applicationContext as AppServices).assistant
