package com.kipu.app.feature.calendar.domain

import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtScheduleItem
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.domain.model.applyDueBalances
import com.kipu.app.feature.movements.domain.QueryMovementHistory
import com.kipu.app.feature.movements.domain.model.MovementHistoryQuery
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.recurrences.domain.RecurrenceRepository
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * Consulta mensual local del calendario: solo lectura. Combina fuentes existentes (historial de
 * movimientos, tarjetas, deudas y cronogramas, recurrencias) y no escribe, no crea movimientos
 * ni ejecuta pagos. El historial básico es accesible en Free, así que los meses pasados no
 * requieren paywall.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ObserveCalendarMonth @Inject constructor(
    private val queryMovementHistory: QueryMovementHistory,
    private val instruments: FinancialInstrumentsRepository,
    private val debtRepository: DebtRepository,
    private val recurrenceRepository: RecurrenceRepository,
    private val categories: CategoriesRepository,
    private val expectedPayments: com.kipu.app.feature.capture.domain.ExpectedPaymentStore? = null,
) {
    operator fun invoke(
        userId: String,
        month: YearMonth,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Flow<CalendarMonth> = combine(
        movements(userId, month, zone),
        instruments.observeCards(activeOnly = false),
        debtsWithInstallments(userId),
        recurrenceEvents(userId, month, zone),
        instruments.observeUpcomingCardInstallments(userId),
    ) { movements, cards, (debts, installments), recurrences, cardInstallments ->
        CalendarEventProjector.buildMonth(
            month,
            CalendarEventProjector.fromMovements(movements.first, month, zone) +
                CalendarEventProjector.fromCards(cards, month, cardInstallments) +
                CalendarEventProjector.fromCardInstallments(cardInstallments, month) +
                CalendarEventProjector.fromDebts(debts, installments, month) +
                recurrences,
        ).copy(movementsTruncated = movements.second)
    }

    private fun recurrenceEvents(userId: String, month: YearMonth, zone: ZoneId): Flow<List<CalendarEvent>> = combine(
        recurrenceRepository.observeAll(userId),
        expectedPayments?.observeByOwner(userId) ?: flowOf(emptyList()),
        categories.observeMerchantCatalog()
            .map { entries -> entries.associateBy { it.id.value } }
            .onStart { emit(emptyMap()) }
            .catch { emit(emptyMap()) },
    ) { rules, payments, merchants ->
        CalendarEventProjector.fromRecurrences(rules, month, payments, merchants, zone)
    }

    private fun movements(userId: String, month: YearMonth, zone: ZoneId): Flow<Pair<List<TransactionItem>, Boolean>> =
        queryMovementHistory.observeHistoryInvalidations()
            .onStart { emit(Unit) }
            .map { loadMonthMovements(userId, month, zone) }

    private suspend fun loadMonthMovements(userId: String, month: YearMonth, zone: ZoneId): Pair<List<TransactionItem>, Boolean> {
        val from = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val items = mutableListOf<TransactionItem>()
        var cursor: com.kipu.app.feature.movements.domain.model.MovementHistoryCursor? = null
        repeat(MAX_PAGES) {
            val page = queryMovementHistory(
                userId,
                MovementHistoryQuery(fromInclusive = from, toExclusive = to, limit = PAGE_SIZE, cursor = cursor),
            )
            items += page.items
            cursor = page.nextCursor
            if (!page.hasMore || cursor == null) return items to page.hasMore
        }
        return items to true
    }

    private fun debtsWithInstallments(userId: String): Flow<Pair<List<DebtSummary>, Map<String, List<DebtScheduleItem>>>> =
        debtRepository.observeDebts(userId).flatMapLatest { debts ->
            val active = debts.filter { it.status == DebtLifecycleStatus.ACTIVE }
            if (active.isEmpty()) {
                flowOf(debts to emptyMap())
            } else {
                combine(
                    combine(active.map { debt -> debtRepository.observeInstallments(userId, debt.debtId).map { debt.debtId to it } }) {
                        it.toMap()
                    },
                    debtRepository.observeDueBalances(userId),
                ) { byDebt, balances ->
                    val debtsById = debts.associateBy { it.debtId }
                    debts to byDebt.mapValues { (debtId, items) -> items.applyDueBalances(balances, debtsById[debtId]) }
                }
            }
        }

    private companion object {
        const val PAGE_SIZE = 200
        const val MAX_PAGES = 25
    }
}

