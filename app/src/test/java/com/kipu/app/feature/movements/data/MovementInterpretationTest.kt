package com.kipu.app.feature.movements.data

import com.kipu.app.feature.auth.data.AuthSessionVerifier
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.DraftMerchant
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.textDraftTestContext
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun onlyAccountOrOptionalDateAndNoteNeverCallAi() = runTest {
        val storeContext = context.copy(
            categories = context.categories + DraftCategory("convenience", "Tiendas de conveniencia"),
            resolveMerchant = { _, _ -> DraftMerchant("tambo", "", "convenience") },
        )
        val accountMissing = interpret("50 en Tambo", storeContext)
        assertEquals(DraftField.ACCOUNT, accountMissing.drafts.single().blockingField)
        assertEquals("convenience", accountMissing.drafts.single().categoryId)
        assertEquals(InterpretationStatus.LOCAL, accountMissing.status)
        val optionsReady = interpret("50 en Tambo con efectivo", storeContext)
        assertEquals(context.today, optionsReady.drafts.single().date)
        assertEquals("", optionsReady.drafts.single().note)
        assertEquals(InterpretationStatus.LOCAL, optionsReady.status)
        assertNoRequests()
    }

    @Test
    fun missingCategoryStartsAiAndKeepsKnownAmountAndAccount() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 30.0, "Alimentación", null, confianza = 0.9)),
            quota.copy(used = 1),
        )
        var started = false
        val result = interpret("Gasté 30 en empanadas con efectivo", onRequestingAi = { started = true })
        assertTrue(started)
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals("food", result.drafts.single().categoryId)
        assertEquals("cash", result.drafts.single().accountId)
    }

    @Test
    fun aiFillsTheCategoryWithoutReplacingTheProposedMerchant() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 25.0, "Alimentación", null, confianza = 0.9)),
            quota.copy(used = 1),
        )
        val result = interpret("Gasté 25 en Yopo")
        val draft = result.drafts.single()
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals("Yopo", draft.merchantProvisionalText)
        assertNull(draft.merchantId)
        assertNull(draft.accountId)
        assertEquals("food", draft.categoryId)
    }

    @Test
    fun aiSeparatesAnUnknownProductAndOffersOnlyTheBrandForDiscovery() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 1.0, "Compras", null, confianza = 0.9,
                comercio = "Nimbus", producto = "maleta")), quota.copy(used = 1),
        )
        val shopping = context.copy(categories = context.categories + DraftCategory("shopping", "Compras"))
        val result = interpret("Gasté 179 en una maleta Nimbus", shopping)
        assertEquals(InterpretationStatus.AI, result.status)
        val draft = result.drafts.single()
        assertEquals(17900L, draft.amountMinor)
        assertEquals("Nimbus", draft.merchantProvisionalText)
        assertNull(draft.merchantId)
        assertEquals("Maleta", draft.note)
        assertEquals("shopping", draft.categoryId)
    }

    @Test
    fun missingTypeCanBeFilledWhenAmountAndGeneralCategoryAreKnown() = runTest {
        val neutralContext = context.copy(categories = context.categories + DraftCategory("other", "Varios"))
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("ingreso", 30.0, "Varios", null, confianza = 0.9)),
            quota.copy(used = 1),
        )
        val result = interpret("30 en Varios con efectivo", neutralContext)
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals(MovementType.INCOME, result.drafts.single().type)
        assertTrue(result.drafts.single().typeIdentified)
    }

    @Test
    fun unusableProviderResponseLeavesLocalDraftWithoutQuotaBadge() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(quota = quota.copy(used = 1))
        val result = interpret()
        assertEquals(InterpretationStatus.UNAVAILABLE, result.status)
        assertEquals(parser.parse(incomplete, context), result.drafts)
        assertNull(result.quota)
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
        assertNull(result.quota)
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
    fun quotaRaceFallsBackWithoutExposingCounter() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota.copy(used = 19))
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            quota = quota.copy(used = 20), code = "QUOTA_EXHAUSTED",
        )
        val result = interpret()
        assertEquals(InterpretationStatus.QUOTA, result.status)
        assertNull(result.quota)
        assertEquals(parser.parse(incomplete, context), result.drafts)
    }

    private suspend fun interpret(
        phrase: String = incomplete,
        draftContext: MovementDraftContext = context,
        onRequestingAi: () -> Unit = {},
    ) = interpreter.interpret("owner", phrase, draftContext, onRequestingAi) { true }

    private fun assertNoRequests() {
        coVerify(exactly = 0) { api.quota(any()) }
        coVerify(exactly = 0) { api.parse(any(), any()) }
    }
}
