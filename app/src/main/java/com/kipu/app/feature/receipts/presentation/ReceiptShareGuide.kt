package com.kipu.app.feature.receipts.presentation

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.R
import com.kipu.app.feature.receipts.domain.ReceiptGuideTimeline
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import kotlin.math.min

private val YapePurple = Color(0xFF6C1D8E)
private val YapeInk = Color(0xFF2D1B3D)
private val YapeMuted = Color(0xFF5B4F68)
private val YapeLabel = Color(0xFF6B5E78)
private val YapeTeal = Color(0xFF12B5A6)
private val SheetDark = Color(0xFF1E1E23)
private val SheetLine = Color(0xFF33333B)
private val GuideTeal = Color(0xFF0F766E)
private val GuideGreen = Color(0xFF15803D)
private val EaseOut = CubicBezierEasing(.22f, .8f, .3f, 1f)
private val EaseInOut = CubicBezierEasing(.42f, 0f, .58f, 1f)

private const val PHONE_W = 196f
private const val PHONE_H = 344f
private const val SCREEN_W = 184f
private const val SCREEN_H = 278f

// Targets the finger and the focus pulses aim at, in screen coordinates (dp).
private const val SHARE_X = 110f
private const val SHARE_Y = 82f
private const val SHARE_W = 58f
private const val SHARE_H = 15f
private const val SHEET_Y = 128f
private const val CELL_W = 32.8f
private const val KIPU_X = 4f + 6f + CELL_W * 1.5f
private const val KIPU_Y = SHEET_Y + 89f + 13f

/**
 * Full-screen, finite and pausable guide: a phone shows the real sequence (Yape → share menu → Kipu).
 * One clock per scene drives every movement; nothing repeats forever so Compose tests stay idle.
 */
@Composable
fun ReceiptShareGuide(onDismiss: () -> Unit, reducedMotion: Boolean = rememberReducedMotionEnabled()) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var autoplay by rememberSaveable { mutableStateOf(true) }
    var playing by rememberSaveable { mutableStateOf(true) }
    var replay by rememberSaveable { mutableIntStateOf(0) }
    val time = remember(step, replay) { Animatable(0f) }
    val duration = ReceiptGuideTimeline.durations[step]
    val palette = rememberCalmEmeraldColors()
    fun go(target: Int) {
        step = target.coerceIn(0, 2)
        autoplay = false
        playing = true
    }
    LaunchedEffect(step, replay, playing, reducedMotion) {
        if (reducedMotion) { time.snapTo(duration); return@LaunchedEffect }
        if (!playing) return@LaunchedEffect
        time.animateTo(duration, tween(((duration - time.value) * 1000).toInt().coerceAtLeast(1), easing = LinearEasing))
        if (autoplay && step < 2) step++ else playing = false
    }
    // Kipu "opens" from its icon; this is the only transition that survives a step change.
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(step, reducedMotion) {
        val target = if (step == 2) 1f else 0f
        if (reducedMotion) reveal.snapTo(target) else reveal.animateTo(target, tween(550, easing = CubicBezierEasing(.4f, 0f, .2f, 1f)))
    }
    val footer = ReceiptGuideTimeline.footerVisible(step, time.value, !autoplay, reducedMotion)
    val footerP by animateFloatAsState(if (footer) 1f else 0f, tween(if (reducedMotion) 0 else 550, easing = EaseOut), label = "guideFooter")
    val bonus = remember { Animatable(0f) }
    LaunchedEffect(footer, reducedMotion, playing) {
        if (!footer) bonus.snapTo(0f)
        else if (reducedMotion) bonus.snapTo(1f)
        else if (playing || time.value >= duration) {
            bonus.animateTo(1f, tween(((1f - bonus.value) * 1600).toInt().coerceAtLeast(1), easing = LinearEasing))
        }
    }

    Surface(color = palette.background, modifier = Modifier.fillMaxSize().testTag("receipt_share_guide")) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val stageHeight = (maxHeight * .5f).coerceIn(290.dp, 440.dp)
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(50), color = palette.primaryDeep.copy(alpha = .12f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, palette.primaryDeep.copy(alpha = .25f))) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Share, null, Modifier.size(13.dp), tint = palette.primaryDeep)
                                Text("Guía rápida", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = palette.primaryDeep)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).offset(x = 10.dp)) {
                            Icon(Icons.Filled.Close, "Cerrar guía", tint = palette.secondaryMuted)
                        }
                    }
                    Text("¿Cómo compartir desde Yape?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = palette.primaryText)
                    Text("Tres toques, sin escribir nada.", style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted,
                        modifier = Modifier.padding(top = 2.dp))

                    var drag by remember { mutableFloatStateOf(0f) }
                    Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(stageHeight).clip(RoundedCornerShape(24.dp))
                        .background(if (palette.isDark) Brush.linearGradient(listOf(palette.surfaceCard, palette.background))
                        else Brush.linearGradient(listOf(Color(0xFFEFE4F5), Color(0xFFF4F1F8), Color(0xFFE3F4F0))))
                        .pointerInput(step) {
                            detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
                                if (drag < -40.dp.toPx()) go(step + 1) else if (drag > 40.dp.toPx()) go(step - 1)
                            }) { change, amount -> change.consume(); drag += amount }
                        }.semantics { contentDescription = "Demostración del paso ${step + 1} de 3. Desliza para cambiar de paso." }) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val fit = min(maxWidth * .74f / PHONE_W.dp, (maxHeight - 18.dp) / (PHONE_H - 52f).dp).coerceIn(.8f, 1.6f)
                            val base = LocalDensity.current
                            // The phone is a drawing: it keeps its proportions whatever the font size is.
                            CompositionLocalProvider(LocalDensity provides Density(base.density, 1f)) {
                                Phone(step, { time.value }, reducedMotion, { reveal.value },
                                    Modifier.align(Alignment.TopCenter).padding(top = 18.dp).requiredSize(PHONE_W.dp, PHONE_H.dp)
                                        .graphicsLayer { scaleX = fit; scaleY = fit; transformOrigin = TransformOrigin(.5f, 0f) })
                            }
                        }
                        Text("Datos de ejemplo", Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = .85f)).padding(horizontal = 8.dp, vertical = 3.dp),
                            color = Color(0xFF6B5E78), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        IconButton(enabled = !reducedMotion, onClick = {
                            if (time.value >= duration) { step = 0; replay++; autoplay = true; playing = true }
                            else playing = !playing
                        }, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(48.dp).clip(CircleShape)
                            .background(Color.White.copy(alpha = .92f)).testTag("receipt_guide_play_pause")) {
                            Icon(if (playing && !reducedMotion) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                if (playing && !reducedMotion) "Pausar animación" else "Reproducir animación", tint = Color(0xFF0F172A))
                        }
                    }

                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("Compartir", "Elegir Kipu", "Confirmar").forEachIndexed { index, label ->
                            val fraction = when { index < step -> 1f; index > step -> 0f; else -> (time.value / duration).coerceIn(0f, 1f) }
                            val tint = if (index <= step) palette.primaryDeep else palette.secondaryMuted
                            Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable { go(index) }.testTag("receipt_guide_step_${index + 1}")
                                .semantics {
                                    contentDescription = "Paso ${index + 1} de 3: $label"
                                    stateDescription = if (index < step) "Completado" else if (index == step) "Actual" else "Pendiente"
                                }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(palette.borderSubtle)) {
                                    Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(palette.primaryDeep, RoundedCornerShape(2.dp)))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (index < step) Icon(Icons.Filled.Check, null, Modifier.size(13.dp), tint = tint)
                                    Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = tint)
                                }
                            }
                        }
                    }

                    Crossfade(step, animationSpec = tween(if (reducedMotion) 0 else 300), label = "guideText", modifier = Modifier.padding(top = 10.dp)) { s ->
                        Column {
                            Text(listOf("Toca «Compartir» en Yape", "Elige Kipu en la lista", "Revisa y confirma")[s],
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = palette.primaryText)
                            Text(listOf(
                                "Está arriba a la derecha de la constancia, justo después de yapear o recibir un pago.",
                                "Aparece en la fila de apps del menú de compartir. Si no la ves, desliza hacia la izquierda.",
                                "Kipu lee la imagen en tu teléfono. Nada se registra hasta que tú confirmes.",
                            )[s], style = MaterialTheme.typography.bodyMedium, color = palette.secondaryMuted, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    if (footerP > 0.01f || bonus.value > 0f) {
                        Box(Modifier.padding(top = 12.dp, bottom = 8.dp).fillMaxWidth().graphicsLayer {
                            alpha = footerP; translationY = (1f - footerP) * 12.dp.toPx()
                        }.clip(RoundedCornerShape(16.dp)).background(palette.primaryDeep.copy(alpha = .1f)).padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(30.dp).graphicsLayer {
                                        val gone = ((bonus.value - .45f) / .35f).coerceIn(0f, 1f)
                                        alpha = 1f - gone; scaleX = 1f - .7f * gone; scaleY = scaleX; rotationZ = -10f * gone
                                    }.clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(listOf(Color(0xFFBFE6DF), Color(0xFF9CC9E6)))),
                                        contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(16.dp), tint = Color(0xFF0B5F58))
                                    }
                                    Image(painterResource(R.drawable.kipu_logo), null, Modifier.size(30.dp).graphicsLayer {
                                        val appear = ((bonus.value - .5f) / .3f).coerceIn(0f, 1f)
                                        alpha = appear
                                        val pop = if (appear < .6f) .7f + .42f * (appear / .6f) else 1.12f - .12f * ((appear - .6f) / .4f)
                                        scaleX = pop; scaleY = pop
                                    })
                                }
                                Column {
                                    Text("¿Tienes una captura?", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.bodyMedium, color = palette.primaryText)
                                    Text("También sirve: compártela desde Fotos.", style = MaterialTheme.typography.bodySmall, color = palette.secondaryMuted)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Surface(color = palette.surfaceCard, shadowElevation = 6.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (footerP > .01f) {
                            Box(Modifier.width(104.dp * footerP).padding(end = 10.dp * footerP).graphicsLayer { alpha = footerP }) {
                                Surface(onClick = { go(step - 1) }, enabled = step > 0 && footer, shape = RoundedCornerShape(16.dp), color = palette.surfaceCard,
                                    border = androidx.compose.foundation.BorderStroke(1.5.dp, palette.borderSubtle),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("receipt_guide_back")) {
                                    Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp), tint = palette.primaryText)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Atrás", fontWeight = FontWeight.Bold, color = palette.primaryText, maxLines = 1)
                                    }
                                }
                            }
                        }
                        Surface(onClick = { if (footer) onDismiss() else go(step + 1) }, shape = RoundedCornerShape(16.dp), color = palette.primaryDeep,
                            contentColor = palette.onPrimaryDeep, modifier = Modifier.weight(1f).heightIn(min = 54.dp).testTag("receipt_guide_primary")) {
                            Crossfade(footer, animationSpec = tween(if (reducedMotion) 0 else 350), label = "guideCta") { done ->
                                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    if (done) {
                                        Icon(Icons.Filled.Check, null, Modifier.size(19.dp))
                                        Spacer(Modifier.width(9.dp))
                                        Text("Volver a comprobantes", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    } else {
                                        Text("Siguiente", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.width(8.dp))
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Time helpers
// ---------------------------------------------------------------------------------------------

private fun ramp(t: Float, start: Float, duration: Float): Float = ((t - start) / duration).coerceIn(0f, 1f)
private fun easeOut(p: Float): Float = EaseOut.transform(p)

/** Rises 10 dp while fading in, like the CSS `up` keyframes of the design. */
private fun Modifier.rise(clock: () -> Float, start: Float, final: Boolean, dur: Float = .4f): Modifier = graphicsLayer {
    val p = if (final) 1f else easeOut(ramp(clock(), start, dur))
    alpha = p; translationY = (1f - p) * 10.dp.toPx()
}

private fun Modifier.at(x: Float, y: Float): Modifier = offset(x.dp, y.dp)

private data class FingerPose(val pos: Offset, val scale: Float, val alpha: Float)

private fun fingerPose(t: Float, start: Float, duration: Float, from: Offset, to: Offset): FingerPose? {
    if (t < start || t > start + duration) return null
    val f = (t - start) / duration
    val alpha = when { f < .18f -> f / .18f; f > .84f -> 1f - (f - .84f) / .16f; else -> 1f }
    val move = EaseInOut.transform(((f - .18f) / .44f).coerceIn(0f, 1f))
    val scale = when { f < .62f -> 1f; f < .72f -> 1f - .2f * ((f - .62f) / .1f); f < .84f -> .8f + .2f * ((f - .72f) / .12f); else -> 1f }
    return FingerPose(Offset(from.x + (to.x - from.x) * move, from.y + (to.y - from.y) * move), scale, alpha)
}

// ---------------------------------------------------------------------------------------------
// The phone (drawn in a 196 × 344 dp design space and scaled by the caller)
// ---------------------------------------------------------------------------------------------

/** Single-line text with a tight line height, sized for the small phone drawing. */
@Composable
private fun Mini(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    lineFactor: Float = 1.2f,
    italic: Boolean = false,
    spacing: TextUnit = TextUnit.Unspecified,
) = Text(text, modifier, color = color, fontSize = size.sp, lineHeight = (size * lineFactor).sp, fontWeight = weight,
    fontStyle = if (italic) FontStyle.Italic else null, letterSpacing = spacing, maxLines = 1, softWrap = false)

/** The CSS `cardIn` keyframes: rises 16 dp and grows from 97 % while fading in. */
private fun Modifier.cardIn(clock: () -> Float, start: Float, final: Boolean): Modifier = graphicsLayer {
    val p = if (final) 1f else easeOut(ramp(clock(), start, .5f))
    alpha = p; translationY = (1f - p) * 16.dp.toPx(); scaleX = .97f + .03f * p; scaleY = scaleX
}

/** The CSS `pop` keyframes: 55 % → 108 % → 100 %. */
private fun popScale(p: Float): Float = if (p < .6f) .55f + .53f * (p / .6f) else 1.08f - .08f * ((p - .6f) / .4f)

private fun Modifier.dividerLine(color: Color): Modifier = fillMaxWidth().height(1.dp).background(color)

@Composable
private fun Phone(step: Int, clock: () -> Float, reduced: Boolean, reveal: () -> Float, modifier: Modifier) {
    Box(modifier.shadow(16.dp, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), ambientColor = Color(0xFF0F172A), spotColor = Color(0xFF0F172A))
        .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(Color(0xFF111827))) {
        Box(Modifier.at(6f, 6f).size(SCREEN_W.dp, SCREEN_H.dp).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(YapePurple)) {
            YapeReceiptScreen(step, clock, reduced)
            if (step >= 1) ShareSheet(step, clock, reduced)
            KipuReviewScreen(step, clock, reduced, reveal)
            Overlay(step, clock, reduced)
            Box(Modifier.at(88.5f, 6f).size(7.dp).background(Color(0xFF111827), CircleShape))
        }
    }
}

/** A payment confirmation in the style of Yape: purple screen, white card and «Compartir» at the top right. */
@Composable
private fun YapeReceiptScreen(step: Int, clock: () -> Float, reduced: Boolean) {
    val final = reduced || step > 0
    Box(Modifier.fillMaxSize().background(YapePurple)) {
        Canvas(Modifier.size(SCREEN_W.dp, 74.dp)) {
            val k = 1.dp.toPx()
            fun p(x: Float, y: Float) = Offset(x * k, y * k)
            val center = p(92f, 40f)
            // Slow rays behind the medallion; they follow the scene clock so nothing loops forever.
            rotate(if (reduced) 0f else clock() * 9f, pivot = center) {
                listOf(92f to 2f, 120f to 10f, 134f to 30f, 132f to 56f, 64f to 10f, 50f to 30f, 52f to 56f, 106f to 4f, 78f to 4f).forEach { (x, y) ->
                    drawLine(Color(0xFFE9C8F5).copy(alpha = .22f), center, p(x, y), .8f * k)
                }
            }
            drawRoundRect(Color(0xFFC99BE0).copy(alpha = .55f), p(6f, 14f), Size(172f * k, 54f * k), CornerRadius(4f * k), style = Stroke(.8f * k))
            drawRoundRect(Color(0xFFC99BE0).copy(alpha = .3f), p(10f, 18f), Size(164f * k, 46f * k), CornerRadius(3f * k),
                style = Stroke(.6f * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.5f * k, 1.5f * k))))
            drawCircle(Color(0xFF5A1677), 24f * k, center)
            drawCircle(Color(0xFFD7B0EA).copy(alpha = .6f), 24f * k, center, style = Stroke(1f * k))
            drawCircle(Color(0xFFD7B0EA).copy(alpha = .5f), 19f * k, center,
                style = Stroke(.6f * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f * k, 1.4f * k))))
            val glyph = Color(0xFFE9C8F5)
            drawCircle(glyph, 4f * k, p(92f, 34f), style = Stroke(1.4f * k))
            drawPath(Path().apply {
                moveTo(84f * k, 47f * k); cubicTo(84f * k, 41f * k, 87.5f * k, 37f * k, 92f * k, 37f * k)
                cubicTo(96.5f * k, 37f * k, 100f * k, 41f * k, 100f * k, 47f * k)
            }, glyph, style = Stroke(1.4f * k, cap = StrokeCap.Round))
            drawCircle(YapeTeal, 7f * k, p(32f, 33f))
            drawCircle(Color(0xFF8B44A8), 9f * k, p(166f, 20f))
            drawLine(Color.White, p(162.5f, 16.5f), p(169.5f, 23.5f), 1.5f * k, cap = StrokeCap.Round)
            drawLine(Color.White, p(169.5f, 16.5f), p(162.5f, 23.5f), 1.5f * k, cap = StrokeCap.Round)
        }
        Box(Modifier.at(25f, 26f).size(14.dp), contentAlignment = Alignment.Center) { Mini("S/", 7f, Color.White, weight = FontWeight.ExtraBold) }
        Mini("Yape", 11f, Color.White, Modifier.at(17f, 43f), FontWeight.ExtraBold, italic = true)

        Box(Modifier.at(8f, 74f).size(168.dp, 168.dp).cardIn(clock, .2f, final).clip(RoundedCornerShape(11.dp)).background(Color.White)) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 9.dp)) {
                Mini("¡Yapeaste!", 11f, YapePurple, weight = FontWeight.ExtraBold)
                Row(Modifier.padding(top = 5.dp).rise(clock, .55f, final, .45f), verticalAlignment = Alignment.Bottom) {
                    Mini("S/", 13f, YapeInk, Modifier.padding(bottom = 4.dp), FontWeight.ExtraBold)
                    Spacer(Modifier.width(4.dp))
                    Mini("48", 22f, YapeInk, weight = FontWeight.ExtraBold, lineFactor = 1f)
                }
                Mini("Rosa Quisp*", 10f, YapeInk, Modifier.padding(top = 5.dp), FontWeight.ExtraBold)
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Filled.DateRange, null, Modifier.size(8.dp), tint = YapeMuted)
                    Mini("18 nov. 2026", 7.6f, YapeMuted)
                    Mini("|", 7.6f, Color(0xFFC9C2D2))
                    Icon(Icons.Filled.Schedule, null, Modifier.size(8.dp), tint = YapeMuted)
                    Mini("07:42 p. m.", 7.6f, YapeMuted)
                }
                Box(Modifier.padding(vertical = 7.dp).dividerLine(Color(0xFFECE7F1)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Mini("CÓDIGO DE SEGURIDAD", 6.2f, YapeLabel, weight = FontWeight.ExtraBold, spacing = .25.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("5", "2", "7").forEachIndexed { index, digit ->
                            Box(Modifier.size(13.dp, 14.dp).graphicsLayer {
                                val p = if (final) 1f else ramp(clock(), .8f + index * .1f, .35f)
                                alpha = p; rotationX = 90f * (1f - p); cameraDistance = 6f * density
                            }.clip(RoundedCornerShape(3.dp)).background(Color(0xFFEEEBF2)), contentAlignment = Alignment.Center) {
                                Mini(digit, 8f, YapeInk, weight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
                Box(Modifier.padding(top = 7.dp, bottom = 5.dp).dividerLine(Color(0xFFECE7F1)))
                Mini("DATOS DE LA TRANSACCIÓN", 6.2f, YapeLabel, Modifier.padding(bottom = 2.dp), FontWeight.ExtraBold, spacing = .25.sp)
                listOf("Nro. de celular" to "*** *** 418", "Destino" to "Yape", "Nro. de operación" to "31847206").forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth().height(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Mini(label, 7.4f, Color(0xFF4B3F58))
                        Mini(value, 7.4f, YapeInk, weight = FontWeight.Bold)
                    }
                }
            }
        }
        // «Compartir» lives on the screen layer so the finger and the focus pulse can aim at it.
        Row(Modifier.at(SHARE_X, SHARE_Y).size(SHARE_W.dp, SHARE_H.dp).cardIn(clock, .2f, final).clip(RoundedCornerShape(6.dp))
            .background(YapeTeal.copy(alpha = .16f * (if (final) 1f else ramp(clock(), 2.88f, .2f)))),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Share, null, Modifier.size(9.dp), tint = YapeTeal)
            Spacer(Modifier.width(3.dp))
            Mini("Compartir", 8.6f, YapeTeal, weight = FontWeight.ExtraBold)
        }
        Row(Modifier.at(8f, 248f).size(168.dp, 22.dp).cardIn(clock, .2f, final).clip(RoundedCornerShape(6.dp)).background(YapeTeal),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(9.dp), tint = Color.White)
            Spacer(Modifier.width(4.dp))
            Mini("Nuevo pago", 8.6f, Color.White, weight = FontWeight.ExtraBold)
        }
    }
}

private data class Contact(val initials: String, val name: String, val color: Color, val dot: Color)
private data class ShareApp(val label: String, val icon: ImageVector?, val color: Color, val tint: Color = Color.White)

/** The phone's dark share sheet: a row of contacts and a row of apps, with Kipu standing out. */
@Composable
private fun ShareSheet(step: Int, clock: () -> Float, reduced: Boolean) {
    val final = reduced || step == 2
    val contacts = listOf(
        Contact("PC", "Mi PC", Color(0xFF475569), Color(0xFF3B82F6)),
        Contact("AL", "Ana L.", Color(0xFFB45309), Color(0xFF22C55E)),
        Contact("JM", "Jorge M.", Color(0xFF0E7490), Color(0xFF22C55E)),
        Contact("FA", "Familia", Color(0xFF7C3AED), Color(0xFF22C55E)),
        Contact("PR", "Pía R.", Color(0xFFBE185D), Color(0xFF22C55E)),
    )
    val apps = listOf(
        ShareApp("Chat", Icons.Filled.Chat, Color(0xFF22C55E)),
        ShareApp("Kipu", null, Color.Transparent),
        ShareApp("Mensajería", Icons.AutoMirrored.Filled.Send, Color(0xFF38BDF8)),
        ShareApp("Fotos", Icons.Filled.PhotoLibrary, Color(0xFFFBBF24)),
        ShareApp("Imprimir", Icons.Filled.Print, Color(0xFFF1F5F9), Color(0xFF475569)),
    )
    fun Modifier.cell(index: Int, kipu: Boolean): Modifier = graphicsLayer {
        val t = clock()
        val enter = if (final) 1f else easeOut(ramp(t, .45f + index * .07f, .3f))
        val dim = if (kipu) 1f else 1f - .65f * (if (final) 1f else ramp(t, 1.6f, .4f))
        alpha = enter * dim; translationY = (1f - enter) * 8.dp.toPx()
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (final) 1f else ramp(clock(), 0f, .4f) }.background(Color(0x8C0A0410)))
        Box(Modifier.at(4f, SHEET_Y).size(176.dp, 150.dp).graphicsLayer {
            translationY = if (final) 0f else (1f - easeOut(ramp(clock(), 0f, .5f))) * 158.dp.toPx()
        }.clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(SheetDark)) {
            Mini("1 imagen", 10f, Color.White, Modifier.at(12f, 9f), FontWeight.Bold)
            Box(Modifier.at(0f, 29f).dividerLine(SheetLine))
            contacts.forEachIndexed { index, c ->
                Column(Modifier.at(6f + index * CELL_W, 37f).width(CELL_W.dp).cell(index, false),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(24.dp)) {
                        Box(Modifier.size(24.dp).background(c.color, CircleShape), contentAlignment = Alignment.Center) {
                            Mini(c.initials, 8f, Color.White, weight = FontWeight.ExtraBold)
                        }
                        Box(Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp).size(9.dp).background(SheetDark, CircleShape).padding(1.5.dp)
                            .background(c.dot, CircleShape))
                    }
                    Mini(c.name, 6.6f, Color(0xFFE5E7EB))
                }
            }
            Box(Modifier.at(0f, 80f).dividerLine(SheetLine))
            apps.forEachIndexed { index, app ->
                val kipu = app.icon == null
                Column(Modifier.at(6f + index * CELL_W, 89f).width(CELL_W.dp).cell(index + contacts.size, kipu),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(26.dp).graphicsLayer {
                        if (kipu) { val s = 1f + .14f * (if (final) 1f else ramp(clock(), 1.6f, .4f)); scaleX = s; scaleY = s }
                    }.clip(RoundedCornerShape(8.dp)).background(app.color), contentAlignment = Alignment.Center) {
                        if (kipu) Image(painterResource(R.drawable.kipu_logo), null, Modifier.size(26.dp))
                        else Icon(app.icon!!, null, Modifier.size(14.dp), tint = app.tint)
                    }
                    Mini(app.label, 6.6f, if (kipu) Color.White else Color(0xFFE5E7EB), weight = if (kipu) FontWeight.ExtraBold else FontWeight.Normal)
                }
            }
        }
    }
}

/** Kipu opens from its icon: the receipt is read on the phone and every field gets its check. */
@Composable
private fun KipuReviewScreen(step: Int, clock: () -> Float, reduced: Boolean, reveal: () -> Float) {
    if (step != 2 && reveal() <= 0f) return
    val final = reduced
    Box(Modifier.fillMaxSize().drawWithContent {
        val p = reveal()
        if (p > 0f) {
            val center = Offset(size.width * KIPU_X / SCREEN_W, size.height * KIPU_Y / SCREEN_H)
            val radius = size.maxDimension * 1.5f * p
            clipPath(Path().apply { addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius)) }) { this@drawWithContent.drawContent() }
        }
    }.background(Color(0xFFF8FAFC))) {
        Row(Modifier.at(12f, 18f).width(160.dp).rise(clock, .5f, final), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Mini("Revisar comprobante", 11.5f, Color(0xFF0F172A), weight = FontWeight.ExtraBold)
            Mini("1 de 1", 7.5f, Color(0xFF0B5F58), Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFE1F4F0))
                .padding(horizontal = 6.dp, vertical = 2.dp), FontWeight.ExtraBold)
        }
        Column(Modifier.at(10f, 40f).size(164.dp, 184.dp).cardIn(clock, .6f, final).shadow(3.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp)).background(Color.White)) {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(GuideTeal, Color(0xFF115E59)))).drawWithContent {
                drawContent()
                if (final) return@drawWithContent
                val p = ramp(clock(), .9f, 1.1f)
                if (p > 0f && p < 1f) {
                    val band = 14.dp.toPx()
                    val y = EaseInOut.transform(p) * size.height - band / 2
                    val a = when { p < .1f -> p / .1f; p > .9f -> (1f - p) / .1f; else -> 1f }
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF99F6E4).copy(alpha = .55f * a), Color.Transparent), startY = y, endY = y + band),
                        Offset(0f, y), Size(size.width, band))
                }
            }.padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 10.dp)) {
                Mini("Envié · Gasto", 7f, Color.White.copy(alpha = .85f), weight = FontWeight.Bold)
                Mini("−S/ 48.00", 19f, Color.White, Modifier.padding(top = 2.dp), FontWeight.ExtraBold, lineFactor = 1.1f)
                Mini("a Rosa Quisp* · 18 nov · 19:42", 7.5f, Color.White.copy(alpha = .9f), Modifier.padding(top = 1.dp))
            }
            Column(Modifier.padding(horizontal = 10.dp).padding(top = 4.dp)) {
                val rows = listOf("Monto" to "S/ 48.00", "Fecha y hora" to "18 nov · 19:42", "Para" to "Rosa Quisp*", "N.º de operación" to "31847206")
                rows.forEachIndexed { index, (label, value) ->
                    Row(Modifier.fillMaxWidth().height(24.dp).rise(clock, 1.1f + index * .14f, final, .3f),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(12.dp).graphicsLayer {
                            val p = if (final) 1f else ramp(clock(), 1.25f + index * .14f, .35f)
                            alpha = (p / .7f).coerceIn(0f, 1f)
                            val s = if (p < .7f) .3f + .9f * (p / .7f) else 1.2f - .2f * ((p - .7f) / .3f)
                            scaleX = s; scaleY = s
                        }.background(Color(0xFF16A34A), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Check, null, Modifier.size(8.dp), tint = Color.White)
                        }
                        Mini(label, 8f, Color(0xFF64748B), Modifier.weight(1f))
                        Mini(value, 8f, Color(0xFF0F172A), weight = FontWeight.Bold)
                    }
                    if (index < rows.lastIndex) Box(Modifier.dividerLine(Color(0xFFEEF2F6)))
                }
            }
        }
        val ok = if (final) 1f else ramp(clock(), 3.95f, .25f)
        val out = if (final) 1f else ramp(clock(), 3.9f, .2f)
        val pop = if (final) 1f else ramp(clock(), 3.98f, .4f)
        Box(Modifier.at(10f, 236f).size(164.dp, 34.dp).rise(clock, 1.8f, final).clip(RoundedCornerShape(10.dp)).background(lerp(GuideTeal, GuideGreen, ok)),
            contentAlignment = Alignment.Center) {
            Mini("Continuar y elegir cuenta", 10f, Color.White, Modifier.graphicsLayer { alpha = 1f - out }, FontWeight.ExtraBold)
            Row(Modifier.graphicsLayer { alpha = (pop / .6f).coerceIn(0f, 1f); val s = popScale(pop); scaleX = s; scaleY = s },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Filled.Check, null, Modifier.size(11.dp), tint = Color.White)
                Text("Registrado", color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/** Finger, tap ripple and the focus pulses. Drawn last so it sits above every scene. */
@Composable
private fun Overlay(step: Int, clock: () -> Float, reduced: Boolean) {
    if (reduced) return
    Canvas(Modifier.fillMaxSize()) {
        val t = clock()
        val k = 1.dp.toPx()
        // Two finite focus pulses around what must be tapped.
        repeat(2) { n ->
            when (step) {
                0 -> {
                    val p = ramp(t, 1.4f + n * 1.2f, 1.2f)
                    if (p > 0f && p < 1f) {
                        val s = 8f * k * p
                        drawRoundRect(YapeTeal.copy(alpha = .55f * (1f - p)), Offset(SHARE_X * k - s, SHARE_Y * k - s),
                            Size(SHARE_W * k + s * 2, SHARE_H * k + s * 2), CornerRadius(6f * k + s), style = Stroke(2f * k))
                    }
                }
                1 -> {
                    val p = ramp(t, 1.8f + n * 1.2f, 1.2f)
                    if (p > 0f && p < 1f) {
                        val s = 9f * k * p
                        val half = 15f * k
                        drawRoundRect(GuideTeal.copy(alpha = .55f * (1f - p)), Offset(KIPU_X * k - half - s, KIPU_Y * k - half - s),
                            Size(half * 2 + s * 2, half * 2 + s * 2), CornerRadius(9f * k + s), style = Stroke(2f * k))
                    }
                }
            }
        }
        val cue = when (step) {
            0 -> Cue(1.3f, 2.2f, Offset(110f, 210f), Offset(SHARE_X + 30f, SHARE_Y + 7.5f))
            1 -> Cue(1.4f, 2.4f, Offset(120f, 180f), Offset(KIPU_X + 2f, KIPU_Y + 5f))
            else -> Cue(2.3f, 2.2f, Offset(150f, 190f), Offset(92f, 254f))
        }
        val (start, duration, from, to) = cue
        val press = start + duration * .72f
        val ripple = ramp(t, press, if (step == 2) .7f else .6f)
        val rippleColor = if (step == 0) Color(0xFF11C8B4).copy(alpha = .45f) else GuideTeal.copy(alpha = .4f)
        if (ripple > 0f && ripple < 1f) {
            drawCircle(rippleColor.copy(alpha = rippleColor.alpha * (1f - ripple)), 20f * k * (.3f + 2.1f * ripple), Offset(to.x * k, to.y * k))
        }
        val pose = fingerPose(t, start, duration, from, to)
        if (pose != null) {
            val c = Offset(pose.pos.x * k, pose.pos.y * k)
            drawCircle(Color(0xFF0F172A).copy(alpha = .22f * pose.alpha), 15f * k * pose.scale, c)
            drawCircle(Color.White.copy(alpha = .96f * pose.alpha), 15f * k * pose.scale, c, style = Stroke(2f * k))
        }
    }
}

private data class Cue(val start: Float, val duration: Float, val from: Offset, val to: Offset)
