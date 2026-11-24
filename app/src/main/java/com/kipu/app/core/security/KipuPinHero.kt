package com.kipu.app.core.security

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** How the hero's knots and message read: neutral, rejected, weak/waiting, or accepted. */
enum class KipuPinTone { Idle, Error, Warning, Success }

/** Flat top and sides with a gentle arc along the bottom edge, as in the design. */
private val CurvedBottomShape = GenericShape { size, _ ->
    val depth = size.height * 0.09f
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height - depth)
    quadraticTo(size.width / 2f, size.height + depth, 0f, size.height - depth)
    close()
}

private val HeroHeight = 310.dp
private val MainCordY = 76.dp
private val KnotDrop = 68.dp
private val CordLengths = listOf(96.dp, 84.dp, 110.dp, 90.dp, 102.dp, 88.dp)

/**
 * Kipu's quipu-style PIN header: six hanging cords on the brand gradient, one knot tied per typed
 * digit. Errors shake the cords and turn the knots red; success gathers the cords into a check.
 * Decorative motion is skipped when the system asks for reduced motion.
 */
@Composable
fun KipuPinHero(
    title: String,
    message: String?,
    filled: Int,
    tone: KipuPinTone,
    errorTick: Int,
    modifier: Modifier = Modifier,
    trailingLabel: String? = null,
) {
    val colors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val success = tone == KipuPinTone.Success

    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorTick) {
        if (errorTick > 0 && !reducedMotion) {
            shake.snapTo(0f)
            shake.animateTo(0f, keyframes {
                durationMillis = 500
                -12f at 75; 10f at 150; -8f at 225; 6f at 300; -3f at 375; 0f at 500
            })
        }
    }

    val converge = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    val badge = remember { Animatable(0f) }
    val check = remember { Animatable(0f) }
    LaunchedEffect(success, reducedMotion) {
        if (!success) {
            converge.snapTo(0f); burst.snapTo(0f); badge.snapTo(0f); check.snapTo(0f)
        } else if (reducedMotion) {
            converge.snapTo(1f); badge.snapTo(1f); check.snapTo(1f)
        } else {
            coroutineScope {
                launch { converge.animateTo(1f, tween(900)) }
                launch { burst.animateTo(1f, tween(900, delayMillis = 750)) }
                launch {
                    badge.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f))
                }
                launch { check.animateTo(1f, tween(450, delayMillis = 450)) }
            }
        }
    }

    val infinite = rememberInfiniteTransition(label = "pinSway")
    val sway = CordLengths.indices.map { i ->
        val deg by infinite.animateFloat(
            initialValue = -2.2f,
            targetValue = 2.2f,
            animationSpec = infiniteRepeatable(
                tween((4800 + i * 600), easing = LinearEasing),
                RepeatMode.Reverse,
                initialStartOffset = StartOffset(i * 900),
            ),
            label = "sway$i",
        )
        if (reducedMotion) 0f else deg
    }
    val slotPulse by infinite.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "slotPulse",
    )

    val tint by animateColorAsState(
        when (tone) {
            KipuPinTone.Error -> Color(0xFFFCA5A5)
            KipuPinTone.Warning -> Color(0xFFFDE68A)
            KipuPinTone.Success -> Color(0xFF99F6E4)
            KipuPinTone.Idle -> Color.White
        },
        label = "knotTint",
    )
    val knotScales = CordLengths.indices.map { i ->
        val on = i < filled || success
        val s by animateFloatAsState(
            if (on) 1f else 0f,
            if (reducedMotion) spring(stiffness = Spring.StiffnessHigh) else spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
            label = "knot$i",
        )
        s
    }
    val rings = CordLengths.indices.map { remember { Animatable(1f) } }
    CordLengths.indices.forEach { i ->
        val on = i < filled
        LaunchedEffect(on, reducedMotion) {
            if (on && !reducedMotion) {
                rings[i].snapTo(0f)
                rings[i].animateTo(1f, tween(700))
            } else {
                rings[i].snapTo(1f)
            }
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(CurvedBottomShape)
            .background(Brush.linearGradient(listOf(colors.heroGradientStart, colors.heroGradientEnd)))
            .statusBarsPadding(),
    ) {
        Box(Modifier.fillMaxWidth().height(HeroHeight)) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(HeroHeight)
                    .graphicsLayer { translationX = shake.value * density }
                    .semantics { contentDescription = "$filled de $KIPU_PIN_LENGTH dígitos ingresados"; liveRegion = LiveRegionMode.Polite },
            ) {
                drawCords(
                    filled = filled, tint = tint, sway = sway, knotScales = knotScales,
                    rings = rings.map { it.value }, slotPulse = slotPulse,
                    converge = converge.value, burst = burst.value, badge = badge.value, check = check.value,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val logoShape = RoundedCornerShape(10.dp)
                Image(
                    painterResource(R.drawable.kipu_logo), null,
                    Modifier.size(36.dp).clip(logoShape).border(2.dp, Color.White.copy(alpha = 0.92f), logoShape),
                )
                Spacer(Modifier.width(10.dp))
                Text("Kipu", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.weight(1f))
                if (trailingLabel != null) {
                    Text(trailingLabel, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                } else {
                    Icon(Icons.Outlined.Lock, contentDescription = "Aplicación bloqueada", tint = Color.White.copy(alpha = 0.85f))
                }
            }
            Column(
                Modifier.align(Alignment.BottomStart).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.semantics { heading() },
                )
                val pillBg: Color
                val pillFg: Color
                when (tone) {
                    KipuPinTone.Error -> { pillBg = Color(0xFFFEE2E2); pillFg = Color(0xFF991B1B) }
                    KipuPinTone.Warning -> { pillBg = Color(0xFFFEF3C7); pillFg = Color(0xFF5A3200) }
                    else -> { pillBg = Color.White.copy(alpha = 0.16f); pillFg = Color.White }
                }
                // Reserve the pill's height so the title does not jump when a message appears.
                Box(Modifier.height(34.dp), contentAlignment = Alignment.CenterStart) {
                    if (!message.isNullOrBlank()) {
                        Text(
                            message,
                            color = pillFg,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .background(pillBg, RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawCords(
    filled: Int,
    tint: Color,
    sway: List<Float>,
    knotScales: List<Float>,
    rings: List<Float>,
    slotPulse: Float,
    converge: Float,
    burst: Float,
    badge: Float,
    check: Float,
) {
    val w = size.width
    val cx = w / 2f
    val mainY = MainCordY.toPx()
    val sag = 20.dp.toPx()
    val spacing = minOf(52.dp.toPx(), (w - 48.dp.toPx()) / 5f)
    val fade = (1f - ((converge - 0.6f) / 0.4f)).coerceIn(0f, 1f)

    val main = Path().apply {
        moveTo(-10.dp.toPx(), mainY)
        quadraticTo(cx, mainY + sag, w + 10.dp.toPx(), mainY)
    }
    drawPath(main, Color.White.copy(alpha = 0.55f), style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Round))

    CordLengths.forEachIndexed { i, lengthDp ->
        val x = cx + (i - 2.5f) * spacing
        val t = ((x + 10.dp.toPx()) / (w + 20.dp.toPx())).coerceIn(0f, 1f)
        val y0 = mainY + 2f * t * (1f - t) * sag
        val length = lengthDp.toPx()
        val knotY = y0 + KnotDrop.toPx()
        translate(left = (cx - x) * converge) {
            rotate(degrees = sway[i], pivot = Offset(x, y0)) {
                val cord = Path().apply {
                    moveTo(x, y0)
                    quadraticTo(x + 3.dp.toPx(), y0 + length / 2f, x, y0 + length)
                }
                drawPath(cord, Color.White.copy(alpha = 0.5f * fade), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(Color.White.copy(alpha = 0.7f * fade), 2.6.dp.toPx(), Offset(x, y0 + length))
                val on = i < filled
                if (!on && knotScales[i] < 0.05f) {
                    val alpha = (if (i == filled) slotPulse else 0.5f) * fade
                    drawCircle(
                        Color.White.copy(alpha = alpha), 7.dp.toPx(), Offset(x, knotY),
                        style = Stroke(1.8.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
                    )
                }
                if (knotScales[i] > 0.01f) {
                    drawCircle(tint.copy(alpha = fade), 9.dp.toPx() * knotScales[i], Offset(x, knotY))
                }
                if (on && rings[i] < 1f) {
                    val p = rings[i]
                    drawCircle(
                        tint.copy(alpha = 0.7f * (1f - p) * fade), 9.dp.toPx() * (0.6f + 2f * p),
                        Offset(x, knotY), style = Stroke(2.dp.toPx()),
                    )
                }
            }
        }
    }

    if (burst > 0f && burst < 1f) {
        drawCircle(
            Color.White.copy(alpha = 0.7f * (1f - burst)), 34.dp.toPx() * (1f + 1.8f * burst),
            Offset(cx, mainY + 84.dp.toPx()), style = Stroke(3.dp.toPx()),
        )
    }
    if (badge > 0f) {
        val c = Offset(cx, mainY + 84.dp.toPx())
        val r = 34.dp.toPx() * badge
        drawCircle(Color.White.copy(alpha = badge.coerceAtMost(1f)), r, c)
        val u = 34.dp.toPx() / 34f
        val tick = Path().apply {
            moveTo(c.x - 17f * u, c.y + 1f * u)
            lineTo(c.x - 5f * u, c.y + 13f * u)
            lineTo(c.x + 19f * u, c.y - 13f * u)
        }
        val measure = PathMeasure().apply { setPath(tick, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * check, part, true)
        drawPath(
            part, Color(0xFF0F766E),
            style = Stroke(6.dp.toPx() * badge, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
