package com.kipu.app.feature.debts.presentation

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.calculateFixedInstallmentLoan
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtOpeningMode
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class DebtAccountOption(
    val id: String,
    val name: String,
    val currencyCode: String,
    val balanceMinor: Long? = null,
    val effectiveAccountId: String = id,
    val sharedWith: String? = null,
    val type: String = "BANK",
    val presetId: String? = null,
    val linkedAccountId: String? = null,
    val cardLastFour: String? = null,
)

internal fun debtAccountOptions(entities: List<AccountEntity>, balances: Map<String, Long>): List<DebtAccountOption> {
    val eligible = entities.filterNot { it.type in setOf("GOALS_VIRTUAL", "CREDIT_LIABILITY") }
    val byId = eligible.associateBy { it.id }
    return eligible.mapNotNull { account ->
        val parent = account.linkedAccountId?.let { byId[it] ?: return@mapNotNull null }
        if (parent != null && (parent.currency != account.currency || parent.linkedAccountId != null)) return@mapNotNull null
        val effectiveId = parent?.id ?: account.id
        DebtAccountOption(
            id = account.id,
            name = account.alias,
            currencyCode = account.currency,
            balanceMinor = balances[effectiveId],
            effectiveAccountId = effectiveId,
            sharedWith = parent?.alias,
            type = account.type,
            presetId = account.presetId,
            linkedAccountId = account.linkedAccountId,
            cardLastFour = account.cardLastFour,
        )
    }
}

internal fun selectorUuidFor(rawId: String): String =
    runCatching { UUID.fromString(rawId).toString() }
        .getOrElse { UUID.nameUUIDFromBytes(rawId.toByteArray()).toString() }

private val SELECTOR_PLACEHOLDER_USER_ID = UserId("00000000-0000-4000-8000-000000000000")

internal fun DebtAccountOption.toSelectorAccount(): Account? {
    val currency = runCatching { Currency.fromCode(currencyCode) }.getOrNull() ?: return null
    val safeAlias = name.trim().ifBlank { "Cuenta" }.take(80)
    val selectorId = AccountId(selectorUuidFor(id))
    val parsedType = runCatching { AccountType.valueOf(type) }.getOrDefault(AccountType.BANK)
    val parsedPreset = AccountPreset.fromId(presetId)
    val linkedId = linkedAccountId?.let { AccountId(selectorUuidFor(it)) }
    val now = Instant.EPOCH
    return runCatching {
        Account(
            id = selectorId,
            userId = SELECTOR_PLACEHOLDER_USER_ID,
            alias = safeAlias,
            type = parsedType,
            currency = currency,
            preset = AccountPreset.normalizedFor(parsedType, parsedPreset),
            initialBalance = Money.zero(currency),
            openedAt = now,
            createdAt = now,
            updatedAt = now,
            linkedAccountId = linkedId,
            cardLastFour = cardLastFour,
        )
    }.getOrElse {
        runCatching {
            val fallbackType = if (parsedType == AccountType.CASH) AccountType.CASH else AccountType.BANK
            Account(
                id = selectorId,
                userId = SELECTOR_PLACEHOLDER_USER_ID,
                alias = safeAlias,
                type = fallbackType,
                currency = currency,
                preset = if (fallbackType == AccountType.CASH) AccountPreset.CASH else AccountPreset.GENERIC,
                initialBalance = Money.zero(currency),
                openedAt = now,
                createdAt = now,
                updatedAt = now,
            )
        }.getOrNull()
    }
}

internal fun List<DebtAccountOption>.toSelectorBalances(): Map<String, Money> = buildMap {
    for (option in this@toSelectorBalances) {
        val minor = option.balanceMinor ?: continue
        val currency = runCatching { Currency.fromCode(option.currencyCode) }.getOrNull() ?: continue
        val money = runCatching { Money(minor, currency) }.getOrNull() ?: continue
        put(selectorUuidFor(option.id), money)
        put(selectorUuidFor(option.effectiveAccountId), money)
    }
}

data class DebtFormUiState(
    val obligationType: DebtObligationType = DebtObligationType.PAYABLE,
    val counterpartyName: String = "",
    val principalAmount: String = "",
    val currencyCode: String = "PEN",
    val openingMode: DebtOpeningMode = DebtOpeningMode.NEW_CASH_FLOW,
    val selectedAccountId: String? = null,
    val availableAccounts: List<DebtAccountOption> = emptyList(),
    val openedOn: LocalDate = LocalDate.now(),
    val dueDate: LocalDate? = null,
    val dueDateInput: String = "",
    val reminderLeadDays: Int? = null,
    val notes: String = "",
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val fixedLoan: FixedLoanDraft? = null,
)

data class FixedLoanDraft(
    val installmentCount: String = "",
    val fixedPayment: String = "",
    val previouslyPaid: String = "0",
    val frequency: LoanFrequency = LoanFrequency.MONTHLY,
    val annualInterestPercent: Double? = null,
)

internal fun DebtFormUiState.fixedLoanPlan() = fixedLoan?.let {
    calculateFixedInstallmentLoan(
        principalMinor = DebtAmountParser.toMinorUnits(principalAmount) ?: return null,
        totalInstallments = it.installmentCount.toIntOrNull() ?: return null,
        fixedPaymentMinor = DebtAmountParser.toMinorUnits(it.fixedPayment) ?: return null,
        previouslyPaid = it.previouslyPaid.toIntOrNull() ?: return null,
        nextDueDate = dueDate ?: return null,
        frequency = it.frequency,
    )
}

internal fun DebtFormUiState.isValidForSave(): Boolean {
    val amountIsPositive = DebtAmountParser.toMinorUnits(principalAmount) != null
    val accountIsValid = openingMode == DebtOpeningMode.HISTORICAL || availableAccounts.any { account ->
        account.id == selectedAccountId && account.currencyCode == currencyCode
    }
    val dueDateIsValid = if (fixedLoan == null) dueDateInput.isBlank() || dueDate != null else {
        obligationType == DebtObligationType.PAYABLE && fixedLoanPlan() != null &&
            (openingMode == DebtOpeningMode.HISTORICAL || fixedLoan.previouslyPaid.toIntOrNull() == 0)
    }
    return counterpartyName.trim().isNotEmpty() && amountIsPositive && accountIsValid && dueDateIsValid && !isSaving
}
