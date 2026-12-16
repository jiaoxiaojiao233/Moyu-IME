package dev.moyu.keyboard

// Adapted from Vertick-IME RimePinyinDecoder, with a shared serial worker and no learning.
import android.content.Context
import com.osfans.trime.core.Rime
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream
import kotlinx.coroutines.*

data class Composition(val raw:String="",val display:String="",val words:List<String> = emptyList(),
                       val output:String="",val offset:Int=0,val preview:String="")

internal object PinyinEngine {
    private val serial=Executors.newSingleThreadExecutor { Thread(it,"moyu-pinyin") }.asCoroutineDispatcher()
    private var ready=false
    private var english=listOf<String>()
    private var owner=0L
    private const val schema="weike_pinyin"
    suspend fun start(ctx:Context) = withContext(serial) {
        if(ready) return@withContext true
        runCatching {
            val dir=File(ctx.noBackupFilesDir,"rime-v2")
            val shared=File(dir,"shared")
            val user=File(dir,"user")
            val build=File(shared,"build")
            val userBuild=File(user,"build")
            build.mkdirs(); userBuild.mkdirs()
            fun install(name:String,to:File) {
                val dest=File(to,name)
                if(dest.isFile && dest.length()>0) return
                val tmp=File(to,"$name.tmp")
                ctx.assets.open("rime/$name").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                check(tmp.renameTo(dest))
            }
            for(name in listOf("default.yaml","$schema.schema.yaml","$schema.prism.bin","$schema.reverse.bin")){
                if(name.endsWith(".yaml")) install(name,shared)
                install(name,build); install(name,userBuild)
            }
            val table=File(build,"$schema.table.bin")
            if(table.length()<1_000_000) {
                val tmp=File(build,"table.tmp")
                ZipInputStream(ctx.assets.open("rime/$schema.table.bin.zip")).use { z ->
                    check(z.nextEntry!=null)
                    tmp.outputStream().use { z.copyTo(it) }
                }
                check(tmp.length()>1_000_000 && tmp.renameTo(table))
            }
            Rime.startupRime(shared.path,user.path,"moyu-1",false)
            repeat(12) {
                if(Rime.selectRimeSchema(schema) && Rime.processRimeKey('d'.code,0)
                    && Rime.getRimeCandidates(0,1).isNotEmpty()) {
                    Rime.clearRimeComposition()
                    ready=true
                    return@withContext true
                }
                Rime.clearRimeComposition()
                delay(100)
            }
            Rime.exitRime()
        }
        false
    }
    suspend fun suggest(ctx:Context,prefix:String):List<String> = withContext(serial) {
        if(english.isEmpty()) english=ctx.assets.open("english/en.dict.yaml").bufferedReader().useLines { lines ->
            val word=Regex("[a-zA-Z][a-zA-Z'-]*")
            lines.map { it.substringBefore('\t').trim().lowercase() }.filter { word.matches(it) }.distinct().sorted().toList()
        }
        val i=english.binarySearch(prefix).let { if(it<0) -it-1 else it }
        english.subList(i,english.size).asSequence().takeWhile { it.startsWith(prefix) }.take(8).toList()
    }
    suspend fun run(id:Long, keys:String="", pick:Pair<Int,String>?=null, offset:Int=0, reset:Boolean=false) = withContext(serial) {
        check(ready)
        if(owner!=id || reset) {
            owner=id
            Rime.clearRimeComposition()
            Rime.getRimeCommit()
        }
        val output=StringBuilder()
        if(pick!=null && Rime.getRimeCandidates(pick.first,1).firstOrNull()?.text==pick.second) {
            Rime.selectRimeCandidate(pick.first,true)
            output.append(Rime.getRimeCommit().text.orEmpty())
        }
        for(ch in keys) {
            val handled=Rime.processRimeKey(if(ch=='\b') 0xff08 else ch.code,0)
            val committed=Rime.getRimeCommit().text.orEmpty()
            output.append(committed)
            if(!handled && ch!='\b' && committed.isEmpty()) output.append(ch)
        }
        val context=Rime.getRimeContext()
        val words=if(context.input.isEmpty()) emptyList() else Rime.getRimeCandidates(offset,9).map { it.text }
        Composition(context.input,context.composition.preedit.orEmpty().ifEmpty {context.input},words,output.toString(),offset,context.composition.commitTextPreview.orEmpty())
    }
}
