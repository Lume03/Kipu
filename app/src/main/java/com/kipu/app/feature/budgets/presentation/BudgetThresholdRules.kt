package com.kipu.app.feature.budgets.presentation

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.budgets.domain.Budget
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.symbol
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Rules of the budget threshold editor: the last alert is always 100 % and fixed; the others
 * are whole percents kept in ascending order, each strictly between its neighbours.
 */
internal object BudgetThresholdRules {
    const val FIXED_PERCENT = 100

    /** Editable alerts (whole percents, ascending), without the fixed 100 %. */
    fun editablePercents(raw: String): List<Int> =
        (BudgetFormParser.parseThresholdsBps(raw) ?: Budget.DEFAULT_THRESHOLDS_BPS)
            .sorted().filter { it < FIXED_PERCENT * 100 }.map { it / 100 }

    /** Allowed values for the alert at [index]: above the previous one and below the next one (or 100 %). */
    fun bounds(editable: List<Int>, index: Int): IntRange {
        val lower = if (index == 0) 1 else editable[index - 1] + 1
        val upper = if (index == editable.lastIndex) FIXED_PERCENT - 1 else editable[index + 1] - 1
        return lower..upper
    }

    /** Form text after setting the alert at [index] to [percent], clamped to its [bounds]. */
    fun update(editable: List<Int>, index: Int, percent: Int): String {
        val updated = editable.toMutableList().also { it[index] = percent.coerceIn(bounds(editable, index)) }
        return (updated + FIXED_PERCENT).joinToString(", ")
    }

    /** Maps a horizontal drag offset on a track of [trackWidthPx] to a whole percent within [bounds]. */
    fun positionToPercent(positionPx: Float, trackWidthPx: Float, bounds: IntRange): Int {
        if (trackWidthPx <= 0f || !positionPx.isFinite() || !trackWidthPx.isFinite()) return bounds.first
        val snapped = ((positionPx / trackWidthPx) * FIXED_PERCENT).roundToInt()
        return snapped.coerceIn(bounds.first, bounds.last)
    }

    /** Maps a drag offset for the editable marker at [index] without crossing neighbours or hitting 0/100 %. */
    fun dragPercent(editable: List<Int>, index: Int, positionPx: Float, trackWidthPx: Float): Int =
        positionToPercent(positionPx, trackWidthPx, bounds(editable, index))

    /** Picks the closest editable marker index to [positionPx] along a track of [trackWidthPx]. */
    fun nearestEditableMarker(editable: List<Int>, positionPx: Float, trackWidthPx: Float): Int? {
        if (editable.isEmpty() || trackWidthPx <= 0f || !positionPx.isFinite() || !trackWidthPx.isFinite()) return null
        val touchPercent = (positionPx / trackWidthPx) * FIXED_PERCENT
        return editable.indices.minByOrNull { index -> abs(editable[index] - touchPercent) }
    }

    /** First whole minor unit (cent) that crosses [percent] of [limitMinor]. */
    fun thresholdMinorUnits(limitMinor: Long, percent: Int): Long =
        BigDecimal.valueOf(limitMinor)
            .multiply(BigDecimal.valueOf(percent.toLong()))
            .movePointLeft(2)
            .setScale(0, RoundingMode.CEILING)
            .longValueExact()

    /** Compact amount label for a threshold percent ("S/ 150", or "S/ 150.25" when cents are non-zero). */
    fun amountLabel(
        limitMinor: Long?,
        percent: Int,
        currency: Currency,
        masked: Boolean = false,
    ): String? {
        if (masked || limitMinor == null || limitMinor <= 0L) return null
        val minor = thresholdMinorUnits(limitMinor, percent)
        val formatted = if (minor % 100L == 0L) {
            DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US)).format(minor / 100L)
        } else {
            formatMinorUnits(minor)
        }
        return "${currency.symbol()} $formatted"
    }

    /** One-line Spanish description for an alert row below the bar. */
    fun alertSummaryText(
        label: String,
        percent: Int,
        amountLabel: String?,
        isFixedLimit: Boolean = false,
    ): String = when {
        isFixedLimit && amountLabel != null -> "Al llegar al límite ($amountLabel)"
        isFixedLimit -> "Al llegar al límite ($percent %)"
        amountLabel != null -> "$label al gastar $amountLabel"
        else -> "$label al llegar al $percent %"
    }

    /** Spoken description for a draggable marker slider in TalkBack. */
    fun markerAccessibilityDescription(
        label: String,
        percent: Int,
        amountLabel: String?,
    ): String = if (amountLabel != null) {
        "$label, $percent por ciento, $amountLabel"
    } else {
        "$label, $percent por ciento"
    }

    /** Computes non-overlapping horizontal left offsets for labels anchored to [desiredCentersPx]. */
    fun resolveLabelOffsetsPx(
        desiredCentersPx: List<Float>,
        labelWidthsPx: List<Float>,
        containerWidthPx: Float,
        minGapPx: Float,
    ): List<Float> {
        val count = desiredCentersPx.size
        if (count == 0) return emptyList()
        if (containerWidthPx <= 0f) return List(count) { 0f }

        val lefts = FloatArray(count) { i -> desiredCentersPx[i] - labelWidthsPx[i] / 2f }
        lefts[0] = lefts[0].coerceAtLeast(0f)
        for (i in 1 until count) {
            val minLeft = lefts[i - 1] + labelWidthsPx[i - 1] + minGapPx
            if (lefts[i] < minLeft) lefts[i] = minLeft
        }
        val maxLast = (containerWidthPx - labelWidthsPx[count - 1]).coerceAtLeast(0f)
        if (lefts[count - 1] > maxLast) lefts[count - 1] = maxLast
        for (i in count - 2 downTo 0) {
            val maxLeft = lefts[i + 1] - labelWidthsPx[i] - minGapPx
            if (lefts[i] > maxLeft) lefts[i] = maxLeft
        }
        if (lefts[0] < 0f) {
            val gap = if (count > 1) {
                ((containerWidthPx - labelWidthsPx.sum()) / (count - 1)).coerceAtLeast(0f)
            } else {
                0f
            }
            var cursor = 0f
            for (i in 0 until count) {
                lefts[i] = cursor
                cursor += labelWidthsPx[i] + gap
            }
        }
        return lefts.toList()
    }
}
