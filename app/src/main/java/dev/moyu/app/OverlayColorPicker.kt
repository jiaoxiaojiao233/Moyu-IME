package dev.moyu.app

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import dev.moyu.overlay.OverlayColor

/** Keep edits inside the dialog. Only an explicit apply changes the floating windows. */
internal fun Activity.showColorPicker(initial:OverlayColor,onApply:(OverlayColor)->Unit):AlertDialog{
    fun dp(value:Int)=(resources.displayMetrics.density*value).toInt()
    val content=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        setPadding(dp(24),dp(12),dp(24),dp(4))
        isFocusableInTouchMode=true
    }
    val preview=TextView(this).apply {
        text="悬浮球预览"
        gravity=Gravity.CENTER
        textSize=16f
        minimumHeight=dp(52)
        background=GradientDrawable().apply {cornerRadius=dp(26).toFloat()}
    }
    content.addView(preview,-1,-2)
    val input=EditText(this).apply {
        hint="#RRGGBB"
        contentDescription="十六进制色值"
        inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        imeOptions=EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
        isSaveEnabled=false
        setSingleLine()
        typeface=Typeface.MONOSPACE
        setSelectAllOnFocus(true)
        setText(OverlayColor.hex(initial.fill))
    }
    content.addView(input,-1,-2)
    val help=TextView(this).apply {
        text="输入六位色值，或拖动红、绿、蓝滑块。"
        textSize=13f
        setPadding(0,0,0,dp(8))
    }
    content.addView(help,-1,-2)
    val sliders=mutableListOf<SeekBar>()
    val values=mutableListOf<TextView>()
    var syncing=false
    for((index,label) in listOf("红","绿","蓝").withIndex()){
        val row=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL}
        row.addView(TextView(this).apply {text=label;textSize=15f},dp(28),-2)
        val slider=SeekBar(this).apply {
            contentDescription=label+"色分量"
            max=255
            val tint=ColorStateList.valueOf(listOf(0xffd44950,0xff24885b,0xff3475cf)[index].toInt())
            progressTintList=tint
            thumbTintList=tint
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){
                    if(syncing)return
                    input.setText(OverlayColor.hex(Color.rgb(sliders[0].progress,sliders[1].progress,sliders[2].progress)))
                }
                override fun onStartTrackingTouch(bar:SeekBar){}
                override fun onStopTrackingTouch(bar:SeekBar){}
            })
        }
        sliders.add(slider)
        row.addView(slider,LinearLayout.LayoutParams(0,dp(48),1f))
        val number=TextView(this).apply {gravity=Gravity.END;typeface=Typeface.MONOSPACE}
        values.add(number)
        row.addView(number,dp(42),-2)
        content.addView(row,-1,-2)
    }
    val dialog=AlertDialog.Builder(this)
        .setTitle("自定义颜色")
        .setView(ScrollView(this).apply {addView(content,-1,-2)})
        .setNegativeButton("取消",null)
        .setPositiveButton("应用颜色"){_,_->OverlayColor.custom(input.text.toString())?.let(onApply)}
        .show()
    val hint=help.text
    fun updatePreview(){
        val color=OverlayColor.custom(input.text.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled=color!=null
        help.text=if(color==null)"请输入六位十六进制色值，如 #3366FF" else hint
        if(color==null)return
        (preview.background as GradientDrawable).apply {
            setColor(color.fill)
            setStroke(dp(1),color.outline)
        }
        preview.setTextColor(color.foreground)
        syncing=true
        for(i in sliders.indices){
            val channel=color.fill ushr (16-i*8) and 255
            sliders[i].progress=channel
            values[i].text=channel.toString()
        }
        syncing=false
    }
    input.doAfterTextChanged { updatePreview() }
    updatePreview()
    return dialog
}
