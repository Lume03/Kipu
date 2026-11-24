package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.movements.domain.model.WalletPaymentChannel
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class MovementFilterDraftTest {
    @Test fun sourcesSurviveAppliedAndSavedDraftRoundTrips() {
        val sources = setOf(com.kipu.app.feature.movements.domain.model.MovementSource.OCR,
            com.kipu.app.feature.movements.domain.model.MovementSource.NOTIFICATION)
        val draft = MovementFilterDraft(sources = sources, accountIds = setOf("bank"))
        val applied = draft.validate().filters!!
        assertEquals(sources, applied.sources)
        assertEquals(draft, MovementFilterDraft.fromApplied(applied))
        val scope = object : androidx.compose.runtime.saveable.SaverScope {
            override fun canBeSaved(value: Any) = true
        }
        val saved = with(MovementFilterDraftSaver) { scope.save(draft) }!!
        assertEquals(draft, MovementFilterDraftSaver.restore(saved))
        assertTrue(draft.copy(sources = emptySet()).validate().filters!!.sources.isEmpty())
    }

    @Test fun decimalAmountsUseMajorUnitsAndRequireCurrency() {
        val valid = MovementFilterDraft(minAmount = "15,50", maxAmount = "20", currency = "PEN").validate()
        assertEquals(1550L, valid.filters?.minAmountMinor)
        assertEquals(2000L, valid.filters?.maxAmountMinor)
        assertNull(MovementFilterDraft(minAmount = "15").validate().filters)
    }

    @Test fun malformedAndReversedRangesNeverBecomeAnEmptyFilter() {
        assertNull(MovementFilterDraft(minAmount = "abc", currency = "PEN").validate().filters)
        assertNull(MovementFilterDraft(minAmount = "30", maxAmount = "20", currency = "PEN").validate().filters)
        assertNull(MovementFilterDraft(fromDate = "2026-02-30").validate().filters)
        assertNull(MovementFilterDraft(fromDate = "2026-10-03", toDate = "2026-10-02").validate().filters)
    }

    @Test fun inclusivePickerDatesBecomeExclusiveLocalDayBoundsAcrossDst() {
        val zone = ZoneId.of("America/New_York")
        val result = MovementFilterDraft(fromDate = "2026-03-08", toDate = "2026-03-08").validate(zone).filters!!
        assertEquals(23 * 60 * 60 * 1000L, result.toDate!! - result.fromDate!!)
        assertEquals(LocalDate.parse("2026-03-09").atStartOfDay(zone).toInstant().toEpochMilli(), result.toDate)
    }

    @Test fun draftPreservesAppliedStateUntilValidatedAndAllowsOpenDateRanges() {
        val applied = AdvancedFiltersState(accountIds = setOf("wallet"), minAmountMinor = 1550, currency = "PEN")
        val draft = MovementFilterDraft.fromApplied(applied).copy(accountIds = setOf("bank"), minAmount = "20")
        assertEquals(setOf("wallet"), applied.accountIds)
        assertEquals(setOf("bank"), draft.validate().filters?.accountIds)
        assertEquals(2000L, draft.validate().filters?.minAmountMinor)
        assertNotNull(MovementFilterDraft(fromDate = "2026-10-01").validate().filters)
    }

    @Test fun walletChannelSelectionSurvivesTheAppliedDraftRoundTrip() {
        val filters = AdvancedFiltersState(paymentChannels = setOf(WalletPaymentChannel.PLIN))
        val restored = MovementFilterDraft.fromApplied(filters)

        assertEquals(setOf(WalletPaymentChannel.PLIN), restored.paymentChannels)
        assertEquals(setOf(WalletPaymentChannel.PLIN), restored.validate().filters?.paymentChannels)
    }

    @Test fun affiliatedWalletUsesChannelAndStandaloneWalletUsesItsAccountId() {
        val selected = MovementFilterDraft().withInstruments(
            accounts = setOf("debit-bank", "yape-affiliated", "plin-standalone"),
            cards = setOf("credit-visa"),
            walletChannelsById = mapOf("yape-affiliated" to WalletPaymentChannel.YAPE),
        )
        val applied = selected.validate().filters!!
        assertEquals(setOf("debit-bank", "plin-standalone"), applied.accountIds)
        assertEquals(setOf("credit-visa"), applied.cardIds)
        assertEquals(setOf(WalletPaymentChannel.YAPE), applied.paymentChannels)
        assertEquals(selected, MovementFilterDraft.fromApplied(applied))
    }

    @Test fun shortcutsAreInclusiveAndHandleMonthAndYearBoundaries() {
        val today = LocalDate.of(2026, 1, 3)
        val draft = MovementFilterDraft()
        val ranges = mapOf(
            MovementDatePreset.THIS_MONTH to ("2026-01-01" to "2026-01-31"),
            MovementDatePreset.LAST_MONTH to ("2025-12-01" to "2025-12-31"),
            MovementDatePreset.LAST_7 to ("2025-12-28" to "2026-01-03"),
            MovementDatePreset.LAST_30 to ("2025-12-05" to "2026-01-03"),
        )
        ranges.forEach { (preset, range) ->
            val updated = preset.apply(draft, today)
            assertEquals(range, updated.fromDate to updated.toDate)
            assertTrue(preset.matches(updated, today))
        }
        assertEquals("2024-02-29", MovementDatePreset.LAST_MONTH
            .apply(draft, LocalDate.of(2024, 3, 8)).toDate)
        assertEquals(draft, MovementDatePreset.CUSTOM.apply(draft, today))
    }

    @Test fun amountDefaultsToAvailableCurrencyAndPreservesExplicitCurrency() {
        val draft = MovementFilterDraft()
        val soles = draft.withAmount("15,50", "", setOf("PEN")).validate().filters!!
        val dollars = draft.withAmount("", "20", setOf("USD")).validate().filters!!
        assertEquals("PEN", soles.currency)
        assertEquals(1550L, soles.minAmountMinor)
        assertEquals("USD", dollars.currency)
        assertEquals(2000L, dollars.maxAmountMinor)
        assertEquals("PEN", filterAmountCurrency(null, emptySet()))
        assertEquals("PEN", filterAmountCurrency(null, setOf("PEN", "USD")))
        assertEquals("USD", filterAmountCurrency("USD", setOf("PEN", "USD")))
        assertNull(draft.withAmount("", "", setOf("USD")).validate().filters!!.currency)
    }
}
