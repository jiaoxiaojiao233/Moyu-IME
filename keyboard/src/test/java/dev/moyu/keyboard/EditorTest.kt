package dev.moyu.keyboard
import org.junit.Assert.*
import org.junit.Test

class EditorTest {
    @Test fun isolation(){
        val h=LocalEditorTarget{_,_->}
        val a=LocalEditorTarget{_,_->}
        val session=EditorSession()
        repeat(500) {
            session.switch(h)
            val old=session.token()
            session.switch(a)
            session.deliver(old){it.commit("迟到")}
            repeat(20){session.deliver(session.token()){it.commit("拼")}}
            val delayed=session.token()
            session.switch(h)
            session.deliver(delayed){it.commit("错误")}
        }
        assertEquals(10000,a.text.length)
        assertEquals("",h.text)
    }
    @Test fun clusters(){
        val t=LocalEditorTarget{_,_->}
        t.commit("中文👩‍💻");t.erase()
        assertEquals("中文",t.text)
        t.move(-1);t.commit("间");assertEquals("中间文",t.text)
    }
    @Test fun classes(){
        assertFalse(Field.parse(17,0).sensitive)
        assertTrue(Field.parse(18,0).sensitive)
        assertTrue(Field.parse(129,0).sensitive)
        assertTrue(Field.parse(129,0).password)
        assertTrue(Field.parse(18,0).password)
        assertFalse(Field.parse(1,0x1000000).password)
        assertEquals(Layer.PHONE,Field.parse(3,0).layer)
        assertEquals("搜索",Field.parse(1,3).label)
    }
}
