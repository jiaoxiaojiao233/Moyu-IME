package dev.moyu.keyboard

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.*
import android.widget.FrameLayout

/** Public attached-dialog window, following Android's IME options-dialog token pattern.
 * ALT_FOCUSABLE_IM gives this window focus without replacing the host IME connection.
 * The same keyboard root is moved here; no duplicate decoder or keyboard is created. */
internal class QuestionWindow(
    private val holder:FrameLayout,private val content:View,
    private val onDismissed:()->Unit
) {
    private var dialog:Dialog?=null
    fun show(editor:View) {
        if(dialog!=null)return
        val token=checkNotNull(holder.windowToken)
        val d=Dialog(holder.context,android.R.style.Theme_Material_NoActionBar)
        val w=checkNotNull(d.window)
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        w.attributes=w.attributes.apply {
            this.token=token;type=WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            gravity=Gravity.BOTTOM;width=-1;height=-2
        }
        w.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        holder.minimumHeight=content.height
        holder.removeView(content)
        dialog=d
        try {
            d.setContentView(content)
            d.setOnDismissListener {close();onDismissed()}
            d.show();w.setLayout(-1,-2);editor.requestFocus()
        }
        catch(e:RuntimeException) {close();throw e}
    }
    fun close() {
        val d=dialog?:return
        dialog=null;d.setOnDismissListener(null)
        (content.parent as? ViewGroup)?.removeView(content)
        holder.addView(content,FrameLayout.LayoutParams(-1,-2))
        holder.minimumHeight=0
        d.dismiss()
    }
}
