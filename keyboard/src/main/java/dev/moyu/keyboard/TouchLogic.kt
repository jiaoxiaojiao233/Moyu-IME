package dev.moyu.keyboard

/** Pure gesture arithmetic; distances are physical pixels supplied by the view. */
internal class SpaceDrag(private val step:Float) {
    private var origin=0f
    private var emitted=0
    var dragging=false
        private set
    fun start(x:Float) { origin=x;emitted=0;dragging=false }
    fun move(x:Float):Int {
        val distance=x-origin
        if(!dragging && kotlin.math.abs(distance)<step) return 0
        dragging=true
        val count=(distance/step).toInt()
        val delta=count-emitted
        emitted=count
        return delta
    }
}

internal object KeyAlternates {
    private val mapping=mapOf(
        "q" to "1","w" to "2","e" to "3","r" to "4","t" to "5",
        "y" to "6","u" to "7","i" to "8","o" to "9","p" to "0",
        "a" to "@","s" to "#","d" to "$","f" to "%","g" to "&",
        "h" to "*","j" to "-","k" to "+","l" to "=",
        "z" to "(","x" to ")","c" to "[","v" to "]","b" to "/","n" to ":","m" to "?"
    )
    fun forKey(key:String):String?=mapping[key]
    fun repeatDelay(repeats:Int):Long=when { repeats>=30 -> 40;repeats>=10 -> 60;else -> 85 }
}

/** A cancelled hold stays cancelled even when a pointer returns to its original key. */
internal class RepeatGate {
    var active=true
        private set
    fun cancel() {active=false}
}

