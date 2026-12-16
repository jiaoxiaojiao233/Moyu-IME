package dev.moyu.keyboard

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import java.util.regex.Pattern

interface EditorTarget {
    fun commit(text: String)
    fun erase()
    fun move(dir: Int)
    fun enter()
    /** Only explicit user commands may request editor/clipboard context operations. */
    fun edit(command:String) {}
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
    private var selectAll=false
    fun selectedText()=if(selectAll)text else ""
    fun clear() { text = ""; cursor = 0; selectAll=false; render(text,cursor) }
    override fun commit(text: String) {
        if(selectAll) { this.text="";cursor=0;selectAll=false }
        this.text = this.text.replaceRange(cursor,cursor,text)
        cursor += text.length
        render(this.text,cursor)
    }
    override fun erase() {
        if(selectAll) { clear();return }
        if(cursor==0) return
        val start = previous(text.substring(0,cursor))
        text=text.removeRange(start,cursor)
        cursor=start
        render(text,cursor)
    }
    override fun move(dir:Int) {
        selectAll=false
        if(dir<0) cursor=previous(text.substring(0,cursor))
        else grapheme.matcher(text.substring(cursor)).let { if(it.find()) cursor+=it.end() }
        render(text,cursor)
    }
    override fun enter() = commit("\n")
    override fun edit(command:String) {
        when(command) {
            "home" -> { selectAll=false;cursor=if(cursor==0) 0 else text.lastIndexOf('\n',cursor-1)+1 }
            "end" -> { selectAll=false;cursor=text.indexOf('\n',cursor).let {if(it<0)text.length else it} }
            "selectAll" -> { selectAll=true;cursor=text.length }
            "delete" -> { erase();return }
        }
        render(text,cursor)
    }
}

class HostEditorTarget(private val ic:InputConnection, private val action:Int,
                       private val privateField:Boolean,
                       initialStart:Int=-1,initialEnd:Int=-1,private val valid:()->Boolean): EditorTarget {
    private var selectionStart=initialStart
    private var selectionEnd=initialEnd
    private var composingStart=-1
    private var composingEnd=-1
    private val expectedSelections=java.util.ArrayDeque<Pair<Int,Int>>()
    private fun expect(start:Int,end:Int=start) {
        selectionStart=start;selectionEnd=end
        if(start<0 || end<0)return
        if(expectedSelections.size>=64)expectedSelections.removeFirst()
        expectedSelections.addLast(start to end)
    }
    /** Android can coalesce callbacks or deliver a prior commit after the next pinyin has started.
     * Matching an expected callback must not move our newer predicted editing anchor backwards. */
    fun selectionChanged(start:Int,end:Int):Boolean {
        val match=expectedSelections.indexOfLast {it.first==start && it.second==end}
        if(match>=0) {
            repeat(match+1) {expectedSelections.removeFirst()}
            return true
        }
        expectedSelections.clear()
        selectionStart=start;selectionEnd=end
        composingStart=-1;composingEnd=-1
        return false
    }
    private fun replacementStart()=if(composingStart>=0)composingStart else minOf(selectionStart,selectionEnd)
    fun setWord(text:String) {
        if(!valid())return
        val start=replacementStart()
        if(ic.setComposingText(text,1) && start>=0) {
            composingStart=start;composingEnd=start+text.length
            expect(composingEnd)
        }
    }
    fun endWord() {
        if(valid())ic.finishComposingText()
        composingStart=-1;composingEnd=-1
    }
    private fun key(k:Int) {
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,k))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP,k))
    }
    override fun commit(text:String) {
        if(!valid())return
        val start=replacementStart()
        if(ic.commitText(text,1) && start>=0)expect(start+text.length)
        composingStart=-1;composingEnd=-1
    }
    override fun erase() {
        if(!valid()) return
        if(privateField) { key(KeyEvent.KEYCODE_DEL); return }
        if(!ic.getSelectedText(0).isNullOrEmpty()) { commit(""); return }
        val before=ic.getTextBeforeCursor(2048,0)?.toString().orEmpty()
        val start=previous(before)
        // A cluster can exceed our bounded window. Delegate rather than splitting a truncated cluster.
        if(before.isEmpty() || start==0 && before.length==2048) key(KeyEvent.KEYCODE_DEL)
        else if(ic.deleteSurroundingText(before.length-start,0)) {
            if(selectionStart>=0)expect((selectionStart-(before.length-start)).coerceAtLeast(0))
        }else key(KeyEvent.KEYCODE_DEL)
    }
    override fun move(dir:Int) {
        if(valid()) key(if(dir<0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
    }
    override fun enter() {
        if(valid() && (action<=1 || !ic.performEditorAction(action))) commit("\n")
    }
    override fun edit(command:String) {
        if(!valid()) return
        when(command) {
            "home" -> key(KeyEvent.KEYCODE_MOVE_HOME)
            "end" -> key(KeyEvent.KEYCODE_MOVE_END)
            "delete" -> erase()
            "selectAll" -> if(!privateField) ic.performContextMenuAction(android.R.id.selectAll)
            "copy" -> if(!privateField) ic.performContextMenuAction(android.R.id.copy)
            "cut" -> if(!privateField) ic.performContextMenuAction(android.R.id.cut)
            "paste" -> if(!privateField) ic.performContextMenuAction(android.R.id.paste)
        }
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
