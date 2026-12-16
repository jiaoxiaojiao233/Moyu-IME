package dev.moyu.ai

import dev.moyu.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.Base64
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ChatFailure(message:String):IOException(message)
data class Turn(val input:QuestionInput,val response:String)

class ChatClient(private val allowTestHttp:Boolean=false, interceptor:Interceptor?=null) {
    private val client=OkHttpClient.Builder().apply { interceptor?.let { addInterceptor(it) } }.connectTimeout(10,TimeUnit.SECONDS)
        .readTimeout(45,TimeUnit.SECONDS).writeTimeout(45,TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()

    private fun message(role:String,text:String,images:List<ByteArray> = emptyList())=buildJsonObject {
        put("role",role)
        if(images.isEmpty()) put("content",text) else putJsonArray("content") {
            addJsonObject {put("type","text");put("text",text)}
            images.forEach { bytes -> addJsonObject {
                put("type","image_url")
                putJsonObject("image_url") {put("url","data:image/jpeg;base64,"+Base64.getEncoder().encodeToString(bytes))}
            } }
        }
    }

    internal fun body(p:Profile,q:QuestionInput,history:List<Turn>,test:Boolean)=buildJsonObject {
        put("model",p.model)
        put("stream",p.stream)
        put("max_tokens",if(test) 256 else p.tokens)
        p.temperature?.let {put("temperature",it)}
        putJsonArray("messages") {
            add(message("system",p.prompt+if(p.format=="text") "" else "\n"+Answers.instruction))
            for(t in history) {
                add(message("user",t.input.text,t.input.images));add(message("assistant",t.response))
            }
            add(message("user",q.text,q.images))
        }
        if(p.format in listOf("json_schema","json_object")) putJsonObject("response_format"){
            put("type",p.format)
            if(p.format=="json_schema") putJsonObject("json_schema"){
                put("name","answers");put("strict",true);put("schema",Answers.schema)
            }
        }
    }.toString()

    suspend fun run(p:Profile,key:String,q:QuestionInput,history:List<Turn> = emptyList(),
                    test:Boolean=false,progress:(String)->Unit={}):String=withContext(Dispatchers.IO){
        val base=p.base.trimEnd('/')
        val req=Request.Builder().url(if(base.endsWith("/chat/completions"))base else "$base/chat/completions")
            .apply { if(key.isNotEmpty()) header("Authorization","Bearer $key") }
            .post(body(p,q,history,test).toRequestBody("application/json".toMediaType())).build()
        require(req.url.isHttps || allowTestHttp && req.url.host=="localhost")
        require(req.url.username.isEmpty() && req.url.password.isEmpty() && req.url.query==null)
        val call=client.newCall(req)
        call.timeout().timeout(p.total.toLong(),TimeUnit.SECONDS)
        val started=AtomicBoolean()
        val watchdog=launch {
            delay(p.first*1000L)
            if(!started.get()) call.cancel()
        }
        try {
            suspendCancellableCoroutine { cont->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object:Callback {
                    override fun onFailure(call:Call,e:IOException) {
                        cont.resumeWithException(if(call.isCanceled()&&!started.get()) ChatFailure("等待首字超时") else e)
                    }
                    override fun onResponse(call:Call,response:Response) {
                        try {
                            val text=response.use { parse(it) { s->started.set(true); progress(s) } }
                            cont.resume(text)
                        } catch(e:Exception) { cont.resumeWithException(e) }
                    }
                })
            }
        } finally {watchdog.cancel()}
    }

    suspend fun models(profile:Profile,key:String):List<String> = withContext(Dispatchers.IO) {
        val base=profile.base.trimEnd('/').removeSuffix("/chat/completions")
        val request=Request.Builder().url("$base/models").header("Authorization","Bearer $key").build()
        require(request.url.isHttps || allowTestHttp && request.url.host=="localhost")
        require(request.url.username.isEmpty() && request.url.password.isEmpty() && request.url.query==null)
        val call=client.newCall(request)
        call.timeout().timeout(20,TimeUnit.SECONDS)
        suspendCancellableCoroutine { c->
            c.invokeOnCancellation { call.cancel() }
            call.enqueue(object:Callback {
                override fun onFailure(call:Call,e:IOException){c.resumeWithException(e)}
                override fun onResponse(call:Call,response:Response) {
                    try {
                        val names=response.use {
                            if(!it.isSuccessful)throw ChatFailure("无法获取列表，可手动填写模型 ID")
                            val src=requireNotNull(it.body).source()
                            require(!src.request(2_097_153))
                            Json.parseToJsonElement(src.readUtf8()).jsonObject.getValue("data")
                                .jsonArray.mapNotNull { model-> model.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
                                .filter { name->name.length in 1..256 && name.none {ch->ch.isISOControl()} }
                                .distinct().sorted().take(1000)
                        }
                        c.resume(names)
                    }catch(e:Exception){c.resumeWithException(e)}
                }
            })
        }
    }

    private fun parse(response:Response,progress:(String)->Unit):String {
        if(!response.isSuccessful) throw ChatFailure(when(response.code) {
            401,403->"请检查密钥或权限"
            404->"请检查地址或模型名称"
            429->"请求受限，请稍后重试 "+response.header("Retry-After").orEmpty().take(24)
            in 500..599->"服务暂时不可用"
            else->"模型请求失败 HTTP "+response.code
        })
        val body=response.body?:throw ChatFailure("响应为空")
        val out=StringBuilder()
        var last=0L
        var ended=false
        fun consume(payload:String,stream:Boolean) {
            val root=Json.parseToJsonElement(payload).jsonObject
            if("error" in root) throw ChatFailure("模型返回异常")
            val choice=root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?:return
            val msg=choice[if(stream)"delta" else "message"]?.jsonObject
            if(!msg?.get("refusal")?.jsonPrimitive?.contentOrNull.isNullOrBlank()) throw ChatFailure("模型拒绝回答")
            val delta=msg?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
            if(delta.isNotEmpty()){
                out.append(delta)
                if(out.length>512000) throw ChatFailure("回答超出限制")
                val now=System.nanoTime()
                if(last==0L || now-last>34_000_000) {progress(out.toString());last=now}
            }
            when(choice["finish_reason"]?.jsonPrimitive?.contentOrNull) {
                "stop"->ended=true
                null->Unit
                else->throw ChatFailure("输出被截断或受到限制")
            }
        }
        val source=body.source()
        if(body.contentType()?.subtype=="event-stream"){
            val data=StringBuilder()
            while(!source.exhausted()){
                val line=source.readUtf8LineStrict(1048576)
                if(line.startsWith("data:")){
                    if(data.isNotEmpty()) data.append('\n')
                    data.append(line.substring(5).trimStart())
                    if(data.length>1048576) throw ChatFailure("数据过长")
                }
                if(line.isBlank() && data.isNotEmpty()){
                    if(data.toString().trim()=="[DONE]"){ended=true;break}
                    consume(data.toString(),true)
                    data.clear()
                }
            }
            if(data.isNotEmpty() && data.toString().trim()!="[DONE]") throw ChatFailure("回答传输不完整")
        } else {
            if(source.request(2_097_153)) throw ChatFailure("响应超出限制")
            consume(source.readUtf8(),false)
        }
        if(!ended || out.isBlank()) throw ChatFailure("回答缺失或未正常结束")
        return out.toString()
    }
}
