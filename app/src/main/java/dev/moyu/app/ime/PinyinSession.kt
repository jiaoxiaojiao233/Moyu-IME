package dev.moyu.app.ime

import android.content.Context
import dev.moyu.keyboard.Composition
import dev.moyu.keyboard.PinyinEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/** Composition is local to the active editor. Only finalized text is sent to its input connection. */
internal class PinyinSession(
    context:Context,
    scope:CoroutineScope,
    private val changed:()->Unit,
    private val commit:(String)->Unit,
    private val backspace:()->Unit,
    private val onEditorEnter:()->Unit,
    private val unavailable:()->Unit
) {
    private sealed interface Edit {
        data class Key(val text:String):Edit
        data class Pick(val index:Int,val text:String):Edit
        data object Backspace:Edit
        data object Enter:Edit
    }

    private val edits=Channel<Edit>(64)
    private val id=nextId.incrementAndGet()
    private var worker:Job?=null
    private var pending=0
    var composition=Composition()
        private set
    var loading=true
        private set
    val composing get()=pending>0 || composition.raw.isNotEmpty()

    init {
        worker=scope.launch {
            try {
                check(withContext(NonCancellable){PinyinEngine.start(context)})
                ensureActive()
                loading=false
                changed()
                for(edit in edits){
                    if(edit is Edit.Backspace && composition.raw.isEmpty())backspace()
                    // Deliver the key once. Calling the queue entry point here loops on Main.
                    else if(edit is Edit.Enter && composition.raw.isEmpty())onEditorEnter.invoke()
                    else {
                        val updated=when(edit){
                            is Edit.Key -> when {
                                edit.text==" " && composition.raw.isNotEmpty() -> PinyinEngine.finish(id)
                                edit.text.length==1 && edit.text[0] in 'a'..'z' ->
                                    PinyinEngine.run(id,keys=edit.text)
                                else -> PinyinEngine.finish(id).let { Composition(output=it.output+edit.text) }
                            }
                            is Edit.Pick -> PinyinEngine.run(id,pick=edit.index to edit.text)
                            is Edit.Backspace -> PinyinEngine.run(id,keys="\b")
                            is Edit.Enter -> PinyinEngine.finish(id,raw=true)
                        }
                        composition=updated.copy(output="")
                        if(updated.output.isNotEmpty())commit(updated.output)
                    }
                    pending--
                    changed()
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){unavailable()}
            catch(_:LinkageError){unavailable()}
            finally { withContext(NonCancellable){runCatching{PinyinEngine.clear(id)}} }
        }
    }

    fun key(text:String)=queue(Edit.Key(text))
    fun pick(index:Int,text:String)=queue(Edit.Pick(index,text))
    fun delete(repeating:Boolean){
        // Don't build a backlog of automatic deletes while the dictionary is busy.
        if(repeating && (loading || pending>0))return
        queue(Edit.Backspace)
    }
    fun queueEnter()=queue(Edit.Enter)
    private fun queue(edit:Edit){
        pending++
        if(edits.trySend(edit).isSuccess)changed() else pending--
    }

    fun close(){
        edits.cancel()
        worker?.cancel()
    }

    private companion object{
        val nextId=AtomicLong()
    }
}
