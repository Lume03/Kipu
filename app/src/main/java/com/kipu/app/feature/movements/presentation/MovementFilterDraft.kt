package com.kipu.app.feature.movements.presentation

import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.movements.domain.model.MovementFinancialState
import com.kipu.app.feature.movements.domain.model.MovementSyncStatus
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.WalletPaymentChannel
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType

data class MovementFilterDraft(
    val accountIds: Set<String> = emptySet(),
    val categoryIds: Set<String> = emptySet(),
    val cardIds: Set<String> = emptySet(),
    val merchantIds: Set<String> = emptySet(),
    val paymentChannels: Set<WalletPaymentChannel> = emptySet(),
    val financialStates: Set<MovementFinancialState> = emptySet(),
    val syncStatuses: Set<MovementSyncStatus> = emptySet(),
    val minAmount: String = "",
    val maxAmount: String = "",
    val currency: String? = null,
    val fromDate: String = "",
    val toDate: String = "",
    val movementType: MovementType? = null,
    val sources: Set<com.kipu.app.feature.movements.domain.model.MovementSource> = emptySet(),
) {
    fun validate(zone: ZoneId = ZoneId.systemDefault()): FilterDraftValidation {
        val errors = mutableMapOf<String, FilterDraftError>()
        fun amount(input: String, field: String): Long? = if (input.isBlank()) null else {
            MoneyInputParser.parseMinorUnits(input).also { if (it == null) errors[field] = FilterDraftError.AMOUNT }
        }
        fun date(input: String, field: String): LocalDate? = if (input.isBlank()) null else {
            runCatching { LocalDate.parse(input) }.getOrNull().also { if (it == null) errors[field] = FilterDraftError.DATE }
        }
        val min = amount(minAmount, "min")
        val max = amount(maxAmount, "max")
        if ((min != null || max != null) && currency !in setOf("PEN", "USD")) errors["currency"] = FilterDraftError.CURRENCY
        if (min != null && max != null && min > max) errors["max"] = FilterDraftError.RANGE
        val from = date(fromDate, "from")
        val to = date(toDate, "to")
        if (from != null && to != null && from > to) errors["to"] = FilterDraftError.RANGE
        if (errors.isNotEmpty()) return FilterDraftValidation(null, errors)
        return FilterDraftValidation(AdvancedFiltersState(
            accountIds = accountIds, categoryIds = categoryIds, cardIds = cardIds, merchantIds = merchantIds,
            sources = sources,
            paymentChannels = paymentChannels,
            financialStates = financialStates, syncStatuses = syncStatuses, minAmountMinor = min, maxAmountMinor = max,
            currency = currency.takeIf { min != null || max != null },
            fromDate = from?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
            toDate = to?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
        ), emptyMap())
    }

    companion object {
        fun fromApplied(
            filters: AdvancedFiltersState,
            zone: ZoneId = ZoneId.systemDefault(),
            movementType: MovementType? = null,
        ) = MovementFilterDraft(
            accountIds = filters.accountIds, categoryIds = filters.categoryIds,
            cardIds = filters.cardIds, merchantIds = filters.merchantIds,
            sources = filters.sources,
            paymentChannels = filters.paymentChannels,
            financialStates = filters.financialStates, syncStatuses = filters.syncStatuses,
            minAmount = filters.minAmountMinor?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty(),
            maxAmount = filters.maxAmountMinor?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty(),
            currency = filters.currency,
            fromDate = filters.fromDate?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString() }.orEmpty(),
            toDate = filters.toDate?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate().minusDays(1).toString() }.orEmpty(),
            movementType = movementType,
        )
    }
}

enum class FilterDraftError { AMOUNT, DATE, CURRENCY, RANGE }
data class FilterDraftValidation(val filters: AdvancedFiltersState?, val errors: Map<String, FilterDraftError>)

data class MovementReferenceOption(val id: String, val label: String)

fun MovementFinancialState.uiLabel(): String = when (this) {
    MovementFinancialState.CONFIRMED -> "Confirmado"
    MovementFinancialState.REVISED -> "Corregido"
    MovementFinancialState.VOIDED -> "Anulado"
    MovementFinancialState.LEGACY_FAILED -> "Fallo histórico"
}

fun MovementSyncStatus.uiLabel(): String = when (this) {
    MovementSyncStatus.SYNCED -> "Sincronizado"
    MovementSyncStatus.MIGRATED_LOCAL -> "Histórico local"
    MovementSyncStatus.PENDING -> "Pendiente de sincronizar"
    MovementSyncStatus.IN_FLIGHT -> "Sincronizando"
    MovementSyncStatus.CONFLICT -> "Revisar cambios"
    MovementSyncStatus.FAILED_PERMANENT -> "Requiere revisión"
}

internal enum class MovementDatePreset(val label: String) {
    TODAY("Hoy"), THIS_MONTH("Este mes"), LAST_MONTH("Mes pasado"), LAST_7("Últimos 7 días"),
    LAST_30("Últimos 30 días"), CUSTOM("Personalizado");

    fun range(today: LocalDate): Pair<LocalDate, LocalDate>? = when (this) {
        TODAY -> today to today
        THIS_MONTH -> today.withDayOfMonth(1) to today.withDayOfMonth(today.lengthOfMonth())
        LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1) to today.withDayOfMonth(1).minusDays(1)
        LAST_7 -> today.minusDays(6) to today
        LAST_30 -> today.minusDays(29) to today
        CUSTOM -> null
    }

    fun matches(draft: MovementFilterDraft, today: LocalDate): Boolean =
        range(today)?.let { (from, to) -> draft.fromDate == from.toString() && draft.toDate == to.toString() } == true

    fun apply(draft: MovementFilterDraft, today: LocalDate): MovementFilterDraft =
        range(today)?.let { (from, to) -> draft.copy(fromDate = from.toString(), toDate = to.toString()) } ?: draft
}

internal fun MovementFilterDraft.withAmount(min: String, max: String, availableCurrencies: Set<String>) =
    copy(minAmount = min, maxAmount = max, currency = filterAmountCurrency(currency, availableCurrencies))

internal fun filterAmountCurrency(selected: String?, available: Set<String>): String =
    selected ?: (available.singleOrNull() ?: "PEN")

internal fun Account.walletFilterChannel(): WalletPaymentChannel? =
    if (type != AccountType.DIGITAL_WALLET) null else when (preset) {
        AccountPreset.YAPE -> WalletPaymentChannel.YAPE
        AccountPreset.PLIN -> WalletPaymentChannel.PLIN
        else -> null
    }

/** Affiliated wallets use the bank account in the ledger. Their payment channel identifies them. */
internal fun MovementFilterDraft.withInstruments(
    accounts: Set<String>,
    cards: Set<String>,
    walletChannelsById: Map<String, WalletPaymentChannel>,
): MovementFilterDraft = copy(
    accountIds = accounts - walletChannelsById.keys,
    cardIds = cards,
    paymentChannels = accounts.mapNotNull(walletChannelsById::get).toSet(),
)

internal fun String.toFilterDate(): LocalDate? = runCatching { LocalDate.parse(this) }.getOrNull()

internal fun MovementFilterDraft.visibleResultCount(
    rows: List<com.kipu.app.feature.movements.domain.model.TransactionItem>,
    allowed: Boolean,
): Int {
    val zone = ZoneId.systemDefault()
    val from = fromDate.toFilterDate()?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
    val to = toDate.toFilterDate()?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
    val min = MoneyInputParser.parseMinorUnits(minAmount)
    val max = MoneyInputParser.parseMinorUnits(maxAmount)
    val hasInstruments = accountIds.isNotEmpty() || cardIds.isNotEmpty() || paymentChannels.isNotEmpty()
    return rows.count { item ->
        val tx = item.transaction
        if (movementType != null && tx.type != movementType) return@count false
        if (from != null && tx.occurredAt < from) return@count false
        if (to != null && tx.occurredAt >= to) return@count false
        if (!allowed) return@count true
        if (hasInstruments && tx.sourceAccountId !in accountIds && tx.destinationAccountId !in accountIds &&
            tx.cardId !in cardIds && paymentChannels.none { it.name == tx.paymentChannel }) return@count false
        if (categoryIds.isNotEmpty() && tx.categoryId !in categoryIds) return@count false
        if (merchantIds.isNotEmpty() && tx.merchantId !in merchantIds && tx.merchantProvisionalText !in merchantIds) return@count false
        if (sources.isNotEmpty() && tx.captureSource !in sources) return@count false
        if ((min != null || max != null) && currency != null && tx.currency != currency) return@count false
        if (min != null && tx.amountMinor < min) return@count false
        if (max != null && tx.amountMinor > max) return@count false
        if (financialStates.isNotEmpty() && tx.status.toFinancialFilterState() !in financialStates) return@count false
        if (syncStatuses.isNotEmpty() && tx.syncStatus !in syncStatuses) return@count false
        true
    }
}

private fun com.kipu.app.feature.movements.domain.model.TransactionStatus.toFinancialFilterState(): MovementFinancialState =
    when (this) {
        com.kipu.app.feature.movements.domain.model.TransactionStatus.ACTIVE,
        com.kipu.app.feature.movements.domain.model.TransactionStatus.CONFIRMED -> MovementFinancialState.CONFIRMED
        com.kipu.app.feature.movements.domain.model.TransactionStatus.REVISED -> MovementFinancialState.REVISED
        com.kipu.app.feature.movements.domain.model.TransactionStatus.VOIDED -> MovementFinancialState.VOIDED
        com.kipu.app.feature.movements.domain.model.TransactionStatus.FAILED -> MovementFinancialState.LEGACY_FAILED
    }

internal fun MovementFinancialState.filterLabel(): String = when (this) {
    MovementFinancialState.LEGACY_FAILED -> "No registrado"
    else -> uiLabel()
}

internal fun com.kipu.app.feature.movements.domain.model.MovementSource.filterLabel(): String =
    if (this == com.kipu.app.feature.movements.domain.model.MovementSource.OCR) "Foto de comprobante"
    else label

internal fun MovementSyncStatus.filterLabel(): String = when (this) {
    MovementSyncStatus.MIGRATED_LOCAL -> "Solo en este dispositivo"
    MovementSyncStatus.PENDING -> "Por enviar"
    MovementSyncStatus.IN_FLIGHT -> "Enviando"
    MovementSyncStatus.CONFLICT -> "Cambios en conflicto"
    MovementSyncStatus.FAILED_PERMANENT -> "No se pudo sincronizar"
    MovementSyncStatus.SYNCED -> uiLabel()
}
