package dev.moyu.core

import org.junit.Assert.*
import org.junit.Test

class AssistantPolicyTest {
    @Test fun sensitiveTextRequiresManualPaste() {
        listOf("123456", "验证码 1234", "OTP", "API_KEY", "Bearer sample", "password", "口令")
            .forEach { assertFalse(AssistantPolicy.canPrefill(it)) }
    }

    @Test fun enforceEditorLimit() {
        assertFalse(AssistantPolicy.canPrefill(" "))
        assertFalse(AssistantPolicy.canPrefill("a".repeat(32001)))
        assertTrue(AssistantPolicy.canPrefill("文".repeat(32000)))
    }

    @Test fun dockUsesRealHeightThenFallback() {
        assertEquals(350, AssistantPolicy.bottomInset(40,350,500,true))
        assertEquals(500, AssistantPolicy.bottomInset(40,0,500,true))
        assertEquals(40, AssistantPolicy.bottomInset(40,0,0,true))
        assertEquals(40, AssistantPolicy.bottomInset(40,350,500,false))
    }
}
