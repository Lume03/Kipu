package com.kipu.app.feature.movements.data

import com.kipu.app.feature.auth.data.AuthSessionVerifier
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.DraftMerchant
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftStatus
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.SubscriptionFrequency
import com.kipu.app.feature.movements.domain.UnsupportedActionReason
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.textDraftTestContext
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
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
    fun otherCurrencyMovementStopsLocallyWithoutCallingAi() = runTest {
        val result = interpret("Gasté 300 euros en taxi")
        assertEquals(InterpretationStatus.LOCAL, result.status)
        assertEquals(ActionProposal.Unsupported(UnsupportedActionReason.OTHER_CURRENCY), result.proposal)
        assertNoRequests()
    }

    @Test
    fun localCalendarDateSurvivesAiCompletion() = runTest {
        val expected = context.today.minusDays(4)
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 30.0, fecha = context.today.minusDays(1).toString())),
            quota.copy(used = 1),
        )
        val result = interpret("Pagué treinta por almuerzo con efectivo el $expected")
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals(expected, result.drafts.single().date)
    }

    @Test
    fun revokingConsentInFlightKeepsTheLocalMovementDraft() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } coAnswers {
            every { consent.enabled("owner") } returns false
            MovementAiResponse(listOf(MovementAiSuggestion("gasto", 30.0)), quota.copy(used = 1))
        }
        val result = interpret()
        assertEquals(InterpretationStatus.LOCAL, result.status)
        assertNull(result.drafts.single().amountMinor)
    }

    @Test
    fun futureMovementStopsLocallyWithoutCallingAi() = runTest {
        val result = interpret("Gasté 50 en taxi mañana")
        assertEquals(InterpretationStatus.LOCAL, result.status)
        assertEquals(ActionProposal.Unsupported(UnsupportedActionReason.FUTURE_DATE), result.proposal)
        val chat = interpret("Creo que voy a gastar mucho mañana")
        assertEquals(InterpretationStatus.LOCAL, chat.status)
        assertTrue(chat.drafts.isEmpty())
        assertNoRequests()
    }

    @Test
    fun existingEntityMutationsReturnNoActionLocallyWithoutCallingAi() = runTest {
        for (phrase in listOf(
            "puse 200 en mi fondo de emergencia",
            "sube mi presupuesto de comida a 800",
            "elimina mi suscripcion de Netflix",
        )) {
            val result = interpret(phrase)
            assertEquals(InterpretationStatus.LOCAL, result.status)
            assertEquals(ActionProposal.Unsupported(UnsupportedActionReason.NO_ACTION), result.proposal)
        }
        assertNoRequests()
    }

    @Test
    fun unverifiedProductBrandCallsAiEvenWhenProductCategoryIsKnown() = runTest {
        val shopping = context.copy(categories = context.categories + DraftCategory("shopping", "Compras"))
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 850.0, "Compras", null, confianza = 0.9,
                comercio = "Xiomi", comercio_dicho = "xiomi", comercio_sugerido = "Xiaomi", producto = "Celular")),
            quota.copy(used = 1),
        )
        val result = interpret("Compré un celular xiomi por 850", shopping)
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals("Xiaomi", result.drafts.single().merchantSuggestion?.name)
        assertEquals("Celular", result.drafts.single().note)
    }

    @Test
    fun completeLocalMovementAndTransferNeverCallQuota() = runTest {
        assertEquals(InterpretationStatus.LOCAL, interpret("Gasté 30 en almuerzo con efectivo").status)
        val transfer = interpret("Transferí 30 de BCP a efectivo")
        assertEquals(InterpretationStatus.LOCAL, transfer.status)
        assertEquals(ActionProposal.Transfer(Currency.PEN, 3000, "bcp", "cash"), transfer.proposal)
        assertNoRequests()
    }

    @Test
    fun aiAddsASeparateAmountChoiceToACompleteTypedDraft() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 1250.0, monto_alternativo = 12.50)),
            quota.copy(used = 1),
        )
        val draft = interpret("Pagué 1250 en café con efectivo").drafts.single()
        assertEquals(125_000L, draft.amountMinor)
        assertEquals(1_250L, draft.amountAlternativeMinor)
        assertEquals(DraftStatus.REVIEW, draft.status(DraftField.AMOUNT))
    }

    @Test
    fun aFoodDeliveryMerchantDoesNotResolveToTheRideService() = runTest {
        val contextWithUber = context.copy(resolveMerchant = { text, _ ->
            if (text.contains("uber", ignoreCase = true)) DraftMerchant("uber", "Uber", "transport") else null
        })
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 29.9, comercio = "uber its",
                comercio_dicho = "Uber its", comercio_sugerido = "Uber Eats")),
            quota.copy(used = 1),
        )

        val delivery = interpret("Gasté 29.90 por un delivery de pollo en Uber its con efectivo", contextWithUber).drafts.single()
        assertNull(delivery.merchantId)
        assertEquals("Uber Eats", delivery.merchantSuggestion?.name)
        assertEquals("food", delivery.categoryId)
        val ride = interpret("Pagué 29.90 por un taxi en Uber con efectivo", contextWithUber).drafts.single()
        assertEquals("uber", ride.merchantId)
    }

    @Test
    fun compactVideoGameOver600CallsAiWhile299StaysLocal() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 690.0, monto_alternativo = 6.90)),
            quota.copy(used = 1),
        )
        val high = interpret("Gasté 690 por un videojuego de PC con efectivo").drafts.single()
        assertEquals(69_000L, high.amountMinor)
        assertEquals(690L, high.amountAlternativeMinor)

        val normal = interpret("Compré un videojuego digital por 299 hoy con efectivo").drafts.single()
        assertEquals(29_900L, normal.amountMinor)
        assertNull(normal.amountAlternativeMinor)
    }

    @Test
    fun serverAmountChoiceCannotBeAttachedToADifferentLocalAmount() = runTest {
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns MovementAiResponse(
            listOf(MovementAiSuggestion("gasto", 900.0, monto_alternativo = 9.0)),
            quota.copy(used = 1),
        )
        val draft = interpret("Pagué 1250 en café con efectivo").drafts.single()
        assertEquals(125_000L, draft.amountMinor)
        assertNull(draft.amountAlternativeMinor)
    }

    @Test
    fun legacyMovementResponseWithoutNewFieldsStillCompletesReview() = runTest {
        val response = Json.decodeFromString<MovementAiResponse>(
            """{"movimientos":[{"monto":30,"tipo":"gasto","comercio":"Pollito Azul"}],"quota":{"used":1,"limit":20}}""",
        )
        val suggestion = response.movimientos.single()
        assertNull(suggestion.comercio_dicho)
        assertNull(suggestion.comercio_sugerido)
        coEvery { api.quota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.parse("owner", any()) } returns response
        val draft = interpret().drafts.single()
        assertEquals("merchant", draft.merchantId)
        assertNull(draft.merchantSuggestion)
    }

    @Test
    fun actionFallbackFillsOnlyMissingFieldsAndSendsTypedCatalog() = runTest {
        val phrase = "Pagué 800 de mi Visa"
        val action = Json.decodeFromString<ActionAiResponse>(
            """{"accion":"transferencia","transferencia":{"monto":1,"cuenta_origen":"Efectivo","nota":"Pago al cierre"},"quota":{"used":1,"limit":20}}""",
        )
        assertNull(action.motivo)
        assertNull(action.transferencia?.cuenta_destino)
        assertNull(action.meta)
        coEvery { api.actionQuota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.interpretAction("owner", any()) } returns action
        val result = interpret(phrase)
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals(
            ActionProposal.Transfer(Currency.PEN, 80_000, destinationId = "visa",
                note = "Pago al cierre", destinationIsCard = true),
            result.proposal,
        )
        coVerify(exactly = 1) {
            api.interpretAction("owner", match {
                it.texto == phrase && ActionAiAccount("Visa BBVA", "tarjeta_credito") in it.cuentas_detalle.orEmpty()
            })
        }
        coVerify(exactly = 0) { api.parse(any(), any()) }
    }

    @Test
    fun missingActionFieldsRespectConsentNetworkAndQuota() = runTest {
        val phrase = "Pagué mi tarjeta"
        every { consent.enabled("owner") } returns false
        assertEquals(InterpretationStatus.CONSENT_OFF, interpret(phrase).status)
        every { consent.enabled("owner") } returns true
        every { network.isOnline() } returns false
        assertEquals(InterpretationStatus.OFFLINE, interpret(phrase).status)
        assertNoRequests()

        every { network.isOnline() } returns true
        coEvery { api.actionQuota("owner") } returns MovementAiResponse(quota = MovementAiQuota(20, 20))
        val result = interpret(phrase)
        assertEquals(InterpretationStatus.QUOTA, result.status)
        assertEquals(ActionProposal.Transfer(Currency.PEN, destinationId = "visa", destinationIsCard = true), result.proposal)
        coVerify(exactly = 1) { api.actionQuota("owner") }
        coVerify(exactly = 0) { api.interpretAction(any(), any()) }
    }

    @Test
    fun actionMappingDoesNotAssignIdsWhenCatalogNamesRepeat() {
        val duplicate = context.copy(
            accounts = context.accounts + context.accounts.first().copy(id = "other-cash"),
            categories = context.categories + context.categories.first().copy(id = "other-food"),
        )
        val goal = ActionAiResponse("meta", meta = ActionAiGoal(nombre = "Viaje", monto_objetivo = 100.0,
            cuenta = "Efectivo"))
        val budget = ActionAiResponse("presupuesto", presupuesto = ActionAiBudget(
            categorias = listOf("Alimentación", "Transporte", "Transporte"), limite = 25.0, periodo = "semanal",
        ))
        val proposedGoal = goal.toProposal(ActionProposal.Goal(Currency.PEN), duplicate, duplicate.accounts,
            Currency.PEN, "Ahorrar para viaje con efectivo") as ActionProposal.Goal
        assertNull(proposedGoal.accountId)
        val proposedBudget = budget.toProposal(ActionProposal.Budget(Currency.PEN), duplicate, duplicate.accounts,
            Currency.PEN, "Presupuesto para comida y taxi") as ActionProposal.Budget
        assertEquals(listOf("transport"), proposedBudget.categoryIds)
    }

    @Test
    fun actionFallbackDoesNotAddCategoriesToALocallyResolvedBudget() = runTest {
        val phrase = "Presupuesto para taxi"
        coEvery { api.actionQuota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.interpretAction("owner", any()) } returns ActionAiResponse(
            "presupuesto",
            presupuesto = ActionAiBudget(limite = 150.0, categorias = listOf("Alimentación"), periodo = "mensual"),
            quota = quota.copy(used = 1),
        )
        val result = interpret(phrase)
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals(
            ActionProposal.Budget(Currency.PEN, 15_000, "taxi", listOf("transport"), BudgetPeriodType.MONTHLY),
            result.proposal,
        )
    }

    @Test
    fun subscriptionFallbackKeepsTheLocalAmountAndUsesTheSharedActionQuota() = runTest {
        val phrase = "Mi suscripción de Netflix es 45"
        coEvery { api.actionQuota("owner") } returns MovementAiResponse(quota = quota)
        coEvery { api.interpretAction("owner", any()) } returns Json.decodeFromString<ActionAiResponse>(
            """{"accion":"suscripcion","suscripcion":{"comercio":"Netflix","comercio_dicho":"Netflix","monto":1,
                "frecuencia":"mensual","intervalo":1},"quota":{"used":1,"limit":20}}""",
        )
        val result = interpret(phrase)
        val subscription = result.proposal as ActionProposal.Subscription
        assertEquals(InterpretationStatus.AI, result.status)
        assertEquals(quota.copy(used = 1), result.quota)
        assertEquals("Netflix", subscription.merchant?.name)
        assertEquals(4_500L, subscription.amountMinor)
        assertEquals(SubscriptionFrequency.MONTHLY, subscription.cadence?.frequency)
        coVerify(exactly = 1) { api.actionQuota("owner") }
        coVerify(exactly = 1) { api.interpretAction("owner", any()) }
        coVerify(exactly = 0) { api.parse(any(), any()) }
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
    fun keepsTheExplicitNoteWhenAiAlsoIdentifiesAProduct() {
        val phrase = "Hoy gasté 10.51 soles en Alimentación con efectivo, nota QA IA Merienda"
        val draft = interpreter.mergeMovementSuggestions(
            phrase, phrase, context, context.accounts, Currency.PEN, emptyList(),
            listOf(MovementAiSuggestion(
                "gasto", 10.51, "Alimentación", nota = "QA IA Merienda", producto = "merienda",
            )),
        ).single()

        assertEquals("QA IA Merienda", draft.note)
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
        coVerify(exactly = 0) { api.actionQuota(any()) }
        coVerify(exactly = 0) { api.interpretAction(any(), any()) }
    }
}
