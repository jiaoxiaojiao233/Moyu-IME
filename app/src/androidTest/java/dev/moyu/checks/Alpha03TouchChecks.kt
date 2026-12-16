package dev.moyu.checks

import android.app.Instrumentation
import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import dev.moyu.app.TestEditor
import dev.moyu.keyboard.KeyboardView
import dev.moyu.keyboard.Layer
import java.util.concurrent.FutureTask

/** Runs off the main thread. Only synthetic content; programmatic dispatch is not physical touch. */
object Alpha03TouchChecks {
    fun run(instrumentation:Instrumentation):String {
        fun <T> ui(block:()->T):T {
            val task=FutureTask(block)
            instrumentation.runOnMainSync(task)
            return task.get()
        }
        val context=instrumentation.targetContext
        val host=instrumentation.startActivitySync(Intent(context,TestEditor::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TestEditor
        val output=ArrayList<String>()
        lateinit var board:KeyboardView
        lateinit var holder:FrameLayout
        var dispatched=0
        var assertions=0
        fun verify(value:Boolean,note:String) {check(value){note};assertions++}
        ui {
            board=KeyboardView(host){output.add(it)}.apply {
                layer=Layer.EN;vibrate=false;longPressMs=200;heightDp=224;spaceSwipe=true
            }
            holder=FrameLayout(host)
            holder.addView(board,FrameLayout.LayoutParams(600,(224*context.resources.displayMetrics.density).toInt()))
            host.setContentView(holder)
            host.window.insetsController?.hide(WindowInsets.Type.ime())
        }
        instrumentation.waitForIdleSync()
        fun dimensions(width:Int=600) {
            board.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.AT_MOST))
            board.layout(0,0,width,board.measuredHeight)
        }
        fun event(action:Int,x:Float,y:Float) {
            val now=SystemClock.uptimeMillis()
            val e=MotionEvent.obtain(now,now,action,x,y,0)
            try {board.dispatchTouchEvent(e);dispatched++} finally {e.recycle()}
        }
        fun multi(action:Int,ids:IntArray,xs:FloatArray,ys:FloatArray) {
            val properties=Array(ids.size) {i->MotionEvent.PointerProperties().apply {id=ids[i];toolType=MotionEvent.TOOL_TYPE_FINGER}}
            val coords=Array(ids.size) {i->MotionEvent.PointerCoords().apply {x=xs[i];y=ys[i];pressure=1f;size=1f}}
            val now=SystemClock.uptimeMillis()
            val e=MotionEvent.obtain(now,now,action,ids.size,properties,coords,0,0,1f,1f,0,0,0,0)
            try {board.dispatchTouchEvent(e);dispatched++} finally {e.recycle()}
        }
        fun tap(x:Float,y:Float) {event(MotionEvent.ACTION_DOWN,x,y);event(MotionEvent.ACTION_UP,x,y)}
        try {
            ui {
                dimensions();output.clear()
                val y=board.height/8f
                tap(0f,y);tap(599f,y)
                verify(output==listOf("q","p"),"edge hits: $output")
                output.clear();tap(1f,board.height*3f/8f)
                verify(output==listOf("a"),"inset row edge must belong to a")
                output.clear()
                multi(MotionEvent.ACTION_DOWN,intArrayOf(3),floatArrayOf(30f),floatArrayOf(y))
                multi(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    intArrayOf(3,9),floatArrayOf(30f,90f),floatArrayOf(y,y))
                multi(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    intArrayOf(3,9),floatArrayOf(30f,90f),floatArrayOf(y,y))
                multi(MotionEvent.ACTION_UP,intArrayOf(3),floatArrayOf(30f),floatArrayOf(y))
                verify(output==listOf("w","q"),"independent pointer release order: $output")
                output.clear();event(MotionEvent.ACTION_DOWN,30f,y);event(MotionEvent.ACTION_CANCEL,30f,y)
            }
            Thread.sleep(260)
            ui {
                verify(output.isEmpty(),"cancelled letter long press")
                output.clear();event(MotionEvent.ACTION_DOWN,30f,board.height/8f)
            }
            Thread.sleep(260)
            ui {
                event(MotionEvent.ACTION_UP,30f,board.height/8f)
                verify(output==listOf("1"),"long press must suppress ordinary q: $output")
                output.clear();event(MotionEvent.ACTION_DOWN,560f,board.height*5f/8f)
                verify(output==listOf("⌫"),"backspace immediate")
            }
            Thread.sleep(470)
            val repeated=ui {
                verify(output.size>=3 && output.all {it=="⌫"},"backspace repeats")
                event(MotionEvent.ACTION_CANCEL,560f,board.height*5f/8f)
                output.size
            }
            Thread.sleep(220)
            ui {
                verify(output.size==repeated,"cancel must stop repeat")
                output.clear();event(MotionEvent.ACTION_DOWN,560f,board.height*5f/8f)
                event(MotionEvent.ACTION_MOVE,-20f,-20f)
            }
            Thread.sleep(280)
            ui {
                verify(output==listOf("⌫"),"leaving backspace must stop repeat")
                event(MotionEvent.ACTION_UP,-20f,-20f)
                output.clear();event(MotionEvent.ACTION_DOWN,560f,board.height*5f/8f)
                holder.removeView(board)
            }
            Thread.sleep(280)
            ui {
                verify(output==listOf("⌫"),"detached keyboard must stop repeat")
                holder.addView(board,FrameLayout.LayoutParams(600,(224*context.resources.displayMetrics.density).toInt()))
                dimensions();output.clear()
                val y=board.height*7f/8f
                val x=board.width*.52f
                tap(x,y);verify(output==listOf("空格"),"space tap")
                output.clear();event(MotionEvent.ACTION_DOWN,x,y)
                event(MotionEvent.ACTION_MOVE,x+context.resources.displayMetrics.density*36,y)
                event(MotionEvent.ACTION_UP,x+context.resources.displayMetrics.density*36,y)
                verify(output==listOf("right","right","right"),"space distance and no extra space: $output")
                output.clear();event(MotionEvent.ACTION_DOWN,x,y)
                // No ACTION_MOVE is required to recognize a final release beyond the threshold.
                event(MotionEvent.ACTION_UP,x-context.resources.displayMetrics.density*24,y)
                verify(output==listOf("left","left"),"space release distance: $output")
                output.clear();board.layer=Layer.NUMBER;board.extra=".-"
                tap(525f,board.height*3f/8f);tap(525f,board.height*5f/8f)
                verify(output==listOf("-","."),"numeric flags render separate characters: $output")
                output.clear();board.extra="/:"
                tap(525f,board.height*5f/8f);tap(375f,board.height*7f/8f)
                verify(output==listOf("/",":"),"date extras must not commit combined string: $output")
                board.layer=Layer.EN;board.extra="";board.numberRow=true
                output.clear();tap(30f,board.height/10f)
                verify(output==listOf("1"),"optional numeric row")
                board.numberRow=false;board.heightDp=180;board.fontSizeSp=25;board.gapDp=4f
                dimensions(1000)
                verify(board.measuredWidth==1000 && board.measuredHeight>0,"wide geometry measured")
                output.clear();tap(950f,board.height/8f)
                verify(output==listOf("p"),"wide geometry hit")
                val short=board.height
                board.heightDp=280;dimensions(600)
                verify(board.height>short,"height setting updates measure")
                output.clear()
                repeat(200) {i->
                    board.layer=if(i%2==0)Layer.CN else Layer.EN
                    tap(30f,board.height/8f)
                }
                verify(output.size==200 && output.all {it=="q"},"200 programmatic mode changes")
                output.clear();board.abort()
            }
            return "Alpha03 touch: $assertions assertions, $dispatched programmatic MotionEvents, 200 layer changes; attached View timers/multitouch/cancel/space/longpress/geometry passed. These are synthetic dispatches, not physical touches or latency measurements."
        } finally {
            ui {board.abort();host.finish()}
        }
    }
}
