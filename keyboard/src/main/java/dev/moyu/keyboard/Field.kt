package dev.moyu.keyboard

import android.text.InputType.*
import android.view.inputmethod.EditorInfo

enum class Layer { CN, EN, SYMBOL, NUMBER, PHONE }
data class Field(val layer:Layer,val sensitive:Boolean,val action:Int,val label:String,val extra:String,val password:Boolean=false) {
    companion object {
        fun parse(input:Int,options:Int):Field {
            val kind=input and TYPE_MASK_CLASS
            val v=input and TYPE_MASK_VARIATION
            val pass=kind==TYPE_CLASS_NUMBER && v==TYPE_NUMBER_VARIATION_PASSWORD ||
                kind==TYPE_CLASS_TEXT && v in listOf(TYPE_TEXT_VARIATION_PASSWORD,TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,TYPE_TEXT_VARIATION_WEB_PASSWORD)
            val extra=when {
                kind==TYPE_CLASS_NUMBER -> buildString {
                    if(input and TYPE_NUMBER_FLAG_DECIMAL!=0) append('.')
                    if(input and TYPE_NUMBER_FLAG_SIGNED!=0) append('-')
                }
                kind==TYPE_CLASS_DATETIME -> "/:"
                kind!=TYPE_CLASS_TEXT -> ""
                v==TYPE_TEXT_VARIATION_URI -> "/"
                v==TYPE_TEXT_VARIATION_EMAIL_ADDRESS || v==TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "@"
                else -> ""
            }
            val action=if(options and EditorInfo.IME_FLAG_NO_ENTER_ACTION!=0 ||
                kind==TYPE_CLASS_TEXT && input and TYPE_TEXT_FLAG_MULTI_LINE!=0 &&
                options and EditorInfo.IME_MASK_ACTION in listOf(EditorInfo.IME_ACTION_UNSPECIFIED,EditorInfo.IME_ACTION_NONE)) 0
                else options and EditorInfo.IME_MASK_ACTION
            val label=when(action) { 2->"前往";3->"搜索";4->"发送";5->"下一项";6->"完成";7->"上一项";else->"换行" }
            val layer=when(kind) {
                TYPE_CLASS_PHONE->Layer.PHONE
                TYPE_CLASS_NUMBER,TYPE_CLASS_DATETIME->Layer.NUMBER
                else->if(pass||extra!="") Layer.EN else Layer.CN
            }
            return Field(layer,pass || options and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING!=0,action,label,extra,pass)
        }
    }
}
