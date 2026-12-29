package dev.moyu.capture

import android.content.Context
import android.graphics.*
import android.view.*
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.*
import kotlin.math.*

object FrameTools {
    internal fun inspect(image:Bitmap, full:Boolean):FrameResult {
        val width=image.width
        val height=image.height
        val row=IntArray(width)
        val stats=FrameStats()
        val margin=if(full) height/12 else 0
        for(y in margin until height-margin step max(1,height/480)){
            image.getPixels(row,0,width,0,y,width,1)
            stats.add(row)
        }
        return stats.result()
    }
    fun valid(image:Bitmap)=inspect(image,false)==FrameResult.CONTENT
    fun jpeg(source:Bitmap,limit:Int):ByteArray {
        val scale=min(1f,limit.toFloat()/max(source.width,source.height))
        val out=if(scale==1f)source else Bitmap.createScaledBitmap(source,max(1,(source.width*scale).roundToInt()),max(1,(source.height*scale).roundToInt()),true)
        try {
            return ByteArrayOutputStream().use { buf->
                check(out.compress(Bitmap.CompressFormat.JPEG,93,buf))
                buf.toByteArray()
            }
        }finally {if(out!==source)out.recycle()}
    }
    fun ocr(context:Context,images:List<ByteArray>):String {
        // The SDK x86_64 / ARM bridge can crash in bionic sscanf during TessBaseAPI.init.
        val translated=android.os.Build.SUPPORTED_ABIS.firstOrNull()=="x86_64" &&
            context.applicationInfo.nativeLibraryDir?.endsWith("/arm64")==true
        check(!translated){"此模拟器不支持转译运行 OCR，请使用原生 ABI 测试包"}
        val dir=File(context.noBackupFilesDir,"tessdata")
        dir.mkdirs()
        for(lang in listOf("chi_sim","eng")){
            val file=File(dir,"$lang.traineddata")
            if(!file.exists()){
                val tmp=File(dir,"$lang.tmp")
                context.assets.open("tessdata/"+file.name).use {stream->tmp.outputStream().use {stream.copyTo(it)}}
                check(tmp.renameTo(file))
            }
        }
        val api=TessBaseAPI()
        try {
            check(api.init(context.noBackupFilesDir.path,"chi_sim+eng",TessBaseAPI.OEM_LSTM_ONLY)) {"无法初始化离线识别"}
            return images.joinToString("\n\n"){ bytes->
                val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:error("图片不可用")
                try{
                    api.setImage(bitmap)
                    api.getUTF8Text().orEmpty().trim().also {check(it.isNotBlank()){"未识别到文字，未发送"}}
                }finally {api.clear();bitmap.recycle()}
            }
        }finally {api.recycle()}
    }
}

internal class CropView(ctx:Context,val image:Bitmap):View(ctx){
    private val display=RectF()
    private val box=RectF()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
        val scale=min(w.toFloat()/image.width,h.toFloat()/image.height)
        val dx=(w-image.width*scale)/2;val dy=(h-image.height*scale)/2
        display.set(dx,dy,w-dx,h-dy)
        box.set(display)
    }
    override fun onDraw(canvas:Canvas){
        canvas.drawBitmap(image,null,display,paint)
        val rect=RectF(box).apply {sort()}
        canvas.save();canvas.clipOutRect(rect);canvas.drawColor(0x90000000.toInt());canvas.restore()
        paint.style=Paint.Style.STROKE;paint.strokeWidth=4f;paint.color=0xff73ffda.toInt()
        canvas.drawRect(rect,paint)
    }
    override fun onTouchEvent(event:MotionEvent):Boolean{
        val x=event.x.coerceIn(display.left,display.right)
        val y=event.y.coerceIn(display.top,display.bottom)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->box.set(x,y,x,y)
            MotionEvent.ACTION_MOVE->{box.right=x;box.bottom=y}
            MotionEvent.ACTION_UP->{box.sort();if(box.width()<10 || box.height()<10)box.set(display);performClick()}
            MotionEvent.ACTION_CANCEL->box.set(display)
        }
        invalidate();return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    fun region():Rect {
        if(display.isEmpty)return Rect(0,0,image.width,image.height)
        val sx=image.width/display.width();val sy=image.height/display.height()
        return Rect(((box.left-display.left)*sx).roundToInt(),((box.top-display.top)*sy).roundToInt(),
            ((box.right-display.left)*sx).roundToInt(),((box.bottom-display.top)*sy).roundToInt())
    }
}
