package dev.moyu.app.ime

import java.text.BreakIterator
import java.util.Locale

/** Off the UI thread. Android selection offsets and commit sizes use UTF-16 units. */
internal fun answerParts(text:String):List<String> {
    val limit=480
    if(text.length<=limit)return listOf(text)
    val boundaries=BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
    return buildList {
        var start=0
        while(start<text.length){
            val end=if(text.length-start<=limit)text.length else {
                val boundary=boundaries.preceding(start+limit+1)
                // A pathological cluster can itself exceed the limit. Never split a surrogate pair.
                if(boundary>start)boundary else {
                    val cut=start+limit
                    if(text[cut].isLowSurrogate())cut-1 else cut
                }
            }
            add(text.substring(start,end))
            start=end
        }
    }
}

/** An editor may return false, or disappear during an action. Never issue a second action. */
internal inline fun tryEditorAction(action:()->Boolean):Boolean =
    try { action() } catch(_:RuntimeException){ false }
