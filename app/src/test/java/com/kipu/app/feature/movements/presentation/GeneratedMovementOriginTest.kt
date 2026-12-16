package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.Transaction
import com.kipu.app.feature.movements.domain.model.TransactionItem
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeneratedMovementOriginTest {
    private val openedOn = LocalDate.of(2026, 12, 15)
    private val occurredAt = openedOn.atStartOfDay(ZoneId.of("America/Lima")).toInstant().toEpochMilli()

    private fun item(
        type: MovementType = MovementType.INCOME,
        operationKind: String? = "DEBT_DISBURSEMENT",
        legacyKind: String? = "DEBT_DISBURSEMENT",
        note: String? = "Préstamo recibido: QA A16 Prestamo cuotas",
        cardId: String? = null,
        categoryId: String? = null,
    ) = TransactionItem(
        Transaction(
            id = "tx-1", userId = "user", type = type, amountMinor = 60_000, currency = "PEN",
            sourceAccountId = "acc-1", categoryId = categoryId, legacyKind = legacyKind, occurredAt = occurredAt,
            note = note, operationKind = operationKind, cardId = cardId,
        ),
    )

    private fun debt(id: String, name: String, type: DebtObligationType = DebtObligationType.PAYABLE,
                     principal: Long = 60_000, opened: LocalDate = openedOn) = DebtSummary(
        debtId = id, userId = "user", obligationType = type, counterpartyName = name, principalMinor = principal,
        remainingPrincipalMinor = principal, currencyCode = "PEN", openedOn = opened, dueDate = null,
        reminderLeadDays = null, notes = null, status = DebtLifecycleStatus.ACTIVE, syncState = "SYNCED", revision = 1,
    )

    @Test
    fun `debt income explains the debt and links to it`() {
        val origin = generatedMovementOrigin(item())!!
        assertEquals(
            "Este ingreso lo creó la deuda «QA A16 Prestamo cuotas». Para cambiarlo, edita la deuda.",
            origin.explanation,
        )
        assertEquals("Ver deuda", origin.actionLabel)
        assertEquals(GeneratedMovementLink.Debt("QA A16 Prestamo cuotas"), origin.link)
    }

    @Test
    fun `given loan expense explains the debt`() {
        val origin = generatedMovementOrigin(item(type = MovementType.EXPENSE, note = "Préstamo entregado: Ana"))!!
        assertEquals(
            "Este gasto lo creó el préstamo que entregaste a «Ana». Para cambiarlo, edita la deuda.",
            origin.explanation,
        )
        assertEquals(GeneratedMovementLink.Debt("Ana"), origin.link)
    }

    @Test
    fun `card payment links to its card`() {
        val origin = generatedMovementOrigin(item(type = MovementType.TRANSFER, operationKind = "CARD_PAYMENT",
            legacyKind = null, note = null, cardId = "card-1"))!!
        assertEquals("Ver tarjeta", origin.actionLabel)
        assertEquals(GeneratedMovementLink.Card("card-1"), origin.link)
    }

    @Test
    fun `opening balance links to its account`() {
        val origin = generatedMovementOrigin(item(operationKind = null, legacyKind = "OPENING", note = null))!!
        assertEquals(GeneratedMovementLink.Account("acc-1"), origin.link)
    }

    @Test
    fun `editable movement has no generated origin`() {
        assertNull(generatedMovementOrigin(item(type = MovementType.EXPENSE, operationKind = null, legacyKind = null,
            note = null, categoryId = "cat")))
    }

    @Test
    fun `debt settlement keeps its own actions`() {
        assertNull(generatedMovementOrigin(item(type = MovementType.EXPENSE, operationKind = "DEBT_PAYMENT",
            legacyKind = null, note = null)))
    }

    @Test
    fun `disbursement matches the single debt with that counterparty`() {
        val debts = listOf(debt("d1", "QA A16 Prestamo cuotas"), debt("d2", "Otro"),
            debt("d3", "QA A16 Prestamo cuotas", type = DebtObligationType.RECEIVABLE))
        assertEquals("d1", matchDisbursementDebt(item(), debts))
    }

    @Test
    fun `homonymous debts are told apart by principal and date`() {
        val debts = listOf(debt("d1", "Ana", principal = 10_000), debt("d2", "Ana"),
            debt("d3", "Ana", opened = openedOn.minusDays(3)))
        assertEquals("d2", matchDisbursementDebt(item(note = "Préstamo recibido: Ana"), debts))
    }

    @Test
    fun `ambiguous or missing debt is not guessed`() {
        assertNull(matchDisbursementDebt(item(note = "Préstamo recibido: Ana"), listOf(debt("d1", "Ana"), debt("d2", "Ana"))))
        assertNull(matchDisbursementDebt(item(note = "Préstamo recibido: Ana"), emptyList()))
    }

    @Test
    fun `entry menu restores voice, phrase, form, recurrence order`() {
        assertEquals(
            listOf(MovementEntryOption.VOICE, MovementEntryOption.WRITE, MovementEntryOption.FORM, MovementEntryOption.RECURRENCE),
            movementEntryOptions(recurrenceAvailable = true),
        )
        assertEquals(
            listOf(MovementEntryOption.VOICE, MovementEntryOption.WRITE, MovementEntryOption.FORM),
            movementEntryOptions(recurrenceAvailable = false),
        )
    }
}
