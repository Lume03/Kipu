package com.kipu.app.feature.movements.presentation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.feature.movements.data.InterpretationStatus
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.ui.component.KipuCard
import com.kipu.app.ui.component.KipuPrimaryButton
import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.kipuBottomSheetProperties

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovementEntrySheet(onDismiss: () -> Unit, onVoice: () -> Unit, onWrite: () -> Unit, onForm: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = kipuBottomSheetProperties(),
    ) {
        KipuModalSystemBars()
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.text_movement_entry_title), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            EntryOption(Icons.Default.Mic, R.string.text_movement_voice, R.string.voice_movement_entry_description, primary = true, onClick = onVoice)
            EntryOption(Icons.Default.Edit, R.string.text_movement_write, R.string.text_movement_write_description, onClick = onWrite)
            EntryOption(Icons.AutoMirrored.Filled.List, R.string.text_movement_form, R.string.text_movement_form_description, onClick = onForm)
            Text(stringResource(R.string.voice_movement_shortcut), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EntryOption(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes description: Int,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, if (primary) colors.primary else colors.outlineVariant),
        color = if (primary) colors.primaryContainer else colors.surface,
        contentColor = if (primary) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onClick).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(description), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun TextMovementScreen(
    viewModel: TextMovementViewModel, startWithVoice: Boolean, onClose: () -> Unit, onForm: () -> Unit,
) {
    var voiceEntry by rememberSaveable { mutableStateOf(startWithVoice) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reviewing = state.drafts.isNotEmpty()
    val focus = LocalFocusManager.current
    val close = {
        if (!state.busy) {
            viewModel.discard()
            onClose()
        }
    }
    BackHandler { if (reviewing && !state.busy) viewModel.editPhrase() else close() }
    val title = when {
        !reviewing -> stringResource(R.string.text_movement_title)
        state.drafts.size == 1 -> stringResource(R.string.text_movement_review)
        else -> stringResource(R.string.text_movement_review_multiple, state.drafts.size)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = close, enabled = !state.busy) {
                    Icon(Icons.Default.Close, stringResource(R.string.text_movement_close))
                }
                Text(title, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() })
                if (reviewing) Text(
                    movementSourceLabel(state.captureSource),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        },
        bottomBar = {
            Surface {
                Column(Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (reviewing) {
                        val label = when (state.blockingField) {
                            DraftField.AMOUNT -> stringResource(R.string.text_movement_block_amount)
                            DraftField.CATEGORY -> stringResource(R.string.text_movement_block_category)
                            DraftField.ACCOUNT -> stringResource(R.string.text_movement_block_account)
                            else -> if (state.drafts.size == 1) stringResource(R.string.text_movement_save)
                                else stringResource(R.string.text_movement_save_multiple, state.drafts.size)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = close, enabled = !state.busy, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                                Text(stringResource(R.string.text_movement_discard))
                            }
                            KipuPrimaryButton(label, { focus.clearFocus(); viewModel.save() },
                                modifier = Modifier.weight(1.4f), enabled = state.canSave, loading = state.busy)
                        }
                    } else {
                        KipuPrimaryButton(stringResource(R.string.text_movement_interpret), {
                            focus.clearFocus()
                            viewModel.interpret()
                        }, enabled = state.phrase.isNotBlank(), loading = state.busy)
                    }
                }
            }
        },
    ) { padding ->
        key(reviewing) {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!reviewing) {
                    TextMovementInput(state, viewModel::changePhrase) { viewModel.discard(); onForm() }
                } else {
                    KipuCard {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(stringResource(R.string.text_movement_understood), style = MaterialTheme.typography.labelLarge)
                            Text(state.phrase, style = MaterialTheme.typography.bodyLarge)
                            TextButton(onClick = viewModel::editPhrase, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.text_movement_edit_phrase))
                            }
                        }
                    }
                    state.drafts.forEachIndexed { index, draft ->
                        TextMovementDraftCard(index, draft, requireNotNull(state.context), state.busy, state.drafts.size > 1, viewModel)
                    }
                    if (state.error == TextMovementError.SAVE_FAILED) {
                        Text(stringResource(R.string.text_movement_save_error), color = MaterialTheme.colorScheme.error)
                    }
                }
                if (!state.busy && (reviewing || state.interpretationStatus != InterpretationStatus.LOCAL)) {
                    InterpretationDetails(state)
                }
            }
        }
    }

    if (voiceEntry) {
        VoiceMovementSheet(
            onTranscript = { text ->
                voiceEntry = false
                viewModel.interpretVoice(text)
            },
            onWrite = { voiceEntry = false },
            onCancel = { voiceEntry = false; close() },
        )
    }

    if (state.possibleDuplicate) {
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.text_movement_duplicate_title)) },
            text = { Text(stringResource(R.string.text_movement_duplicate)) },
            confirmButton = {
                TextButton(onClick = { viewModel.save(allowDuplicate = true) }, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.text_movement_duplicate_confirm))
                }
            },
            dismissButton = { TextButton(onClick = close, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.text_movement_discard)) } },
        )
    }
}

@Composable
private fun InterpretationDetails(state: TextMovementState) {
    val status = state.interpretationStatus
    val message = when (status) {
        InterpretationStatus.LOCAL, InterpretationStatus.AI -> null
        InterpretationStatus.OFFLINE -> R.string.text_movement_offline
        InterpretationStatus.QUOTA -> R.string.text_movement_quota_exhausted
        InterpretationStatus.DAILY_LIMIT -> R.string.text_movement_daily_limit
        InterpretationStatus.UNAVAILABLE -> R.string.text_movement_ai_unavailable
    }
    Column(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        message?.let {
            Text(stringResource(it), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
        }
        if (state.drafts.isNotEmpty() || status == InterpretationStatus.AI) {
            Text(
                stringResource(if (status == InterpretationStatus.AI) R.string.text_movement_ai else R.string.text_movement_local),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.aiQuota?.let {
            Text(stringResource(R.string.text_movement_ai_count, it.used, it.limit),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TextMovementInput(state: TextMovementState, onPhrase: (String) -> Unit, onForm: () -> Unit) {
    OutlinedTextField(
        value = state.phrase, onValueChange = onPhrase, modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.text_movement_phrase)) },
        placeholder = { Text(stringResource(R.string.text_movement_placeholder)) },
        minLines = 3, maxLines = 5, enabled = !state.busy,
    )
    Text(stringResource(R.string.text_movement_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        stringArrayResource(R.array.text_movement_examples).forEach { phrase ->
            OutlinedButton(onClick = { onPhrase(phrase) }, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(phrase) }
        }
    }
    when (state.error) {
        TextMovementError.UNRECOGNIZED -> {
            Text(stringResource(R.string.text_movement_unknown), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.text_movement_unknown_help))
            OutlinedButton(onClick = onForm, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.text_movement_form))
            }
        }
        TextMovementError.LOAD_FAILED -> Text(stringResource(R.string.text_movement_load_error), color = MaterialTheme.colorScheme.error)
        else -> Unit
    }
}

@Composable
internal fun movementSourceLabel(source: MovementSource): String = when (source) {
    MovementSource.TEXT -> stringResource(R.string.text_movement_source)
    MovementSource.VOICE -> stringResource(R.string.voice_movement_source)
    else -> source.label
}
