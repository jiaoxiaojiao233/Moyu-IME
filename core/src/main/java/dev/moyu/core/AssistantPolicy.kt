package dev.moyu.core

object AssistantPolicy {
    private val sensitive = Regex(
        """验证码|密码|口令|password|otp|verification code|api[_ -]?key|bearer\s+|sk-[a-z\d_-]{12,}|^\s*\d{4,8}\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun canPrefill(text: String): Boolean =
        text.length in 1..32000 && text.isNotBlank() && !sensitive.containsMatchIn(text)

    fun bottomInset(system: Int, ime: Int, fallback: Int, enabled: Boolean): Int =
        if (!enabled) system else maxOf(system, if (ime > 0) ime else fallback)
}
