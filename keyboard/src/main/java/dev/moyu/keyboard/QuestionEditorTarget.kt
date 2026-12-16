package dev.moyu.keyboard

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged

/** A real editor in an IME-attached focusable window, never the host connection. */
class QuestionEditText(context:Context):EditText(context) {
    internal var changing=0
    var onUserEdit:(()->Unit)?=null
    var onPasteCommand:(()->Unit)?=null
    init {
        inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        privateImeOptions=AssistantPanel.EDITOR_OPTION
        showSoftInputOnFocus=false
        isSaveEnabled=false
        filters=arrayOf(android.text.InputFilter.LengthFilter(32000))
        importantForAutofill=IMPORTANT_FOR_AUTOFILL_NO
        doAfterTextChanged {if(changing==0)onUserEdit?.invoke()}
    }
    override fun onSelectionChanged(start:Int,end:Int) {
        super.onSelectionChanged(start,end)
        if(changing==0)onUserEdit?.invoke()
    }
    override fun onTextContextMenuItem(id:Int):Boolean {
        if(changing==0 && id in listOf(android.R.id.paste,android.R.id.pasteAsPlainText) && onPasteCommand!=null) {
            onPasteCommand?.invoke();return true
        }
        return super.onTextContextMenuItem(id)
    }
}

class QuestionEditorTarget:EditorTarget {
    private var editor:QuestionEditText?=null
    val text:String get()=editor?.text?.toString().orEmpty()
    fun bind(view:QuestionEditText) {editor=view}
    fun detach() {editor?.onUserEdit=null;editor?.onPasteCommand=null;clear();editor=null}
    private fun change(block:(QuestionEditText)->Unit) {
        val e=editor?:return
        e.changing++
        try {block(e)}finally {e.changing--}
    }
    fun clear()=change {it.text.clear()}
    override fun commit(text:String)=change {e->
        val start=minOf(e.selectionStart,e.selectionEnd).coerceAtLeast(0)
        val end=maxOf(e.selectionStart,e.selectionEnd).coerceAtLeast(start)
        e.text.replace(start,end,text);e.setSelection((start+text.length).coerceAtMost(e.length()))
    }
    override fun erase()=change {e->
        val start=minOf(e.selectionStart,e.selectionEnd).coerceAtLeast(0)
        val end=maxOf(e.selectionStart,e.selectionEnd).coerceAtLeast(start)
        val from=if(start==end)previous(e.text.substring(0,start)) else start
        e.text.delete(from,end);e.setSelection(from)
    }
    override fun move(dir:Int)=change {e->
        val start=minOf(e.selectionStart,e.selectionEnd).coerceAtLeast(0)
        val end=maxOf(e.selectionStart,e.selectionEnd).coerceAtLeast(start)
        val cursor=when {
            start!=end -> if(dir<0)start else end
            dir<0 -> previous(e.text.substring(0,start))
            else -> grapheme.matcher(e.text.substring(end)).let {if(it.find())end+it.end() else end}
        }
        e.setSelection(cursor)
    }
    override fun enter()=commit("\n")
    override fun edit(command:String)=change {e->
        when(command) {
            "home" -> e.setSelection(if(e.selectionStart<=0)0 else e.text.lastIndexOf('\n',e.selectionStart-1)+1)
            "end" -> e.setSelection(e.text.indexOf('\n',e.selectionEnd.coerceAtLeast(0)).let {if(it<0)e.length() else it})
            "selectAll" -> e.selectAll()
            "copy" -> e.onTextContextMenuItem(android.R.id.copy)
            "cut" -> e.onTextContextMenuItem(android.R.id.cut)
            "paste" -> e.onTextContextMenuItem(android.R.id.paste)
            "delete" -> erase()
        }
    }
}
