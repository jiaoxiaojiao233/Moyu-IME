package dev.moyu.keyboard

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import java.util.regex.Pattern

interface EditorTarget {
    fun commit(text: String)
    fun erase()
    fun move(dir: Int)
    fun enter()
}
internal val grapheme = Pattern.compile("\\X")
internal fun previous(text: String): Int {
    val matcher = grapheme.matcher(text)
    var start = 0
    while (matcher.find()) start = matcher.start()
    return start
}

class LocalEditorTarget(private val render:(String,Int)->Unit): EditorTarget {
    var text = ""
        private set
    var cursor = 0
        private set
    fun clear() { text = ""; cursor = 0; render(text,cursor) }
    override fun commit(text: String) {
        this.text = this.text.replaceRange(cursor,cursor,text)
        cursor += text.length
        render(this.text,cursor)
    }
    override fun erase() {
        if(cursor==0) return
        val start = previous(text.substring(0,cursor))
        text=text.removeRange(start,cursor)
        cursor=start
        render(text,cursor)
    }
    override fun move(dir:Int) {
        if(dir<0) cursor=previous(text.substring(0,cursor))
        else grapheme.matcher(text.substring(cursor)).let { if(it.find()) cursor+=it.end() }
        render(text,cursor)
    }
    override fun enter() = commit("\n")
}

class HostEditorTarget(private val ic:InputConnection, private val action:Int,
                       private val privateField:Boolean, private val valid:()->Boolean): EditorTarget {
    fun setWord(text:String) { if(valid()) ic.setComposingText(text,1) }
    fun endWord() { if(valid()) ic.finishComposingText() }
    private fun key(k:Int) {
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,k))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP,k))
    }
    override fun commit(text:String) { if(valid()) ic.commitText(text,1) }
    override fun erase() {
        if(!valid()) return
        if(privateField) { key(KeyEvent.KEYCODE_DEL); return }
        if(!ic.getSelectedText(0).isNullOrEmpty()) { commit(""); return }
        val before=ic.getTextBeforeCursor(64,0)?.toString().orEmpty()
        if(before.isEmpty() || !ic.deleteSurroundingText(before.length-previous(before),0)) key(KeyEvent.KEYCODE_DEL)
    }
    override fun move(dir:Int) {
        if(valid()) key(if(dir<0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
    }
    override fun enter() {
        if(valid() && (action<=1 || !ic.performEditorAction(action))) commit("\n")
    }
}

class EditorSession {
    private var generation=0L
    var target:EditorTarget?=null
        private set
    fun switch(to: EditorTarget?) { generation++; target=to }
    fun token()=generation
    fun deliver(token:Long, action:(EditorTarget)->Unit) {
        if(generation==token) target?.let(action)
    }
}
