package com.kipu.app.feature.movements.presentation

import androidx.compose.ui.platform.testTag
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.LunchDining
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.font.FontWeight
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.KipuChipTone
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuStatusChip
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.feature.movements.data.InterpretationStatus
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.ui.component.KipuFieldGroup
import com.kipu.app.ui.component.KipuPrimaryButton
import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.kipuBottomSheetProperties
import kotlinx.coroutines.delay

@Composable
fun MovementEntrySheet(
    onDismiss: () -> Unit,
    onVoice: () -> Unit,
    onWrite: () -> Unit,
    onForm: () -> Unit,
    barHeight: androidx.compose.ui.unit.Dp? = null,
    onRecurrence: (() -> Unit)? = null,
) {
    if (barHeight != null) {
        com.kipu.app.ui.component.KipuAnchoredMenu(onDismiss = onDismiss, barHeight = barHeight) {
            MovementEntryContent(onVoice, onWrite, onForm, onRecurrence, Modifier.padding(16.dp))
        }
        return
    }
    @OptIn(ExperimentalMaterial3Api::class)
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        MovementEntryContent(onVoice, onWrite, onForm, onRecurrence, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp))
    }
}

@Composable
private fun MovementEntryContent(onVoice: () -> Unit, onWrite: () -> Unit, onForm: () -> Unit, onRecurrence: (() -> Unit)?, padding: Modifier) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).then(padding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.text_movement_entry_title), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() })
        // Owner-approved order: voice, phrase, form, recurring. Each option has its own icon.
        movementEntryOptions(recurrenceAvailable = onRecurrence != null).forEach { option ->
            when (option) {
                MovementEntryOption.VOICE -> EntryOption(Icons.Default.Mic, R.string.text_movement_voice,
                    R.string.voice_movement_entry_description, onClick = onVoice, modifier = Modifier.testTag("movement_entry_voice"))
                MovementEntryOption.WRITE -> EntryOption(Icons.Rounded.FormatQuote, R.string.text_movement_write,
                    R.string.text_movement_write_description, onClick = onWrite, modifier = Modifier.testTag("movement_entry_write"))
                MovementEntryOption.FORM -> EntryOption(Icons.Default.Edit, R.string.movement_entry_manual,
                    R.string.movement_entry_manual_description, onClick = onForm, modifier = Modifier.testTag("movement_entry_form"))
                MovementEntryOption.RECURRENCE -> EntryOption(Icons.Rounded.Autorenew, R.string.text_movement_recurrence,
                    R.string.text_movement_recurrence_description, onClick = { onRecurrence?.invoke() },
                    modifier = Modifier.testTag("movement_entry_recurrence"))
            }
        }
        Text(stringResource(R.string.voice_movement_shortcut), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EntryOption(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes description: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, colors.outlineVariant),
        color = colors.surface,
        contentColor = colors.onSurface,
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
    onActionForm: (ActionProposal.Draft, String) -> Unit,
) {
    var voiceEntry by rememberSaveable { mutableStateOf(startWithVoice) }
    var voiceOnlyEntry by rememberSaveable { mutableStateOf(startWithVoice) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reviewing = state.drafts.isNotEmpty() || state.action != null
    val interpreting = !reviewing && state.busy
    // The phrase field may focus before drafts arrive (receipt split from Camayoc); the review has no field.
    val reviewKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(reviewing) { if (reviewing) reviewKeyboard?.hide() }
    var slowLocal by remember { mutableStateOf(false) }
    LaunchedEffect(interpreting) {
        slowLocal = false
        if (interpreting) {
            delay(180)
            slowLocal = true
        }
    }
    val showProgress = interpreting && (state.requestingAi || slowLocal)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val close = {
        if (!state.busy) {
            viewModel.discard()
            onClose()
        }
    }
    BackHandler {
        if (reviewing && !state.busy && state.assistantProposalId == null) viewModel.editPhrase() else close()
    }
    val title = when {
        !reviewing -> stringResource(R.string.text_movement_title)
        state.action != null -> stringResource(R.string.text_action_detected)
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
            if (showProgress || state.action != null) return@Scaffold
            Surface {
                Column(Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (reviewing) {
                        val label = when (state.blockingField) {
                            DraftField.AMOUNT -> stringResource(
                                if (state.drafts.firstOrNull { it.blockingField == DraftField.AMOUNT }?.amountAlternativeMinor != null)
                                    R.string.text_movement_review_amount else R.string.text_movement_block_amount,
                            )
                            DraftField.CATEGORY -> stringResource(R.string.text_movement_block_category)
                            DraftField.ACCOUNT -> stringResource(R.string.text_movement_block_account)
                            else -> when {
                                state.searchingMerchant -> stringResource(R.string.text_movement_searching_logo)
                                state.choosingMerchant -> stringResource(R.string.text_movement_confirm_merchant)
                                state.drafts.size == 1 -> stringResource(R.string.text_movement_save)
                                else -> stringResource(R.string.text_movement_save_multiple, state.drafts.size)
                            }
                        }
                        if (state.duplicateReceipt) {
                            Text(stringResource(R.string.assistant_receipt_duplicate), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = close, enabled = !state.busy, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                                Text(stringResource(R.string.text_movement_discard))
                            }
                            KipuPrimaryButton(label, { focus.clearFocus(); viewModel.save() },
                                modifier = Modifier.weight(1.4f), enabled = state.canSave, loading = state.busy)
                        }
                    } else {
                        val ready = state.phrase.isNotBlank()
                        KipuPrimaryButton(stringResource(if (ready) R.string.text_movement_interpret
                            else R.string.text_movement_interpret_empty), {
                            keyboard?.hide()
                            focus.clearFocus()
                            viewModel.interpret()
                        }, enabled = ready && !voiceEntry, loading = state.busy)
                        TextButton(
                            onClick = { keyboard?.hide(); viewModel.discard(); onForm() },
                            enabled = !state.busy && !voiceEntry,
                            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.text_movement_form)) }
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
                if (showProgress) {
                    InterpretingView(state)
                } else if (!reviewing) {
                    TextMovementInput(state, viewModel::changePhrase, autoFocus = !voiceEntry) {
                        keyboard?.hide()
                        focus.clearFocus()
                        voiceOnlyEntry = false
                        voiceEntry = true
                    }
                    if (!state.busy) InterpretationNotice(state.interpretationStatus)
                } else {
                    UnderstoodCard(state, viewModel::editPhrase)
                    if (!state.busy) InterpretationNotice(state.interpretationStatus, forAction = state.action != null)
                    state.action?.let { action ->
                        val onReview: (() -> Unit)? = if (state.busy || action !is ActionProposal.Draft) null else ({
                            viewModel.handOffAction(action)?.let { onActionForm(action, it) }
                        })
                        TextActionCard(
                            action, requireNotNull(state.context), onReview = onReview,
                            onMerchantChoice = { if (action is ActionProposal.Draft) viewModel.resolveActionMerchant(action, it) },
                        )
                    }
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
                        TextMovementDraftCard(index, draft, requireNotNull(state.context), state.busy,
                            state.drafts.size > 1, viewModel, state.receiptSplit,
                            if (state.receiptSplit) state.drafts.filterIndexed { other, _ -> other != index }
                                .mapNotNull { it.categoryId }.toSet() else emptySet())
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
            onTranscript = { text, alternatives ->
                voiceEntry = false
                viewModel.interpretVoice(text, alternatives)
            },
            onWrite = { voiceEntry = false; voiceOnlyEntry = false },
            onCancel = { voiceEntry = false; if (voiceOnlyEntry) close() },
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
private fun UnderstoodCard(state: TextMovementState, onEdit: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    KipuFieldGroup {
        Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KipuIconTile(
                        if (state.captureSource == MovementSource.VOICE) Icons.Rounded.Mic else Icons.Rounded.FormatQuote,
                        colors.incomeBg, colors.primaryDeep, size = 28.dp,
                    )
                    Text(stringResource(R.string.text_movement_understood), style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold, color = colors.secondaryMuted)
                }
                TextButton(onClick = onEdit, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.text_movement_edit), fontWeight = FontWeight.SemiBold)
                }
            }
            Text(stringResource(R.string.text_movement_phrase_quote, state.phrase),
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = colors.primaryText,
                modifier = Modifier.padding(end = 6.dp))
            if (state.interpretationStatus == InterpretationStatus.LOCAL || state.interpretationStatus == InterpretationStatus.AI) {
                val withAi = state.interpretationStatus == InterpretationStatus.AI
                val quota = state.aiQuota
                val label = when {
                    !withAi -> stringResource(R.string.text_movement_local)
                    quota != null -> stringResource(R.string.text_movement_ai_count, quota.used, quota.limit)
                    else -> stringResource(R.string.text_movement_ai)
                }
                val description = if (withAi && quota != null)
                    stringResource(R.string.text_movement_ai_count_accessible, quota.used, quota.limit) else label
                KipuStatusChip(
                    label, if (withAi) KipuChipTone.POSITIVE else KipuChipTone.NEUTRAL,
                    modifier = Modifier.padding(top = 8.dp).clearAndSetSemantics { contentDescription = description },
                    leading = { Icon(if (withAi) Icons.Rounded.AutoAwesome else Icons.Rounded.Shield, null,
                        modifier = Modifier.size(14.dp)) },
                )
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
        Modifier.fillMaxWidth().padding(top = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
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
            InterpretStep(R.string.text_movement_step_rules, R.string.text_movement_step_rules_hint, done = state.requestingAi)
            if (state.requestingAi) {
                InterpretStep(R.string.text_movement_step_ai, R.string.text_movement_step_ai_hint, done = false)
            }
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
            if (done) Icon(Icons.Rounded.CheckCircle, null, tint = colors.incomeText, modifier = Modifier.size(20.dp))
            else CircularProgressIndicator(Modifier.size(20.dp), color = colors.primaryDeep,
                trackColor = colors.pillTrack, strokeWidth = 2.dp)
            Text(stringResource(title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = colors.primaryText, modifier = Modifier.weight(1f))
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}

@Composable
private fun InterpretationNotice(status: InterpretationStatus, forAction: Boolean = false) {
    val message = when (status) {
        InterpretationStatus.LOCAL, InterpretationStatus.AI -> null
        InterpretationStatus.OFFLINE -> if (forAction) R.string.text_action_offline else R.string.text_movement_offline
        InterpretationStatus.QUOTA -> if (forAction) R.string.text_action_quota else R.string.text_movement_quota_exhausted
        InterpretationStatus.DAILY_LIMIT -> if (forAction) R.string.text_action_daily_limit else R.string.text_movement_daily_limit
        InterpretationStatus.CONSENT_OFF -> R.string.text_movement_ai_consent_off
        InterpretationStatus.DISABLED -> if (forAction) R.string.text_action_ai_disabled else R.string.text_movement_ai_disabled
        InterpretationStatus.UNAVAILABLE -> if (forAction) R.string.text_action_ai_unavailable else R.string.text_movement_ai_unavailable
    } ?: return
    val colors = rememberCalmEmeraldColors()
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = colors.warningBg,
        contentColor = colors.warningText,
        border = BorderStroke(1.dp, colors.warningBorder),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Info, null, Modifier.size(18.dp))
            Text(stringResource(message), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TextMovementInput(state: TextMovementState, onPhrase: (String) -> Unit, autoFocus: Boolean, onMic: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    val requestFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var editor by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(state.phrase, TextRange(state.phrase.length)))
    }
    LaunchedEffect(state.phrase) {
        if (editor.text != state.phrase) editor = TextFieldValue(state.phrase, TextRange(state.phrase.length))
    }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            requestFocus.requestFocus()
            keyboard?.show()
        }
    }
    val fieldLabel = stringResource(R.string.text_movement_phrase)
    val editorStyle = MaterialTheme.typography.titleLarge.copy(color = colors.primaryText)
    KipuFieldGroup {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            BasicTextField(
                value = editor, onValueChange = { editor = it; onPhrase(it.text) },
                modifier = Modifier.weight(1f).focusRequester(requestFocus)
                    .semantics { contentDescription = fieldLabel }.padding(top = 4.dp),
                textStyle = editorStyle, cursorBrush = SolidColor(colors.primaryDeep),
                minLines = 2, maxLines = 5, enabled = !state.busy && autoFocus,
                decorationBox = { field ->
                    Box {
                        if (editor.text.isEmpty()) Text(stringResource(R.string.text_movement_placeholder),
                            style = editorStyle, color = colors.secondaryMuted,
                            modifier = Modifier.clearAndSetSemantics {})
                        field()
                    }
                },
            )
            IconButton(
                onClick = onMic, enabled = !state.busy && autoFocus,
                modifier = Modifier.size(48.dp).background(colors.incomeBg, MaterialTheme.shapes.medium),
            ) {
                Icon(Icons.Rounded.Mic, stringResource(R.string.text_movement_dictate), tint = colors.primaryDeep)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.text_movement_examples_title), style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold, color = colors.secondaryMuted, modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, phrase, icon) in suggestions) {
                val suggestion = stringResource(phrase)
                val title = stringResource(label)
                Surface(
                    onClick = {
                        editor = TextFieldValue(suggestion, TextRange(suggestion.length))
                        onPhrase(suggestion)
                        requestFocus.requestFocus()
                    }, enabled = !state.busy && autoFocus,
                    shape = MaterialTheme.shapes.medium, color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).semantics {
                        contentDescription = suggestion
                        role = Role.Button
                    },
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(18.dp), tint = colors.primaryDeep)
                        Text(title, style = MaterialTheme.typography.labelLarge, color = colors.primaryText,
                            modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((label, icon) in recognitionHints) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(15.dp), tint = colors.secondaryMuted)
                Text(stringResource(label), style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
            }
        }
    }
    when (state.error) {
        TextMovementError.UNRECOGNIZED -> {
            Text(stringResource(R.string.text_movement_unknown), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.text_movement_unknown_help))
        }
        TextMovementError.LOAD_FAILED -> Text(stringResource(R.string.text_movement_load_error), color = MaterialTheme.colorScheme.error)
        else -> Unit
    }
}

private val suggestions = listOf(
    Triple(R.string.text_movement_example_taxi, R.string.text_movement_suggestion_taxi, Icons.Rounded.LocalTaxi),
    Triple(R.string.text_movement_example_lunch, R.string.text_movement_suggestion_lunch, Icons.Rounded.LunchDining),
    Triple(R.string.text_movement_example_market, R.string.text_movement_suggestion_market, Icons.Rounded.ShoppingBasket),
    Triple(R.string.text_movement_example_goal, R.string.text_movement_suggestion_goal, Icons.Rounded.Savings),
    Triple(R.string.text_movement_example_budget, R.string.text_movement_suggestion_budget, Icons.Rounded.PieChart),
    Triple(R.string.text_movement_example_debt, R.string.text_movement_suggestion_debt, Icons.AutoMirrored.Rounded.ReceiptLong),
    Triple(R.string.text_movement_example_subscription, R.string.text_movement_suggestion_subscription, Icons.Rounded.Autorenew),
)

private val recognitionHints = listOf(
    R.string.text_movement_amount to Icons.Rounded.Payments,
    R.string.text_movement_merchant to Icons.Rounded.Storefront,
    R.string.text_movement_account to Icons.Rounded.AccountBalanceWallet,
    R.string.text_movement_date to Icons.Rounded.CalendarToday,
)

@Composable
internal fun movementSourceLabel(source: MovementSource): String = when (source) {
    MovementSource.TEXT -> stringResource(R.string.text_movement_source)
    MovementSource.VOICE -> stringResource(R.string.voice_movement_source)
    MovementSource.OCR -> "Foto de comprobante"
    else -> source.label
}
