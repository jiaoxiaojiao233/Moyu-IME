package dev.moyu.checks

import android.content.Context
import android.os.SystemClock
import dev.moyu.keyboard.PinyinEngine
import kotlinx.coroutines.runBlocking

/** Synthetic, serial JNI integration checks. No host text, network or clipboard access. */
object Alpha03EngineChecks {
    fun run(ctx:Context):String = runBlocking {
        val start=SystemClock.elapsedRealtimeNanos()
        check(PinyinEngine.start(ctx)) { "Rime startup failed" }
        val startupMs=(SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
        var owner=-10_000L
        suspend fun reset() { owner--;PinyinEngine.run(owner,reset=true) }

        reset()
        val hello=PinyinEngine.run(owner,"nihao")
        check("你好" in hello.words) { "full pinyin missing expected candidate" }
        val wrong=PinyinEngine.run(owner,pick=0 to "synthetic-mismatch")
        check(wrong.raw==hello.raw && wrong.words==hello.words && wrong.output.isEmpty()) { "stale candidate changed composition" }
        val picked=PinyinEngine.run(owner,pick=hello.words.indexOf("你好") to "你好")
        check(picked.output=="你好" && picked.raw.isEmpty()) { "candidate commit failed" }

        reset()
        check(PinyinEngine.run(owner,"nh").words.isNotEmpty()) { "abbreviation has no candidates" }
        reset()
        val long=PinyinEngine.run(owner,"nihaoshijie",limit=33)
        val sentence=long.words.first()
        val segment=long.words.indices.filter { long.words[it].length in 1..2 && long.words[it].length<sentence.length && sentence.startsWith(long.words[it]) }
            .minByOrNull {long.words[it].length}?:-1
        check(segment>=0) { "no partial candidate to exercise segmented selection" }
        val partial=PinyinEngine.run(owner,pick=segment to long.words[segment])
        check(partial.raw.isNotEmpty()) { "partial selection unexpectedly consumed sentence" }
        var intermediate=partial
        val collected=StringBuilder(partial.output)
        val remaining=intermediate.words.firstOrNull().orEmpty()
        val second=intermediate.words.indices.firstOrNull { intermediate.words[it].length<remaining.length && remaining.startsWith(intermediate.words[it]) }
        if(second!=null) {
            intermediate=PinyinEngine.run(owner,pick=second to intermediate.words[second])
            collected.append(intermediate.output)
            check(intermediate.raw.isNotEmpty()) { "second partial selection consumed remaining sentence" }
        }
        // A selected segment changes Rime's ranking of the remaining syllables. Validate the
        // actual selected prefix and current complete preview, rather than the previous ranking.
        val selectedPrefix=long.words[segment]
        val expected=intermediate.preview
        val finish=PinyinEngine.finish(owner)
        check(finish.output.isNotBlank() && finish.raw.isEmpty()) { "segmented finish failed" }
        check(expected.startsWith(selectedPrefix) && collected.toString()+finish.output==expected) { "segmented finish expected=$expected prefix=$selectedPrefix commits=$collected finish=${finish.output}" }
        check(PinyinEngine.run(owner).raw.isEmpty()) { "finish left stale pinyin" }
        val punctuation=PinyinEngine.run(owner,"，")
        check(punctuation.output=="，" && punctuation.raw.isEmpty()) { "punctuation after segmented finish failed" }

        reset()
        val deleting=PinyinEngine.run(owner,"nihaoshijie")
        repeat(deleting.raw.length) { PinyinEngine.run(owner,"\b") }
        check(PinyinEngine.run(owner).raw.isEmpty()) { "continuous deletion left pinyin" }
        reset()
        val before=PinyinEngine.run(owner,"nihao")
        val moved=PinyinEngine.run(owner,move=-2)
        check(moved.caret<before.caret) { "Rime cursor did not move" }
        val changed=PinyinEngine.run(owner,"a")
        check(changed.raw.length==before.raw.length+1 && changed.raw!="nihaoa") { "middle insertion failed" }
        val raw=PinyinEngine.finish(owner,raw=true)
        check(raw.output==changed.raw && raw.raw.isEmpty()) { "raw pinyin finish failed" }

        // Real JNI ownership/reset operations; not a touch-event or application lifecycle count.
        repeat(1000) {
            reset()
            val state=PinyinEngine.run(owner,"ni")
            check(state.raw=="ni" && state.output.isEmpty()) { "owner isolation failed" }
        }
        val samples=ArrayList<Double>(300)
        repeat(60) {
            reset()
            for(key in "nihao") {
                val t=SystemClock.elapsedRealtimeNanos()
                PinyinEngine.run(owner,key.toString())
                samples.add((SystemClock.elapsedRealtimeNanos()-t)/1_000_000.0)
            }
        }
        reset()
        samples.sort()
        val p95=samples[((samples.size-1)*0.95).toInt()]
        "Rime JNI checks passed: full/abbreviated pinyin, partial sentence selection, stale candidate, deletion, middle cursor, raw/finish, 1000 owner resets; start call %.2f ms (may be warm), 300 serial per-key candidate samples P95 %.2f ms".format(java.util.Locale.US,startupMs,p95)
    }
}
