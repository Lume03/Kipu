package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.navigation.ActionDraft
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import java.time.LocalDate

internal const val MAX_ACTION_AMOUNT_MINOR = 99_999_999_999L

internal enum class UnsupportedActionReason { MIXED, NO_ACTION, OTHER_CURRENCY, FUTURE_DATE }

internal sealed interface ActionProposal {
    data class Movements(val drafts: List<MovementDraft>) : ActionProposal
    data class Unsupported(val reason: UnsupportedActionReason) : ActionProposal

    sealed interface Draft : ActionProposal, ActionDraft {
        val currency: Currency
        val amountMinor: Long?
        val confidence: Double?
        val merchant: DraftMerchant? get() = null
        val merchantSuggestion: DraftMerchantSuggestion? get() = null
    }

    data class Transfer(
        override val currency: Currency,
        override val amountMinor: Long? = null,
        val originId: String? = null,
        val destinationId: String? = null,
        val date: LocalDate? = null,
        val note: String? = null,
        override val confidence: Double? = null,
        val destinationIsCard: Boolean = false,
    ) : Draft

    data class Goal(
        override val currency: Currency,
        override val amountMinor: Long? = null,
        val name: String? = null,
        val deadline: LocalDate? = null,
        val ideaKey: String? = null,
        val accountId: String? = null,
        override val confidence: Double? = null,
    ) : Draft

    data class Budget(
        override val currency: Currency,
        override val amountMinor: Long? = null,
        val name: String? = null,
        val categoryIds: List<String> = emptyList(),
        val period: BudgetPeriodType? = null,
        val start: LocalDate? = null,
        override val confidence: Double? = null,
    ) : Draft

    data class Debt(
        override val currency: Currency,
        override val amountMinor: Long? = null,
        val direction: DebtObligationType? = null,
        val counterparty: String? = null,
        val dueDate: LocalDate? = null,
        val accountId: String? = null,
        val installments: Installments? = null,
        override val confidence: Double? = null,
        val note: String? = null,
    ) : Draft

    data class Subscription(
        override val currency: Currency,
        override val amountMinor: Long? = null,
        override val merchant: DraftMerchant? = null,
        override val merchantSuggestion: DraftMerchantSuggestion? = null,
        val approximate: Boolean = false,
        val accountId: String? = null,
        val accountIsCredit: Boolean = false,
        val categoryId: String? = null,
        val concept: String? = null,
        val cadence: SubscriptionCadence? = null,
        val nextDueDate: LocalDate? = null,
        val income: Boolean = false,
        val paidOn: LocalDate? = null,
        override val confidence: Double? = null,
    ) : Draft

    data class CreditInstallmentPurchase(
        override val currency: Currency,
        override val amountMinor: Long? = null,
        val installments: Int? = null,
        val interestFree: Boolean = false,
        val teaPercentText: String? = null,
        val cardId: String? = null,
        val nonCreditAccount: String? = null,
        override val merchant: DraftMerchant? = null,
        override val merchantSuggestion: DraftMerchantSuggestion? = null,
        val merchantSuggestedDomain: String? = null,
        val categoryId: String? = null,
        val date: LocalDate? = null,
        val note: String? = null,
        override val confidence: Double? = null,
    ) : Draft

    data class Installments(
        val count: Int? = null,
        val paymentMinor: Long? = null,
        val annualInterestPercent: Double? = null,
        val frequency: LoanFrequency? = null,
        val previouslyPaid: Int? = null,
    )
}

internal enum class SubscriptionFrequency(val formValue: String) {
    WEEKLY("WEEKLY"), MONTHLY("MONTHLY"), ANNUALLY("ANNUALLY"),
    DAYS("CUSTOM"), WEEKS("CUSTOM"), MONTHS("CUSTOM"),
}

internal data class SubscriptionCadence(
    val frequency: SubscriptionFrequency,
    val interval: Int = 1,
    val dayOfMonth: Int? = null,
) {
    val customUnit: String? get() = when (frequency) {
        SubscriptionFrequency.DAYS -> "DAY"
        SubscriptionFrequency.WEEKS -> "WEEK"
        SubscriptionFrequency.MONTHS -> "MONTH"
        else -> null
    }
}
