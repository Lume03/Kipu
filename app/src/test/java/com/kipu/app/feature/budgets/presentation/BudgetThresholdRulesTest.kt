package com.kipu.app.feature.budgets.presentation

import com.kipu.app.core.finance.domain.model.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetThresholdRulesTest {
    @Test fun `editable thresholds exclude the fixed one hundred percent`() {
        assertEquals(listOf(50, 80), BudgetThresholdRules.editablePercents("50, 80, 100"))
        assertEquals(listOf(50, 80), BudgetThresholdRules.editablePercents(""))
        assertEquals(listOf(30, 70), BudgetThresholdRules.editablePercents("70, 30, 100"))
    }

    @Test fun `each threshold stays strictly between its neighbours`() {
        val editable = listOf(50, 80)
        assertEquals(1..79, BudgetThresholdRules.bounds(editable, 0))
        assertEquals(51..99, BudgetThresholdRules.bounds(editable, 1))
    }

    @Test fun `updating one threshold keeps the others and appends one hundred`() {
        assertEquals("60, 80, 100", BudgetThresholdRules.update(listOf(50, 80), 0, 60))
        assertEquals("50, 95, 100", BudgetThresholdRules.update(listOf(50, 80), 1, 95))
    }

    @Test fun `out of range values are clamped to the allowed bounds`() {
        assertEquals("79, 80, 100", BudgetThresholdRules.update(listOf(50, 80), 0, 85))
        assertEquals("50, 99, 100", BudgetThresholdRules.update(listOf(50, 80), 1, 100))
        assertEquals("1, 80, 100", BudgetThresholdRules.update(listOf(50, 80), 0, 0))
    }

    @Test fun `drag position maps to snapped whole percents within track`() {
        val bounds = 1..99
        assertEquals(50, BudgetThresholdRules.positionToPercent(150f, 300f, bounds))
        assertEquals(51, BudgetThresholdRules.positionToPercent(151.8f, 300f, bounds))
        assertEquals(50, BudgetThresholdRules.positionToPercent(151.2f, 300f, bounds))
        assertEquals(1, BudgetThresholdRules.positionToPercent(-20f, 300f, bounds))
        assertEquals(99, BudgetThresholdRules.positionToPercent(350f, 300f, bounds))
    }

    @Test fun `dragged markers never cross and keep a minimum one percent gap`() {
        val editable = listOf(50, 80)
        // First marker dragged past the second stops 1 % before it.
        assertEquals(79, BudgetThresholdRules.dragPercent(editable, 0, 270f, 300f))
        assertEquals(79, BudgetThresholdRules.dragPercent(editable, 0, 240f, 300f))
        assertEquals(1, BudgetThresholdRules.dragPercent(editable, 0, 0f, 300f))
        // Second marker dragged past the first stops 1 % after it, and never reaches 100 %.
        assertEquals(51, BudgetThresholdRules.dragPercent(editable, 1, 90f, 300f))
        assertEquals(51, BudgetThresholdRules.dragPercent(editable, 1, 150f, 300f))
        assertEquals(99, BudgetThresholdRules.dragPercent(editable, 1, 300f, 300f))
    }

    @Test fun `invalid track width or non finite drag position falls back safely`() {
        assertEquals(1, BudgetThresholdRules.positionToPercent(100f, 0f, 1..79))
        assertEquals(51, BudgetThresholdRules.positionToPercent(Float.NaN, 300f, 51..99))
    }

    @Test fun `nearest editable marker selects closest marker to touch position`() {
        assertEquals(0, BudgetThresholdRules.nearestEditableMarker(listOf(50, 80), 140f, 300f))
        assertEquals(1, BudgetThresholdRules.nearestEditableMarker(listOf(50, 80), 230f, 300f))
        assertEquals(0, BudgetThresholdRules.nearestEditableMarker(listOf(50, 51), 145f, 300f))
        assertEquals(1, BudgetThresholdRules.nearestEditableMarker(listOf(50, 51), 160f, 300f))
        assertNull(BudgetThresholdRules.nearestEditableMarker(emptyList(), 150f, 300f))
    }

    @Test fun `amount label formats whole amounts compactly and keeps non zero cents`() {
        assertEquals("S/ 150", BudgetThresholdRules.amountLabel(30_000L, 50, Currency.PEN))
        assertEquals("S/ 240", BudgetThresholdRules.amountLabel(30_000L, 80, Currency.PEN))
        assertEquals("S/ 300", BudgetThresholdRules.amountLabel(30_000L, 100, Currency.PEN))
        assertEquals("S/ 150.25", BudgetThresholdRules.amountLabel(30_050L, 50, Currency.PEN))
        assertEquals("S/ 50.01", BudgetThresholdRules.amountLabel(10_001L, 50, Currency.PEN))
        assertEquals("S/ 1,000", BudgetThresholdRules.amountLabel(200_000L, 50, Currency.PEN))
        assertEquals("$ 150", BudgetThresholdRules.amountLabel(30_000L, 50, Currency.USD))
    }

    @Test fun `amount label is null when limit is missing non positive or masked`() {
        assertNull(BudgetThresholdRules.amountLabel(null, 50, Currency.PEN))
        assertNull(BudgetThresholdRules.amountLabel(0L, 50, Currency.PEN))
        assertNull(BudgetThresholdRules.amountLabel(-100L, 50, Currency.PEN))
        assertNull(BudgetThresholdRules.amountLabel(30_000L, 50, Currency.PEN, masked = true))
    }

    @Test fun `summary sentences and accessibility descriptions match spanish copy`() {
        assertEquals(
            "Primer aviso al gastar S/ 150",
            BudgetThresholdRules.alertSummaryText("Primer aviso", 50, "S/ 150"),
        )
        assertEquals(
            "Cerca del límite al gastar S/ 240",
            BudgetThresholdRules.alertSummaryText("Cerca del límite", 80, "S/ 240"),
        )
        assertEquals(
            "Al llegar al límite (S/ 300)",
            BudgetThresholdRules.alertSummaryText("Límite", 100, "S/ 300", isFixedLimit = true),
        )
        assertEquals(
            "Primer aviso al llegar al 50 %",
            BudgetThresholdRules.alertSummaryText("Primer aviso", 50, null),
        )
        assertEquals(
            "Al llegar al límite (100 %)",
            BudgetThresholdRules.alertSummaryText("Límite", 100, null, isFixedLimit = true),
        )
        assertEquals(
            "Primer aviso, 50 por ciento",
            BudgetThresholdRules.markerAccessibilityDescription("Primer aviso", 50, null),
        )
        assertEquals(
            "Primer aviso, 50 por ciento, S/ 150",
            BudgetThresholdRules.markerAccessibilityDescription("Primer aviso", 50, "S/ 150"),
        )
    }

    @Test fun `label layout solver prevents overlap when markers are crowded`() {
        val offsets = BudgetThresholdRules.resolveLabelOffsetsPx(
            desiredCentersPx = listOf(260f, 270f, 288f),
            labelWidthsPx = listOf(48f, 48f, 48f),
            containerWidthPx = 288f,
            minGapPx = 6f,
        )
        assertEquals(3, offsets.size)
        assertTrue(offsets[0] >= 0f)
        assertTrue(offsets[1] >= offsets[0] + 48f + 6f - 0.01f)
        assertTrue(offsets[2] >= offsets[1] + 48f + 6f - 0.01f)
        assertTrue(offsets[2] + 48f <= 288f + 0.01f)
    }
}
