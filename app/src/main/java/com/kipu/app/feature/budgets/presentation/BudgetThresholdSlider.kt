package com.kipu.app.feature.budgets.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.theme.rememberPlanningColors
import kotlin.math.roundToInt

private val TrackHorizontalInset = 14.dp
private val TrackThickness = 8.dp
private val MarkerTouchTarget = 48.dp
private val LabelMinGap = 6.dp

/** Visual model for one threshold marker on the bar (editable warnings plus fixed 100 %). */
private data class BudgetThresholdMarker(
    val label: String,
    val percent: Int,
    val color: Color,
    val amountLabel: String?,
    val editableIndex: Int?,
)

/**
 * Custom budget threshold slider ("Barra con marcas"): a single 0–100 % zone-colored bar with
 * draggable warning markers, a fixed 100 % limit end marker, non-overlapping amount/percent labels,
 * accessible inline − / + fine-tuning controls on selection, and three one-line summary sentences.
 */
@Composable
internal fun BudgetThresholdSlider(
    editable: List<Int>,
    limitMinor: Long?,
    currency: Currency,
    masked: Boolean,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberPlanningColors()
    val markers = remember(editable, limitMinor, currency, masked, colors) {
        editable.mapIndexed { index, percent ->
            BudgetThresholdMarker(
                label = when (index) {
                    0 -> "Primer aviso"
                    editable.lastIndex -> "Cerca del límite"
                    else -> "Aviso ${index + 1}"
                },
                percent = percent,
                color = if (index == 0) colors.warningAmber else colors.nearLimitOrange,
                amountLabel = BudgetThresholdRules.amountLabel(limitMinor, percent, currency, masked),
                editableIndex = index,
            )
        } + BudgetThresholdMarker(
            label = "Límite",
            percent = BudgetThresholdRules.FIXED_PERCENT,
            color = colors.expenseCoral,
            amountLabel = BudgetThresholdRules.amountLabel(limitMinor, BudgetThresholdRules.FIXED_PERCENT, currency, masked),
            editableIndex = null,
        )
    }

    var selectedIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    val activeSelected = selectedIndex?.takeIf { it in editable.indices }
    val limitAmountLabel = markers.last().amountLabel

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BudgetThresholdEndpoints(
                startLabel = if (limitAmountLabel != null) "${currency.symbol()} 0" else "0 %",
                endLabel = limitAmountLabel ?: "Límite",
            )
            BudgetThresholdTrack(
                editable = editable,
                markers = markers,
                selectedIndex = activeSelected,
                draggingIndex = draggingIndex,
                onSelect = { index -> selectedIndex = if (selectedIndex == index) null else index },
                onDragStateChange = { index ->
                    draggingIndex = index
                    if (index != null) selectedIndex = index
                },
                onPercentChange = { index, next ->
                    onChange(BudgetThresholdRules.update(editable, index, next))
                },
            )
            BudgetThresholdMarkerLabels(
                markers = markers,
                selectedIndex = activeSelected,
            )
        }

        activeSelected?.let { index ->
            val activeMarker = markers[index]
            val bounds = BudgetThresholdRules.bounds(editable, index)
            BudgetThresholdStepperBar(
                marker = activeMarker,
                index = index,
                bounds = bounds,
                onStep = { delta ->
                    onChange(BudgetThresholdRules.update(editable, index, activeMarker.percent + delta))
                },
            )
        }

        HorizontalDivider(color = colors.borderSubtle)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            markers.forEach { marker ->
                BudgetThresholdSummaryRow(marker = marker)
            }
        }
    }
}

@Composable
private fun BudgetThresholdEndpoints(startLabel: String, endLabel: String) {
    val colors = rememberPlanningColors()
    val captionStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TrackHorizontalInset),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(startLabel, style = captionStyle, color = colors.secondaryMuted)
        Text(endLabel, style = captionStyle, color = colors.secondaryMuted, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun BudgetThresholdTrack(
    editable: List<Int>,
    markers: List<BudgetThresholdMarker>,
    selectedIndex: Int?,
    draggingIndex: Int?,
    onSelect: (Int) -> Unit,
    onDragStateChange: (Int?) -> Unit,
    onPercentChange: (Int, Int) -> Unit,
) {
    val colors = rememberPlanningColors()
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(MarkerTouchTarget)
            .testTag("budget_threshold_slider"),
        contentAlignment = Alignment.CenterStart,
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val insetPx = with(density) { TrackHorizontalInset.toPx() }
        val trackWidthPx = (widthPx - insetPx * 2f).coerceAtLeast(1f)
        val touchSizePx = with(density) { MarkerTouchTarget.toPx() }

        val latestEditable by rememberUpdatedState(editable)
        val latestOnPercentChange by rememberUpdatedState(onPercentChange)
        val latestOnDragStateChange by rememberUpdatedState(onDragStateChange)
        val latestInsetPx by rememberUpdatedState(insetPx)
        val latestTrackWidthPx by rememberUpdatedState(trackWidthPx)

        // Parent gesture container so dragging works both directly on markers and along the track,
        // while taps pass to each marker's clickable target to toggle the inline − / + stepper.
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    var activeDrag: Int? = null
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val relX = startOffset.x - latestInsetPx
                            val index = BudgetThresholdRules.nearestEditableMarker(
                                editable = latestEditable,
                                positionPx = relX,
                                trackWidthPx = latestTrackWidthPx,
                            )
                            activeDrag = index
                            latestOnDragStateChange(index)
                            if (index != null) {
                                val next = BudgetThresholdRules.dragPercent(
                                    editable = latestEditable,
                                    index = index,
                                    positionPx = relX,
                                    trackWidthPx = latestTrackWidthPx,
                                )
                                if (next != latestEditable[index]) {
                                    latestOnPercentChange(index, next)
                                }
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            val index = activeDrag ?: return@detectHorizontalDragGestures
                            if (index !in latestEditable.indices) return@detectHorizontalDragGestures
                            change.consume()
                            val relX = change.position.x - latestInsetPx
                            val next = BudgetThresholdRules.dragPercent(
                                editable = latestEditable,
                                index = index,
                                positionPx = relX,
                                trackWidthPx = latestTrackWidthPx,
                            )
                            if (next != latestEditable[index]) {
                                latestOnPercentChange(index, next)
                            }
                        },
                        onDragEnd = {
                            activeDrag = null
                            latestOnDragStateChange(null)
                        },
                        onDragCancel = {
                            activeDrag = null
                            latestOnDragStateChange(null)
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Zone-colored bar with rounded outer caps.
            Canvas(modifier = Modifier.matchParentSize()) {
                val trackHeight = TrackThickness.toPx()
                val top = (size.height - trackHeight) / 2f
                val startX = insetPx
                val endX = insetPx + trackWidthPx
                val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                val clip = Path().apply {
                    addRoundRect(RoundRect(Rect(startX, top, endX, top + trackHeight), radius))
                }
                clipPath(clip) {
                    drawRect(
                        color = colors.pillTrack,
                        topLeft = Offset(startX, top),
                        size = Size(trackWidthPx, trackHeight),
                    )
                    val firstX = editable.firstOrNull()?.let { startX + trackWidthPx * (it / 100f) } ?: endX
                    val lastX = editable.lastOrNull()?.let { startX + trackWidthPx * (it / 100f) } ?: startX

                    // Safe zone before the first warning.
                    drawRect(
                        color = colors.primaryDeep.copy(alpha = 0.22f),
                        topLeft = Offset(startX, top),
                        size = Size((firstX - startX).coerceAtLeast(0f), trackHeight),
                    )
                    // Warning zone between first warning and near-limit.
                    if (editable.size >= 2) {
                        drawRect(
                            color = colors.warningAmber,
                            topLeft = Offset(firstX, top),
                            size = Size((lastX - firstX).coerceAtLeast(0f), trackHeight),
                        )
                    }
                    // Near-limit to 100 % limit zone.
                    val finalStart = if (editable.isNotEmpty()) lastX else startX
                    val finalWidth = (endX - finalStart).coerceAtLeast(0f)
                    if (finalWidth > 0f) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(colors.nearLimitOrange, colors.expenseCoral),
                                startX = finalStart,
                                endX = endX,
                            ),
                            topLeft = Offset(finalStart, top),
                            size = Size(finalWidth, trackHeight),
                        )
                    }
                }
            }

            // Fixed, non-draggable 100 % limit stop marker.
            val fixedMarker = markers.last()
            val fixedSizePx = with(density) { 16.dp.toPx() }
            val fixedLeftPx = (insetPx + trackWidthPx - fixedSizePx / 2f).roundToInt()
            Box(
                modifier = Modifier
                    .offset { IntOffset(fixedLeftPx, 0) }
                    .size(16.dp)
                    .shadow(elevation = 1.dp, shape = RoundedCornerShape(4.dp))
                    .background(colors.surfaceCard, RoundedCornerShape(4.dp))
                    .padding(2.dp)
                    .background(fixedMarker.color, RoundedCornerShape(3.dp))
                    .testTag("budget_threshold_fixed")
                    .semantics {
                        contentDescription = "Límite fijo, 100 por ciento" +
                            (fixedMarker.amountLabel?.let { ", $it" }.orEmpty())
                        stateDescription = "Fijo"
                    },
            )

            // Draggable warning markers with >= 48 dp touch targets and slider semantics.
            markers.forEach { marker ->
                val index = marker.editableIndex ?: return@forEach
                val bounds = BudgetThresholdRules.bounds(editable, index)
                val isSelected = selectedIndex == index
                val isDragging = draggingIndex == index
                val centerX = insetPx + trackWidthPx * (marker.percent / 100f)
                val touchLeftPx = (centerX - touchSizePx / 2f).coerceIn(0f, (widthPx - touchSizePx).coerceAtLeast(0f))
                val thumbOffsetPx = (centerX - (touchLeftPx + touchSizePx / 2f)).roundToInt()
                val description = BudgetThresholdRules.markerAccessibilityDescription(
                    label = marker.label,
                    percent = marker.percent,
                    amountLabel = marker.amountLabel,
                )

                Box(
                    modifier = Modifier
                        .offset { IntOffset(touchLeftPx.roundToInt(), 0) }
                        .size(MarkerTouchTarget)
                        .clip(CircleShape)
                        .testTag("budget_threshold_${index}_value")
                        .clickable(
                            onClickLabel = if (isSelected) "Ocultar ajuste de ${marker.label}" else "Ajustar ${marker.label}",
                            onClick = { onSelect(index) },
                        )
                        .semantics(mergeDescendants = true) {
                            contentDescription = description
                            stateDescription = if (isSelected) "Seleccionado, ${marker.percent} %" else "${marker.percent} %"
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                current = marker.percent.toFloat(),
                                range = bounds.first.toFloat()..bounds.last.toFloat(),
                                steps = (bounds.last - bounds.first - 1).coerceAtLeast(0),
                            )
                            setProgress { target ->
                                val next = target.roundToInt().coerceIn(bounds)
                                if (next == marker.percent) {
                                    false
                                } else {
                                    onPercentChange(index, next)
                                    true
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier.offset { IntOffset(thumbOffsetPx, 0) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected || isDragging) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(marker.color.copy(alpha = 0.22f), CircleShape),
                            )
                        }
                        val thumbSize = if (isDragging) 26.dp else 22.dp
                        Box(
                            modifier = Modifier
                                .size(thumbSize)
                                .shadow(elevation = if (isDragging) 4.dp else 2.dp, shape = CircleShape)
                                .background(marker.color, CircleShape)
                                .border(2.5.dp, colors.surfaceCard, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(colors.surfaceCard, CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetThresholdMarkerLabels(
    markers: List<BudgetThresholdMarker>,
    selectedIndex: Int?,
) {
    val colors = rememberPlanningColors()
    val density = LocalDensity.current
    val insetPx = with(density) { TrackHorizontalInset.toPx() }
    val minGapPx = with(density) { LabelMinGap.toPx() }

    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            markers.forEach { marker ->
                val isSelected = marker.editableIndex != null && marker.editableIndex == selectedIndex
                val isFixed = marker.editableIndex == null
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (marker.amountLabel != null) {
                        Text(
                            text = if (isFixed) "límite" else marker.amountLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) colors.primaryDeep else colors.primaryText,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = "${marker.percent} %",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.secondaryMuted,
                            maxLines = 1,
                            softWrap = false,
                        )
                    } else {
                        Text(
                            text = "${marker.percent} %",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) colors.primaryDeep else colors.primaryText,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val containerWidth = constraints.maxWidth.toFloat()
        val trackWidth = (containerWidth - insetPx * 2f).coerceAtLeast(1f)
        val desiredCenters = markers.map { marker ->
            insetPx + trackWidth * (marker.percent / 100f)
        }
        val offsets = BudgetThresholdRules.resolveLabelOffsetsPx(
            desiredCentersPx = desiredCenters,
            labelWidthsPx = placeables.map { it.width.toFloat() },
            containerWidthPx = containerWidth,
            minGapPx = minGapPx,
        )
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { index, placeable ->
                placeable.placeRelative(offsets[index].roundToInt(), 0)
            }
        }
    }
}

@Composable
private fun BudgetThresholdStepperBar(
    marker: BudgetThresholdMarker,
    index: Int,
    bounds: IntRange,
    onStep: (Int) -> Unit,
) {
    val colors = rememberPlanningColors()
    val canDecrease = marker.percent > bounds.first
    val canIncrease = marker.percent < bounds.last
    val subtitle = buildString {
        append("${marker.percent} %")
        marker.amountLabel?.let { append(" · $it") }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.pillTrack,
        border = BorderStroke(1.dp, marker.color.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("budget_threshold_stepper"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(marker.color, CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = marker.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primaryText,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.secondaryMuted,
                )
            }
            IconButton(
                onClick = { onStep(-1) },
                enabled = canDecrease,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("budget_threshold_${index}_minus"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Disminuir ${marker.label}",
                    tint = if (canDecrease) colors.primaryDeep else colors.secondaryMuted.copy(alpha = 0.4f),
                )
            }
            IconButton(
                onClick = { onStep(1) },
                enabled = canIncrease,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("budget_threshold_${index}_plus"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Aumentar ${marker.label}",
                    tint = if (canIncrease) colors.primaryDeep else colors.secondaryMuted.copy(alpha = 0.4f),
                )
            }
        }
    }
}

@Composable
private fun BudgetThresholdSummaryRow(marker: BudgetThresholdMarker) {
    val colors = rememberPlanningColors()
    val fullText = BudgetThresholdRules.alertSummaryText(
        label = marker.label,
        percent = marker.percent,
        amountLabel = marker.amountLabel,
        isFixedLimit = marker.editableIndex == null,
    )
    val highlight = marker.amountLabel ?: "${marker.percent} %"
    val annotated = remember(fullText, highlight) {
        buildAnnotatedString {
            append(fullText)
            val start = fullText.lastIndexOf(highlight)
            if (start >= 0) {
                addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, start + highlight.length)
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(marker.color, CircleShape),
        )
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.primaryText,
        )
    }
}
