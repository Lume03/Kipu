package com.kipu.app.feature.accounts.presentation.detail

import com.kipu.app.core.finance.domain.BillingCycleConfiguration
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CardCycleDateTest {
    @Test fun `closing day belongs to closing cycle when closingDayInclusive is true`() {
        val config = BillingCycleConfiguration(closingDay = 20, dueDay = 5, closingDayInclusive = true)
        val closing = currentCardCycle(config, LocalDate.parse("2026-02-20"))
        assertEquals(LocalDate.parse("2026-01-21"), closing.consumptionStartDate)
        assertEquals(LocalDate.parse("2026-02-20"), closing.consumptionEndDate)
        assertEquals(LocalDate.parse("2026-02-21"), currentCardCycle(config, LocalDate.parse("2026-02-21")).consumptionStartDate)
    }

    @Test fun `closing day starts next cycle when closingDayInclusive is false`() {
        val config = BillingCycleConfiguration(closingDay = 20, dueDay = 5, closingDayInclusive = false)
        val beforeClosing = currentCardCycle(config, LocalDate.parse("2026-02-19"))
        assertEquals(LocalDate.parse("2026-01-20"), beforeClosing.consumptionStartDate)
        assertEquals(LocalDate.parse("2026-02-19"), beforeClosing.consumptionEndDate)

        val onClosing = currentCardCycle(config, LocalDate.parse("2026-02-20"))
        assertEquals(LocalDate.parse("2026-02-20"), onClosing.consumptionStartDate)
        assertEquals(LocalDate.parse("2026-03-19"), onClosing.consumptionEndDate)
    }
}
