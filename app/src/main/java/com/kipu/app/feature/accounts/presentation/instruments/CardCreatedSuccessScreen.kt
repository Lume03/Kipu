package com.kipu.app.feature.accounts.presentation.instruments

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.presentation.FinancialTerminology
import com.kipu.app.feature.accounts.presentation.detail.Kibo3DCreditCard
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.CalmEmeraldColors
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

/**
 * Full-screen celebration after a credit card is configured: an animated check with pulsing rings,
 * the card itself, and the key terms the user just set. Replaces the former summary bottom sheet.
 */
@Composable
fun CardCreatedSuccessScreen(
    card: CreditCard,
    bankChoice: BankChoice,
    onDismiss: () -> Unit,
    onViewDetail: (CreditCard) -> Unit,
    onBackToMoney: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    // One timeline drives the entrance: check pops, then text, card and summary rise in.
    val entrance = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) entrance.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            // Brand wash behind the header that fades into the page.
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 420.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to colors.heroGradientStart,
                            0.65f to colors.heroGradientEnd,
                            1f to colors.background,
                        ),
                    ),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Spacer(Modifier.size(12.dp))
                    PulsingSuccessCheck(progress = { entrance.value }, reducedMotion = reducedMotion)
                    Column(
                        Modifier.riseIn({ entrance.value }, start = 0.25f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "¡Tu tarjeta está lista!",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "${card.alias ?: "Tu tarjeta"} de ${bankChoice.name} ya puede registrar compras y vigilar tu línea.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                        )
                    }
                    Kibo3DCreditCard(card = card, modifier = Modifier.riseIn({ entrance.value }, start = 0.4f))
                    SummaryGrid(card, colors, Modifier.riseIn({ entrance.value }, start = 0.55f))
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 12.dp)
                        .riseIn({ entrance.value }, start = 0.7f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Button(
                        onClick = { onViewDetail(card) },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    ) {
                        Text("Ver mi tarjeta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = onBackToMoney, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Volver a Mi dinero", fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                    }
                }
            }
        }
    }
}

@Composable
private fun PulsingSuccessCheck(progress: () -> Float, reducedMotion: Boolean) {
    val pulse = if (reducedMotion) null else rememberInfiniteTransition(label = "successPulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "successPulseProgress",
    )
    val pop = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    Box(
        Modifier
            .size(132.dp)
            .semantics { contentDescription = "Tarjeta configurada con éxito" }
            .drawBehind {
                val phase = pulse?.value ?: return@drawBehind
                // Two rings half a cycle apart expand from the badge and fade out.
                listOf(phase, (phase + 0.5f) % 1f).forEach { t ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.35f * (1f - t) * progress()),
                        radius = size.minDimension / 2f * (0.55f + 0.45f * t),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(76.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
                .background(Color.White, CircleShape)
                .border(4.dp, Color.White.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = rememberCalmEmeraldColors().primaryDeep,
                modifier = Modifier
                    .size(42.dp)
                    .graphicsLayer {
                        val s = ((pop.value - 0.4f) / 0.6f).coerceIn(0f, 1.2f)
                        scaleX = s
                        scaleY = s
                    },
            )
        }
    }
}

@Composable
private fun SummaryGrid(card: CreditCard, colors: CalmEmeraldColors, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceCard,
        shadowElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryItem(Icons.Rounded.Shield, FinancialTerminology.TOTAL_CREDIT_LINE, colors, Modifier.weight(1f)) {
                    MoneyText(
                        money = Money(card.creditLimitMinorUnits, card.currency),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText,
                    )
                }
                SummaryItem(Icons.Rounded.NotificationsActive, "Alertas de uso", colors, Modifier.weight(1f)) {
                    SummaryValue("50 · 80 · 100%", colors)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryItem(Icons.Rounded.ContentCut, "Cierre", colors, Modifier.weight(1f)) {
                    SummaryValue("Día ${card.billingDay}", colors)
                }
                SummaryItem(Icons.Rounded.CalendarMonth, "Pago", colors, Modifier.weight(1f)) {
                    SummaryValue("Día ${card.dueDay}", colors)
                }
            }
        }
    }
}

@Composable
private fun SummaryItem(
    icon: ImageVector,
    label: String,
    colors: CalmEmeraldColors,
    modifier: Modifier,
    value: @Composable () -> Unit,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(38.dp)
                .background(colors.incomeBg, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.primaryDeep, modifier = Modifier.size(20.dp))
        }
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
            value()
        }
    }
}

@Composable
private fun SummaryValue(text: String, colors: CalmEmeraldColors) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.primaryText)
}

/** Fades and lifts content in once the shared entrance passes [start]. */
private fun Modifier.riseIn(progress: () -> Float, start: Float): Modifier = graphicsLayer {
    val local = ((progress() - start) / (1f - start)).coerceIn(0f, 1f)
    alpha = local
    translationY = (1f - local) * 32.dp.toPx()
}
