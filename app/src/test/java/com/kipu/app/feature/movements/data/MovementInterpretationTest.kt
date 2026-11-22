package com.kipu.app.feature.movements.data

import com.kipu.app.feature.auth.data.AuthSessionVerifier
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.textDraftTestContext
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MovementInterpretationTest {
    private val parser = LocalRuleParser()
    private val context = textDraftTestContext
    private val consent = mockk<MovementAiConsent> { every { enabled("owner") } returns true }
    private val network = mockk<AuthSessionVerifier> { every { isOnline() } returns true }
    private val api = mockk<MovementAiApi>()
    private val interpreter = MovementInterpretation(parser, consent, network, api)
    private val incomplete = "Pagué treinta por almuerzo con efectivo hoy"
    private val quota = MovementAiQuota(0, 20)

    @Test
    fun completeLocalDraftAndUnsupportedTransferNeverCallQuota() = runTest {
        assertEquals(InterpretationStatus.LOCAL, interpret("Gasté 30 en almuerzo con efectivo").status)
        assertEquals(emptyList<Any>(), interpret("Transferí 30 de BCP a efectivo").drafts)
        assertNoRequests()
    }

    @Test
    fun consentOffNeverCallsQuotaOrModel() = runTest {
        every { consent.enabled("owner") } returns false
        assertEquals(InterpretationStatus.CONSENT_OFF, interpret().status)
        assertNoRequests()
    }

    @Test
    fun picksAlreadyOfferedByLocalRulesDoNotCallQuotaOrModel() = runTest {
        val result = interpret("50 en Tambo con efectivo")
        assertEquals(InterpretationStatus.LOCAL, result.status)
        assertEquals(listOf("food", "home"), result.drafts.single().categoryAlternatives)
        assertNoRequests()
    }

    @Test
    fun rolloutDenialShowsTheReasonWithoutSendingPhrase() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(code = "AI_DISABLED")
        assertEquals(InterpretationStatus.DISABLED, interpret().status)
        coVerify(exactly = 0) { api.parse(any(), any()) }
    }

    @Test
    fun offlineKeepsPartialDraftWithoutRequests() = runTest {
        every { network.isOnline() } returns false
        val result = interpret()
        assertEquals(InterpretationStatus.OFFLINE, result.status)
        assertEquals(parser.parse(incomplete, context), result.drafts)
        assertNoRequests()
    }

    @Test
    fun exhaustedQuotaStopsBeforeSendingPhrase() = runTest {
        val exhausted = quota.copy(used = quota.limit)
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = exhausted, code = "QUOTA_EXHAUSTED")
        val result = interpret()
        assertEquals(InterpretationStatus.QUOTA, result.status)
        assertEquals(exhausted, result.quota)
        assertEquals(parser.parse(incomplete, context), result.drafts)
        coVerify(exactly = 0) { api.parse(any(), any()) }
    }

    @Test
    fun optingOutWhileCheckingQuotaPreventsSendingPhrase() = runTest {
        coEvery { api.quota("owner") } answers {
            every { consent.enabled("owner") } returns false
            MovementAiResponse(quota = quota)
        }
        assertEquals(InterpretationStatus.LOCAL, interpret().status)
        coVerify(exactly = 0) { api.parse(any(), any()) }
    }

    @Test
    fun fallbackFillsMissingAmountAndPreservesKnownFields() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        val expectedRequest = MovementAiRequest(incomplete, context.today.toString(),
            context.categories.map { it.name }, listOf("Efectivo", "Ahorros BCP", "Visa BBVA"), "PEN")
        coEvery { api.parse("owner", expectedRequest) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 30.5, "Hogar", "Ahorros BCP", "2026-11-15", "Otra nota", 0.9)),
            quota.copy(used = 1),
        )
        val result = interpret()
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals(quota.copy(used = 1), result.quota)
        assertEquals(parser.parse(incomplete, context).single().copy(amountMinor = 3050), result.drafts.single())
        assertNull(result.drafts.single().blockingField)
    }

    @Test
    fun quotaRaceFallsBackAndUsesUpdatedCount() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota.copy(used = 19))
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            quota = quota.copy(used = 20), code = "QUOTA_EXHAUSTED",
        )
        val result = interpret()
        assertEquals(InterpretationStatus.QUOTA, result.status)
        assertEquals(20, result.quota?.used)
        assertEquals(parser.parse(incomplete, context), result.drafts)
    }

    private suspend fun interpret(phrase: String = incomplete) =
        interpreter.interpret("owner", phrase, context) { true }

    private fun assertNoRequests() {
        coVerify(exactly = 0) { api.quota(any()) }
        coVerify(exactly = 0) { api.parse(any(), any()) }
    }
}
