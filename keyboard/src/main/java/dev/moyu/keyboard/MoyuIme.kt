package dev.moyu.keyboard

import android.inputmethodservice.InputMethodService
import android.widget.Button

class MoyuIme: InputMethodService() {
    override fun onCreateInputView() = Button(this).apply {
        text = "墨语  ·  切换输入法"
        setOnClickListener { switchToNextInputMethod(false) }
    }
}
