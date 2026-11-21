package com.kipu.app.feature.movements.presentation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.ui.component.KipuCard
import com.kipu.app.ui.component.KipuPrimaryButton
import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.kipuBottomSheetProperties

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceMovementSheet(
    onTranscript: (String) -> Unit,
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
            viewModel.cancel()
            onTranscript(text)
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

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = kipuBottomSheetProperties(),
    ) {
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
    if (state.stage == VoiceStage.COMPLETE || state.stage == VoiceStage.IDLE) return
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
    val color = MaterialTheme.colorScheme
    val active = state.stage == VoiceStage.LISTENING || state.stage == VoiceStage.PROCESSING
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = if (active) color.primary else color.primaryContainer,
            contentColor = if (active) color.onPrimary else color.onPrimaryContainer,
        ) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                val micOff = state.stage == VoiceStage.DENIED || state.stage == VoiceStage.UNAVAILABLE
                Icon(if (micOff) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(32.dp))
            }
        }
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        })
        Text(stringResource(description), color = color.onSurfaceVariant)
        if (state.usesSystemProvider) {
            Text(stringResource(R.string.voice_movement_system_notice), color = color.onSurfaceVariant)
        }
        if (active && state.transcript.isNotBlank()) {
            KipuCard(Modifier.fillMaxWidth()) {
                Text(state.transcript, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        when (state.stage) {
            VoiceStage.EXPLAIN_PERMISSION -> VoiceAction(R.string.voice_movement_permission_allow, onPermission)
            VoiceStage.DENIED -> {
                if (state.canRequestPermission) VoiceAction(R.string.voice_movement_permission_allow, onPermission)
                OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.voice_movement_settings))
                }
            }
            VoiceStage.SYSTEM_CONFIRMATION -> VoiceAction(R.string.voice_movement_system_continue, onSystemProvider)
            VoiceStage.NO_SPEECH -> VoiceAction(R.string.voice_movement_retry, onRetry)
            VoiceStage.LISTENING, VoiceStage.PROCESSING -> KipuPrimaryButton(
                stringResource(R.string.text_movement_done), onFinish, enabled = state.stage == VoiceStage.LISTENING,
            )
            else -> Unit
        }
        if (!active) {
            OutlinedButton(onClick = onWrite, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.voice_movement_write_instead))
            }
        }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.text_movement_cancel))
        }
    }
}

@Composable
private fun VoiceAction(label: Int, onClick: () -> Unit) {
    KipuPrimaryButton(stringResource(label), onClick)
}

private fun openMicrophoneSettings(activity: Activity) {
    activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
}
