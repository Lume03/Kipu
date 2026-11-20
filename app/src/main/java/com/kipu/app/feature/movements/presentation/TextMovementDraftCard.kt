package com.kipu.app.feature.movements.presentation

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftStatus
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.ui.component.KipuCard
import com.kipu.app.ui.component.KipuPrimaryButton
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.kipuBottomSheetProperties
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun TextMovementDraftCard(
    index: Int, draft: MovementDraft, context: MovementDraftContext, busy: Boolean,
    multiple: Boolean, viewModel: TextMovementViewModel,
) {
    var editing by rememberSaveable(draft) { mutableStateOf<DraftField?>(null) }
    var correction by rememberSaveable(draft) { mutableStateOf("") }
    var correctionError by rememberSaveable(draft) { mutableStateOf(false) }
    val colors = rememberCalmEmeraldColors()
    val categories = context.categories.filter { it.type == null || it.type == draft.type }
    val edit: ((MovementDraft) -> MovementDraft) -> Unit = { viewModel.updateDraft(index, it) }
    val focus = LocalFocusManager.current

    KipuCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(MovementType.EXPENSE, MovementType.INCOME).forEach { type ->
                    val label = if (type == MovementType.EXPENSE) R.string.text_movement_expense else R.string.text_movement_income
                    val selected = draft.type == type
                    val (background, foreground) = if (type == MovementType.EXPENSE) {
                        colors.expenseBg to colors.expenseText
                    } else {
                        colors.incomeBg to colors.incomeText
                    }
                    OutlinedButton(
                        onClick = {
                            if (draft.type != type) edit {
                                val valid = context.categories.any { cat -> cat.id == it.categoryId && (cat.type == null || cat.type == type) }
                                val credit = context.accounts.any { acc -> acc.id == it.accountId && acc.isCredit }
                                it.copy(type = type, categoryId = it.categoryId.takeIf { valid }, categoryAlternatives = emptyList(),
                                    accountId = it.accountId.takeUnless { type == MovementType.INCOME && credit })
                            }
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (selected) background else Color.Transparent,
                            contentColor = if (selected) foreground else MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        border = BorderStroke(1.dp, if (selected) foreground else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { this.selected = selected },
                    ) { Text(stringResource(label)) }
                }
            }
            val amountLabel = stringResource(R.string.text_movement_amount)
            TextButton(onClick = { editing = DraftField.AMOUNT }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)
                .semantics { contentDescription = amountLabel }) {
                val amount = draft.amountMinor
                val currency = draft.currency
                val color = if (draft.type == MovementType.EXPENSE) colors.expenseText else colors.incomeText
                if (amount == null) Text(stringResource(R.string.text_movement_unset_amount), color = colors.expenseText)
                else if (currency == null) MoneyText(formatMinorUnits(amount), color = color, style = MaterialTheme.typography.headlineMedium)
                else MoneyText(amount, currency = currency, color = color, style = MaterialTheme.typography.headlineMedium)
            }
            if (draft.amountMinor == null) Text(stringResource(R.string.text_movement_missing_amount), color = colors.expenseText)
            DraftRow(R.string.text_movement_category, categories.firstOrNull { it.id == draft.categoryId }?.name,
                draft.status(DraftField.CATEGORY), !busy) { editing = DraftField.CATEGORY }
            val alternatives = categories.filter { it.id in draft.categoryAlternatives }
            if (alternatives.isNotEmpty()) {
                Text(stringResource(R.string.text_movement_choose_category), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    alternatives.forEach { category ->
                        OutlinedButton(onClick = { edit { it.copy(categoryId = category.id, categoryAlternatives = emptyList()) } },
                            enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text(category.name) }
                    }
                }
            }
            DraftRow(R.string.text_movement_account, context.accounts.firstOrNull { it.id == draft.accountId }?.name,
                draft.status(DraftField.ACCOUNT), !busy) { editing = DraftField.ACCOUNT }
            DraftRow(R.string.text_movement_date, draft.date.format(dateFormat), DraftStatus.OK, !busy) { editing = DraftField.DATE }
            DraftRow(R.string.text_movement_note, draft.note.takeIf(String::isNotBlank)
                ?: stringResource(R.string.text_movement_add_note), DraftStatus.OK, !busy) { editing = DraftField.NOTE }
            if (multiple) TextButton(onClick = { viewModel.removeDraft(index) }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.text_movement_remove))
            }
        }
    }
    var dictating by rememberSaveable { mutableStateOf(false) }
    var focusCorrection by remember { mutableStateOf(false) }
    val correctionFocus = remember { FocusRequester() }
    LaunchedEffect(focusCorrection) {
        if (focusCorrection) {
            correctionFocus.requestFocus()
            focusCorrection = false
        }
    }
    val correctionLabel = stringResource(R.string.text_movement_correction)
    OutlinedTextField(
        value = correction, onValueChange = { correction = it; correctionError = false },
        placeholder = { Text(stringResource(R.string.text_movement_correction_placeholder)) },
        enabled = !busy, modifier = Modifier.fillMaxWidth().focusRequester(correctionFocus)
            .semantics { contentDescription = correctionLabel },
        trailingIcon = {
            Row {
                IconButton(onClick = { focus.clearFocus(); dictating = true }, enabled = !busy) {
                    Icon(Icons.Default.Mic, stringResource(R.string.voice_movement_correction))
                }
                IconButton(onClick = {
                    correctionError = !viewModel.correct(index, correction)
                    if (!correctionError) { correction = ""; focus.clearFocus() }
                }, enabled = correction.isNotBlank() && !busy) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.text_movement_apply))
                }
            }
        },
        supportingText = if (correctionError) ({ Text(stringResource(R.string.text_movement_no_correction)) }) else null,
        isError = correctionError,
    )
    if (dictating) {
        VoiceMovementSheet(
            onTranscript = { text ->
                dictating = false
                correctionError = !viewModel.correct(index, text)
                correction = text.takeIf { correctionError }.orEmpty()
            },
            onWrite = { dictating = false; focusCorrection = true },
            onCancel = { dictating = false },
        )
    }
    editing?.let { field ->
        DraftFieldEditor(field, draft, context, close = { editing = null }) { changed ->
            edit { changed }
            editing = null
        }
    }
}

@Composable
private fun DraftRow(@StringRes label: Int, value: String?, status: DraftStatus, enabled: Boolean, onClick: () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value ?: stringResource(R.string.text_movement_pick), style = MaterialTheme.typography.bodyLarge)
        }
        when (status) {
            DraftStatus.MISSING -> Text(stringResource(R.string.text_movement_missing), color = colors.expenseText)
            DraftStatus.REVIEW -> Text(stringResource(R.string.text_movement_check), color = colors.warningText)
            DraftStatus.OK -> Unit
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DraftFieldEditor(field: DraftField, draft: MovementDraft, context: MovementDraftContext, close: () -> Unit, apply: (MovementDraft) -> Unit) {
    if (field == DraftField.DATE) {
        val today = context.today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = draft.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
                override fun isSelectableYear(year: Int) = year <= context.today.year
            },
        )
        DatePickerDialog(onDismissRequest = close, confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let { apply(draft.copy(date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())) }
            }, enabled = picker.selectedDateMillis != null) { Text(stringResource(R.string.text_movement_done)) }
        }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.text_movement_cancel)) } }) {
            DatePicker(state = picker)
        }
        return
    }

    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = kipuBottomSheetProperties()) {
        KipuModalSystemBars()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = when (field) {
                DraftField.AMOUNT -> R.string.text_movement_amount
                DraftField.CATEGORY -> R.string.text_movement_category
                DraftField.ACCOUNT -> R.string.text_movement_account
                else -> R.string.text_movement_note
            }
            Text(stringResource(label), style = MaterialTheme.typography.titleLarge)
            when (field) {
                DraftField.AMOUNT, DraftField.NOTE -> {
                    val isAmount = field == DraftField.AMOUNT
                    var value by rememberSaveable {
                        mutableStateOf(if (isAmount) draft.amountMinor?.let(::formatMinorUnits).orEmpty() else draft.note)
                    }
                    val amount = if (isAmount) MoneyInputParser.parseMinorUnits(value)?.takeIf { it > 0 } else null
                    OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = if (isAmount) KeyboardType.Decimal else KeyboardType.Text))
                    KipuPrimaryButton(stringResource(R.string.text_movement_done), {
                        apply(if (isAmount) draft.copy(amountMinor = amount) else draft.copy(note = value.trim()))
                    }, enabled = !isAmount || amount != null)
                }
                DraftField.CATEGORY -> {
                    val options = context.categories.filter { it.type == null || it.type == draft.type }
                    if (options.isEmpty()) Text(stringResource(R.string.text_movement_empty_categories))
                    options.forEach { option ->
                        TextButton(onClick = { apply(draft.copy(categoryId = option.id, categoryAlternatives = emptyList())) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(option.name) }
                    }
                }
                DraftField.ACCOUNT -> {
                    val options = context.accounts.filter { (draft.type == MovementType.EXPENSE || !it.isCredit) &&
                        (draft.currency == null || draft.accountId != null || it.currency == draft.currency) }
                    if (options.isEmpty()) Text(stringResource(R.string.text_movement_empty_accounts))
                    options.forEach { option ->
                        TextButton(onClick = { apply(draft.copy(accountId = option.id, currency = option.currency, accountNeedsReview = false)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.text_movement_account_with_currency, option.name, option.currency.name))
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag("es-PE"))
