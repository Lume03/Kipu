package com.kipu.app.feature.calendar.presentation

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.calendar.domain.CalendarDay
import com.kipu.app.feature.calendar.domain.CalendarEvent
import com.kipu.app.feature.calendar.domain.CalendarEventKind
import com.kipu.app.feature.calendar.domain.CalendarEventSource
import com.kipu.app.feature.calendar.domain.CalendarEventStatus
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarPresentationTest {
    private val today = LocalDate.of(2026, 10, 24)
    private val october = YearMonth.of(2026, 10)

    private fun event(
        date: LocalDate,
        kind: CalendarEventKind = CalendarEventKind.DEBT_INSTALLMENT,
        status: CalendarEventStatus = CalendarEventStatus.PLANNED,
    ) = CalendarEvent(
        id = "$kind:$date", date = date, kind = kind, status = status, title = "Evento",
        source = CalendarEventSource.Debt("d"),
    )

    private fun day(dayOfMonth: Int) = october.atDay(dayOfMonth).let { CalendarDay(it, listOf(event(it))) }

    @Test
    fun `solo las cuotas o deudas pendientes con fecha pasada se muestran vencidas`() {
        val past = today.minusDays(4)
        assertEquals(CalendarDisplayStatus.OVERDUE, displayStatus(event(past), today))
        assertEquals(CalendarDisplayStatus.OVERDUE, displayStatus(event(past, CalendarEventKind.DEBT_DUE), today))
        assertEquals(CalendarDisplayStatus.PLANNED, displayStatus(event(past, CalendarEventKind.CARD_DUE), today))
        assertEquals(CalendarDisplayStatus.PLANNED, displayStatus(event(today), today))
        assertEquals(
            CalendarDisplayStatus.REALIZED,
            displayStatus(event(past, CalendarEventKind.MOVEMENT, CalendarEventStatus.REALIZED), today),
        )
    }

    @Test
    fun `el filtro separa previstos y realizados`() {
        val planned = event(today)
        val realized = event(today, CalendarEventKind.MOVEMENT, CalendarEventStatus.REALIZED)
        assertTrue(CalendarFilter.ALL.matches(planned) && CalendarFilter.ALL.matches(realized))
        assertTrue(CalendarFilter.PLANNED.matches(planned))
        assertFalse(CalendarFilter.PLANNED.matches(realized))
        assertTrue(CalendarFilter.REALIZED.matches(realized))
        assertFalse(CalendarFilter.REALIZED.matches(planned))
    }

    @Test
    fun `previstos y realizados agrupan todos los dias antes de elegir uno`() {
        val realized = event(today, CalendarEventKind.MOVEMENT, CalendarEventStatus.REALIZED)
        val realizedEarlier = realized.copy(date = october.atDay(2), id = "earlier")
        val mixed = listOf(
            CalendarDay(today, listOf(realized, event(today))),
            CalendarDay(realizedEarlier.date, listOf(realizedEarlier)),
            day(9),
        )

        val plannedDays = calendarDays(mixed, CalendarFilter.PLANNED)
        assertEquals(listOf(october.atDay(9), today), calendarAgenda(plannedDays, null).map(CalendarDay::date))
        assertEquals(listOf(event(today)), calendarAgenda(plannedDays, today).single().events)
        assertTrue(calendarAgenda(plannedDays, october.atDay(2)).single().events.isEmpty())
        assertEquals(listOf(realizedEarlier, realized), calendarDays(mixed, CalendarFilter.REALIZED).flatMap { it.events })
    }

    @Test
    fun `total mensual considera los importes del filtro en su propia moneda`() {
        val days = listOf(
            CalendarDay(today, listOf(
                event(today).copy(id = "soles", amount = Money(1_000, Currency.PEN)),
                event(today).copy(id = "dolares", amount = Money(200, Currency.USD)),
                event(today).copy(id = "sin_importe"),
                event(today, status = CalendarEventStatus.REALIZED).copy(id = "realizado", amount = Money(500, Currency.PEN)),
            )),
            day(9).let { it.copy(events = listOf(it.events.single().copy(amount = Money(300, Currency.PEN)))) },
        )

        assertEquals(listOf(Money(1_300, Currency.PEN), Money(200, Currency.USD)),
            calendarTotals(calendarDays(days, CalendarFilter.PLANNED)))
        assertEquals(listOf(Money(500, Currency.PEN)), calendarTotals(calendarDays(days, CalendarFilter.REALIZED)))
        assertTrue(calendarTotals(listOf(day(9))).isEmpty())
    }

    @Test
    fun `subtitulo distingue mes pasado actual y futuro`() {
        assertEquals("Mes pasado · gratis", monthSubtitle(YearMonth.of(2026, 9), today))
        assertEquals("Mes actual", monthSubtitle(october, today))
        assertEquals("Mes futuro", monthSubtitle(YearMonth.of(2026, 11), today))
    }

    @Test
    fun `cada fuente tiene su accion de apertura`() {
        assertEquals("Abrir deuda", openSourceLabel(event(today)))
        assertEquals("Abrir tarjeta", openSourceLabel(event(today).copy(source = CalendarEventSource.Card("c"))))
        assertEquals("Abrir movimiento", openSourceLabel(event(today).copy(source = CalendarEventSource.Movement("t"))))
        assertEquals("Abrir recurrencia", openSourceLabel(event(today).copy(source = CalendarEventSource.Recurrence("r"))))
        assertEquals("2 eventos", eventCountLabel(2))
    }
}
