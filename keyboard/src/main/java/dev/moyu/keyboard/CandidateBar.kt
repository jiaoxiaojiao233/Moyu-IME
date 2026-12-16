package dev.moyu.keyboard

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.widget.*

/** Reuses the eight candidate views; paging is requested only by explicit actions. */
class CandidateBar(ctx:Context, private val action:(String)->Unit):LinearLayout(ctx) {
    private val d=resources.displayMetrics.density
    private fun dp(v:Int)=(v*d).toInt()
    private val preedit=TextView(ctx).apply { textSize=13f;setPadding(dp(10),0,dp(10),0);isSaveEnabled=false }
    private val preScroll=HorizontalScrollView(ctx).apply {isHorizontalScrollBarEnabled=false;addView(preedit)}
    private val row=LinearLayout(ctx).apply {gravity=Gravity.CENTER_VERTICAL}
    private val scroll=HorizontalScrollView(ctx).apply {isHorizontalScrollBarEnabled=false;addView(row)}
    private fun button():TextView=TextView(context).apply {
        gravity=Gravity.CENTER;textSize=18f;minWidth=dp(48);setPadding(dp(12),0,dp(12),0);isSaveEnabled=false
    }
    private val raw=button().apply {text="原文";textSize=13f;setOnClickListener {action("raw")}}
    private val previous=button().apply {text="‹";setOnClickListener {action("prev")}}
    private val words=List(8) { i->button().apply {setOnClickListener {action("candidate:$i")}} }
    private val next=button().apply {text="›";setOnClickListener {action("next")}}
    private val expand=button().apply {text="展开";textSize=14f;setOnClickListener {action("expand")}}
    init {
        orientation=VERTICAL
        addView(preScroll,LayoutParams(-1,dp(20)))
        val horizontal=LinearLayout(ctx)
        horizontal.addView(scroll,LayoutParams(0,dp(44),1f));horizontal.addView(expand,LayoutParams(dp(52),dp(44)))
        addView(horizontal)
        row.addView(raw,LayoutParams(-2,-1));row.addView(previous,LayoutParams(-2,-1))
        words.forEach {row.addView(it,LayoutParams(-2,-1))};row.addView(next,LayoutParams(-2,-1))
    }
    fun render(s:Composition,dark:Boolean,expanded:Boolean) {
        val color=if(dark) Color.WHITE else 0xff153d3a.toInt()
        preedit.setTextColor(if(dark)0xff94d8c7.toInt() else 0xff326e60.toInt())
        if(preedit.text.toString()!=s.display)preedit.text=s.display
        preScroll.post {
            val caret=s.caret.coerceIn(0,s.raw.length)
            // Raw caret and rendered preedit differ in apostrophes/spaces; proportional scroll keeps it visible.
            val x=if(s.raw.isEmpty())0 else (preedit.width.toLong()*caret/s.raw.length).toInt()
            preScroll.scrollTo((x-preScroll.width/2).coerceAtLeast(0),0)
        }
        raw.setTextColor(color);previous.setTextColor(color);next.setTextColor(color);expand.setTextColor(color)
        previous.visibility=if(s.offset>0)VISIBLE else GONE
        next.visibility=if(s.hasMore)VISIBLE else GONE
        words.forEachIndexed {i,v->
            val text=s.words.getOrNull(i)
            v.visibility=if(text==null)GONE else VISIBLE
            if(text!=null && v.text.toString()!=text)v.text=text
            v.setTextColor(if(i==0)0xff168c73.toInt() else color)
            v.setTypeface(null,if(i==0)android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        expand.text=if(expanded)"收起" else "展开"
    }
}
