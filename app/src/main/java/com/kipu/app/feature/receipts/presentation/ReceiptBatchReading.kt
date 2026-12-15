package com.kipu.app.feature.receipts.presentation

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import com.kipu.app.ui.component.LocalBalanceMasked
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.feature.receipts.domain.ReceiptBatch
import com.kipu.app.feature.receipts.domain.ReceiptBatchChipTone
import com.kipu.app.feature.receipts.domain.ReceiptBatchOutcome
import com.kipu.app.feature.receipts.domain.ReceiptCandidate
import com.kipu.app.feature.receipts.domain.summaryChips
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Seconds each image gets once its result is known: scan, check and flight. */
private const val PER = .6f
private const val INTRO = .45f
private const val CARD_W = 210f
private const val CARD_H = 270f
/** Layout is designed on a 390 dp wide screen; x positions scale with the real width. */
private const val DESIGN_W = 390f
private const val SHEET_ROW = 62f

private val Beam = Color(0xFF5EEAD4)
private val EaseOut = CubicBezierEasing(.22f, .8f, .3f, 1f)

private data class Tone(val background: Color, val content: Color, val border: Color)

private val WarningTone = Tone(Color(0xFFFEF3C7), Color(0xFF8A4B00), Color(0xFFF3D58A))
private val DiscardedTone = Tone(Color(0xFFF1F5F9), Color(0xFF334155), Color(0xFFCBD5E1))
private val RegisteredTone = Tone(Color(0xFFE0E7FF), Color(0xFF3730A3), Color(0xFFC7D2FE))
private val PendingTone = Tone(Color(0xFFCCFBF1), Color(0xFF115E59), Color(0xFF99F6E4))

private fun clamp01(v: Float) = v.coerceIn(0f, 1f)
private fun ramp(t: Float, start: Float, duration: Float) = clamp01((t - start) / duration)
private fun easeOut(p: Float) = EaseOut.transform(p)
private fun easeIn(p: Float) = p * p * p
private fun easeInOut(p: Float) = if (p < .5f) 4 * p * p * p else 1 - (-2 * p + 2).let { it * it * it } / 2
private fun popScale(p: Float) = if (p < .6f) .4f + .7f * (p / .6f) else 1.1f - .1f * ((p - .6f) / .4f)

/** Same two cubic Béziers as the design's cord: y offset (dp) for a design x in 0..390. */
private val CordSegments = listOf(
    listOf(-4f to 40f, 80f to 64f, 150f to 22f, 195f to 40f),
    listOf(195f to 40f, 240f to 58f, 310f to 62f, 394f to 36f),
)

private fun bezier(points: List<Pair<Float, Float>>, t: Float, y: Boolean): Float {
    val u = 1 - t
    val v = points.map { if (y) it.second else it.first }
    return u * u * u * v[0] + 3 * u * u * t * v[1] + 3 * u * t * t * v[2] + t * t * t * v[3]
}

private fun cordOffset(x: Float): Float {
    val seg = if (x <= 195f) CordSegments[0] else CordSegments[1]
    var lo = 0f
    var hi = 1f
    repeat(28) { val mid = (lo + hi) / 2; if (bezier(seg, mid, false) < x) lo = mid else hi = mid }
    return bezier(seg, (lo + hi) / 2, true)
}

private fun knotX(slot: Int, slots: Int): Float {
    val gap = if (slots > 1) min(100f, 310f / (slots - 1)) else 0f
    return 195f + (slot - (slots - 1) / 2f) * gap
}

private fun Long.shortSoles(): String {
    val value = BigDecimal.valueOf(this, 2)
    return if (this % 100 == 0L) value.setScale(0).toPlainString() else value.toPlainString()
}

internal fun ReceiptCandidate.signedAmount(full: Boolean, masked: Boolean = false): String {
    val sign = when (isIncome) { true -> "+"; false -> "−"; null -> "" }
    val minor = amountMinor ?: return "Sin monto"
    if (masked) return "${sign}S/ ••••"
    return "${sign}S/ ${if (full) BigDecimal.valueOf(minor, 2).toPlainString() else minor.shortSoles()}"
}

private val Lima = ZoneId.of("America/Lima")
private val DayTime = DateTimeFormatter.ofPattern("d MMM · hh:mm a", Locale.forLanguageTag("es-PE"))

private fun Long.limaDayTime(): String = Instant.ofEpochMilli(this).atZone(Lima).format(DayTime)
    .replace(".", "").replace("a m", "a. m.").replace("p m", "p. m.").replace("AM", "a. m.").replace("PM", "p. m.")

/** The label a card gets when it is not a new receipt, and the colours of that label. */
private fun ReceiptBatchOutcome.flag(): Pair<String, Tone>? = when (this) {
    is ReceiptBatchOutcome.Added -> null
    is ReceiptBatchOutcome.AlreadyPending -> "Ya estaba por revisar" to PendingTone
    is ReceiptBatchOutcome.Discarded -> "Lo descartaste antes" to DiscardedTone
    is ReceiptBatchOutcome.Registered -> "Ya está registrado" to RegisteredTone
    ReceiptBatchOutcome.AlreadyInKipu -> "Ya estaba en Kipu" to WarningTone
    ReceiptBatchOutcome.NotYape -> "No es de Yape" to WarningTone
    ReceiptBatchOutcome.Unreadable -> "No se pudo leer" to WarningTone
    ReceiptBatchOutcome.Unsupported, ReceiptBatchOutcome.Failed -> "No se pudo abrir" to WarningTone
}

private fun ReceiptBatchOutcome?.joinsCord() = this == null || this is ReceiptBatchOutcome.Added || this is ReceiptBatchOutcome.AlreadyPending

@Composable
private fun rememberThumbnail(uri: String): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val parsed = Uri.parse(uri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 420) sample *= 2
                context.contentResolver.openInputStream(parsed)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}

/**
 * Full-screen reading of several gallery images: they stack, a beam scans each one, receipts get a check and
 * fly onto Kipu's cord as a knot with their amount. Repeated images are told apart: already pending ones join the
 * cord, discarded ones go to a pile and can be recovered, registered ones are never added again.
 * Each image gets [PER] seconds once its OCR result is ready, so the animation never outruns the real reading.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReceiptBatchReadingOverlay(
    batch: ReceiptBatch,
    onReview: () -> Unit,
    onPickAgain: () -> Unit,
    onClose: () -> Unit,
    onRecover: (List<String>) -> Unit = {},
    onOpenMovement: (String) -> Unit = {},
    reducedMotion: Boolean = rememberReducedMotionEnabled(),
) {
    val items = batch.items
    val n = items.size
    var clock by remember { mutableFloatStateOf(0f) }
    var origin by remember { mutableLongStateOf(-1L) }
    val starts = remember(n) { mutableStateListOf<Float>().apply { repeat(n) { add(Float.NaN) } } }
    var doneAt by remember { mutableFloatStateOf(Float.NaN) }
    val outcomes by rememberUpdatedState(items.map { it.outcome })
    // Sheet with the images that were already in Kipu; opened only from its button so the finale stays clean.
    var sheetOpen by remember { mutableStateOf(false) }
    var sheetAt by remember { mutableFloatStateOf(-100f) }
    var wake by remember { mutableIntStateOf(0) }
    val recoveredAt = remember { mutableStateMapOf<String, Float>() }
    val recovered by rememberUpdatedState(batch.recovered)

    LaunchedEffect(n, reducedMotion, wake, batch.recovered.size) {
        while (true) {
            val now = withFrameNanos { it }
            if (origin < 0) origin = now
            val t = (now - origin) / 1_000_000_000f
            clock = t
            if (sheetAt.isNaN()) sheetAt = t
            recovered.forEach { id -> if (id !in recoveredAt) recoveredAt[id] = t }
            for (i in 0 until n) {
                if (!starts[i].isNaN()) continue
                if (outcomes[i] == null) break
                if (reducedMotion) { starts[i] = -10f; continue }
                val earliest = if (i == 0) INTRO else starts[i - 1].takeUnless { it.isNaN() }?.plus(PER) ?: break
                if (t >= earliest) starts[i] = t else break
            }
            if (doneAt.isNaN() && starts.none { it.isNaN() }) doneAt = if (reducedMotion) -10f else starts.last() + PER
            val eventsUntil = max(sheetAt + .6f, (recoveredAt.values.maxOrNull() ?: -10f) + 1.3f)
            if (!doneAt.isNaN() && t > max(doneAt + 1.6f, eventsUntil)) break
        }
    }
    fun toggleSheet(open: Boolean) { sheetOpen = open; sheetAt = Float.NaN; wake++ }
    BackHandler(enabled = sheetOpen) { toggleSheet(false) }

    fun progress(i: Int): Float = starts[i].let { if (it.isNaN()) 0f else clamp01((clock - it) / PER) }
    val totalProgress = (0 until n).sumOf { progress(it).toDouble() }.toFloat()
    val completed = (0 until n).count { progress(it) >= 1f }
    val done = if (doneAt.isNaN()) 0f else ramp(clock - doneAt, 0f, .5f)
    val sinceDone = if (doneAt.isNaN()) -1f else clock - doneAt

    val queue = batch.inQueue
    val queueCount = queue.size
    val discardedLeft = batch.discardedLeft
    val registered = batch.registered
    val decisionRows = items.mapNotNull { it.outcome as? ReceiptBatchOutcome.Discarded ?: it.outcome as? ReceiptBatchOutcome.Registered }
    val decisionVisible = done > 0f && (discardedLeft.isNotEmpty() || registered.isNotEmpty())
    // 0 = closed, 1 = open; while a toggle waits for its first frame (sheetAt is NaN) it stays where it was.
    val sheetP = when {
        decisionRows.isEmpty() -> 0f
        reducedMotion -> if (sheetOpen) 1f else 0f
        sheetAt.isNaN() -> if (sheetOpen) 0f else 1f
        else -> easeInOut(ramp(clock - sheetAt, 0f, .5f)).let { if (sheetOpen) it else 1f - it }
    }
    val lift = if (decisionRows.isEmpty()) 0f else sheetP

    // Cord slots: images that join the cord (or are still unknown), then recovered receipts in recovery order.
    val cordItems = items.indices.filter { items[it].outcome.joinsCord() }
    val slots = (cordItems.size + batch.recovered.size).coerceAtLeast(1)

    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF0B5F58), Color(0xFF073F3A))))
        .testTag("receipt_batch_reading")) {
        Canvas(Modifier.align(Alignment.TopEnd).size(260.dp, 230.dp)) {
            val k = size.width / 210f
            listOf(
                listOf(38f to 0f, 38f to 42f, 60f to 62f, 54f to 118f), listOf(92f to 0f, 92f to 34f, 80f to 74f, 98f to 126f),
                listOf(146f to 0f, 146f to 52f, 166f to 74f, 154f to 160f), listOf(190f to 0f, 190f to 30f, 178f to 62f, 184f to 96f),
            ).forEach { p ->
                drawPath(Path().apply {
                    moveTo(p[0].first * k, p[0].second * k)
                    cubicTo(p[1].first * k, p[1].second * k, p[2].first * k, p[2].second * k, p[3].first * k, p[3].second * k)
                }, Color.White.copy(alpha = .13f), style = Stroke(2.4f * k, cap = StrokeCap.Round))
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val s = maxWidth.value / DESIGN_W
            val height = maxHeight.value
            val sheetH = 96f + min(3, decisionRows.size) * SHEET_ROW + 86f
            val restCord = height - 254f
            val cordBase = restCord - lift * (restCord - (height - sheetH - 92f).coerceAtLeast(240f))
            val cardTop = (restCord - 376f).coerceIn(120f, 214f)
            val cardCx = maxWidth.value / 2
            val cardCy = cardTop + CARD_H / 2
            val pile = Offset(22f, restCord - 90f)

            Surface(onClick = onClose, shape = RoundedCornerShape(18.dp), color = Color.White.copy(alpha = .12f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = .35f)),
                modifier = Modifier.padding(start = 12.dp, top = 8.dp).heightIn(min = 40.dp).testTag("receipt_batch_close")) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Close, null, Modifier.size(16.dp), tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text("Cerrar", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            val headIn = if (reducedMotion) 1f else easeOut(ramp(clock, .05f, .35f))
            Column(Modifier.fillMaxWidth().padding(top = 68.dp).graphicsLayer {
                alpha = min(headIn, 1f - done); translationY = ((1f - headIn) * 14f - done * 20f) * density
            }.semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Leyendo tus comprobantes", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.semantics { heading() })
                Text(if (n == 1) "1 imagen" else "${min(n, completed + 1)} de $n imágenes", color = Color.White.copy(alpha = .88f),
                    fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                Box(Modifier.padding(top = 14.dp).size(200.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = .2f))) {
                    Box(Modifier.fillMaxWidth(clamp01(totalProgress / n)).height(5.dp).background(Beam, RoundedCornerShape(3.dp)))
                }
            }

            // The cord.
            val cordAlpha = .28f + .4f * ramp(sinceDone, 0f, .4f)
            Canvas(Modifier.fillMaxSize()) {
                val path = Path()
                var x = -4f
                while (x <= 394f) {
                    val px = x * s * density
                    val py = (cordBase + cordOffset(x)) * density
                    if (x == -4f) path.moveTo(px, py) else path.lineTo(px, py)
                    x += 6f
                }
                drawPath(path, Color.White.copy(alpha = cordAlpha), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }

            // Pile of receipts the person had discarded; it fades once the finale settles.
            val landed = items.indices.count { items[it].outcome is ReceiptBatchOutcome.Discarded && progress(it) >= 1f }
            if (landed > 0) DiscardedPile(landed, pile, alpha = 1f - ramp(sinceDone, .25f, .3f))

            // Knots: cord images in reading order, then recovered ones.
            cordItems.forEachIndexed { slot, i ->
                val candidate = when (val o = items[i].outcome) {
                    is ReceiptBatchOutcome.Added -> o.candidate
                    is ReceiptBatchOutcome.AlreadyPending -> o.candidate
                    else -> null
                } ?: return@forEachIndexed
                val start = starts[i]
                val appear = if (start.isNaN()) 0f else ramp(clock - start, PER * .9f, PER * .3f)
                Knot(candidate, if (items[i].outcome is ReceiptBatchOutcome.AlreadyPending) "ya estaba" else null, slot, slots, s, cordBase,
                    appear, pulse = if (sinceDone < 0f) 0f else ramp(sinceDone, .15f + slot * .06f, .5f), reducedMotion)
            }
            batch.recovered.forEachIndexed { k, id ->
                val candidate = items.firstNotNullOfOrNull { (it.outcome as? ReceiptBatchOutcome.Discarded)?.candidate?.takeIf { c -> c.id == id } }
                    ?: return@forEachIndexed
                val at = recoveredAt[id] ?: clock
                val flight = if (reducedMotion) 1f else ramp(clock - at, 0f, .7f)
                Knot(candidate, "recuperado", cordItems.size + k, slots, s, cordBase, ramp(flight, .85f, .3f), 0f, reducedMotion)
            }

            // Stacked cards, drawn back to front.
            var cardSlot = 0
            val cardSlots = IntArray(n) { i -> if (items[i].outcome.joinsCord()) cardSlot++ else -1 }
            for (i in n - 1 downTo 0) {
                val slot = cardSlots[i].coerceAtLeast(0)
                val baseSlots = cordItems.size.coerceAtLeast(1)
                val kx = knotX(slot, baseSlots)
                ReceiptBatchCard(
                    uri = items[i].uri, index = i, outcome = items[i].outcome, start = starts[i], clock = clock,
                    depth = (i - totalProgress).coerceAtLeast(0f), reduced = reducedMotion,
                    left = cardCx - CARD_W / 2, top = cardTop,
                    knotTarget = Offset(kx * s - cardCx, restCord + cordOffset(kx) - cardCy),
                    pileTarget = Offset(pile.x + 22f - cardCx, pile.y + 26f - cardCy),
                )
            }

            // Finale: ring with check, title and summary chips; rises a little while the sheet is open.
            if (done > 0f) {
                val anyReceipt = queueCount > 0 || decisionRows.isNotEmpty()
                val ringP = easeInOut(ramp(sinceDone, .05f, .45f))
                val tickP = easeInOut(ramp(sinceDone, .4f, .3f))
                Column(Modifier.fillMaxWidth().padding(top = ((cardTop - 64f).coerceAtLeast(100f) - lift * 64f).coerceAtLeast(56f).dp, start = 20.dp, end = 20.dp)
                    .graphicsLayer {
                        alpha = min(1f, done * 2); val sc = popScale(clamp01(done * 1.4f)) * (1f - .12f * lift); scaleX = sc; scaleY = sc
                        transformOrigin = TransformOrigin(.5f, 0f)
                    }.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.size(132.dp)) {
                        val k = size.width / 140f
                        val c = Offset(size.width / 2, size.height / 2)
                        listOf(.45f to .7f, .6f to .5f).forEach { (delay, a) ->
                            val r = ramp(sinceDone, delay, .8f)
                            if (r > 0f && r < 1f) drawCircle(Color.White.copy(alpha = a * (1f - r)), size.width / 2 * (.8f + r * 1.4f), c, style = Stroke(3.dp.toPx()))
                        }
                        drawCircle(Color.White.copy(alpha = .14f), size.width / 2 - 8.dp.toPx(), c)
                        drawArc(Color.White, -90f, 360f * ringP, false, Offset(18f * k, 18f * k), Size(104f * k, 104f * k),
                            style = Stroke(6f * k, cap = StrokeCap.Round))
                        val mark = Path().apply {
                            if (anyReceipt) { moveTo(48f * k, 71f * k); lineTo(63f * k, 86f * k); lineTo(93f * k, 54f * k) }
                            else { moveTo(70f * k, 44f * k); lineTo(70f * k, 78f * k); moveTo(70f * k, 94f * k); lineTo(70f * k, 95f * k) }
                        }
                        val measure = PathMeasure().apply { setPath(mark, false) }
                        val out = Path()
                        measure.getSegment(0f, measure.length * tickP, out, true)
                        drawPath(out, Color.White, style = Stroke(9f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    fun Modifier.up(delay: Float) = graphicsLayer {
                        val p = ramp(sinceDone, delay, .4f); alpha = p; translationY = (1f - easeOut(p)) * 14.dp.toPx()
                    }
                    Text(if (anyReceipt) "¡Listo!" else "No encontramos comprobantes", Modifier.padding(top = 18.dp).up(.2f), color = Color.White,
                        fontSize = if (anyReceipt) 32.sp else 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Text(when {
                        queueCount == 1 -> "1 comprobante por revisar"
                        queueCount > 1 -> "$queueCount comprobantes por revisar"
                        decisionRows.isNotEmpty() -> "Ninguno nuevo por revisar"
                        else -> "Ninguna imagen era un comprobante de Yape que se pudiera agregar"
                    }, Modifier.padding(top = 6.dp).up(.3f), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    FlowRow(Modifier.padding(top = 16.dp).up(.4f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        batch.summaryChips().forEach { chip ->
                            val tone = when (chip.tone) {
                                ReceiptBatchChipTone.Neutral -> null
                                ReceiptBatchChipTone.Warning -> WarningTone
                                ReceiptBatchChipTone.Discarded -> DiscardedTone
                                ReceiptBatchChipTone.Registered -> RegisteredTone
                            }
                            Text(chip.label, Modifier.clip(RoundedCornerShape(50))
                                .background(tone?.background ?: Color.White.copy(alpha = .16f))
                                .border(1.dp, tone?.border ?: Color.White.copy(alpha = .22f), RoundedCornerShape(50))
                                .padding(horizontal = 13.dp, vertical = 6.dp),
                                color = tone?.content ?: Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Bottom: square «recuperar» button (with count) beside the primary action.
            val goP = ramp(sinceDone, .5f, .4f)
            if (goP > 0f) {
                Row(Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 40.dp).fillMaxWidth()
                    .graphicsLayer { alpha = goP; translationY = (1f - easeOut(goP)) * 14.dp.toPx() },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (decisionVisible) {
                        val count = if (discardedLeft.isNotEmpty()) discardedLeft.size else registered.size
                        Box {
                            Surface(onClick = { toggleSheet(true) }, shape = RoundedCornerShape(16.dp), color = Color.White, contentColor = Color(0xFF0B5F58),
                                modifier = Modifier.size(56.dp).testTag("receipt_batch_decisions").semantics {
                                    contentDescription = if (discardedLeft.isNotEmpty()) "Recuperar $count descartados" else "Ver $count ya registrados"
                                }) {
                                Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Restore, null, Modifier.size(26.dp)) }
                            }
                            Text("$count", Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp).clip(RoundedCornerShape(50))
                                .background(Color(0xFF0B5F58)).padding(2.dp).clip(RoundedCornerShape(50)).background(Color(0xFFFBBF24))
                                .padding(horizontal = 6.dp, vertical = 1.dp), color = Color(0xFF3B2400), fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    PrimaryAction(queueCount, decisionRows.isNotEmpty(), onReview, onPickAgain, onClose, Modifier.weight(1f))
                }
            }

            if (decisionRows.isNotEmpty() && sheetP > .005f) {
                DecisionSheet(
                    rows = decisionRows, height = sheetH, progress = sheetP, queueCount = queueCount,
                    onCloseSheet = { toggleSheet(false) }, onRecover = onRecover, onOpenMovement = onOpenMovement,
                    onReview = onReview, onClose = onClose, modifier = Modifier.align(Alignment.BottomCenter),
                )
                // Recovered receipts fly from their row to the cord.
                batch.recovered.forEachIndexed { k, id ->
                    val at = recoveredAt[id] ?: return@forEachIndexed
                    val f = ramp(clock - at, 0f, .7f)
                    if (reducedMotion || f <= 0f || f >= 1f) return@forEachIndexed
                    val row = decisionRows.indexOfFirst { (it as? ReceiptBatchOutcome.Discarded)?.candidate?.id == id }.coerceAtLeast(0)
                    val from = Offset(38f, height - sheetH + 96f + min(row, 2) * SHEET_ROW + SHEET_ROW / 2)
                    val kx = knotX(cordItems.size + k, slots)
                    val to = Offset(kx * s, cordBase + cordOffset(kx))
                    val e = easeInOut(f)
                    Box(Modifier.offset((from.x + (to.x - from.x) * e - 9f).dp, (from.y + (to.y - from.y) * e - sin(e * PI.toFloat()) * 90f - 9f).dp)
                        .size(18.dp).background(Brush.radialGradient(listOf(Color.White, Color.White, Beam.copy(alpha = 0f))), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun PrimaryAction(queueCount: Int, hadDecisions: Boolean, onReview: () -> Unit, onPickAgain: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    Surface(onClick = when { queueCount > 0 -> onReview; hadDecisions -> onClose; else -> onPickAgain }, shape = RoundedCornerShape(16.dp),
        color = Color.White, contentColor = Color(0xFF0B5F58), modifier = modifier.heightIn(min = 56.dp).testTag("receipt_batch_primary")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(when { queueCount > 0 -> "Empezar a revisar $queueCount"; hadDecisions -> "Volver a comprobantes"; else -> "Elegir otras imágenes" },
                fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(22.dp))
        }
    }
}

@Composable
private fun DiscardedPile(count: Int, at: Offset, alpha: Float) {
    if (alpha <= 0f) return
    Box(Modifier.offset(at.x.dp, at.y.dp).size(110.dp, 80.dp).graphicsLayer { this.alpha = alpha }) {
        Box(Modifier.offset(6.dp, 4.dp).size(40.dp, 52.dp).graphicsLayer { rotationZ = -8f }.clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = .45f)))
        Box(Modifier.offset(2.dp, 0.dp).size(40.dp, 52.dp).shadow(6.dp, RoundedCornerShape(7.dp)).clip(RoundedCornerShape(7.dp)).background(Color(0xFFE2E8F0)))
        Text("$count", Modifier.offset(30.dp, (-8).dp).clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 7.dp, vertical = 2.dp),
            color = Color(0xFF334155), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        Text("Descartados antes", Modifier.offset(0.dp, 60.dp), color = Color.White.copy(alpha = .85f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun DecisionSheet(
    rows: List<ReceiptBatchOutcome>,
    height: Float,
    progress: Float,
    queueCount: Int,
    onCloseSheet: () -> Unit,
    onRecover: (List<String>) -> Unit,
    onOpenMovement: (String) -> Unit,
    onReview: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val discarded = rows.filterIsInstance<ReceiptBatchOutcome.Discarded>()
    val registered = rows.filterIsInstance<ReceiptBatchOutcome.Registered>()
    val left = discarded.filterNot { it.recovered }
    Column(modifier.fillMaxWidth().height(height.dp).graphicsLayer { translationY = (1f - easeOut(progress)) * (height + 20f) * density }
        .shadow(24.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
        .background(Color.White).testTag("receipt_batch_sheet")) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(36.dp, 4.dp).background(Color(0xFFCBD5E1), RoundedCornerShape(2.dp)))
            IconButton(onClick = onCloseSheet, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(48.dp)) {
                Icon(Icons.Filled.KeyboardArrowDown, "Cerrar", tint = Color(0xFF475569))
            }
            Column(Modifier.padding(start = 18.dp, end = 56.dp, top = 20.dp, bottom = 6.dp)) {
                Text(when {
                    discarded.isNotEmpty() && registered.isNotEmpty() -> "Ya estaban en Kipu"
                    discarded.isNotEmpty() -> if (discarded.size == 1) "Este lo habías descartado" else "Estos los habías descartado"
                    registered.size == 1 -> "Este ya está registrado"
                    else -> "Estos ya están registrados"
                }, color = Color(0xFF0F172A), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
                Text(if (discarded.isNotEmpty()) "Si los descartaste por error, recupéralos para revisarlos de nuevo. No se registra nada hasta que confirmes." +
                    (if (registered.isNotEmpty()) " Los registrados no se duplican." else "")
                else "Ya están en tus movimientos; no se volverán a agregar.",
                    color = Color(0xFF475569), fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            rows.forEach { row ->
                val candidate = when (row) { is ReceiptBatchOutcome.Discarded -> row.candidate; is ReceiptBatchOutcome.Registered -> row.candidate; else -> null }
                    ?: return@forEach
                val recovered = row is ReceiptBatchOutcome.Discarded && row.recovered
                val isRegistered = row is ReceiptBatchOutcome.Registered
                val masked = LocalBalanceMasked.current
                Row(Modifier.fillMaxWidth().heightIn(min = SHEET_ROW.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val tone = when { recovered -> Tone(Color(0xFFDCFCE7), Color(0xFF15803D), Color.Transparent); isRegistered -> RegisteredTone; else -> DiscardedTone }
                    Box(Modifier.size(40.dp).background(tone.background, CircleShape), contentAlignment = Alignment.Center) {
                        if (recovered) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = tone.content)
                        else Text(candidate.recipient.orEmpty().split(' ').filter(String::isNotBlank).take(2).joinToString("") { it.take(1) }.uppercase().ifBlank { "Y" },
                            color = tone.content, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("${candidate.signedAmount(full = true, masked = masked)} · ${candidate.recipient ?: "Yape"}", color = Color(0xFF0F172A), fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            recovered -> "Recuperado · vuelve a Por revisar"
                            isRegistered -> "Registrado${candidate.updatedAt.takeIf { it > 0 }?.let { " el " + it.limaDayTime().substringBefore(" ·") } ?: ""} · no se duplicará"
                            else -> "Lo descartaste el ${candidate.updatedAt.limaDayTime()}"
                        }, color = if (recovered) Color(0xFF15803D) else Color(0xFF64748B), fontSize = 12.5.sp,
                            fontWeight = if (recovered) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    when {
                        recovered -> Unit
                        row is ReceiptBatchOutcome.Discarded -> Surface(onClick = { onRecover(listOf(candidate.id)) }, shape = RoundedCornerShape(19.dp),
                            color = Color.White, contentColor = Color(0xFF0F766E), border = BorderStroke(1.5.dp, Color(0xFF0F766E)),
                            modifier = Modifier.heightIn(min = 40.dp).semantics { contentDescription = "Recuperar ${candidate.signedAmount(true, masked)} de ${candidate.recipient ?: "Yape"}" }) {
                            Box(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                                Text("Recuperar", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        row is ReceiptBatchOutcome.Registered && row.movementId != null -> TextButton(onClick = { onOpenMovement(row.movementId) }) {
                            Text("Ver movimiento", color = Color(0xFF0F766E), fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFEDF1F4))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (left.size > 1) Surface(onClick = { onRecover(left.map { it.candidate.id }) }, shape = RoundedCornerShape(16.dp), color = Color.White,
                contentColor = Color(0xFF0F766E), border = BorderStroke(1.5.dp, Color(0xFF0F766E)), modifier = Modifier.heightIn(min = 54.dp)) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
                    Text("Recuperar todos", fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Surface(onClick = if (queueCount > 0) onReview else onClose, shape = RoundedCornerShape(16.dp), color = Color(0xFF0F766E),
                contentColor = Color.White, modifier = Modifier.weight(1f).heightIn(min = 54.dp)) {
                Box(Modifier.padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    Text(if (queueCount > 0) "Empezar a revisar $queueCount" else "Volver a comprobantes", fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Knot(
    candidate: ReceiptCandidate,
    tag: String?,
    slot: Int,
    slots: Int,
    s: Float,
    cordBase: Float,
    appear: Float,
    pulse: Float,
    reduced: Boolean,
) {
    val x by animateFloatAsState(knotX(slot, slots), tween(if (reduced) 0 else 350), label = "knotX")
    if (appear <= 0f) return
    val y = cordBase + cordOffset(x)
    val amount = candidate.signedAmount(full = false, masked = LocalBalanceMasked.current)
    val name = candidate.recipient?.trim()?.substringBefore(' ')?.takeIf(String::isNotBlank) ?: "Yape"
    Column(Modifier.offset((x * s - 34f).dp, (y - 9f).dp).width(68.dp).graphicsLayer {
        alpha = min(1f, appear * 1.6f); val sc = popScale(appear); scaleX = sc; scaleY = sc
        transformOrigin = TransformOrigin(.5f, 9f / 60f)
    }.semantics(mergeDescendants = true) { contentDescription = listOfNotNull(amount, name, tag).joinToString(", ") },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (pulse > 0f && pulse < 1f) Box(Modifier.size(18.dp).graphicsLayer { val sc = 1f + pulse * 2.4f; scaleX = sc; scaleY = sc; alpha = 1f - pulse }
                .border(2.dp, Beam, CircleShape))
            Box(Modifier.requiredSize(26.dp).background(Brush.radialGradient(listOf(Beam.copy(alpha = .55f), Color.Transparent)), CircleShape))
            Box(Modifier.size(18.dp).border(4.dp, Color.White.copy(alpha = .22f), CircleShape).background(Color.White, CircleShape))
        }
        Text(amount, Modifier.padding(top = 8.dp), color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(name, color = Color.White.copy(alpha = .8f), fontSize = 10.5.sp, lineHeight = 13.sp, maxLines = 1)
        if (tag != null) Text(tag, Modifier.padding(top = 2.dp).clip(RoundedCornerShape(7.dp))
            .background(if (tag == "recuperado") Color.White else Color.White.copy(alpha = .18f)).padding(horizontal = 6.dp, vertical = 1.dp),
            color = if (tag == "recuperado") Color(0xFF0B5F58) else Color(0xFFCCFBF1), fontSize = 9.5.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun ReceiptBatchCard(
    uri: String,
    index: Int,
    outcome: ReceiptBatchOutcome?,
    start: Float,
    clock: Float,
    depth: Float,
    reduced: Boolean,
    left: Float,
    top: Float,
    knotTarget: Offset,
    pileTarget: Offset,
) {
    val thumb = rememberThumbnail(uri)
    val started = !start.isNaN()
    val u = if (started) clamp01((clock - start) / PER) else 0f
    if (started && u >= 1f) return
    val enter = if (reduced) 1f else easeOut(ramp(clock, index * .06f, .4f))
    val d = min(depth, 3f)
    var tx = 0f
    var ty = (1f - enter) * 360f + d * 14f
    var scale = 1f - d * .06f
    var rot = (1f - enter) * -9f + (if (index % 2 == 1) 1f else -1f) * d * 3f
    var alpha = enter * (if (depth > 3.2f) 0f else 1f)
    var ok = 0f
    var flagP = 0f
    val beamY: Float? = when {
        started && u < .55f -> u / .55f * CARD_H
        !started && depth < .02f && clock > INTRO -> ((clock - INTRO) * 1.3f % 1f) * CARD_H
        else -> null
    }
    if (started) {
        val m = clamp01((u - .55f) / .45f)
        val e = easeInOut(m)
        when (outcome) {
            is ReceiptBatchOutcome.Added, is ReceiptBatchOutcome.AlreadyPending -> {
                ok = ramp(u, .42f, .18f)
                if (outcome is ReceiptBatchOutcome.AlreadyPending) flagP = ramp(u, .35f, .15f)
                tx = knotTarget.x * e
                ty = knotTarget.y * e - sin(e * PI.toFloat()) * 60f
                scale = 1f - .93f * e; rot = 8f * e; alpha = 1f - ramp(m, .78f, .22f)
            }
            is ReceiptBatchOutcome.Discarded -> {
                flagP = ramp(u, .35f, .15f)
                tx = pileTarget.x * e
                ty = pileTarget.y * e - sin(e * PI.toFloat()) * 40f
                scale = 1f - .8f * e; rot = -10f * e; alpha = 1f - ramp(m, .85f, .15f)
            }
            else -> {
                flagP = ramp(u, .35f, .15f)
                val fall = easeIn(m)
                tx = sin(clamp01((u - .35f) / .2f) * PI.toFloat() * 4) * 7f * (1f - m) + fall * 60f
                ty = fall * 560f; rot = fall * 28f; alpha = 1f - ramp(m, .6f, .4f)
            }
        }
    }
    if (alpha <= 0f) return
    val flag = outcome?.flag()
    val outline = when (outcome) {
        null, is ReceiptBatchOutcome.Added, is ReceiptBatchOutcome.AlreadyPending -> Color.Transparent
        is ReceiptBatchOutcome.Discarded -> Color(0xFFCBD5E1)
        is ReceiptBatchOutcome.Registered -> Color(0xFFA5B4FC)
        else -> Color(0xFFFBBF24)
    }
    Box(Modifier.offset(left.dp, top.dp).size(CARD_W.dp, CARD_H.dp).graphicsLayer {
        translationX = tx * density; translationY = ty * density; rotationZ = rot; scaleX = scale; scaleY = scale; this.alpha = alpha
    }.semantics { contentDescription = "Imagen ${index + 1}" + (flag?.let { ", ${it.first}" } ?: "") }) {
        Box(Modifier.fillMaxSize().shadow(18.dp, RoundedCornerShape(18.dp), ambientColor = Color(0xFF02201D), spotColor = Color(0xFF02201D))
            .clip(RoundedCornerShape(18.dp)).background(Color.White)
            .border(3.dp, outline.copy(alpha = outline.alpha * flagP), RoundedCornerShape(18.dp))
            .drawWithContent {
                drawContent()
                if (beamY != null) {
                    val y = beamY.dp.toPx()
                    val glow = 60.dp.toPx()
                    drawRect(Brush.verticalGradient(listOf(Beam.copy(alpha = 0f), Beam.copy(alpha = .38f)), startY = y - glow, endY = y),
                        Offset(0f, y - glow), Size(size.width, glow))
                    drawRect(Beam, Offset(0f, y - 1.5.dp.toPx()), Size(size.width, 3.dp.toPx()))
                }
            }) {
            if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFEFF4F3), Color(0xFFDDE7E5)))))
        }
        if (ok > 0f) Box(Modifier.align(Alignment.TopEnd).offset(8.dp, (-8).dp).size(34.dp).graphicsLayer {
            this.alpha = min(1f, ok * 1.6f); val sc = popScale(ok); scaleX = sc; scaleY = sc
        }.background(Color.White, CircleShape).padding(3.dp).background(Color(0xFF16A34A), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = Color.White)
        }
        if (flagP > 0f && flag != null) Text(flag.first, Modifier.align(Alignment.Center).graphicsLayer {
            this.alpha = min(1f, flagP * 1.6f); val sc = popScale(flagP); scaleX = sc; scaleY = sc
        }.clip(RoundedCornerShape(50)).background(flag.second.background).border(1.dp, flag.second.border, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp), color = flag.second.content, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}
