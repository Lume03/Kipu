package com.kipu.app.feature.assistant

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class AssistantProposalGuidanceTest {
    private val cash = DraftAccount("cash", "Efectivo", Currency.PEN)
    private val credit = DraftAccount("credit", "Visa", Currency.PEN, isCredit = true)
    private val transport = DraftAccount("transport", "Metropolitano", Currency.PEN, accountType = AccountType.TRANSPORT_CARD)
    private val usd = DraftAccount("usd", "Dólares", Currency.USD)
    private val accounts = listOf(cash, credit, transport, usd)
    private val draft = MovementDraft(amountMinor = 3000, date = LocalDate.of(2026, 12, 1), currency = Currency.PEN)

    @Test fun asksForOneMissingFieldAndStopsAfterTwoAnswers() {
        val guidance = ProposalGuidance("Gasté 30")
        val first = nextProposalQuestion(listOf(draft), accounts, Currency.PEN, guidance)
        assertEquals(FollowUpField.ACCOUNT, first?.field)
        assertEquals(listOf("cash", "credit", "transport"), first?.options?.map { it.id })
        val waitingForAccount = guidance.copy(question = first)
        assertNull(waitingForAccount.answer("usd"))
        val answered = requireNotNull(waitingForAccount.answer("cash"))

        val withAccount = draft.copy(accountId = "cash")
        val second = nextProposalQuestion(listOf(withAccount), accounts, Currency.PEN, answered)
        assertEquals(FollowUpField.MERCHANT, second?.field)
        assertTrue(second?.options.orEmpty().isEmpty())
        val waitingForMerchant = answered.copy(question = second)
        assertNull(waitingForMerchant.answer("  "))
        assertNull(waitingForMerchant.answer("x".repeat(61)))
        val complete = requireNotNull(waitingForMerchant.answer("  Chifa Central  "))
        assertEquals("Chifa Central", complete.answers.last().value)
        assertEquals("Gasté 30", complete.originalPhrase)
        assertNull(nextProposalQuestion(listOf(draft), accounts, Currency.PEN, complete))
    }

    @Test fun incomeChipsExcludeCreditAndTransportAccounts() {
        val question = nextProposalQuestion(listOf(draft.copy(type = MovementType.INCOME)), accounts, Currency.PEN,
            ProposalGuidance("Me ingresaron 30"))
        assertEquals(listOf("cash"), question?.options?.map { it.id })
        assertEquals(true, question?.income)
        assertNull(nextProposalQuestion(listOf(draft.copy(accountId = "cash", merchantId = "tambo")), accounts,
            Currency.PEN, ProposalGuidance("Gasté 30 en Tambo")))
    }

    @Test fun receiptItemsRetainOrderExactCentsAndFractionalQuantities() {
        val json = agentJson.decodeFromString<JsonObject>(
            """{"tipo":"propuesta_accion","accion":"movimientos","resumen":"Boleta","movimientos":[{"tipo":"gasto","monto":12}],
                "boleta":{"moneda":"PEN","medio_pago":null,"items":[
                    {"description":"Café","quantity":0.125,"amount_minor":1300},
                    {"description":"Descuento","quantity":1,"amount_minor":-100}]}}"""
        )
        val action = (json.toBlock(emptyMap()) as AssistantBlock.Proposal).action as AssistantAction.Creation
        assertEquals(listOf(MovementLineItem("Café", 0.125, 1300), MovementLineItem("Descuento", 1.0, -100)), action.receipt?.items)
        assertNull(action.payload.movimientos?.single()?.nota)
    }
}
