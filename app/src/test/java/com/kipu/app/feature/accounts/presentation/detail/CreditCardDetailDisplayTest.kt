package com.kipu.app.feature.accounts.presentation.detail

import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.FinancialMovement
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.MovementId
import com.kipu.app.core.finance.domain.model.MovementKind
import com.kipu.app.core.finance.domain.model.MovementStatus
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.CardMovementDisplay
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.presentation.enrichCardMovementInstallments
import com.kipu.app.testing.cardInstallmentFixture
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CreditCardDetailDisplayTest {
    private val userId = UserId.generate()

    private fun creditCard(archived: Boolean = false) = CreditCard(
        id = CardId.generate(),
        userId = userId,
        alias = "Visa BCP",
        issuer = "BCP",
        network = CardNetwork.VISA,
        lastFourDigits = "1234",
        currency = Currency.PEN,
        creditLimitMinorUnits = 500_000L,
        billingDay = 20,
        dueDay = 10,
        isArchived = archived,
    )

    private fun movementDisplay(
        id: String,
        cardId: CardId,
        kind: MovementKind = MovementKind.CREDIT_PURCHASE,
        installmentCount: Int? = null,
    ) = CardMovementDisplay(
        movement = FinancialMovement(
            id = MovementId(id),
            operationId = OperationId.generate(),
            sequence = 0,
            userId = userId,
            kind = kind,
            amountMinorUnits = 120_00L,
            currency = Currency.PEN,
            accountId = null,
            cardId = cardId,
            effectiveAt = Instant.parse("2026-10-10T12:00:00Z"),
            status = MovementStatus.POSTED,
            reversesMovementId = null,
            adjustsMovementId = null,
            createdAt = Instant.parse("2026-10-10T12:00:00Z"),
        ),
        installmentCount = installmentCount,
    )

    @Test
    fun `archived zero-debt credit card resolves summary even when dashboard omits it`() {
        val archived = creditCard(archived = true)

        val resolvedWithObserved = resolveCreditCardSummary(
            card = archived,
            dashboardSummaries = emptyList(),
            dashboardHasError = false,
            observedDebt = Money(0L, Currency.PEN),
        )
        assertNotNull(resolvedWithObserved)
        assertEquals(0L, resolvedWithObserved!!.debt.minorUnits)
        assertEquals(500_000L, resolvedWithObserved.availableCredit.minorUnits)
        assertEquals(0.0, resolvedWithObserved.utilizationPercentage, 0.0)

        val resolvedBeforeEmission = resolveCreditCardSummary(
            card = archived,
            dashboardSummaries = emptyList(),
            dashboardHasError = false,
            observedDebt = null,
        )
        assertNull("an archived debt that is not observed yet or failed is not zero", resolvedBeforeEmission)

        val nonZero = resolveCreditCardSummary(
            card = archived,
            dashboardSummaries = emptyList(),
            dashboardHasError = false,
            observedDebt = Money(12_345L, Currency.PEN),
        )
        assertEquals(12_345L, nonZero!!.debt.minorUnits)

        val activeMissing = resolveCreditCardSummary(
            card = creditCard(archived = false),
            dashboardSummaries = emptyList(),
            dashboardHasError = false,
            observedDebt = null,
        )
        assertNull(activeMissing)
    }

    @Test
    fun `card movement badge reflects actual installment count and hides badge when unknown`() {
        val card = creditCard()
        val rawMovements = listOf(
            movementDisplay("00000000-0000-4000-8000-000000000012", card.id, MovementKind.CREDIT_PURCHASE),
            movementDisplay("00000000-0000-4000-8000-000000000001", card.id, MovementKind.CREDIT_PURCHASE),
            movementDisplay("00000000-0000-4000-8000-0000000000ff", card.id, MovementKind.CREDIT_PURCHASE),
            movementDisplay("00000000-0000-4000-8000-0000000000a1", card.id, MovementKind.CARD_PAYMENT_LIABILITY),
        )
        val installments = listOf(
            cardInstallmentFixture("i-12-1", LocalDate.of(2026, 11, 10)).copy(
                cardId = card.id,
                purchaseId = "00000000-0000-4000-8000-000000000012",
                installmentsCount = 12,
            ),
            cardInstallmentFixture("i-1-1", LocalDate.of(2026, 11, 10)).copy(
                cardId = card.id,
                purchaseId = "00000000-0000-4000-8000-000000000001",
                installmentsCount = 1,
            ),
        )

        val enriched = enrichCardMovementInstallments(rawMovements, installments)
        val badgesById = enriched.associate { it.movement.id.value to cardMovementBadgeText(it) }

        assertEquals("12 cuotas", badgesById["00000000-0000-4000-8000-000000000012"])
        assertEquals("1 cuota", badgesById["00000000-0000-4000-8000-000000000001"])
        assertNull(badgesById["00000000-0000-4000-8000-0000000000ff"])
        assertEquals("Abono a la deuda", badgesById["00000000-0000-4000-8000-0000000000a1"])
    }
}
