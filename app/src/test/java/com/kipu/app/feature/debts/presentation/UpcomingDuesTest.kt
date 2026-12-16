package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.session.*
import com.kipu.app.feature.debts.domain.model.*
import com.kipu.app.feature.debts.domain.usecase.ObserveUpcomingDues
import com.kipu.app.testing.*
import io.mockk.*
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpcomingDuesTest {
    private val today = LocalDate.parse("2026-10-15")
    private val settled = Instant.parse("2026-10-14T12:00:00Z")
    @After fun tearDown() = Dispatchers.resetMain()
    private fun balance(id: String, number: Int, remaining: Long = 1000) = DebtDueBalance("debt", id, number,
        today.plusDays(number.toLong()), 1000, remaining, settled, settled)

    @Test fun `payable headline excludes receivables and preserves each currency`() {
        val debts = listOf(debtFixture("pen", 1500, due = today.minusDays(1)),
            debtFixture("usd", 2000, "USD", due = today),
            debtFixture("receive", 3000, type = DebtObligationType.RECEIVABLE, due = today.minusDays(1)))
        val headline = buildUpcomingDues(debts, emptyList(), emptyList(), today).rows.dueHeadline(today)
        assertEquals(2, headline.count)
        assertEquals(1, headline.overdueCount)
        assertEquals(today, headline.nextDue)
        assertEquals(listOf(1500L, 2000L), headline.toPayTotals.map { it.minorUnits })
        assertEquals(listOf(1500L), headline.overdueToPayTotals.map { it.minorUnits })
    }

    @Test fun `installment highlight uses remaining principal and remaining interest`() {
        val installment = DebtScheduleItem("a", 1, today.minusDays(1), 1000L, status = "PARTIAL", plannedInterestMinor = 100L)
        val pending = installment.withDueBalance(balance("a", 1, 700L).copy(remainingPlannedInterestMinor = 60L))
        assertEquals(700L, pending.principalMinor)
        assertEquals(60L, pending.plannedInterestMinor)
        assertEquals("PARTIAL", pending.status)
        assertEquals(today.minusDays(1), pending.dueDate)
    }

    @Test fun `historical loan progress includes principal paid before Kipu`() {
        val debt = debtFixture(remaining = 2500).copy(principalMinor = 2500, originalLoanPrincipalMinor = 10_000)
        assertEquals(0.75f, debt.repaymentProgress(), 0f)
        assertEquals(0f, debt.copy(originalLoanPrincipalMinor = null).repaymentProgress(), 0f)
    }

    @Test fun `calendar unites debts and cards in chronological order`() {
        val debt = debtFixture(due = today.plusDays(2))
        val card = cardInstallmentFixture(due = today.minusDays(1))
        val snapshot = buildUpcomingDues(listOf(debt), emptyList(), listOf(card), today)
        assertEquals(listOf(DueOrigin.CARD, DueOrigin.DEBT), snapshot.rows.map { it.origin })
        assertEquals(listOf(DueStatus.OVERDUE, DueStatus.UPCOMING), snapshot.rows.map { it.status })
        assertTrue(snapshot.rows.last().canSettle)
        assertFalse(snapshot.rows.first().canSettle)
    }
    @Test fun `periods include overdue seven day horizon calendar month later and recently paid`() {
        val cards = listOf(cardInstallmentFixture("past", today.minusDays(1)), cardInstallmentFixture("week", today.plusDays(7)),
            cardInstallmentFixture("month", today.plusDays(8)), cardInstallmentFixture("later", today.plusMonths(1)),
            cardInstallmentFixture("paid", today.minusDays(40), remaining = 0, settled = settled))
        val rows = buildUpcomingDues(emptyList(), emptyList(), cards, today).rows
        assertEquals(DuePeriod.entries.toSet(), rows.map { it.period(today) }.toSet())
        assertEquals(DuePeriod.RECENTLY_PAID, rows.first { it.id.endsWith(":paid") }.period(today))
    }
    @Test fun `paid calendar rows require a known recent settlement rather than guessed due date`() {
        val cards = listOf(cardInstallmentFixture("unknown", today, 0),
            cardInstallmentFixture("old", today, 0, settled = settled.minusSeconds(30 * 86400)),
            cardInstallmentFixture("future-settlement", today, 0, settled = settled.plusSeconds(3 * 86400)),
            cardInstallmentFixture("recent", today.minusYears(1), 0, settled = settled))
        assertEquals(listOf("recent"), buildUpcomingDues(emptyList(), emptyList(), cards, today).rows.map { it.id.substringAfterLast(':') })
    }
    @Test fun `unassigned payment projects FIFO and caps rows at remaining principal`() {
        val schedule = listOf(balance("third", 3), balance("first", 1), balance("second", 2))
        val rows = buildUpcomingDues(listOf(debtFixture(remaining = 1500)), schedule, emptyList(), today).rows
        assertEquals(listOf(0L, 500L, 1000L), rows.map { it.outstanding.minorUnits })
        assertEquals(1500L, rows.sumOf { it.outstanding.minorUnits })
        assertEquals(DueStatus.PAID, rows.first().status)
        assertEquals(today.minusDays(1), rows.first().settledOn)
        assertEquals(listOf(1000L, 1000L, 1000L), schedule.map { it.remainingMinor })
    }
    @Test fun `general payment adjusts detail schedule calendar upcoming and settlement the same way`() {
        // Two installments of 100 principal (+10 planned interest); a general payment of 100 leaves 100 owed.
        val debt = debtFixture(remaining = 100)
        val balances = listOf(
            balance("a", 1, 100).copy(plannedMinor = 100, remainingPlannedInterestMinor = 10),
            balance("b", 2, 100).copy(plannedMinor = 100, remainingPlannedInterestMinor = 10),
        )
        val items = listOf(
            DebtScheduleItem("a", 1, today.plusDays(1), 100L, status = "PENDING", plannedInterestMinor = 10L),
            DebtScheduleItem("b", 2, today.plusDays(2), 100L, status = "PENDING", plannedInterestMinor = 10L),
        )
        val detail = items.applyDueBalances(balances, debt)
        assertEquals(listOf(0L, 100L), detail.map { it.principalMinor })
        assertEquals(listOf(0L, 10L), detail.map { it.plannedInterestMinor })
        assertEquals(listOf(0L, 110L), detail.map { it.dueAmountMinor() })
        val calendar = com.kipu.app.feature.calendar.domain.CalendarEventProjector.fromDebts(
            listOf(debt), mapOf("debt" to items), java.time.YearMonth.from(today), balances)
        assertEquals(listOf(110L), calendar.map { it.amount!!.minorUnits })
        val upcoming = buildUpcomingDues(listOf(debt), balances, emptyList(), today).rows
        assertEquals(listOf(0L, 110L), upcoming.map { it.outstanding.minorUnits })
        assertEquals(2, nextInstallmentShortcut(debt, balances)?.installmentNumber)
    }

    @Test fun `general payment combined with a partial linked payment covers the oldest rows only`() {
        val debt = debtFixture(remaining = 100)
        val balances = listOf(balance("a", 1, 60), balance("b", 2, 100))
        val adjusted = balances.applyGeneralPayments(debt)
        assertEquals(listOf(0L, 100L), adjusted.map { it.remainingMinor })
        assertEquals(listOf(60L, 0L), adjusted.map { it.generalCoveredMinor })
        assertEquals(adjusted, adjusted.applyGeneralPayments(debt))
        assertEquals(listOf(60L, 100L), balances.map { it.remainingMinor })
    }

    @Test fun `settled debt removes all outstanding even if schedule still says pending`() {
        val rows = buildUpcomingDues(listOf(debtFixture(remaining = 0)), listOf(balance("a", 1), balance("b", 2)), emptyList(), today).rows
        assertEquals(0L, rows.sumOf { it.outstanding.minorUnits })
        assertTrue(rows.all { it.status == DueStatus.PAID && !it.canSettle })
    }
    @Test fun `cancelled debts and unscheduled debts without due date are excluded`() {
        assertTrue(buildUpcomingDues(listOf(debtFixture(status = DebtLifecycleStatus.CANCELLED), debtFixture("no-date", due = null)),
            emptyList(), emptyList(), today).rows.isEmpty())
    }
    @Test fun `filters preserve per currency totals without counting scheduled principal twice`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val debts = listOf(debtFixture(remaining = 1500), debtFixture("usd", 2000, "USD", type = DebtObligationType.RECEIVABLE))
        val snapshot = buildUpcomingDues(debts, listOf(balance("a", 1), balance("b", 2), balance("c", 3)),
            listOf(cardInstallmentFixture(due = today.minusDays(1))), today)
        val source = MutableStateFlow(snapshot)
        val observe = mockk<ObserveUpcomingDues> { every { this@mockk.invoke("owner") } returns source }
        val session = mockk<SessionCoordinator> { every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent)) }
        val handle = SavedStateHandle()
        val vm = UpcomingDuesViewModel(session, observe, handle)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
        runCurrent()
        assertEquals(2600L, vm.state.value.payableTotals.single().minorUnits)
        assertEquals(Currency.PEN, vm.state.value.payableTotals.single().currency)
        assertEquals(2000L, vm.state.value.receivableTotals.single().minorUnits)
        assertEquals(Currency.USD, vm.state.value.receivableTotals.single().currency)
        vm.selectOrigin(DueOriginFilter.CARDS); runCurrent()
        assertEquals(1, vm.state.value.rows.size)
        assertEquals(1100L, vm.state.value.payableTotals.single().minorUnits)
        vm.selectOrigin(DueOriginFilter.ALL); vm.selectCurrency(Currency.USD); runCurrent()
        assertEquals(listOf("usd"), vm.state.value.rows.map { it.destinationId })
        assertTrue(vm.state.value.payableTotals.isEmpty())
        vm.selectCurrency(null); vm.selectType(DebtObligationType.PAYABLE); vm.selectStatus(DueStatusFilter.OVERDUE); runCurrent()
        assertEquals(listOf(DueOrigin.CARD), vm.state.value.rows.map { it.origin })
        assertEquals(setOf(DuePeriod.OVERDUE), vm.state.value.periods.keys)
        assertEquals(DueStatusFilter.OVERDUE.name, handle.get<String>("dues.status"))
    }
    @Test fun `pending future and paid filters select exact statuses`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val source = buildUpcomingDues(emptyList(), emptyList(), listOf(cardInstallmentFixture("next", today),
            cardInstallmentFixture("later", today.plusDays(10)), cardInstallmentFixture("paid", today, 0, settled = settled)), today)
        val observe = mockk<ObserveUpcomingDues> { every { this@mockk.invoke("owner") } returns flowOf(source) }
        val session = mockk<SessionCoordinator> { every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent)) }
        val vm = UpcomingDuesViewModel(session, observe, SavedStateHandle())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }; runCurrent()
        for ((filter, statuses) in listOf(DueStatusFilter.PENDING to setOf(DueStatus.PENDING), DueStatusFilter.UPCOMING to setOf(DueStatus.UPCOMING),
            DueStatusFilter.PAID to setOf(DueStatus.PAID), DueStatusFilter.FUTURE to setOf(DueStatus.PENDING, DueStatus.UPCOMING))) {
            vm.selectStatus(filter); runCurrent()
            assertEquals(statuses, vm.state.value.rows.map { it.status }.toSet())
        }
    }
    @Test fun `payable totals keep PEN and USD separate under the same obligation direction`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val source = buildUpcomingDues(listOf(debtFixture("soles", 1500), debtFixture("dollars", 2000, "USD")), emptyList(),
            listOf(cardInstallmentFixture("pen", currency = Currency.PEN), cardInstallmentFixture("usd", currency = Currency.USD)), today)
        val observe = mockk<ObserveUpcomingDues> { every { this@mockk.invoke("owner") } returns flowOf(source) }
        val session = mockk<SessionCoordinator> { every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent)) }
        val vm = UpcomingDuesViewModel(session, observe, SavedStateHandle())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }; runCurrent()
        assertEquals(mapOf(Currency.PEN to 2600L, Currency.USD to 3100L), vm.state.value.payableTotals.associate { it.currency to it.minorUnits })
        vm.selectCurrency(Currency.USD); runCurrent()
        assertEquals(listOf(Currency.USD), vm.state.value.payableTotals.map { it.currency })
        assertEquals(3100L, vm.state.value.payableTotals.single().minorUnits)
    }

    @Test fun `upcoming due accessibility description hides digits when balance masking is enabled`() {
        val payableRow = buildUpcomingDues(listOf(debtFixture("pen", 123_45, due = today.plusDays(2))), emptyList(), emptyList(), today).rows.single()
        val maskedDesc = upcomingDueRowDescription(payableRow, isMasked = true)
        assertTrue(maskedDesc.contains("monto oculto", ignoreCase = true))
        assertFalse(maskedDesc.contains("123.45"))
        assertFalse(maskedDesc.contains("123"))
        assertTrue(maskedDesc.startsWith("Debes"))

        val visibleDesc = upcomingDueRowDescription(payableRow, isMasked = false)
        assertTrue(visibleDesc.contains("123.45"))

        val receivableRow = buildUpcomingDues(
            listOf(debtFixture("rec", 50_00, type = DebtObligationType.RECEIVABLE, due = today.plusDays(2))),
            emptyList(),
            emptyList(),
            today,
        ).rows.single()
        assertTrue(upcomingDueRowDescription(receivableRow, isMasked = true).startsWith("Te deben"))
    }

    @Test fun `receivable only snapshot populates receivable headline and debt list entry subtitle`() {
        val debts = listOf(debtFixture("receive", 30_00, type = DebtObligationType.RECEIVABLE, due = today.plusDays(3)))
        val headline = buildUpcomingDues(debts, emptyList(), emptyList(), today).rows.dueHeadline(today)
        assertEquals(0, headline.count)
        assertEquals(1, headline.receivableCount)
        assertEquals(0, headline.overdueReceivableCount)
        assertEquals(listOf(30_00L), headline.toReceiveTotals.map { it.minorUnits })
        assertEquals(today.plusDays(3), headline.nextReceivableDue)

        val subtitle = upcomingDuesEntrySubtitle(headline, isMasked = false)
        assertTrue(subtitle.contains("cobro", ignoreCase = true))
        assertTrue(subtitle.contains("por cobrar", ignoreCase = true))
        assertTrue(subtitle.contains("30.00"))
        assertFalse(subtitle.contains("Sin pagos pendientes"))
        assertFalse(subtitle.contains("por pagar"))

        val maskedSubtitle = upcomingDuesEntrySubtitle(headline, isMasked = true)
        assertFalse(maskedSubtitle.contains("30.00"))
        assertTrue(maskedSubtitle.contains("por cobrar", ignoreCase = true))
    }

    @Test fun `scheduled installment outstanding includes remaining planned interest`() {
        val schedule = listOf(
            balance("i1", 1, remaining = 700L).copy(remainingPlannedInterestMinor = 60L),
        )
        val rows = buildUpcomingDues(listOf(debtFixture(remaining = 700L)), schedule, emptyList(), today).rows
        assertEquals(760L, rows.single().outstanding.minorUnits)
    }

    @Test fun `reopened installment fully covered by general payment projects as paid not overdue and is excluded from pickers`() {
        val overdueDate = today.minusDays(1)
        val nextDate = today.plusMonths(1)
        val debt = debtFixture(remaining = 120_000L).copy(
            principalMinor = 150_000L,
            loanInstallmentCount = 6,
        )
        val balances = listOf(
            DebtDueBalance("debt", "i1", 1, overdueDate, 23_736L, 23_736L, null, settled, 3_108L),
            DebtDueBalance("debt", "i2", 2, nextDate, 24_228L, 24_228L, null, settled, 2_616L),
            DebtDueBalance("debt", "i3", 3, nextDate.plusMonths(1), 102_036L, 102_036L, null, settled, 2_114L),
        )
        val rawItems = listOf(
            DebtScheduleItem("i1", 1, overdueDate, 23_736L, status = "PENDING", plannedInterestMinor = 3_108L),
            DebtScheduleItem("i2", 2, nextDate, 24_228L, status = "PENDING", plannedInterestMinor = 2_616L),
            DebtScheduleItem("i3", 3, nextDate.plusMonths(1), 102_036L, status = "PENDING", plannedInterestMinor = 2_114L),
        )

        val projected = rawItems.applyDueBalances(balances, debt)
        val first = projected.first { it.id == "i1" }
        val second = projected.first { it.id == "i2" }
        assertEquals("PAID", first.status)
        assertTrue(first.coveredByGeneralPayment)
        assertEquals(0L, first.dueAmountMinor())
        assertEquals("PENDING", second.status)
        assertFalse(second.coveredByGeneralPayment)
        assertEquals(17_964L, second.principalMinor)

        val directPaid = DebtScheduleItem("paid", 1, overdueDate, 23_736L, status = "PAID", plannedInterestMinor = 3_108L)
            .withDueBalance(DebtDueBalance("debt", "paid", 1, overdueDate, 23_736L, 0L, settled, null, 0L))
        assertEquals("PAID", directPaid.status)
        assertFalse(directPaid.coveredByGeneralPayment)

        val upcoming = buildUpcomingDues(listOf(debt), balances, emptyList(), today).rows
        assertEquals(DueStatus.PAID, upcoming.first { it.installmentNumber == 1 }.status)
        assertFalse(upcoming.first { it.installmentNumber == 1 }.canSettle)

        val pickerOptions = settlementInstallmentOptions(debt, balances)
        assertEquals(listOf(2, 3), pickerOptions.map { it.installmentNumber })
        assertEquals(2, nextInstallmentShortcut(debt, balances)?.installmentNumber)
    }

}
