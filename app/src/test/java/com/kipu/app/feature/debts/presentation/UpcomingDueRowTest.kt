package com.kipu.app.feature.debts.presentation

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DueOrigin
import com.kipu.app.feature.debts.domain.model.DueStatus
import com.kipu.app.feature.debts.domain.model.UpcomingDue
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class UpcomingDueRowTest {
    private val today = LocalDate.parse("2026-12-15")

    private fun row(
        origin: DueOrigin,
        title: String,
        type: DebtObligationType = DebtObligationType.PAYABLE,
        number: Int? = 1,
        count: Int = 3,
    ) = UpcomingDue(
        id = "id", origin = origin, destinationId = "dest", title = title, description = null,
        dueDate = today.plusDays(12), outstanding = Money(15_334, Currency.PEN), total = Money(15_334, Currency.PEN),
        status = DueStatus.UPCOMING, obligationType = type, installmentNumber = number, installmentCount = count,
    )

    @Test fun `each row maps to its visual kind`() {
        assertEquals(UpcomingDueKind.CARD_INSTALLMENT, row(DueOrigin.CARD, "Compra · Visa").kind())
        assertEquals(UpcomingDueKind.DEBT_PAYABLE, row(DueOrigin.DEBT, "Préstamo").kind())
        assertEquals(UpcomingDueKind.DEBT_RECEIVABLE, row(DueOrigin.DEBT, "Préstamo", DebtObligationType.RECEIVABLE).kind())
    }

    @Test fun `card row shows the store as title and installment with card below`() {
        val card = row(DueOrigin.CARD, "QA A16 Visa compra · QA A16 Visa")
        assertEquals("QA A16 Visa compra", upcomingDueTitle(card))
        assertEquals("Cuota 1/3 · QA A16 Visa", upcomingDueSubtitle(card))
    }

    @Test fun `debt row says the direction after the installment`() {
        assertEquals("Cuota 2/3 · Por pagar", upcomingDueSubtitle(row(DueOrigin.DEBT, "Préstamo", number = 2)))
        assertEquals("Por cobrar", upcomingDueSubtitle(row(DueOrigin.DEBT, "Préstamo", DebtObligationType.RECEIVABLE, number = null)))
    }

    @Test fun `relative due label covers past today tomorrow and future`() {
        assertEquals("Hace 1 día", relativeDueLabel(today, today.minusDays(1)))
        assertEquals("Hace 3 días", relativeDueLabel(today, today.minusDays(3)))
        assertEquals("Hoy", relativeDueLabel(today, today))
        assertEquals("Mañana", relativeDueLabel(today, today.plusDays(1)))
        assertEquals("En 12 días", relativeDueLabel(today, today.plusDays(12)))
    }
}
