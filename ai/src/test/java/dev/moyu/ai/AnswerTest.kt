package dev.moyu.ai
import org.junit.Assert.*
import org.junit.Test

class AnswerTest {
    private fun item(type:String,a:String,options:String="",i:Int=1,status:String="answered")=
        """{"order":$i,"number":"$i","type":"$type","status":"$status","answer":"$a","options":[$options],"explanation":"解析"}"""
    private fun bundle(vararg items:String)="{\"version\":1,\"items\":["+items.joinToString(",")+"]}"
    private val b=item("single_choice","B","\"B\"")
    @Test fun basics(){
        assertEquals("B",Answers.decide(bundle(b)).badge)
        assertEquals("ACD",Answers.decide(bundle(item("multiple_choice","ACD","\"A\",\"C\",\"D\""))).badge)
        assertEquals("√",Answers.decide(bundle(item("true_false","对"))).badge)
        assertEquals("×",Answers.decide(bundle(item("true_false","错误"))).badge)
        assertNull(Answers.decide(bundle(item("fill_blank","大气压"))).copy)
        assertNotNull(Answers.decide(bundle(item("fill_blank","这是一个长填空答案"))).copy)
        assertNotNull(Answers.decide(bundle(item("subjective","知识"))).copy)
        assertNull(Answers.decide(bundle(item("general","你好"))).copy)
    }
    @Test fun order(){
        val a=Answers.decide(bundle(item("true_false","错",i=2),b))
        assertEquals("1B 2×",a.badge)
        val mixed=Answers.decide(bundle(item("calculation","2",i=2),b))
        assertTrue(mixed.copy!!.startsWith("1. B"))
        assertTrue(mixed.full.endsWith("2. 2\n解析"))
    }
    @Test fun invalidDoesNotCopy(){
        listOf("B","{",bundle(b,b),bundle(item("single_choice","BB","\"B\",\"B\"")),bundle(item("multiple_choice","A","\"A\"")),
            bundle(item("unknown","?",status="insufficient_information")),bundle(item("subjective","",status="refused")),
            bundle(item("calculation","3",i=5))).forEach {
            val d=Answers.decide(it,{"复制"});assertNull(d.copy);assertFalse(d.valid)
        }
    }
    @Test fun largeStreamingField(){
        val text="输入".repeat(40000)
        assertEquals(text,Answers.preview(bundle(item("general",text))).substringBefore('\n'))
    }
    @Test fun routingFixtures(){
        repeat(25){ n->
            val letter=('A'+n%4).toString()
            val single=item("single_choice",letter,"\"$letter\"")
            val multi=item("multiple_choice","AC","\"A\",\"C\"",2)
            val fill=item("fill_blank",n.toString())
            assertEquals(letter,Answers.decide(bundle(single)).badge)
            assertEquals("1$letter 2AC",Answers.decide(bundle(single,multi)).badge)
            assertEquals(n.toString(),Answers.decide(bundle(fill)).badge)
            assertTrue(Answers.decide(bundle(multi,fill)).copy!!.startsWith("1. $n"))
            assertEquals("?",Answers.decide(bundle(item("unknown","$n",status="uncertain"))).badge)
            assertNotNull(Answers.decide(bundle(item("calculation",(n*n).toString()))).copy)
        }
    }
    @Test fun customRules(){
        assertEquals("B",Answers.decide(bundle(b),{if(it=="detail") "false" else "复制"}).copy)
        assertNull(Answers.decide(bundle(item("calculation","4")),{"仅面板"}).copy)
        assertEquals("B",Answers.preview("""{"answer":"B","explanation":"还未完成"""))
    }
}
