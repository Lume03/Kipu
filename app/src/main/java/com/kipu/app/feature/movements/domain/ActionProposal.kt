package com.kipu.app.feature.movements.domain

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.navigation.ActionDraft
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import java.time.LocalDate

internal const val MAX_ACTION_AMOUNT_MINOR = 99_999_999_999L

internal enum class UnsupportedActionReason { MIXED, NO_ACTION, OTHER_CURRENCY }

internal sealed interface ActionProposal {
    data class Movements(val drafts: List<MovementDraft>) : ActionProposal
    data class Unsupported(val reason: UnsupportedActionReason) : ActionProposal

    sealed interface Draft : ActionProposal, ActionDraft {
        val currency: Currency
        val amountMinor: Long?
        val confidence: Double?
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

    data class Installments(
        val count: Int? = null,
        val paymentMinor: Long? = null,
        val annualInterestPercent: Double? = null,
        val frequency: LoanFrequency? = null,
        val previouslyPaid: Int? = null,
    )
}
