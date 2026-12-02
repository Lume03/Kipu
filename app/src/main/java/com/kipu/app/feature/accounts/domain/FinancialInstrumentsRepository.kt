package com.kipu.app.feature.accounts.domain

import com.kipu.app.core.finance.domain.CycleDateBasis
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.feature.plans.domain.model.FreePlanLimits
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.FinancialMovement
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.Card
import com.kipu.app.feature.accounts.domain.model.PurchaseTerms
import com.kipu.app.feature.accounts.domain.model.StatementInstallment
import com.kipu.app.feature.accounts.domain.model.Financing
import com.kipu.app.feature.accounts.domain.model.CardInstallment
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CardPreset
import com.kipu.app.feature.accounts.domain.model.CardMovementDisplay
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.CreditProductReference
import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import com.kipu.app.feature.accounts.domain.model.DebitCard
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface FinancialInstrumentsRepository {
    suspend fun retryFailed(userId: String, commandId: String): Boolean = false
    suspend fun discardLocal(userId: String, commandId: String): Boolean = false

    companion object {
        const val FREE_TIER_MAX_COMPUTABLE_INSTRUMENTS = FreePlanLimits.DEFAULT_INSTRUMENTS
    }

    fun observeEffectiveOpeningMinor(userId: String, accountId: String): Flow<Long?> = flowOf(null)

    // Account operations
    suspend fun createLiquidAccount(account: Account, operationId: OperationId): Result<Account>
    suspend fun recordOpeningAdjustment(accountId: AccountId, correctedAmount: Money, correctedDate: Instant, operationId: OperationId): Result<Unit>
    suspend fun updateAccountAppearance(accountId: AccountId, alias: String, preset: AccountPreset?, colorToken: String?, iconToken: String?, operationId: OperationId, cardLastFour: String? = null): Result<Unit>
    
    // Card operations
    suspend fun updateDebitCardIdentity(cardId: CardId, lastFourDigits: String, operationId: OperationId): Result<Unit> =
        Result.failure(UnsupportedOperationException("Debit card identity updates are unavailable"))
    suspend fun registerDebitCard(card: DebitCard, operationId: OperationId): Result<DebitCard>
    suspend fun registerCreditCard(card: CreditCard, operationId: OperationId): Result<CreditCard>
    suspend fun registerCreditCardWithUsd(card: CreditCard, usdOpeningDebtMinor: Long, operationId: OperationId): Result<CreditCard> =
        Result.failure(UnsupportedOperationException())
    suspend fun adjustCreditOpeningDebt(ownerId: String, targets: Map<CardId, Money>): Result<Unit> =
        Result.failure(UnsupportedOperationException())
    suspend fun updatePersonalTea(cardId: CardId, teaBps: Int?, operationId: OperationId): Result<Unit> =
        Result.failure(UnsupportedOperationException("Personal TEA updates are unavailable"))
    suspend fun updateCreditCardTerms(
        cardId: CardId,
        creditLimitMinorUnits: Long,
        billingDay: Int,
        dueDay: Int,
        lastFourDigits: String? = null,
        alias: String? = null,
        operationId: OperationId = OperationId.generate(),
        closingDayInclusive: Boolean? = null,
        cycleDateBasis: CycleDateBasis? = null,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Credit card term updates are unavailable"))
    suspend fun getCreditProductCatalog(): Result<List<CreditProductReference>> =
        Result.failure(UnsupportedOperationException("Credit-product catalog is unavailable"))
    suspend fun getCreditUtilizationNotifications(cardId: String? = null): Result<List<CreditUtilizationNotification>> =
        Result.failure(UnsupportedOperationException("Shared credit notifications are unavailable"))
    suspend fun updateCardAppearance(cardId: CardId, alias: String?, preset: CardPreset?, colorToken: String?, iconToken: String?, operationId: OperationId): Result<Unit>
    suspend fun deleteUnusedCard(cardId: CardId, operationId: OperationId): Result<Unit>
    suspend fun payCreditCard(
        cardId: CardId,
        sourceAccountId: AccountId,
        paymentAmount: Money,
        effectiveAt: Instant,
        operationId: OperationId = OperationId.generate(),
    ): Result<Unit>
    suspend fun confirmCreditPurchase(
        cardId: CardId,
        amount: Money,
        merchant: String,
        effectiveAt: Instant,
        installments: Int = 1,
        operationId: OperationId = OperationId.generate(),
        categoryId: String,
        merchantId: String? = null,
        note: String? = null,
    ): Result<Unit>

    suspend fun confirmCreditPurchaseWithTerms(
        cardId: CardId,
        amount: Money,
        merchant: String,
        effectiveAt: Instant,
        terms: PurchaseTerms,
        operationId: OperationId = OperationId.generate(),
        categoryId: String,
        merchantId: String? = null,
        note: String? = null,
        processedAt: Instant? = null,
    ): Result<Unit> = if (terms.financing == Financing.INTEREST_FREE) {
        confirmCreditPurchase(cardId, amount, merchant, effectiveAt, terms.installmentsCount, operationId, categoryId, merchantId, note)
    } else Result.failure(UnsupportedOperationException("Financed purchases are unavailable"))

    suspend fun confirmStatementCreditPurchase(
        cardId: CardId, amount: Money, merchant: String, effectiveAt: Instant, processedAt: Instant?,
        operationId: OperationId, categoryId: String, merchantId: String?, historical: Boolean, bill: StatementInstallment?, sourceDescription: String?,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Statement purchases are unavailable"))

    suspend fun reconcileStatementInstallment(
        cardId: CardId, purchaseId: String, amount: Money, bill: StatementInstallment, operationId: OperationId,
    ): Result<Int> = Result.failure(UnsupportedOperationException("Statement installments are unavailable"))

    suspend fun recordHistoricalStatementRefund(
        cardId: CardId, purchaseId: String?, amount: Money, effectiveAt: Instant, operationId: OperationId,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("Historical statement refunds are unavailable"))

    fun observeCardInstallments(cardId: CardId): Flow<List<CardInstallment>> = flowOf(emptyList())
    fun observeUpcomingCardInstallments(userId: String): Flow<List<CardInstallment>> = flowOf(emptyList())

    // Shared lifecycle
    suspend fun instrumentDeletionPreview(instrumentId: String, isCard: Boolean): Result<DeleteOutcome>
    suspend fun deleteInstrument(instrumentId: String, isCard: Boolean, operationId: OperationId): Result<DeleteOutcome>

    suspend fun archiveInstrument(instrumentId: String, isCard: Boolean, operationId: OperationId): Result<Unit>
    suspend fun reactivateInstrument(instrumentId: String, isCard: Boolean, operationId: OperationId): Result<Unit>

    // Queries & Flows (owner-scoped by SessionCoordinator)
    fun observeAccounts(activeOnly: Boolean = false): Flow<List<Account>>
    fun observeAccountById(accountId: AccountId): Flow<Account?>
    fun observeAccountBalance(accountId: AccountId): Flow<Money>
    fun observeCards(activeOnly: Boolean = false): Flow<List<Card>>
    fun observeCardById(cardId: CardId): Flow<Card?>
    fun observeCardDebt(cardId: CardId): Flow<Money>
    fun observeMovementsByAccount(accountId: AccountId): Flow<List<FinancialMovement>>
    fun observeMovementsByCard(cardId: CardId): Flow<List<CardMovementDisplay>> = flowOf(emptyList())
    fun observeActiveComputableCount(): Flow<Int>
    suspend fun getActiveComputableCount(): Int
    suspend fun hasCardWithIdentity(issuer: String, network: CardNetwork, lastFourDigits: String): Boolean

    fun observeSelectedFreeInstrumentIds(): Flow<Set<String>> = flowOf(emptySet())
    suspend fun saveSelectedFreeInstrumentIds(ids: Set<String>): Result<Unit> =
        Result.failure(UnsupportedOperationException("Instrument quota selection is unavailable"))
}

/** Expected deletion outcome from local history. Server sync checks remote history again. */
enum class DeleteOutcome { PHYSICAL, HIDDEN }
