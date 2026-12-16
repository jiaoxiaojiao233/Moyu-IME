package dev.moyu.ai
import dev.moyu.core.*
import kotlinx.coroutines.*
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class ChatTest {
    private fun profile(s:MockWebServer)=Profile("test","mock",s.url("/v1").newBuilder().host("localhost").build().toString(),"test","","prompt",true,true,512,3,8)
    private val q=QuestionInput("测试文字")
    private val client=ChatClient(true)
    private val event="""{"choices":[{"delta":{"content":"中文😊"},"finish_reason":null}]}"""
    private fun sse(s:String)=MockResponse().setHeader("Content-Type","text/event-stream").setBody(s)
    @Test fun unicodeChunksAndEndpoint()=runBlocking {
        MockWebServer().use { s->
            s.enqueue(sse("").setChunkedBody("data: $event\n\ndata: [DONE]\n\n",1))
            assertEquals("中文😊",client.run(profile(s),"test",q))
            val request=s.takeRequest()
            assertEquals("/v1/chat/completions",request.path)
            assertFalse(request.body.readUtf8().contains("image_url"))
            assertEquals(1,s.requestCount)
        }
    }
    @Test fun jsonAndVision()=runBlocking {
        MockWebServer().use { s->
            s.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"图"},"finish_reason":"stop"}]}"""))
            assertEquals("图",client.run(profile(s).copy(format="json_schema",stream=false),"unit",QuestionInput("图",listOf(byteArrayOf(1,2,3)))))
            val payload=s.takeRequest().body.readUtf8()
            assertTrue(payload.contains("image/jpeg;base64,AQID"))
            assertTrue(payload.contains("json_schema"))
        }
    }
    @Test fun streamAbortAndRefusal()=runBlocking {
        MockWebServer().use {s->
            listOf(sse("data: $event\n\n"),sse("data: {broken\n\n"),sse("data: [DONE]\n\n"),
                MockResponse().setBody("""{"choices":[{"message":{"refusal":"no"},"finish_reason":"stop"}]}"""),
                MockResponse().setBody("""{"choices":[{"message":{"content":"a"},"finish_reason":"length"}]}""")
            ).forEach { r->
                s.enqueue(r)
                assertTrue(runCatching {client.run(profile(s),"test",q)}.isFailure)
            }
            assertEquals(5,s.requestCount)
        }
    }
    @Test fun noRetryOrRedirect()=runBlocking {
        MockWebServer().use {s->
            for(code in listOf(401,403,404,429,500,302)){
                s.enqueue(MockResponse().setResponseCode(code).setHeader("Location","https://example.org"))
                assertTrue(runCatching {client.run(profile(s),"test",q)}.exceptionOrNull() is ChatFailure)
            }
            assertEquals(6,s.requestCount)
        }
    }
    @Test fun modelsOnlyOnDemand()=runBlocking {
        MockWebServer().use {s->
            s.enqueue(MockResponse().setBody("""{"data":[{"id":"z"},{"id":"a"},{"id":"a"}]}"""))
            assertEquals(listOf("a","z"),client.models(profile(s),"demo"))
            assertEquals("/v1/models",s.takeRequest().path)
            assertEquals(1,s.requestCount)
        }
    }
    @Test fun cancelLateResponse()=runBlocking {
        MockWebServer().use {s->
            s.enqueue(sse("data: $event\n\ndata: [DONE]\n\n").setBodyDelay(500,TimeUnit.MILLISECONDS))
            val work=async(Dispatchers.IO){client.run(profile(s),"test",q)}
            assertNotNull(s.takeRequest(4,TimeUnit.SECONDS))
            work.cancelAndJoin()
            assertTrue(work.isCancelled)
        }
    }
}

