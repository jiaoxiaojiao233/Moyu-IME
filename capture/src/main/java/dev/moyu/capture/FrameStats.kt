package dev.moyu.capture

internal enum class FrameResult(val message:String) {
    CONTENT("画面通过初检"),
    DARK("画面接近全黑，可能受保护或尚未显示"),
    FLAT("画面接近纯色，请等页面加载后重试"),
    SPARSE("画面内容过少，请确认页面已显示")
}

internal class FrameStats {
    private val histogram=IntArray(256)
    private var total=0
    fun add(line:IntArray){
        for(pixel in line){
            val rgb=(pixel ushr 16 and 255)+(pixel ushr 8 and 255)+(pixel and 255)
            histogram[if(pixel ushr 24==0) 0 else rgb/3]++
        }
        total+=line.size
    }
    fun result():FrameResult {
        val base=histogram.indices.maxBy { histogram[it] }
        val contrast=histogram.indices.filter { kotlin.math.abs(it-base)>8 }.sumOf { histogram[it] }
        val threshold=if(base<=12) maxOf(4,total/1000) else maxOf(2,total/20000)
        return when {
            contrast>=threshold -> FrameResult.CONTENT
            base<=12 -> FrameResult.DARK
            contrast==0 -> FrameResult.FLAT
            else -> FrameResult.SPARSE
        }
    }
}
