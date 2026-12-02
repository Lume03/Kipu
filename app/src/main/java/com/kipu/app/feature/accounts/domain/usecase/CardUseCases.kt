package com.kipu.app.feature.accounts.domain.usecase

import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.Card
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.DebitCard
import com.kipu.app.feature.plans.domain.VerifiedPlanAccess
import com.kipu.app.feature.plans.domain.FreePlanAccess
import javax.inject.Inject

class RegisterDebitCard @Inject constructor(
    private val repository: FinancialInstrumentsRepository,
) {
    suspend operator fun invoke(
        card: DebitCard,
        operationId: OperationId = OperationId.generate(),
    ): Result<DebitCard> {
        // A debit card is another way to use its existing account, not a new balance.
        if (!Card.isValidLastFourDigits(card.lastFourDigits)) {
            return Result.failure(IllegalArgumentException("Solo se permiten los últimos 4 dígitos numéricos"))
        }

        return repository.registerDebitCard(card, operationId)
    }
}

class RegisterCreditCard @Inject constructor(
    private val repository: FinancialInstrumentsRepository,
    private val planAccess: VerifiedPlanAccess = FreePlanAccess,
) {
    suspend operator fun invoke(
        card: CreditCard,
        operationId: OperationId = OperationId.generate(),
        usdOpeningDebtMinor: Long? = null,
    ): Result<CreditCard> {
        val currentCount = repository.getActiveComputableCount()
        val newCards = if (usdOpeningDebtMinor == null) 1 else 2
        if (currentCount + newCards > FinancialInstrumentsRepository.FREE_TIER_MAX_COMPUTABLE_INSTRUMENTS && !planAccess.isPremiumVerified()) {
            return Result.failure(QuotaExceededException("Límite de instrumentos activos alcanzado para el plan Free (máx. ${FinancialInstrumentsRepository.FREE_TIER_MAX_COMPUTABLE_INSTRUMENTS})"))
        }

        if (!Card.isValidLastFourDigits(card.lastFourDigits)) {
            return Result.failure(IllegalArgumentException("Solo se permiten los últimos 4 dígitos numéricos"))
        }

        if (card.creditLimitMinorUnits < 0) {
            return Result.failure(IllegalArgumentException("La línea de crédito no puede ser negativa"))
        }

        if (card.billingDay !in 1..31) {
            return Result.failure(IllegalArgumentException("El día de corte debe estar entre 1 y 31"))
        }

        if (card.dueDay !in 1..31) {
            return Result.failure(IllegalArgumentException("El día de pago debe estar entre 1 y 31"))
        }

        return if (usdOpeningDebtMinor == null) repository.registerCreditCard(card, operationId)
        else repository.registerCreditCardWithUsd(card, usdOpeningDebtMinor, operationId)
    }
}

class CheckCardDuplicate @Inject constructor(
    private val repository: FinancialInstrumentsRepository,
) {
    suspend operator fun invoke(
        issuer: String,
        network: CardNetwork,
        lastFourDigits: String,
    ): Boolean {
        return repository.hasCardWithIdentity(issuer, network, lastFourDigits)
    }
}

class DeleteUnusedCard @Inject constructor(
    private val repository: FinancialInstrumentsRepository,
) {
    suspend operator fun invoke(
        cardId: CardId,
        operationId: OperationId = OperationId.generate(),
    ): Result<Unit> {
        return repository.deleteUnusedCard(cardId, operationId)
    }
}
