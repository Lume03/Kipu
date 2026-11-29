package com.kipu.app.feature.movements.presentation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.ui.component.KipuPrimaryButton
import com.kipu.app.feature.movements.domain.SpeechHypothesis
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import kotlin.math.sin

/** Full-screen dictation: permission, listening with a live transcript, and its recoverable states. */
@Composable
internal fun VoiceMovementSheet(
    onTranscript: (String, List<SpeechHypothesis>) -> Unit,
    onWrite: () -> Unit,
    onCancel: () -> Unit,
    viewModel: VoiceMovementViewModel = hiltViewModel(),
) {
    val activity = LocalActivity.current ?: return
    val permission = Manifest.permission.RECORD_AUDIO
    val state by viewModel.state.collectAsStateWithLifecycle()
    val preferences = activity.getSharedPreferences("movement_microphone", Context.MODE_PRIVATE)
    fun currentPermission(): VoicePermission = when {
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED -> VoicePermission.GRANTED
        ActivityCompat.shouldShowRequestPermissionRationale(activity, permission) -> VoicePermission.DENIED
        preferences.getBoolean("requested", false) -> VoicePermission.SETTINGS_REQUIRED
        else -> VoicePermission.FIRST_REQUEST
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.permissionResult(if (granted) VoicePermission.GRANTED else currentPermission())
    }
    fun requestPermission() {
        preferences.edit().putBoolean("requested", true).apply()
        launcher.launch(permission)
    }

    LaunchedEffect(viewModel) {
        if (viewModel.state.value.stage == VoiceStage.IDLE) viewModel.open(currentPermission())
    }
    LaunchedEffect(state.stage) {
        if (state.stage == VoiceStage.COMPLETE) {
            val text = state.transcript
            val alternatives = state.alternatives
            viewModel.cancel()
            onTranscript(text, alternatives)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (viewModel.state.value.stage == VoiceStage.DENIED && currentPermission() == VoicePermission.GRANTED) {
            viewModel.permissionResult(VoicePermission.GRANTED)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.interrupt() }
    DisposableEffect(viewModel) { onDispose { viewModel.interrupt() } }

    val close = { viewModel.cancel(); onCancel() }
    val write = { viewModel.cancel(); onWrite() }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = close)
        KipuModalSystemBars()
        VoiceMovementContent(
            state = state,
            onPermission = ::requestPermission,
            onSettings = { openMicrophoneSettings(activity) },
            onSystemProvider = viewModel::confirmSystemProvider,
            onRetry = { viewModel.open(currentPermission()) },
            onFinish = viewModel::finish,
            onWrite = write,
            onCancel = close,
        )
    }
}

private enum class MicLook { LIVE, READY, BUSY, MUTED }

@Composable
private fun VoiceMovementContent(
    state: VoiceState,
    onPermission: () -> Unit,
    onSettings: () -> Unit,
    onSystemProvider: () -> Unit,
    onRetry: () -> Unit,
    onFinish: () -> Unit,
    onWrite: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    if (state.stage == VoiceStage.COMPLETE || state.stage == VoiceStage.IDLE) {
        Box(Modifier.fillMaxSize().background(colors.background))
        return
    }
    val (title, description) = when (state.stage) {
        VoiceStage.EXPLAIN_PERMISSION -> R.string.voice_movement_permission_title to R.string.voice_movement_permission_body
        VoiceStage.DENIED -> R.string.voice_movement_denied_title to R.string.voice_movement_denied_body
        VoiceStage.SYSTEM_CONFIRMATION -> R.string.voice_movement_system_title to R.string.voice_movement_system_notice
        VoiceStage.PREPARING -> R.string.voice_movement_preparing to R.string.voice_movement_cancel_hint
        VoiceStage.UNAVAILABLE -> R.string.voice_movement_unavailable_title to R.string.voice_movement_unavailable_body
        VoiceStage.NO_SPEECH -> R.string.voice_movement_no_match_title to R.string.voice_movement_no_match_body
        VoiceStage.LISTENING -> R.string.voice_movement_listening to R.string.voice_movement_prompt
        else -> R.string.voice_movement_processing to R.string.voice_movement_processing_body
    }
    val look = when (state.stage) {
        VoiceStage.LISTENING -> MicLook.LIVE
        VoiceStage.PREPARING, VoiceStage.PROCESSING -> MicLook.BUSY
        VoiceStage.DENIED, VoiceStage.UNAVAILABLE, VoiceStage.NO_SPEECH -> MicLook.MUTED
        else -> MicLook.READY
    }
    val live = state.stage == VoiceStage.LISTENING || state.stage == VoiceStage.PROCESSING

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Surface(shape = CircleShape, color = colors.surfaceCard, border = BorderStroke(1.dp, colors.borderSubtle)) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.text_movement_close), tint = colors.primaryText)
                }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            MicBadge(look, state.stage == VoiceStage.DENIED || state.stage == VoiceStage.UNAVAILABLE)
            if (state.stage == VoiceStage.LISTENING) VoiceWave()
            Text(
                stringResource(title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.primaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
            )
            Text(
                stringResource(description),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            if (state.usesSystemProvider) {
                Text(
                    stringResource(R.string.voice_movement_system_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                    textAlign = TextAlign.Center,
                )
            }
            if (live) TranscriptCard(state.transcript)
        }
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state.stage) {
                VoiceStage.EXPLAIN_PERMISSION -> KipuPrimaryButton(stringResource(R.string.voice_movement_permission_allow), onPermission)
                VoiceStage.DENIED -> {
                    if (state.canRequestPermission) KipuPrimaryButton(stringResource(R.string.voice_movement_permission_allow), onPermission)
                    else KipuPrimaryButton(stringResource(R.string.voice_movement_settings), onSettings)
                }
                VoiceStage.SYSTEM_CONFIRMATION -> KipuPrimaryButton(stringResource(R.string.voice_movement_system_continue), onSystemProvider)
                VoiceStage.NO_SPEECH -> KipuPrimaryButton(stringResource(R.string.voice_movement_retry), onRetry)
                VoiceStage.LISTENING, VoiceStage.PROCESSING -> KipuPrimaryButton(
                    stringResource(R.string.text_movement_done), onFinish, enabled = state.stage == VoiceStage.LISTENING,
                    loading = state.stage == VoiceStage.PROCESSING,
                )
                else -> Unit
            }
            if (!live) {
                OutlinedButton(
                    onClick = onWrite,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Text(
                        stringResource(if (state.stage == VoiceStage.EXPLAIN_PERMISSION) R.string.voice_movement_prefer_write else R.string.voice_movement_write_instead),
                        color = colors.primaryText,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.text_movement_cancel), color = colors.secondaryMuted)
            }
        }
    }
}

/** 96 dp microphone: pulsing rings while listening, a spinner while preparing, muted when unavailable. */
@Composable
private fun MicBadge(look: MicLook, off: Boolean) {
    val colors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val pulse = if (look == MicLook.LIVE && !reducedMotion) {
        rememberInfiniteTransition(label = "micPulse").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "micPulseProgress",
        )
    } else null
    Box(
        Modifier
            .size(168.dp)
            .drawBehind {
                val phase = pulse?.value ?: return@drawBehind
                listOf(phase, (phase + 0.5f) % 1f).forEach { t ->
                    drawCircle(
                        color = colors.primaryDeep.copy(alpha = 0.55f * (1f - t)),
                        radius = 48.dp.toPx() * (1f + 0.7f * t),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val (background, tint) = when (look) {
            MicLook.LIVE, MicLook.READY -> colors.primaryDeep to colors.onPrimaryDeep
            MicLook.BUSY -> colors.incomeBg to colors.primaryDeep
            MicLook.MUTED -> colors.pillTrack to colors.secondaryMuted
        }
        Box(Modifier.size(96.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (off) Icons.Rounded.MicOff else Icons.Rounded.Mic, contentDescription = null, tint = tint, modifier = Modifier.size(44.dp))
        }
        if (look == MicLook.BUSY) {
            CircularProgressIndicator(Modifier.size(108.dp), color = colors.primaryDeep, strokeWidth = 3.dp)
        }
    }
}

/** Decorative bars that breathe while the recognizer listens; static when motion is reduced. */
@Composable
private fun VoiceWave() {
    val colors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val time = if (reducedMotion) null else rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "wavePhase",
    )
    Row(
        Modifier.height(44.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(22) { index ->
            Box(
                Modifier
                    .width(4.dp)
                    .height(40.dp)
                    .graphicsLayer {
                        val phase = time?.value ?: 0f
                        scaleY = 0.2f + 0.8f * ((sin(phase + index * 0.9f) + 1f) / 2f)
                    }
                    .background(colors.primaryDeep, RoundedCornerShape(2.dp)),
            )
        }
    }
}

@Composable
private fun TranscriptCard(text: String) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp).heightIn(min = 56.dp)) {
            Text(
                stringResource(R.string.voice_movement_listening).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.secondaryMuted,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text.ifBlank { "…" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = if (text.isBlank()) colors.secondaryMuted else colors.primaryText,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private fun openMicrophoneSettings(activity: Activity) {
    activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
}
