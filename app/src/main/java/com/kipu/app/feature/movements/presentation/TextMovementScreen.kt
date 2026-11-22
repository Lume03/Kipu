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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.font.FontWeight
import com.kipu.app.ui.component.KipuChipTone
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuStatusChip
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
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
    val interpreting = !reviewing && state.busy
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
                if (reviewing) KipuStatusChip(
                    movementSourceLabel(state.captureSource),
                    KipuChipTone.POSITIVE,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        },
        bottomBar = {
            if (interpreting) return@Scaffold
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
                if (interpreting) {
                    InterpretingView(state)
                } else if (!reviewing) {
                    TextMovementInput(state, viewModel::changePhrase) { viewModel.discard(); onForm() }
                    if (!state.busy && state.interpretationStatus != InterpretationStatus.LOCAL) InterpretationDetails(state)
                } else {
                    UnderstoodCard(state.phrase, state.captureSource, !state.busy, viewModel::editPhrase)
                    if (!state.busy) InterpretationDetails(state)
                    state.drafts.forEachIndexed { index, draft ->
                        if (state.drafts.size > 1) {
                            Text(
                                stringResource(R.string.text_movement_number, index + 1, state.drafts.size).uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = rememberCalmEmeraldColors().secondaryMuted,
                                modifier = Modifier.padding(top = 8.dp, start = 4.dp).semantics { heading() },
                            )
                        }
                        TextMovementDraftCard(index, draft, requireNotNull(state.context), state.busy, state.drafts.size > 1, viewModel)
                    }
                    if (state.error == TextMovementError.SAVE_FAILED) {
                        Text(stringResource(R.string.text_movement_save_error), color = MaterialTheme.colorScheme.error)
                    }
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

/** What the person said or wrote, full width, with a quick way back to edit it. */
@Composable
private fun UnderstoodCard(phrase: String, source: MovementSource, enabled: Boolean, onEdit: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KipuIconTile(
                if (source == MovementSource.VOICE) Icons.Rounded.Mic else Icons.Rounded.FormatQuote,
                colors.incomeBg, colors.primaryDeep,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.text_movement_understood).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.secondaryMuted,
                )
                Text("“$phrase”", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = colors.primaryText)
            }
            TextButton(onClick = onEdit, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.text_movement_edit), color = colors.primaryDeep, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Shown while the phrase is read: the text itself plus the three layers, cheapest first. */
@Composable
private fun InterpretingView(state: TextMovementState) {
    val colors = rememberCalmEmeraldColors()
    val voice = state.captureSource == MovementSource.VOICE
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CircularProgressIndicator(Modifier.size(48.dp), color = colors.primaryDeep, trackColor = colors.pillTrack, strokeWidth = 4.dp)
        Text(
            stringResource(R.string.text_movement_interpreting),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.primaryText,
            modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    stringResource(if (voice) R.string.text_movement_you_said else R.string.text_movement_you_wrote).uppercase(),
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.secondaryMuted,
                )
                Text(state.phrase, style = MaterialTheme.typography.titleMedium, color = colors.primaryText)
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (voice) InterpretStep(R.string.text_movement_step_voice, R.string.text_movement_step_voice_hint, done = true)
            InterpretStep(R.string.text_movement_step_rules, R.string.text_movement_step_rules_hint, done = true)
            InterpretStep(R.string.text_movement_step_ai, R.string.text_movement_step_ai_hint, done = false)
        }
    }
}

@Composable
private fun InterpretStep(@StringRes title: Int, @StringRes hint: Int, done: Boolean) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (done) colors.incomeText else colors.secondaryMuted,
                modifier = Modifier.size(20.dp),
            )
            Text(stringResource(title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = colors.primaryText, modifier = Modifier.weight(1f))
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
        }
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
        InterpretationStatus.CONSENT_OFF -> R.string.text_movement_ai_consent_off
        InterpretationStatus.DISABLED -> R.string.text_movement_ai_disabled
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
