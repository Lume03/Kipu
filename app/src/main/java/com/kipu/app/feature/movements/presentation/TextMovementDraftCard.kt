package com.kipu.app.feature.movements.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.DatePicker
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.R
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.presentation.resolveCategoryIcon
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.MerchantPickerBottomSheet
import com.kipu.app.feature.categories.presentation.components.MerchantPickerViewModel
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.feature.categories.presentation.components.rememberMerchantDiscovery
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftMerchantDiscovery
import com.kipu.app.feature.movements.domain.DraftMerchantSuggestion
import com.kipu.app.feature.movements.domain.DraftStatus
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.ui.component.KipuAmountCard
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.KipuChipTone
import com.kipu.app.ui.component.KipuFieldGroup
import com.kipu.app.ui.component.KipuFieldRow
import com.kipu.app.ui.component.KipuFieldRowDivider
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuSegmentedControl
import com.kipu.app.ui.component.KipuStatusChip
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class DraftPicker { CATEGORY, MERCHANT, ACCOUNT, DATE }

/**
 * One interpreted movement, laid out like "Editar movimiento": type switch, an amount you edit in place,
 * and icon rows for each field. Amount and note are typed inline; lists open their usual pickers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextMovementDraftCard(
    index: Int, draft: MovementDraft, context: MovementDraftContext, busy: Boolean,
    multiple: Boolean, viewModel: TextMovementViewModel,
    receiptSplit: Boolean = false, usedCategoryIds: Set<String> = emptySet(),
) {
    var picker by rememberSaveable(index) { mutableStateOf<DraftPicker?>(null) }
    val colors = rememberCalmEmeraldColors()
    val categories = context.categories.filter { it.type == null || it.type == draft.type }
    val edit: ((MovementDraft) -> MovementDraft) -> Unit = { viewModel.updateDraft(index, it) }
    val merchantPicker: MerchantPickerViewModel = hiltViewModel()
    val merchantState by merchantPicker.uiState.collectAsStateWithLifecycle()
    val merchant = merchantState.catalogEntries.firstOrNull { it.id.value == draft.merchantId }
        ?: context.merchantCatalog.firstOrNull { it.id.value == draft.merchantId }
    val candidate = (draft.merchantDiscovery as? DraftMerchantDiscovery.Selected)?.candidate
    val merchantLabel = merchant?.name ?: candidate?.name ?: draft.merchantProvisionalText
    val category = categories.firstOrNull { it.id == draft.categoryId }
    val alias = draft.confirmedMerchantAlias
    val canRemember by produceState(false, draft.merchantId, draft.categoryId, draft.type, merchantLabel, draft.merchantDiscovery, alias) {
        value = false
        value = viewModel.canRemember(draft, merchantLabel, category?.name)
    }
    val expense = draft.type == MovementType.EXPENSE
    val expenseLabel = stringResource(R.string.text_movement_expense)
    val incomeLabel = stringResource(R.string.text_movement_income)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        KipuSegmentedControl(
            options = listOf(MovementType.EXPENSE, MovementType.INCOME),
            selected = draft.type,
            onSelect = { type ->
                if (draft.type != type) edit {
                    val valid = context.categories.any { cat -> cat.id == it.categoryId && (cat.type == null || cat.type == type) }
                    val incompatible = context.accounts.any { acc -> acc.id == it.accountId && !acc.accepts(type) }
                    it.copy(type = type, typeIdentified = true, categoryId = it.categoryId.takeIf { valid }, categoryAlternatives = emptyList(),
                        accountId = it.accountId.takeUnless { incompatible },
                        accountAlternatives = it.accountAlternatives.filter { id ->
                            context.accounts.any { account -> account.id == id && account.accepts(type) }
                        })
                }
            },
            label = { if (it == MovementType.EXPENSE) expenseLabel else incomeLabel },
            icon = { if (it == MovementType.EXPENSE) Icons.AutoMirrored.Rounded.TrendingDown else Icons.AutoMirrored.Rounded.TrendingUp },
            selectedColors = { if (it == MovementType.EXPENSE) colors.expenseBg to colors.expenseText else colors.incomeBg to colors.incomeText },
            enabled = !busy && !receiptSplit,
        )

        InlineAmount(draft, busy || receiptSplit || draft.amountAlternativeMinor != null, expense) { minor -> edit { it.copy(amountMinor = minor) } }
        if (receiptSplit) {
            MovementLineItemsTable(draft.lineItems, draft.currency?.name ?: "PEN", initiallyExpanded = true)
            if (draft.amountMinor != draft.lineItems.sumOf { it.amountMinor }) {
                Text(stringResource(R.string.assistant_receipt_split_adjustment), style = MaterialTheme.typography.bodySmall)
            }
        }
        val original = draft.amountMinor
        val alternative = draft.amountAlternativeMinor
        if (original != null && alternative != null) {
            val symbol = draft.currency?.symbol() ?: "S/"
            val suggested = "$symbol " + formatMinorUnits(alternative)
            val kept = "$symbol " + formatMinorUnits(original)
            DraftAlternatives(
                options = listOf(
                    "alternative" to suggested,
                    "original" to stringResource(R.string.text_movement_keep_amount, kept),
                ),
                question = stringResource(R.string.text_movement_amount_suggestion, suggested),
                busy = busy,
            ) { viewModel.chooseAmount(index, it == "alternative") }
        }

        KipuFieldGroup {
            KipuFieldRow(
                icon = category?.icon?.takeIf(String::isNotBlank)?.let(::resolveCategoryIcon)
                    ?: Icons.Rounded.Category, iconBg = colors.warningBg, iconTint = colors.warningText,
                label = stringResource(R.string.text_movement_category),
                value = category?.name ?: stringResource(R.string.text_movement_pick),
                valueMuted = category == null,
                onClick = { picker = DraftPicker.CATEGORY }, enabled = !busy,
                tag = "text_movement_category_$index",
                badge = statusBadge(draft.status(DraftField.CATEGORY)),
            )
            DraftAlternatives(
                categories.filter { it.id in draft.categoryAlternatives }.map { it.id to it.name },
                stringResource(R.string.text_movement_choose_category), busy,
            ) { id -> edit { it.copy(categoryId = id, categoryAlternatives = emptyList()) } }
            KipuFieldRowDivider()
            KipuFieldRow(
                icon = Icons.Rounded.Storefront, iconBg = colors.incomeBg, iconTint = colors.primaryDeep,
                label = stringResource(R.string.text_movement_merchant),
                value = merchantLabel ?: stringResource(R.string.text_movement_pick),
                valueMuted = merchantLabel == null,
                onClick = {
                    merchantPicker.onQueryChanged(merchantLabel.orEmpty())
                    picker = DraftPicker.MERCHANT
                }, enabled = !busy && !receiptSplit,
                tag = "text_movement_merchant_$index",
                leading = merchantLabel?.let { name ->
                    {
                        MerchantAvatar(
                            drawableId = MerchantLogoDrawables.resolve(merchant?.logoKey),
                            remoteLogoUrl = merchant?.logoUrl ?: candidate?.logoUrl,
                            remoteDarkLogoUrl = merchant?.logoDarkUrl,
                            profile = getMerchantVisualProfile(name, merchant?.brandColor),
                            size = 40.dp,
                        )
                    }
                },
                badge = when {
                    draft.merchantDiscovery == DraftMerchantDiscovery.Searching -> ({
                        KipuStatusChip(stringResource(R.string.text_movement_searching_logo), KipuChipTone.NEUTRAL)
                    })
                    draft.merchantDiscovery is DraftMerchantDiscovery.Choices -> ({
                        KipuStatusChip(stringResource(R.string.text_movement_confirm_merchant), KipuChipTone.NEUTRAL)
                    })
                    draft.merchantDiscovery == DraftMerchantDiscovery.Private -> ({
                        KipuStatusChip(stringResource(R.string.text_movement_private_merchant), KipuChipTone.NEUTRAL)
                    })
                    draft.merchantProvisionalText != null && candidate == null -> ({
                        KipuStatusChip(stringResource(R.string.text_movement_search_logo), KipuChipTone.NEUTRAL)
                    })
                    merchantLabel == null -> ({
                        KipuStatusChip(stringResource(R.string.text_movement_optional), KipuChipTone.NEUTRAL)
                    })
                    else -> null
                },
            )
            draft.merchantSuggestion?.takeIf { it.verified }?.let { suggestion ->
                MerchantSuggestionRow(
                    suggestion, busy,
                    onAccept = { viewModel.chooseMerchantSuggestion(index) },
                    onKeep = { viewModel.keepMerchantSuggestion(index) },
                )
            }
            if (canRemember && merchantLabel != null && (alias != null || category != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(draft.rememberCategory, enabled = !busy, role = Role.Checkbox) { checked ->
                            edit { it.copy(rememberCategory = checked) }
                        }.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = draft.rememberCategory, onCheckedChange = null, enabled = !busy)
                    Text(
                        if (alias != null) stringResource(R.string.text_movement_remember_merchant_alias, alias, merchantLabel)
                        else stringResource(R.string.text_movement_remember_category, requireNotNull(category).name, merchantLabel),
                        style = MaterialTheme.typography.bodySmall, color = colors.primaryText,
                    )
                }
            }
            KipuFieldRowDivider()
            val account = context.accounts.firstOrNull { it.id == draft.accountId }
            KipuFieldRow(
                icon = if (account?.isCredit == true) Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance,
                iconBg = colors.transferBg, iconTint = colors.transferBlue,
                label = stringResource(R.string.text_movement_account),
                value = account?.name ?: stringResource(R.string.text_movement_pick),
                valueMuted = account == null,
                onClick = { picker = DraftPicker.ACCOUNT }, enabled = !busy,
                tag = "text_movement_account_$index",
                badge = statusBadge(draft.status(DraftField.ACCOUNT)),
            )
            DraftAlternatives(
                context.accounts.filter { it.id in draft.accountAlternatives }.map { option ->
                    option.id to (option.lastFour?.let {
                        stringResource(R.string.text_movement_card_option, option.name, it)
                    } ?: stringResource(R.string.text_movement_account_option, option.name, option.currency.name))
                },
                stringResource(R.string.text_movement_choose_account), busy,
            ) { id -> viewModel.selectAccount(index, id) }
            KipuFieldRowDivider()
            KipuFieldRow(
                icon = Icons.Rounded.CalendarToday, iconBg = colors.incomeBg, iconTint = colors.primaryDeep,
                label = stringResource(R.string.text_movement_date),
                value = draft.date.format(dateFormat),
                onClick = { picker = DraftPicker.DATE }, enabled = !busy && !receiptSplit,
                tag = "text_movement_date_$index",
            )
            KipuFieldRowDivider()
            InlineNote(draft.note, busy) { note -> edit { it.copy(note = note) } }
        }
        if (multiple && !receiptSplit) {
            TextButton(onClick = { viewModel.removeDraft(index) }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.text_movement_remove), color = colors.expenseText)
            }
        }
    }

    if (!receiptSplit) CorrectionBar(index, busy, viewModel)

    when (picker) {
        DraftPicker.CATEGORY -> PastelCategoryPickerBottomSheet(
            categories = categories.filter { it.id !in usedCategoryIds }.map {
                CategoryOption(
                    id = it.id, name = it.name, icon = it.icon,
                    categoryType = when (it.type) {
                        MovementType.EXPENSE -> CategoryType.EXPENSE
                        MovementType.INCOME -> CategoryType.INCOME
                        else -> CategoryType.GENERAL
                    },
                    parentCategoryId = it.parentId, parentName = it.parentName, color = it.color,
                )
            },
            selectedCategoryId = draft.categoryId,
            categoryType = if (expense) CategoryType.EXPENSE else CategoryType.INCOME,
            onSelect = { option -> edit { it.copy(categoryId = option.id, categoryAlternatives = emptyList()) }; picker = null },
            onDismiss = { picker = null },
            directSelectionMode = true,
            allowCreate = false,
        )
        DraftPicker.MERCHANT -> {
            val discovery = rememberMerchantDiscovery()
            val choices = (draft.merchantDiscovery as? DraftMerchantDiscovery.Choices)?.candidates.orEmpty()
            val showInitialChoices = merchantState.query.equals(merchantLabel, ignoreCase = true) &&
                discovery.state.candidates.isEmpty() && !discovery.state.isSearching
            MerchantPickerBottomSheet(
                state = merchantState.copy(selectedMerchant = merchant),
                onQueryChange = merchantPicker::onQueryChanged,
                onSelectMerchant = { entry ->
                    viewModel.selectMerchant(index, entry.id.value, entry.name)
                    merchantPicker.onQueryChanged("")
                    picker = null
                },
                onSetProvisionalText = { name ->
                    viewModel.selectMerchant(index, null, name)
                    merchantPicker.onQueryChanged("")
                    picker = null
                },
                onClearSelection = {
                    viewModel.selectMerchant(index, null, null)
                    merchantPicker.onQueryChanged("")
                    picker = null
                },
                onDismiss = { merchantPicker.onQueryChanged(""); picker = null },
                title = stringResource(R.string.text_movement_merchant),
                subtitle = stringResource(R.string.text_movement_merchant_picker_subtitle),
                selectedMerchantIds = setOfNotNull(draft.merchantId),
                discovery = discovery.copy(
                    state = if (showInitialChoices) discovery.state.copy(candidates = choices) else discovery.state,
                    onAddCandidate = { selected -> viewModel.chooseMerchantLogo(index, selected); picker = null },
                    onCreatePrivate = { viewModel.choosePrivateMerchant(index, merchantState.query); picker = null },
                    preferCatalogSelection = false,
                ),
            )
        }
        DraftPicker.ACCOUNT -> AccountPicker(
            draft, if (receiptSplit) context.copy(accounts = context.accounts.filter { it.currency == draft.currency }) else context,
            close = { picker = null },
        ) { option ->
            viewModel.selectAccount(index, option.id)
            picker = null
        }
        DraftPicker.DATE -> DraftDatePicker(draft, context, close = { picker = null }) { date ->
            edit { it.copy(date = date) }
            picker = null
        }
        null -> Unit
    }
}

@Composable
private fun MerchantSuggestionRow(
    suggestion: DraftMerchantSuggestion,
    busy: Boolean,
    onAccept: () -> Unit,
    onKeep: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val acceptLabel = stringResource(R.string.text_movement_use_suggested_merchant, suggestion.name)
    val keepLabel = stringResource(R.string.text_movement_keep_merchant, suggestion.spoken)
    val merchant = suggestion.catalogEntry
    val drawable = MerchantLogoDrawables.resolve(merchant?.logoKey)
    val logo = merchant?.logoUrl ?: suggestion.candidate?.logoUrl
    val darkLogo = merchant?.logoDarkUrl
    Column(Modifier.padding(start = 68.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.text_movement_merchant_suggestion, suggestion.spoken, suggestion.name),
            style = MaterialTheme.typography.labelMedium, color = colors.secondaryMuted,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onAccept, enabled = !busy,
                shape = RoundedCornerShape(50), border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = acceptLabel },
            ) {
                if (drawable != 0 || logo != null || darkLogo != null) {
                    MerchantAvatar(
                        drawableId = drawable, remoteLogoUrl = logo, remoteDarkLogoUrl = darkLogo,
                        profile = getMerchantVisualProfile(suggestion.name, merchant?.brandColor), size = 20.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(suggestion.name, color = colors.primaryText)
            }
            OutlinedButton(
                onClick = onKeep, enabled = !busy,
                shape = RoundedCornerShape(50), border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = keepLabel },
            ) { Text(keepLabel, color = colors.primaryText) }
        }
    }
}

@Composable
private fun DraftAlternatives(options: List<Pair<String, String>>, question: String, busy: Boolean, select: (String) -> Unit) {
    if (options.isEmpty()) return
    val colors = rememberCalmEmeraldColors()
    Column(Modifier.padding(start = 68.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(question, style = MaterialTheme.typography.labelMedium, color = colors.secondaryMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (id, label) ->
                OutlinedButton(
                    onClick = { select(id) },
                    enabled = !busy,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, colors.borderSubtle),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(label, color = colors.primaryText) }
            }
        }
    }
}

@Composable
private fun statusBadge(status: DraftStatus): (@Composable () -> Unit)? = when (status) {
    DraftStatus.MISSING -> ({ KipuStatusChip(stringResource(R.string.text_movement_missing), KipuChipTone.DANGER) })
    DraftStatus.REVIEW -> ({ KipuStatusChip(stringResource(R.string.text_movement_check), KipuChipTone.WARNING) })
    DraftStatus.OK -> null
}

/** Amount typed in place, kept in sync when a spoken or written correction changes it. */
@Composable
private fun InlineAmount(draft: MovementDraft, busy: Boolean, expense: Boolean, onAmount: (Long?) -> Unit) {
    val colors = rememberCalmEmeraldColors()
    var text by rememberSaveable { mutableStateOf(draft.amountMinor?.let(::formatMinorUnits).orEmpty()) }
    LaunchedEffect(draft.amountMinor) {
        if (MoneyInputParser.parseMinorUnits(text)?.takeIf { it > 0 } != draft.amountMinor) {
            text = draft.amountMinor?.let(::formatMinorUnits).orEmpty()
        }
    }
    val missing = draft.amountMinor == null
    KipuAmountCard(
        label = stringResource(R.string.text_movement_amount),
        symbol = draft.currency?.symbol() ?: "S/",
        amountText = text,
        onAmountChanged = { value ->
            text = value
            onAmount(MoneyInputParser.parseMinorUnits(value)?.takeIf { it > 0 })
        },
        amountColor = if (expense) colors.expenseText else colors.incomeText,
        inputTag = "text_movement_amount",
        enabled = !busy,
        accent = if (missing) colors.expenseText else null,
        chip = if (missing) ({ KipuStatusChip(stringResource(R.string.text_movement_missing), KipuChipTone.DANGER) }) else null,
        footer = if (missing) ({
            Text(stringResource(R.string.text_movement_missing_amount), style = MaterialTheme.typography.bodySmall, color = colors.expenseText)
        }) else null,
    )
}

@Composable
private fun InlineNote(note: String, busy: Boolean, onNote: (String) -> Unit) {
    val colors = rememberCalmEmeraldColors()
    val label = stringResource(R.string.text_movement_note)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KipuIconTile(Icons.AutoMirrored.Rounded.Notes, colors.pillTrack, colors.secondaryMuted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.secondaryMuted)
            Box {
                if (note.isEmpty()) {
                    Text(stringResource(R.string.text_movement_note_placeholder), style = MaterialTheme.typography.bodyLarge, color = colors.secondaryMuted)
                }
                BasicTextField(
                    value = note,
                    onValueChange = { onNote(it.take(120)) },
                    enabled = !busy,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, color = colors.primaryText),
                    cursorBrush = SolidColor(colors.primaryDeep),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
            }
        }
    }
}

@Composable
private fun CorrectionBar(index: Int, busy: Boolean, viewModel: TextMovementViewModel) {
    var correction by rememberSaveable(index) { mutableStateOf("") }
    var correctionError by rememberSaveable(index) { mutableStateOf(false) }
    var dictating by rememberSaveable { mutableStateOf(false) }
    var focusCorrection by remember { mutableStateOf(false) }
    val correctionFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val colors = rememberCalmEmeraldColors()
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
        enabled = !busy,
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = colors.surfaceCard, focusedContainerColor = colors.surfaceCard,
            unfocusedBorderColor = colors.borderSubtle, focusedBorderColor = colors.primaryDeep,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(correctionFocus).semantics { contentDescription = correctionLabel },
        trailingIcon = {
            Row {
                IconButton(onClick = { focus.clearFocus(); dictating = true }, enabled = !busy) {
                    Icon(Icons.Default.Mic, stringResource(R.string.voice_movement_correction), tint = colors.primaryDeep)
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
            onTranscript = { text, _ ->
                dictating = false
                correctionError = !viewModel.correct(index, text)
                correction = text.takeIf { correctionError }.orEmpty()
            },
            onWrite = { dictating = false; focusCorrection = true },
            onCancel = { dictating = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountPicker(
    draft: MovementDraft,
    context: MovementDraftContext,
    close: () -> Unit,
    apply: (com.kipu.app.feature.movements.domain.DraftAccount) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val options = context.accounts.filter {
        it.accepts(draft.type) &&
            (draft.currency == null || draft.accountId != null || it.currency == draft.currency)
    }
    KipuBottomSheet(
        onDismissRequest = close,
        containerColor = colors.surfaceCard,
        header = {
            Text(
                stringResource(R.string.text_movement_account),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.primaryText,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            if (options.isEmpty()) {
                Text(stringResource(R.string.text_movement_empty_accounts), color = colors.secondaryMuted, modifier = Modifier.padding(20.dp))
            }
            options.forEach { option ->
                val selected = option.id == draft.accountId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(role = Role.RadioButton) { apply(option) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    KipuIconTile(
                        if (option.isCredit) Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance,
                        colors.transferBg, colors.transferBlue,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(option.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                            color = if (selected) colors.primaryDeep else colors.primaryText)
                        Text(option.currency.name, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                    }
                    if (selected) KipuStatusChip(stringResource(R.string.text_movement_selected), KipuChipTone.POSITIVE)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DraftDatePicker(draft: MovementDraft, context: MovementDraftContext, close: () -> Unit, apply: (java.time.LocalDate) -> Unit) {
    val today = context.today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = draft.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
            override fun isSelectableYear(year: Int) = year <= context.today.year
        },
    )
    DatePickerDialog(onDismissRequest = close, confirmButton = {
        TextButton(onClick = {
            state.selectedDateMillis?.let { apply(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
        }, enabled = state.selectedDateMillis != null) { Text(stringResource(R.string.text_movement_done)) }
    }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.text_movement_cancel)) } }) {
        DatePicker(state = state)
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-PE"))
