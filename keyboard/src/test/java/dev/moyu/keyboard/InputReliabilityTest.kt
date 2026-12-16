package dev.moyu.keyboard

import org.junit.Assert.*
import org.junit.Test
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy

class InputReliabilityTest {
    @Test fun expectedSelectionCallbacksKeepNewerAnchorAndCoalesce() {
        val connection=Proxy.newProxyInstance(InputConnection::class.java.classLoader,arrayOf(InputConnection::class.java)) {_,method,_ ->
            if(method.returnType==Boolean::class.javaPrimitiveType) true else null
        } as InputConnection
        val host=HostEditorTarget(connection,0,false,0,0) {true}
        host.commit("你");host.commit("好")
        assertTrue(host.selectionChanged(1,1))
        host.commit("世")
        assertTrue(host.selectionChanged(3,3)) // Coalesces the intermediate cursor at 2.
        assertFalse(host.selectionChanged(0,0)) // Explicit host selection starts a new anchor.
        host.setWord("a");host.setWord("ab");host.commit("about")
        assertTrue(host.selectionChanged(5,5)) // Replaces the complete composing region.
        host.commit("!")
        assertTrue(host.selectionChanged(6,6))
    }
    @Test fun hostValiditySelectionUnicodeAndActions() {
        val calls=ArrayList<Pair<String,List<Any?>>>()
        var selected:CharSequence?="selection"
        val connection=Proxy.newProxyInstance(InputConnection::class.java.classLoader,arrayOf(InputConnection::class.java)) {_,method,args ->
            calls.add(method.name to args.orEmpty().toList())
            when(method.name) {
                "getSelectedText" -> selected
                "getTextBeforeCursor" -> "abc👩‍💻"
                else -> if(method.returnType==Boolean::class.javaPrimitiveType) true else null
            }
        } as InputConnection
        var valid=true
        val host=HostEditorTarget(connection,4,false) {valid}
        host.erase()
        assertTrue(calls.any {it.first=="commitText" && it.second.first()==""})
        assertFalse(calls.any {it.first=="getTextBeforeCursor"})
        selected=null;calls.clear()
        host.erase()
        assertEquals(listOf(5,0),calls.first {it.first=="deleteSurroundingText"}.second)
        calls.clear();host.enter()
        assertEquals(listOf(4),calls.single().second)
        calls.clear()
        for(command in listOf("copy","cut","paste","selectAll")) host.edit(command)
        assertTrue(calls.all {it.first=="performContextMenuAction"})
        assertEquals(listOf(android.R.id.copy,android.R.id.cut,android.R.id.paste,android.R.id.selectAll),calls.map {it.second.single()})
        valid=false;calls.clear()
        host.commit("stale");host.erase();host.enter();host.edit("paste");host.setWord("stale");host.endWord()
        assertTrue(calls.isEmpty())
        val sensitive=HostEditorTarget(connection,0,true) {true}
        sensitive.edit("copy");sensitive.edit("cut");sensitive.edit("paste");sensitive.edit("selectAll")
        assertTrue(calls.isEmpty())
    }
    @Test fun unicodeClustersDeleteAsUnits() {
        for(cluster in listOf("😀","👨‍👩‍👧‍👦","🇨🇳","👍🏽","e\u0301","1\uFE0F\u20E3")) {
            val target=LocalEditorTarget {_,_->}
            target.commit("前${cluster}后")
            target.move(-1)
            target.erase()
            assertEquals("前后",target.text)
            assertEquals(1,target.cursor)
        }
    }
    @Test fun selectionAndLineEditing() {
        val target=LocalEditorTarget {_,_->}
        target.commit("first\n中文😀")
        target.edit("home")
        assertEquals(6,target.cursor)
        target.edit("end")
        assertEquals(target.text.length,target.cursor)
        target.edit("selectAll")
        target.commit("替换")
        assertEquals("替换",target.text)
        target.edit("selectAll")
        target.erase()
        assertEquals("",target.text)
        target.commit("\n行")
        target.move(-1);target.move(-1);target.edit("home")
        assertEquals(0,target.cursor)
    }
    @Test fun inputClassMatrix() {
        assertEquals(Layer.NUMBER,Field.parse(2 or 0x1000 or 0x2000,0).layer)
        assertEquals(".-",Field.parse(2 or 0x1000 or 0x2000,0).extra)
        assertEquals(Layer.PHONE,Field.parse(3,0).layer)
        assertEquals("@",Field.parse(0x21,0).extra)
        assertEquals("/",Field.parse(0x11,0).extra)
        assertEquals("/:",Field.parse(4,0).extra)
        for(type in listOf(0x81,0x91,0xe1,0x12)) {
            assertTrue(Field.parse(type,0).password)
            assertTrue(Field.parse(type,0).sensitive)
        }
        assertTrue(Field.parse(1,0x1000000).sensitive)
        assertFalse(Field.parse(1,0x1000000).password)
        assertEquals(4,Field.parse(1 or 0x20000,4).action)
        assertEquals(0,Field.parse(1 or 0x20000,0).action)
        assertEquals(0,Field.parse(1,4 or 0x40000000).action)
        for(action in 2..7) assertEquals(action,Field.parse(1,action).action)
    }
    @Test fun oneHundredThousandEventsAndStaleTargets() {
        val session=EditorSession()
        val host=LocalEditorTarget {_,_->}
        val ai=LocalEditorTarget {_,_->}
        repeat(1000) { iteration ->
            session.switch(host)
            val staleHost=session.token()
            session.switch(ai)
            repeat(100) { event ->
                session.deliver(staleHost) { it.commit("泄露") }
                session.deliver(session.token()) { if(event%2==0) it.commit("字") else it.erase() }
            }
            val staleAi=session.token()
            session.switch(host)
            session.deliver(staleAi) {it.commit("错误")}
            if(iteration%5==0) { session.switch(null);session.deliver(session.token()) {it.commit("错误")} }
        }
        assertEquals("",host.text)
        assertEquals("",ai.text)
    }
}
