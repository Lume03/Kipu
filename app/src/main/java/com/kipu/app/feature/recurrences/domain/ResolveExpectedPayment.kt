package com.kipu.app.feature.recurrences.domain

import com.kipu.app.core.database.DatabaseTransactionRunner
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.MovementAccountSource
import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.movements.domain.RegisterTransaction
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import com.kipu.app.feature.recurrences.data.sync.RecurrencesSyncScheduler
import com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus
import java.time.Clock
import java.time.LocalDate
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class ResolveExpectedPayment @Inject constructor(
    private val transactionRunner: DatabaseTransactionRunner,
    private val repository: RecurrenceRepository,
    private val store: ExpectedPaymentStore,
    private val generate: GenerateExpectedPayments,
    private val registerTransaction: RegisterTransaction,
    private val confirmCreditPurchase: ConfirmCreditPurchase,
    private val instruments: FinancialInstrumentsRepository,
    private val sync: RecurrencesSyncScheduler,
    private val clock: Clock,
    private val session: SessionCoordinator,
) {
    /** A null amount skips the occurrence. All local financial writes and the link commit together. */
    suspend operator fun invoke(owner: String, payment: ExpectedPayment, amount: Long?, date: LocalDate) {
        require(owner == payment.ownerId)
        val cards = if (amount == null) emptyList() else instruments.observeCards(activeOnly = false).first()
        val accounts = if (amount == null) emptyList() else instruments.observeAccounts(activeOnly = false).first()
        transactionRunner {
            check((session.localAccess.value as? LocalAccess.Available)?.userId == owner)
            val current = requireNotNull(store.get(owner, payment.id)) { "El pago esperado cambió" }
            if (current.status != ExpectedPaymentStatus.EXPECTED) return@transactionRunner
            val rule = requireNotNull(repository.observe(owner, payment.recurrenceId).first())
            check(rule.status == RecurrenceStatus.ACTIVE) { "La recurrencia no está activa" }
            val now = clock.millis()
            if (amount == null) {
                check(store.markSkipped(owner, payment.id, now))
            } else {
                val template = rule.templateTransaction
                fun field(key: String) = template.paymentTemplateValue(key)
                val source = field("source_account_id")
                val category = field("category_id")
                val type = MovementType.valueOf(requireNotNull(field("type")))
                val concept = requireNotNull(field("concept"))
                val operation = paymentOperationId(rule.id, current.dueDate)
                val occurredAt = date.atStartOfDay(LIMA_BUSINESS_ZONE).toInstant()
                val merchant = field("merchant_id")
                val provisionalMerchant = field("merchant_provisional_text")
                val card = cards.filterIsInstance<CreditCard>().firstOrNull { it.id.value == source }
                val movementId = if (card != null && type == MovementType.EXPENSE) {
                    confirmCreditPurchase(
                        cardId = CardId(card.id.value),
                        amount = Money(amount, Currency.valueOf(current.currency)),
                        merchant = provisionalMerchant ?: concept,
                        effectiveAt = occurredAt,
                        operationId = OperationId(operation),
                        categoryId = requireNotNull(category),
                        merchantId = merchant,
                        note = concept,
                    ).getOrThrow()
                    com.kipu.app.feature.accounts.domain.model.stableCreditTransactionId(owner, operation, "purchase")
                } else {
                    val account = accounts.firstOrNull { it.id.value == source }
                    val movementSource = source?.let { MovementAccountSource.of(
                        it, account?.linkedAccountId?.value, account?.preset?.name,
                    ) }
                    when (val result = registerTransaction(RegisterTransactionCommand(
                        idempotencyKey = operation, userId = owner, type = type, amountMinor = amount,
                        currency = current.currency, sourceAccountId = movementSource?.accountId,
                        destinationAccountId = field("destination_account_id"), categoryId = category,
                        merchantId = merchant, merchantProvisionalText = provisionalMerchant,
                        occurredAt = occurredAt.toEpochMilli(), note = concept, ignoreSimilarityWarning = true,
                        stableTransactionId = operation, paymentChannel = movementSource?.paymentChannel,
                    ))) {
                        is RegisterTransactionResult.Success -> result.transaction.id
                        is RegisterTransactionResult.ValidationError -> error(result.message)
                        is RegisterTransactionResult.Conflict -> error(result.message)
                        is RegisterTransactionResult.Failure -> error(result.message)
                        is RegisterTransactionResult.SimilarTransactionWarning -> error("Este pago coincide con otro movimiento")
                    }
                }
                check(store.markAttended(owner, payment.id, movementId, null, now))
            }
            generate(rule)
        }
        sync.scheduleSync(owner)
    }
}
