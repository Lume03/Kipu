package com.kipu.app.feature.assistant.presentation

import com.kipu.app.feature.assistant.domain.AssistantError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantOfflineTest {
    @Test fun sendDisablesOfflineAndRecoversEvenDuringMerchantFollowUp() {
        assertFalse(assistantCanSend(AssistantError.OFFLINE, merchantAnswer = false, sending = false))
        assertFalse(assistantCanSend(AssistantError.OFFLINE, merchantAnswer = true, sending = false))
        assertTrue(assistantCanSend(null, merchantAnswer = true, sending = false))
        assertFalse(assistantCanSend(null, merchantAnswer = true, sending = true))
    }
}
