package dev.moyu.app

import android.app.Activity
import android.os.Bundle
import android.widget.EditText

class TestEditor:Activity() {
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
