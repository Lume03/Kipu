package com.kipu.app.feature.accounts.domain.usecase

import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.PurchaseTerms
import com.kipu.app.feature.accounts.domain.model.StatementInstallment
import java.time.Instant
import javax.inject.Inject

class ConfirmCreditPurchase @Inject constructor(
    private val repository: FinancialInstrumentsRepository,
) {
    suspend operator fun invoke(
        cardId: CardId,
        amount: Money,
        merchant: String,
        effectiveAt: Instant = Instant.now(),
        installments: Int = 1,
        operationId: OperationId = OperationId.generate(),
        categoryId: String,
        merchantId: String? = null,
        note: String? = null,
        terms: PurchaseTerms = PurchaseTerms.interestFree(installments),
        processedAt: Instant? = null,
    ): Result<Unit> {
        return repository.confirmCreditPurchaseWithTerms(
            cardId = cardId,
            amount = amount,
            merchant = merchant,
            effectiveAt = effectiveAt,
            terms = terms,
            processedAt = processedAt,
            operationId = operationId,
            categoryId = categoryId,
            merchantId = merchantId,
            note = note,
        )
    }

    suspend fun fromStatement(
        cardId: CardId, amount: Money, merchant: String, effectiveAt: Instant, processedAt: Instant?,
        operationId: OperationId, categoryId: String, merchantId: String?, historical: Boolean, bill: StatementInstallment?,
        sourceDescription: String? = null,
    ) = repository.confirmStatementCreditPurchase(cardId, amount, merchant, effectiveAt, processedAt, operationId,
        categoryId, merchantId, historical, bill, sourceDescription)

    suspend fun reconcileStatementInstallment(
        cardId: CardId, purchaseId: String, amount: Money, bill: StatementInstallment, operationId: OperationId,
    ) = repository.reconcileStatementInstallment(cardId, purchaseId, amount, bill, operationId)

    suspend fun historicalRefund(
        cardId: CardId, purchaseId: String?, amount: Money, effectiveAt: Instant, operationId: OperationId,
    ) = repository.recordHistoricalStatementRefund(cardId, purchaseId, amount, effectiveAt, operationId)
}
