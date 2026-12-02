package com.kipu.app.feature.statements.presentation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.statements.domain.StatementImportSummary
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val cycleMonthFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.forLanguageTag("es-PE"))

internal fun LocalDate.statementMonth(): String =
    format(cycleMonthFormat).replace(".", "").replaceFirstChar { it.titlecase(Locale.ROOT) }

internal fun statementAmount(currency: Currency, amount: Long, masked: Boolean): String =
    statementSymbol(currency) + if (masked) "••••••" else statementPlainAmount(amount)

internal fun StatementImportSummary.debtDifference(currency: Currency): BigDecimal? {
    val bank = bankTotals[currency] ?: return null
    val kipu = kipuDebt[currency] ?: return null
    return BigDecimal.valueOf(bank, 2).subtract(BigDecimal.valueOf(kipu, 2)).abs()
}

@Composable
internal fun StatementQueuePanel(queue: StatementImportQueue, onResume: () -> Unit, onDismiss: () -> Unit, onAdjust: () -> Unit = {}) {
    val palette = rememberCalmEmeraldColors()
    val current = queue.current
    Surface(color = palette.surfaceCard, shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier.testTag("statement_queue_panel")) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (current == null) {
                StatementSummaryHero("Importación lista", "${queue.confirmed} de ${queue.total} estados confirmados")
                StatementCounts(queue.summaries)
                queue.summaries.lastOrNull()?.let { summary ->
                    if (summary.bankTotals.isNotEmpty() || summary.kipuDebt.isNotEmpty()) {
                        HorizontalDivider(color = palette.borderSubtle)
                        StatementDebtComparison(summary, onAdjust.takeIf { summary.canAdjustOpeningDebt })
                    }
                }
            } else {
                Text("Estados por revisar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.primaryText)
            }
            if (queue.issues.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                queue.issues.forEach { issue ->
                    Text(issue, style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (current == null) TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cerrar resumen", fontWeight = FontWeight.Bold) }
            else Button(onClick = onResume, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.primaryDeep, contentColor = palette.onPrimaryDeep),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text("Revisar estado ${queue.position + 1} de ${queue.statements.size} · ${current.cycleEnd.statementMonth()}", fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Success header shared by the per-statement and the total summary: the check pops in and then breathes with soft
 * rings, and the Kipu mark settles in the top-right corner. Reduced motion shows both at rest.
 */
@Composable
internal fun StatementSummaryHero(title: String, subtitle: String? = null, chip: String? = null) {
    val palette = rememberCalmEmeraldColors()
    val reduced = rememberReducedMotionEnabled()
    val entrance = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) entrance.snapTo(1f)
        else entrance.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    val pulse = if (reduced) null else rememberInfiniteTransition(label = "statementSummaryPulse")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "statementSummaryPulsePhase")
    val float = if (reduced) null else rememberInfiniteTransition(label = "statementSummaryLogo")
        .animateFloat(-1f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "statementSummaryLogoFloat")
    Box(Modifier.fillMaxWidth().testTag("statement_summary_hero")) {
        Image(painterResource(R.drawable.kipu_logo), "Kipu", Modifier.align(Alignment.TopEnd).size(40.dp).graphicsLayer {
            val p = entrance.value.coerceIn(0f, 1.2f)
            alpha = p.coerceAtMost(1f); scaleX = .6f + .4f * p; scaleY = scaleX
            val drift = float?.value ?: 0f
            rotationZ = 4f + drift * 3f
            translationY = drift * 2.dp.toPx()
        }.clip(RoundedCornerShape(12.dp)))
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val ring = palette.primaryDeep
            Box(Modifier.size(96.dp).drawBehind {
                val phase = pulse?.value ?: return@drawBehind
                // Two soft rings half a cycle apart, the same breath as the card-created success.
                listOf(phase, (phase + .5f) % 1f).forEach { t ->
                    drawCircle(ring.copy(alpha = .16f * (1f - t)), radius = size.minDimension / 2f * (.6f + .4f * t))
                }
            }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(60.dp).graphicsLayer { scaleX = entrance.value; scaleY = entrance.value }
                    .background(palette.primaryDeep, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(34.dp), tint = palette.onPrimaryDeep)
                }
            }
            chip?.let { StatementToneChip(it, "teal") }
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = palette.primaryText,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted, textAlign = TextAlign.Center) }
        }
    }
}

/** Only the counts that happened, as label · number rows. */
@Composable
internal fun StatementCounts(summaries: Iterable<StatementImportSummary>) {
    val palette = rememberCalmEmeraldColors()
    Column(Modifier.testTag("statement_counts")) {
        summaries.statementCounts().filter { it.second > 0 }.forEach { (label, count) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted)
                Text(count.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = palette.primaryText)
            }
        }
    }
}

/** Per currency: «Coincide», or «Diferencia de S/ 40.00» with «Ajustar deuda» when the latest cycle allows it. */
@Composable
internal fun StatementDebtComparison(summary: StatementImportSummary, onAdjust: (() -> Unit)? = null, enabled: Boolean = true) {
    val palette = rememberCalmEmeraldColors()
    val masked = LocalBalanceMasked.current
    val currencies = (summary.bankTotals.keys + summary.kipuDebt.keys).sortedBy { it.ordinal }
    val adjustOn = currencies.firstOrNull { summary.debtDifference(it)?.let { difference -> difference.signum() != 0 } == true }
    Column(Modifier.testTag("statement_debt_comparison"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        currencies.forEach { currency ->
            val difference = summary.debtDifference(currency)
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(currency.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = palette.secondaryMuted)
                when {
                    difference == null -> StatementToneChip("Sin comparación", "gray")
                    difference.signum() == 0 -> StatementToneChip("Coincide", "ok", Icons.Rounded.Check)
                    else -> {
                        val amount = if (masked) "••••••" else statementPlainAmount(difference)
                        Text("Diferencia de ${statementSymbol(currency)}$amount", style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold, color = statementTone("warn").fg)
                    }
                }
                Spacer(Modifier.weight(1f))
                if (onAdjust != null && currency == adjustOn) OutlinedButton(onClick = onAdjust, enabled = enabled, shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.heightIn(min = 40.dp)) {
                    Text("Ajustar deuda", fontWeight = FontWeight.Bold, color = palette.primaryDeep)
                }
            }
        }
    }
}
