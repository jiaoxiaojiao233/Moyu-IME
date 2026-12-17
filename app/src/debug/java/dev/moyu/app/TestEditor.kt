package dev.moyu.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.EditText

class TestEditor:Activity() {
    var result:String?=null
    fun selectSample(readonly:Boolean){
        startActivityForResult(Intent(this,SelectionActivity::class.java).apply {
            action=Intent.ACTION_PROCESS_TEXT
            type="text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT,"合成选文")
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY,readonly)
        },21)
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        result=if(resultCode==RESULT_OK)data?.getStringExtra(Intent.EXTRA_PROCESS_TEXT) else null
    }
    lateinit var field:EditText
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        field=EditText(this).apply {setText("Host");setSelection(4)}
        setContentView(field)
        field.requestFocus()
    }
    override fun onWindowFocusChanged(hasFocus:Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus) window.insetsController?.show(android.view.WindowInsets.Type.ime())
    }
}
