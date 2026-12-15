package com.kipu.app.feature.accounts.domain.usecase

import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.CardInstallment
import com.kipu.app.feature.accounts.domain.model.CardInstallmentsSummary
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

class ObserveCardInstallments @Inject constructor(
    private val repository: FinancialInstrumentsRepository,
    private val clock: Clock,
) {
    operator fun invoke(cardId: CardId): Flow<CardInstallmentsSummary> = combine(
        repository.observeCardInstallments(cardId), repository.observeCardById(cardId), observeLimaCivilDate(clock),
    ) { installments, card, today ->
        val currency = card?.currency ?: installments.firstOrNull()?.principal?.currency ?: Currency.PEN
        val visible = installments.filter {
            // Historical one-time purchases were already billed in the imported statement.
            it.principal.currency == currency && (!it.historical || (it.installmentsCount > 1 && it.dueDate >= today))
        }
        CardInstallmentsSummary.from(visible.map { it.atDate(today) }, currency)
    }
}

/** Owner-scoped dues: seven-day alerts by default, or the complete calendar with recent settlements. */
class ObserveUpcomingCardInstallments @Inject constructor(
    private val repository: FinancialInstrumentsRepository,
    private val clock: Clock,
) {
    operator fun invoke(userId: String, includeAllDues: Boolean = false): Flow<List<CardInstallment>> = combine(
        repository.observeUpcomingCardInstallments(userId), observeLimaCivilDate(clock),
    ) { installments, today ->
        installments.filter {
            if (it.outstanding.minorUnits > 0) includeAllDues || it.dueDate <= today.plusDays(7)
            else includeAllDues && it.settledAt?.atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE)?.toLocalDate()
                ?.let { paidOn -> paidOn in today.minusDays(29)..today } == true
        }.map { it.atDate(today) }
            .sortedWith(compareBy({ it.dueDate }, { it.cardId.value }, { it.purchaseId }, { it.installmentNumber }))
    }
}

/** Date-based labels also refresh while an unchanged Room result stays on screen overnight. */
internal fun observeLimaCivilDate(clock: Clock): Flow<LocalDate> = flow {
    val zone = com.kipu.app.core.di.LIMA_BUSINESS_ZONE
    while (true) {
        val now = clock.instant()
        val today = now.atZone(zone).toLocalDate()
        emit(today)
        delay(Duration.between(now, today.plusDays(1).atStartOfDay(zone).toInstant()).toMillis().coerceAtLeast(1))
    }
}
