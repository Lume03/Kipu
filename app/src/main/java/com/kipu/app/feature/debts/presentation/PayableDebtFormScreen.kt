package com.kipu.app.feature.debts.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtOpeningMode
import com.kipu.app.feature.debts.domain.usecase.SetDebtSchedule
import com.kipu.app.feature.movements.presentation.AccountSelectorBottomSheet
import com.kipu.app.feature.movements.presentation.AccountSelectorPurpose
import com.kipu.app.ui.component.KipuFieldGroup
import com.kipu.app.ui.component.KipuFieldRow
import com.kipu.app.ui.component.KipuFieldRowDivider
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuOptionalDateField
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DUE_SUMMARY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
fun PayableDebtFormScreen(
    state: DebtFormUiState,
    onCounterpartyNameChange: (String) -> Unit,
    onPrincipalAmountChange: (String) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onOpeningModeChange: (DebtOpeningMode) -> Unit,
    onAccountSelected: (String) -> Unit,
    onDueDateChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSave: () -> Unit,
    onNavigateBack: () -> Unit,
    onSwitchType: (() -> Unit)? = null,
) = DebtOpeningFormScreen(
    obligationType = DebtObligationType.PAYABLE,
    state = state,
    onCounterpartyNameChange = onCounterpartyNameChange,
    onPrincipalAmountChange = onPrincipalAmountChange,
    onCurrencyChange = onCurrencyChange,
    onOpeningModeChange = onOpeningModeChange,
    onAccountSelected = onAccountSelected,
    onDueDateChange = onDueDateChange,
    onNotesChange = onNotesChange,
    onSave = onSave,
    onNavigateBack = onNavigateBack,
    onSwitchType = onSwitchType,
)

@Composable
fun ReceivableDebtFormScreen(
    state: DebtFormUiState,
    onCounterpartyNameChange: (String) -> Unit,
    onPrincipalAmountChange: (String) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onOpeningModeChange: (DebtOpeningMode) -> Unit,
    onAccountSelected: (String) -> Unit,
    onDueDateChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSave: () -> Unit,
    onNavigateBack: () -> Unit,
    onSwitchType: (() -> Unit)? = null,
) = DebtOpeningFormScreen(
    obligationType = DebtObligationType.RECEIVABLE,
    state = state,
    onCounterpartyNameChange = onCounterpartyNameChange,
    onPrincipalAmountChange = onPrincipalAmountChange,
    onCurrencyChange = onCurrencyChange,
    onOpeningModeChange = onOpeningModeChange,
    onAccountSelected = onAccountSelected,
    onDueDateChange = onDueDateChange,
    onNotesChange = onNotesChange,
    onSave = onSave,
    onNavigateBack = onNavigateBack,
    onSwitchType = onSwitchType,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtOpeningFormScreen(
    obligationType: DebtObligationType,
    state: DebtFormUiState,
    onCounterpartyNameChange: (String) -> Unit,
    onPrincipalAmountChange: (String) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onOpeningModeChange: (DebtOpeningMode) -> Unit,
    onAccountSelected: (String) -> Unit,
    onDueDateChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSave: () -> Unit,
    onNavigateBack: () -> Unit,
    onObligationTypeChange: ((DebtObligationType) -> Unit)? = null,
    onSwitchType: (() -> Unit)? = null,
    onCreateAccount: (() -> Unit)? = null,
    onFixedLoanChange: ((FixedLoanDraft?) -> Unit)? = null,
    onLoanReminderChange: (Boolean) -> Unit = {},
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val colors = rememberCalmEmeraldColors()

    var fallbackType by remember(obligationType) { mutableStateOf(obligationType) }
    val activeType = if (onObligationTypeChange != null) obligationType else fallbackType
    val payable = activeType == DebtObligationType.PAYABLE

    val handleTypeSelect: (DebtObligationType) -> Unit = { target ->
        if (target != activeType) {
            when {
                onObligationTypeChange != null -> onObligationTypeChange(target)
                onSwitchType != null -> onSwitchType()
                else -> fallbackType = target
            }
        }
    }

    val personLabel = if (payable) "A quién le debes" else "Quién te debe"
    val personSubtitle = if (payable) {
        "Persona, banco o entidad acreedora"
    } else {
        "Persona o contacto a quien prestaste"
    }
    val movementTitle = if (payable) "Me prestaron" else "Presté dinero ahora"
    val movementDescription = if (payable) {
        "El saldo de la cuenta aumenta por el principal recibido."
    } else {
        "El saldo de la cuenta disminuye por el dinero entregado."
    }
    val historicalTitle = "Ya estaba registrado previamente"
    val historicalDescription = "El saldo ya lo refleja en tus cuentas; no se registrará un segundo movimiento."

    val fixedLoan = state.fixedLoan.takeIf { payable }
    val amountMinor = if (fixedLoan == null) DebtAmountParser.toMinorUnits(state.principalAmount)
        else state.fixedLoanPlan()?.remainingPrincipalMinor
    val name = state.counterpartyName.trim()

    var showOpeningModeOptions by rememberSaveable { mutableStateOf(false) }
    var showDueAndNotes by rememberSaveable {
        mutableStateOf(state.dueDateInput.isNotBlank() || state.notes.isNotBlank())
    }
    var showAccountSheet by rememberSaveable { mutableStateOf(false) }

    val selectedAccount = remember(state.availableAccounts, state.selectedAccountId) {
        state.availableAccounts.firstOrNull { it.id == state.selectedAccountId }
    }
    val accountsInCurrency = remember(state.availableAccounts, state.currencyCode) {
        state.availableAccounts.filter { it.currencyCode == state.currencyCode }
    }
    val selectorEntries = remember(accountsInCurrency) {
        accountsInCurrency.mapNotNull { option ->
            option.toSelectorAccount()?.let { account -> option to account }
        }
    }
    val selectorAccounts = remember(selectorEntries) { selectorEntries.map { it.second } }
    val selectorIdToOptionId = remember(selectorEntries) {
        selectorEntries.associate { (option, account) -> account.id.value to option.id }
    }
    val selectorBalances = remember(accountsInCurrency) { accountsInCurrency.toSelectorBalances() }

    val accountLabel = if (payable) {
        "Cuenta que recibió el dinero"
    } else {
        "Cuenta desde donde salió el dinero"
    }

    val accountError = when {
        accountsInCurrency.isEmpty() -> "No hay cuentas activas disponibles en ${state.currencyCode}."
        selectedAccount != null && selectedAccount.currencyCode != state.currencyCode ->
            "Moneda distinta (${selectedAccount.currencyCode})"
        else -> null
    }
    val accountDisplayValue = when {
        selectedAccount != null -> selectedAccount.name
        accountsInCurrency.isEmpty() -> "Sin cuentas en ${state.currencyCode}"
        else -> "Seleccionar cuenta"
    }
    val accountValueMuted = selectedAccount == null

    if (showAccountSheet) {
        AccountSelectorBottomSheet(
            onDismissRequest = { showAccountSheet = false },
            accounts = selectorAccounts,
            selectedAccountId = selectedAccount
                ?.takeIf { it.currencyCode == state.currencyCode }
                ?.let { selectorUuidFor(it.id) },
            allowCreditCards = false,
            accountBalances = selectorBalances,
            balancesLoaded = true,
            purpose = if (payable) {
                AccountSelectorPurpose.INCOME_DESTINATION
            } else {
                AccountSelectorPurpose.TRANSFER_SOURCE
            },
            title = accountLabel,
            subtitle = if (payable) {
                "Elige dónde ingresó el dinero recibido"
            } else {
                "Elige desde dónde entregaste el dinero"
            },
            showNewAccountAction = onCreateAccount != null,
            onNewAccountClick = {
                showAccountSheet = false
                onCreateAccount?.invoke()
            },
            onAccountIdSelected = { pickedSelectorId ->
                val resolvedId = selectorIdToOptionId[pickedSelectorId] ?: pickedSelectorId
                onAccountSelected(resolvedId)
            },
        )
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceCard)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Volver",
                            tint = colors.primaryText,
                        )
                    }
                    Text(
                        text = "Nueva deuda o préstamo",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                HorizontalDivider(color = colors.borderSubtle)
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceCard)
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                HorizontalDivider(color = colors.borderSubtle)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (amountMinor != null && name.isNotEmpty()) {
                        Text(
                            text = "${if (payable) "Debes" else "Te deben"} ${debtMoney(state.currencyCode, amountMinor)} · $name",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.secondaryMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onSave,
                        enabled = state.isValidForSave(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("save-debt"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryDeep,
                            contentColor = colors.onPrimaryDeep,
                        ),
                    ) {
                        Text(
                            text = if (state.isSaving) "Guardando…" else "Guardar",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Segmented control instantáneo: "Yo debo" (rojo gasto) / "Me deben" (verde ingreso)
            DebtObligationSegmentedControl(
                selected = activeType,
                enabled = !state.isSaving,
                onSelect = handleTypeSelect,
            )

            if (payable && onFixedLoanChange != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
                    FilterChip(
                        selected = fixedLoan == null,
                        onClick = { onFixedLoanChange(null) },
                        label = { Text("Monto simple") },
                        enabled = !state.isSaving,
                    )
                    FilterChip(
                        selected = fixedLoan != null,
                        onClick = { if (fixedLoan == null) onFixedLoanChange(FixedLoanDraft()) },
                        label = { Text("Préstamo en cuotas") },
                        enabled = !state.isSaving,
                        modifier = Modifier.testTag("debt-fixed-loan"),
                    )
                }
            }

            // 2. Tarjeta de monto grande unificada (con PEN / USD integrado)
            DebtAmountCard(
                label = if (fixedLoan != null) "Monto prestado" else "Monto total",
                amount = state.principalAmount,
                onAmountChange = onPrincipalAmountChange,
                currencyCode = state.currencyCode,
                amountColor = if (payable) colors.expenseText else colors.incomeText,
                onCurrencyChange = onCurrencyChange,
                supportingText = if (fixedLoan != null) "Ingresa el principal original del préstamo."
                    else "Solo el principal; los intereses se registran al amortizar o cancelar.",
                enabled = !state.isSaving,
                tag = "debt-principal",
            )

            if (fixedLoan != null && onFixedLoanChange != null) {
                FixedLoanFields(state, fixedLoan, onFixedLoanChange, onDueDateChange, onLoanReminderChange)
            }

            // 3. Campo claro de Acreedor / Deudor
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        KipuIconTile(
                            icon = Icons.Rounded.Person,
                            background = if (payable) colors.expenseBg else colors.incomeBg,
                            tint = if (payable) colors.expenseText else colors.incomeText,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = personLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.primaryText,
                            )
                            Text(
                                text = personSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryMuted,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = state.counterpartyName,
                        onValueChange = onCounterpartyNameChange,
                        placeholder = {
                            Text(
                                text = if (payable) "Ej.: Préstamo BCP, mamá, Carlos" else "Ej.: Carlos R., prima Ana",
                                color = colors.secondaryMuted,
                            )
                        },
                        singleLine = true,
                        enabled = !state.isSaving,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.primaryDeep,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedContainerColor = colors.surfaceCard,
                            unfocusedContainerColor = colors.surfaceCard,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = personLabel }
                            .testTag("debt-counterparty"),
                    )
                }
            }

            // 4. Grupo compacto: Origen del dinero (plegable) + Cuenta con logo
            KipuFieldGroup {
                val currentModeTitle = if (state.openingMode == DebtOpeningMode.NEW_CASH_FLOW) {
                    movementTitle
                } else {
                    historicalTitle
                }
                val currentModeHint = if (state.openingMode == DebtOpeningMode.NEW_CASH_FLOW) {
                    movementDescription
                } else {
                    historicalDescription
                }

                CollapsibleFormSectionRow(
                    icon = Icons.Rounded.SwapHoriz,
                    iconBg = colors.transferBg,
                    iconTint = colors.transferBlue,
                    label = "Origen del dinero",
                    value = if (showOpeningModeOptions) "Elige cómo afecta tus saldos" else currentModeTitle,
                    hint = if (showOpeningModeOptions) null else currentModeHint,
                    expanded = showOpeningModeOptions,
                    enabled = !state.isSaving,
                    tag = "debt-opening-mode-row",
                    onClick = { showOpeningModeOptions = !showOpeningModeOptions },
                )

                AnimatedVisibility(
                    visible = showOpeningModeOptions,
                    enter = reducedMotionEnterTransition(reducedMotion),
                    exit = reducedMotionExitTransition(reducedMotion),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OpeningModeOptionRow(
                                selected = state.openingMode == DebtOpeningMode.NEW_CASH_FLOW,
                                title = movementTitle,
                                description = movementDescription,
                                tag = "opening-new",
                                onClick = {
                                    onOpeningModeChange(DebtOpeningMode.NEW_CASH_FLOW)
                                    showOpeningModeOptions = false
                                },
                            )
                            OpeningModeOptionRow(
                                selected = state.openingMode == DebtOpeningMode.HISTORICAL,
                                title = historicalTitle,
                                description = historicalDescription,
                                tag = "opening-historical",
                                onClick = {
                                    onOpeningModeChange(DebtOpeningMode.HISTORICAL)
                                    showOpeningModeOptions = false
                                },
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = state.openingMode == DebtOpeningMode.NEW_CASH_FLOW,
                    enter = reducedMotionEnterTransition(reducedMotion),
                    exit = reducedMotionExitTransition(reducedMotion),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        KipuFieldRowDivider()
                        val validSelectedAccount = selectedAccount?.takeIf { it.currencyCode == state.currencyCode }
                        val canOpenSelector = !state.isSaving && (accountsInCurrency.isNotEmpty() || onCreateAccount != null)
                        KipuFieldRow(
                            icon = Icons.Rounded.SwapHoriz,
                            iconBg = colors.incomeBg,
                            iconTint = colors.primaryDeep,
                            label = accountLabel,
                            value = accountDisplayValue,
                            valueMuted = accountValueMuted,
                            onClick = if (canOpenSelector) ({ showAccountSheet = true }) else null,
                            enabled = canOpenSelector,
                            tag = "debt-account-selector",
                            leading = {
                                DebtAccountLeadingBadge(
                                    option = validSelectedAccount ?: selectedAccount,
                                    fallbackBg = colors.incomeBg,
                                    fallbackTint = colors.primaryDeep,
                                )
                            },
                            badge = validSelectedAccount?.balanceMinor?.let { minor ->
                                {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.pillTrack,
                                    ) {
                                        Text(
                                            text = debtMoney(validSelectedAccount.currencyCode, minor),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = colors.primaryText,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            },
                            hint = validSelectedAccount?.sharedWith?.let { "Comparte saldo con $it" },
                            error = accountError,
                        )
                    }
                }
            }

            // 5. Sección compacta plegable: Vencimiento y notas
            KipuFieldGroup {
                val dueSummary = remember(state.dueDate, state.dueDateInput, state.notes, fixedLoan) {
                    if (fixedLoan != null) state.notes.trim().lineSequence().first().ifBlank { "Opcional" }
                    else buildOptionalSectionSummary(state.dueDate, state.dueDateInput, state.notes)
                }
                val optionalIsEmpty = (fixedLoan != null || state.dueDateInput.isBlank()) && state.notes.isBlank()

                CollapsibleFormSectionRow(
                    icon = Icons.AutoMirrored.Rounded.EventNote,
                    iconBg = colors.warningBg,
                    iconTint = colors.warningText,
                    label = if (fixedLoan != null) "Notas" else "Vencimiento y notas",
                    value = dueSummary,
                    valueMuted = optionalIsEmpty,
                    expanded = showDueAndNotes,
                    enabled = !state.isSaving,
                    tag = "debt-optional-section-row",
                    onClick = { showDueAndNotes = !showDueAndNotes },
                )

                AnimatedVisibility(
                    visible = showDueAndNotes,
                    enter = reducedMotionEnterTransition(reducedMotion),
                    exit = reducedMotionExitTransition(reducedMotion),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (fixedLoan == null) KipuOptionalDateField(
                                value = state.dueDateInput,
                                onValueChange = onDueDateChange,
                                label = stringResource(R.string.optional_date_due_label),
                                calendarContentDescription = stringResource(R.string.optional_date_due_calendar),
                                tag = "debt-due-date",
                                calendarOnly = true,
                                enabled = !state.isSaving,
                                isError = state.dueDateInput.length >= 10 && state.dueDate == null,
                            )
                            OutlinedTextField(
                                value = state.notes,
                                onValueChange = onNotesChange,
                                label = { Text("Notas (opcional)") },
                                placeholder = {
                                    Text(
                                        text = "Acuerdos, motivo o referencia",
                                        color = colors.secondaryMuted,
                                    )
                                },
                                enabled = !state.isSaving,
                                shape = RoundedCornerShape(14.dp),
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.primaryDeep,
                                    unfocusedBorderColor = colors.borderSubtle,
                                    focusedContainerColor = colors.surfaceCard,
                                    unfocusedContainerColor = colors.surfaceCard,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("debt-notes"),
                            )
                        }
                    }
                }
            }

            state.errorMessage?.let { message ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.expenseBg,
                    border = BorderStroke(1.dp, colors.expenseBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = colors.expenseText,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = message,
                            color = colors.expenseText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun FixedLoanFields(
    state: DebtFormUiState,
    loan: FixedLoanDraft,
    onChange: (FixedLoanDraft) -> Unit,
    onDueDateChange: (String) -> Unit,
    onReminderChange: (Boolean) -> Unit,
) {
    val enabled = !state.isSaving
    val count = loan.installmentCount.toIntOrNull()
    val paid = loan.previouslyPaid.toIntOrNull()
    val maxInstallments = SetDebtSchedule.MAX_INSTALLMENTS
    val countError = loan.installmentCount.isNotEmpty() && (count == null || count !in 1..maxInstallments)
    val paidError = count != null && count > 0 && (paid == null || paid !in 0 until count ||
        (paid > 0 && state.openingMode != DebtOpeningMode.HISTORICAL))
    val original = DebtAmountParser.toMinorUnits(state.principalAmount)
    val payment = DebtAmountParser.toMinorUnits(loan.fixedPayment)
    val paymentError = loan.fixedPayment.isNotBlank() && (
        payment == null || (original != null && count != null && count in 1..maxInstallments && payment * count < original)
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DebtAmountCard(
            label = "Cuota fija",
            amount = loan.fixedPayment,
            onAmountChange = { onChange(loan.copy(fixedPayment = it)) },
            currencyCode = state.currencyCode,
            supportingText = "Incluye capital e interés.",
            enabled = enabled,
            tag = "debt-fixed-payment",
        )
        if (paymentError) {
            Text(
                "Ingresa una cuota válida. El total de las cuotas debe cubrir el monto prestado.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        loan.annualInterestPercent?.let { interest ->
            Text(stringResource(R.string.debt_fixed_loan_indicated_tea, interest.toString()), style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = loan.installmentCount,
                onValueChange = { onChange(loan.copy(installmentCount = it)) },
                label = { Text("Total de cuotas") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                enabled = enabled,
                isError = countError,
                supportingText = if (countError) { { Text("De 1 a $maxInstallments") } } else null,
                modifier = Modifier.weight(1f).testTag("debt-fixed-count"),
            )
            OutlinedTextField(
                value = loan.previouslyPaid,
                onValueChange = { onChange(loan.copy(previouslyPaid = it)) },
                label = { Text("Cuotas ya pagadas") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                enabled = enabled,
                isError = paidError,
                modifier = Modifier.weight(1f).testTag("debt-fixed-previously-paid"),
            )
        }
        if (paidError) {
            Text(
                "Debe quedar al menos una cuota pendiente. Si ya pagaste cuotas, elige el origen «Ya estaba registrado previamente».",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        } else if (!countError && !paymentError && original != null && payment != null &&
            count != null && paid != null && state.dueDate != null && state.fixedLoanPlan() == null
        ) {
            Text(
                "Revisa los importes. Cada cuota debe amortizar al menos un céntimo de capital.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        KipuOptionalDateField(
            value = state.dueDateInput,
            onValueChange = onDueDateChange,
            label = "Fecha del próximo cobro",
            calendarContentDescription = "Elegir fecha del próximo cobro",
            tag = "debt-fixed-next-due",
            calendarOnly = true,
            enabled = enabled,
        )
        Text("Frecuencia", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.selectableGroup()) {
            LoanFrequency.entries.forEach { frequency ->
                val label = when (frequency) {
                    LoanFrequency.MONTHLY -> "Mensual"
                    LoanFrequency.EVERY_TWO_WEEKS -> "Cada 2 semanas"
                    LoanFrequency.WEEKLY -> "Semanal"
                }
                FilterChip(
                    selected = loan.frequency == frequency,
                    onClick = { onChange(loan.copy(frequency = frequency)) },
                    label = { Text(label) },
                    enabled = enabled,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Avisarme un día antes de cada cuota", Modifier.weight(1f))
            Switch(
                checked = state.reminderLeadDays != null,
                onCheckedChange = onReminderChange,
                enabled = enabled,
                modifier = Modifier.semantics { contentDescription = "Avisarme un día antes de cada cuota" },
            )
        }
    }
}

/**
 * Instant segmented selector for "Yo debo" (semantic expense/debt red) vs "Me deben" (semantic income green).
 * Intentionally avoids color/slide transitions so switching feels immediate in-place.
 */
@Composable
private fun DebtObligationSegmentedControl(
    selected: DebtObligationType,
    enabled: Boolean,
    onSelect: (DebtObligationType) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.pillTrack,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DebtSegmentButton(
                title = "Yo debo",
                icon = Icons.AutoMirrored.Filled.CallMade,
                selected = selected == DebtObligationType.PAYABLE,
                enabled = enabled,
                selectedContainer = colors.expenseBg,
                selectedBorder = colors.expenseBorder,
                selectedContent = colors.expenseText,
                unselectedContent = colors.secondaryMuted,
                tag = "debt-type-payable",
                onClick = { onSelect(DebtObligationType.PAYABLE) },
                modifier = Modifier.weight(1f),
            )
            DebtSegmentButton(
                title = "Me deben",
                icon = Icons.AutoMirrored.Filled.CallReceived,
                selected = selected == DebtObligationType.RECEIVABLE,
                enabled = enabled,
                selectedContainer = colors.incomeBg,
                selectedBorder = colors.incomeBorder,
                selectedContent = colors.incomeText,
                unselectedContent = colors.secondaryMuted,
                tag = "debt-type-receivable",
                onClick = { onSelect(DebtObligationType.RECEIVABLE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DebtSegmentButton(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    selectedContainer: Color,
    selectedBorder: Color,
    selectedContent: Color,
    unselectedContent: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor = if (selected) selectedContent else unselectedContent
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) selectedContainer else Color.Transparent,
        border = if (selected) BorderStroke(1.5.dp, selectedBorder) else null,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CollapsibleFormSectionRow(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    label: String,
    value: String,
    expanded: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
    valueMuted: Boolean = false,
    hint: String? = null,
) {
    val colors = rememberCalmEmeraldColors()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics {
                    stateDescription = if (expanded) "Expandido" else "Contraído"
                }
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag(tag),
        ) {
            KipuIconTile(icon = icon, background = iconBg, tint = iconTint)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.secondaryMuted,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (valueMuted) colors.secondaryMuted else colors.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.secondaryMuted,
            )
        }
        if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryMuted,
                modifier = Modifier.padding(start = 68.dp, end = 16.dp, bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun OpeningModeOptionRow(
    selected: Boolean,
    title: String,
    description: String,
    tag: String,
    onClick: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.incomeBg else colors.background,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.primaryDeep else colors.borderSubtle,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = colors.primaryDeep),
            )
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primaryText,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
            }
        }
    }
}

private fun buildOptionalSectionSummary(
    dueDate: LocalDate?,
    dueDateInput: String,
    notes: String,
): String {
    val formattedDue = when {
        dueDate != null -> "Vence ${dueDate.format(DUE_SUMMARY_FORMATTER)}"
        dueDateInput.isNotBlank() -> "Vence $dueDateInput"
        else -> null
    }
    val cleanNote = notes.trim().lineSequence().firstOrNull()?.takeIf(String::isNotBlank)
    return when {
        formattedDue != null && cleanNote != null -> "$formattedDue · $cleanNote"
        formattedDue != null -> formattedDue
        cleanNote != null -> cleanNote
        else -> "Opcional · Sin fecha ni notas"
    }
}
