package com.kipu.app.feature.debts.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.presentation.resolveCategoryIcon
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.movements.presentation.AccountSelectorBottomSheet
import com.kipu.app.feature.movements.presentation.AccountSelectorPurpose
import com.kipu.app.feature.movements.presentation.PastelCategoryPickerBottomSheet
import com.kipu.app.ui.component.KipuChipTone
import com.kipu.app.ui.component.KipuDatePickerDialog
import com.kipu.app.ui.component.KipuFieldGroup
import com.kipu.app.ui.component.KipuFieldRow
import com.kipu.app.ui.component.KipuFieldRowDivider
import com.kipu.app.ui.component.KipuFilterChip
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuStatusChip
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.currencySymbol
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.utcMidnightMillisToLocalDate
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale


private val PAYMENT_DATE_FORMATTER: DateTimeFormatter =
    com.kipu.app.ui.component.kipuDateFormatter("d MMM yyyy")

/** Full-screen "Registrar pago" / "Registrar cobro", visually aligned with the debt opening form. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DebtSettlementScreen(
    debt: DebtSummary,
    state: DebtSettlementUiState,
    onPrincipalAmountChange: (String) -> Unit,
    onInterestAmountChange: (String) -> Unit,
    onAccountSelected: (String) -> Unit,
    onInterestCategorySelected: (String) -> Unit,
    onSave: () -> Unit,
    onNavigateBack: () -> Unit,
    onOccurredDateChange: (LocalDate) -> Unit = {},
    onCreateAccount: (() -> Unit)? = null,
    onUseNextInstallment: (() -> Unit)? = null,
    onUseFullPrincipal: (() -> Unit)? = null,
) {
    val colors = rememberCalmEmeraldColors()
    val reducedMotion = rememberReducedMotionEnabled()
    val balanceMasked = LocalBalanceMasked.current
    val principalMinor = DebtAmountParser.toMinorUnits(state.principalAmount)
    val interestMinor = DebtAmountParser.toNonNegativeMinorUnits(state.interestAmount)
    val principalLimit = state.principalLimit(debt)
    val principalTooHigh = principalMinor != null && principalMinor > principalLimit
    val inlinePrincipalError = state.principalError ?: validateSettlementPrincipal(
        input = state.principalAmount,
        limitMinor = principalLimit,
        hasInstallment = state.selectedInstallmentId != null,
        requireNonEmpty = false,
    )
    val inlineInterestError = state.interestError ?: validateSettlementInterest(state.interestAmount)
    val hasPlannedInterest = state.selectedInstallmentId != null &&
        state.nextInstallment?.takeIf { it.installmentId == state.selectedInstallmentId }
            ?.suggestedInterestMinor?.let { it > 0L } == true
    val interestLabel = if (hasPlannedInterest) "Interés de la cuota" else "Interés adicional (opcional)"
    val payable = debt.obligationType == DebtObligationType.PAYABLE
    val needsInterestCategory = payable && (interestMinor ?: 0L) > 0L
    val selectedAccount = state.availableAccounts.firstOrNull { it.id == state.selectedAccountId }
    val accountValid = selectedAccount != null && selectedAccount.currencyCode == debt.currencyCode
    val categoryValid = !needsInterestCategory || state.availableInterestCategories.any {
        it.id == state.selectedInterestCategoryId && it.categoryType in setOf("GENERAL", "EXPENSE")
    }
    val canSave = principalMinor != null && !principalTooHigh && interestMinor != null && accountValid &&
        categoryValid && !state.isSaving && state.conflictMessage == null
    val cashTotal = if (principalMinor != null && interestMinor != null) principalMinor + interestMinor else null
    val insufficientBalanceWarning = settlementInsufficientBalanceWarning(
        payable = payable,
        currencyCode = debt.currencyCode,
        accountBalanceMinor = selectedAccount?.takeIf { accountValid }?.balanceMinor,
        paymentTotalMinor = cashTotal,
        isMasked = balanceMasked,
    )
    val remainingText = debtMoney(debt.currencyCode, debt.remainingPrincipalMinor)
    val fullAmount = formatMinorUnits(debt.remainingPrincipalMinor).replace(",", "")
    val action = if (payable) "pago" else "cobro"
    val typeText = if (payable) colors.expenseText else colors.incomeText

    var showAccountSheet by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    val accountsInCurrency = remember(state.availableAccounts, debt.currencyCode) {
        state.availableAccounts.filter { it.currencyCode == debt.currencyCode }
    }
    val selectorEntries = remember(accountsInCurrency) {
        accountsInCurrency.mapNotNull { option -> option.toSelectorAccount()?.let { option to it } }
    }
    val selectorAccounts = remember(selectorEntries) { selectorEntries.map { it.second } }
    val selectorIdToOptionId = remember(selectorEntries) {
        selectorEntries.associate { (option, account) -> account.id.value to option.id }
    }
    val selectorBalances = remember(accountsInCurrency) { accountsInCurrency.toSelectorBalances() }
    val accountLabel = if (payable) "Pagar desde" else "Cobrar en"

    if (showAccountSheet) {
        AccountSelectorBottomSheet(
            onDismissRequest = { showAccountSheet = false },
            accounts = selectorAccounts,
            selectedAccountId = selectedAccount?.takeIf { accountValid }?.let { selectorUuidFor(it.id) },
            allowCreditCards = false,
            accountBalances = selectorBalances,
            balancesLoaded = true,
            purpose = if (payable) AccountSelectorPurpose.TRANSFER_SOURCE else AccountSelectorPurpose.INCOME_DESTINATION,
            title = accountLabel,
            subtitle = if (payable) "Elige de dónde sale el pago" else "Elige dónde entra el cobro",
            showNewAccountAction = onCreateAccount != null,
            onNewAccountClick = {
                showAccountSheet = false
                onCreateAccount?.invoke()
            },
            onAccountIdSelected = { pickedSelectorId ->
                onAccountSelected(selectorIdToOptionId[pickedSelectorId] ?: pickedSelectorId)
            },
        )
    }

    val occurredOn = state.occurredOn()
    val today = LocalDate.now(LIMA_BUSINESS_ZONE)
    if (showDatePicker) {
        KipuDatePickerDialog(
            initialDate = occurredOn,
            onConfirm = { date ->
                onOccurredDateChange(date)
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
            confirmLabel = "Listo",
            confirmColor = colors.primaryDeep,
            dismissColor = colors.secondaryMuted,
            selectableDates = remember(debt.openedOn, today) {
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                        val date = utcMidnightMillisToLocalDate(utcTimeMillis)
                        return !date.isBefore(debt.openedOn) && !date.isAfter(today)
                    }

                    override fun isSelectableYear(year: Int): Boolean =
                        year in debt.openedOn.year..today.year
                }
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
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp).testTag("settlement-back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = colors.primaryText)
                    }
                    Text(
                        text = if (payable) "Registrar pago" else "Registrar cobro",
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    cashTotal?.let { total ->
                        Row(
                            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (payable) "Saldrá de tu cuenta:" else "Entrará a tu cuenta:",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.secondaryMuted,
                            )
                            Text(
                                debtMoney(debt.currencyCode, total),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.primaryText,
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = insufficientBalanceWarning != null,
                        enter = reducedMotionEnterTransition(reducedMotion),
                        exit = reducedMotionExitTransition(reducedMotion),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.warningBg,
                            border = BorderStroke(1.dp, colors.warningBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settlement-insufficient-balance-warning"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = colors.warningText,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = insufficientBalanceWarning.orEmpty(),
                                    color = colors.warningText,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    Button(
                        onClick = onSave,
                        enabled = canSave,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("settlement-save"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryDeep,
                            contentColor = colors.onPrimaryDeep,
                        ),
                    ) {
                        Text(
                            when {
                                state.isSaving -> "Guardando…"
                                cashTotal != null && canSave -> "Registrar $action de ${debtMoney(debt.currencyCode, cashTotal)}"
                                else -> "Registrar $action"
                            },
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
            // 1. Cabecera: deuda, saldo pendiente y tipo.
            val isLargeFont = LocalDensity.current.fontScale >= 1.25f
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
                modifier = Modifier.fillMaxWidth().testTag("settlement-header"),
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = if (isLargeFont) Alignment.Top else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    KipuIconTile(
                        icon = Icons.Rounded.Person,
                        background = if (payable) colors.expenseBg else colors.incomeBg,
                        tint = typeText,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            debt.counterpartyName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isLargeFont) {
                            KipuStatusChip(
                                text = if (payable) "Yo debo" else "Me deben",
                                tone = if (payable) KipuChipTone.DANGER else KipuChipTone.POSITIVE,
                                contentColor = typeText,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                "Saldo pendiente",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.secondaryMuted,
                            )
                            Text(
                                remainingText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.primaryText,
                                softWrap = false,
                            )
                        }
                    }
                    if (!isLargeFont) {
                        KipuStatusChip(
                            text = if (payable) "Yo debo" else "Me deben",
                            tone = if (payable) KipuChipTone.DANGER else KipuChipTone.POSITIVE,
                            contentColor = typeText,
                        )
                    }
                }
            }

            state.conflictMessage?.let { message -> SettlementErrorBanner(message) }

            // 2. Principal: tarjeta de monto grande con atajos.
            DebtAmountCard(
                label = "Principal a amortizar",
                amount = state.principalAmount,
                onAmountChange = onPrincipalAmountChange,
                currencyCode = debt.currencyCode,
                amountColor = typeText,
                accent = if (inlinePrincipalError != null) colors.expenseText else null,
                supportingText = "Máximo ${debtMoney(debt.currencyCode, principalLimit)}",
                enabled = !state.isSaving,
                tag = "settlement-principal",
            ) {
                val chipColors = FilterChipDefaults.filterChipColors(
                    containerColor = colors.surfaceCard,
                    labelColor = colors.primaryText,
                    selectedContainerColor = colors.primaryDeep,
                    selectedLabelColor = colors.onPrimaryDeep,
                )
                val chipBorder = BorderStroke(1.dp, colors.borderSubtle)
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KipuFilterChip(
                        selected = state.principalAmount == fullAmount && state.selectedInstallmentId == null,
                        onClick = onUseFullPrincipal ?: { onPrincipalAmountChange(fullAmount) },
                        enabled = !state.isSaving,
                        label = { Text("Todo $remainingText", fontWeight = FontWeight.SemiBold) },
                        colors = chipColors,
                        border = chipBorder,
                        modifier = Modifier.testTag("settlement-chip-full"),
                    )
                    state.nextInstallment
                        ?.takeIf { it.installmentId != null || it.remainingMinor in 1 until debt.remainingPrincipalMinor }
                        ?.let { installment ->
                            val installmentAmount = formatMinorUnits(installment.remainingMinor).replace(",", "")
                            KipuFilterChip(
                                selected = if (installment.installmentId != null) state.selectedInstallmentId == installment.installmentId
                                    else state.principalAmount == installmentAmount,
                                onClick = onUseNextInstallment ?: { onPrincipalAmountChange(installmentAmount) },
                                enabled = !state.isSaving,
                                label = {
                                    Text(
                                        "Cuota ${installment.installmentNumber} · ${debtMoney(debt.currencyCode, installment.totalMinor)}",
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                colors = chipColors,
                                border = chipBorder,
                                modifier = Modifier.testTag("settlement-chip-installment"),
                            )
                        }
                }
                AnimatedVisibility(
                    visible = inlinePrincipalError != null,
                    enter = reducedMotionEnterTransition(reducedMotion),
                    exit = reducedMotionExitTransition(reducedMotion),
                ) {
                    Text(
                        inlinePrincipalError.orEmpty(),
                        color = colors.expenseText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp).testTag("settlement-principal-error"),
                    )
                }
            }

            // 3. Interés: de la cuota o adicional opcional.
            KipuFieldGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KipuIconTile(icon = Icons.Rounded.Percent, background = colors.warningBg, tint = colors.warningText)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            interestLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primaryText,
                        )
                        Text(
                            if (payable) "Se registra aparte como gasto." else "Se registra aparte como ingreso.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = state.interestAmount,
                        onValueChange = onInterestAmountChange,
                        placeholder = { Text("0.00", color = colors.secondaryMuted) },
                        prefix = { Text("${currencySymbol(debt.currencyCode)} ", color = colors.secondaryMuted) },
                        singleLine = true,
                        enabled = !state.isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                            textAlign = TextAlign.End,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        isError = inlineInterestError != null,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.primaryDeep,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedContainerColor = colors.surfaceCard,
                            unfocusedContainerColor = colors.surfaceCard,
                        ),
                        modifier = Modifier
                            .width(124.dp)
                            .semantics { contentDescription = interestLabel }
                            .testTag("settlement-interest"),
                    )
                }
                AnimatedVisibility(
                    visible = inlineInterestError != null,
                    enter = reducedMotionEnterTransition(reducedMotion),
                    exit = reducedMotionExitTransition(reducedMotion),
                ) {
                    Text(
                        inlineInterestError.orEmpty(),
                        color = colors.expenseText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .padding(start = 68.dp, end = 16.dp, bottom = 10.dp)
                            .testTag("settlement-interest-error"),
                    )
                }
                AnimatedVisibility(
                    visible = needsInterestCategory,
                    enter = reducedMotionEnterTransition(reducedMotion),
                    exit = reducedMotionExitTransition(reducedMotion),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        KipuFieldRowDivider()
                        InterestCategoryPicker(
                            state = state,
                            onInterestCategorySelected = onInterestCategorySelected,
                        )
                    }
                }
            }

            // 4. Cuenta y fecha.
            KipuFieldGroup {
                val canOpenSelector = !state.isSaving && (accountsInCurrency.isNotEmpty() || onCreateAccount != null)
                KipuFieldRow(
                    icon = Icons.Rounded.SwapHoriz,
                    iconBg = colors.incomeBg,
                    iconTint = colors.primaryDeep,
                    label = accountLabel,
                    value = when {
                        selectedAccount != null -> selectedAccount.name
                        accountsInCurrency.isEmpty() -> "Sin cuentas en ${debt.currencyCode}"
                        else -> "Seleccionar cuenta"
                    },
                    valueMuted = selectedAccount == null,
                    onClick = if (canOpenSelector) ({ showAccountSheet = true }) else null,
                    enabled = canOpenSelector,
                    tag = "settlement-account-selector",
                    leading = {
                        DebtAccountLeadingBadge(
                            option = selectedAccount,
                            fallbackBg = colors.incomeBg,
                            fallbackTint = colors.primaryDeep,
                        )
                    },
                    badge = selectedAccount?.takeIf { accountValid }?.balanceMinor?.let { minor ->
                        {
                            Surface(shape = RoundedCornerShape(10.dp), color = colors.pillTrack) {
                                Text(
                                    text = debtMoney(selectedAccount.currencyCode, minor),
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
                    hint = selectedAccount?.sharedWith?.let { "Comparte saldo con $it" },
                    error = when {
                        accountsInCurrency.isEmpty() -> "No hay cuentas activas en ${debt.currencyCode}."
                        selectedAccount != null && !accountValid -> "Moneda distinta (${selectedAccount.currencyCode})"
                        else -> null
                    },
                )
                KipuFieldRowDivider()
                KipuFieldRow(
                    icon = Icons.Rounded.CalendarToday,
                    iconBg = colors.transferBg,
                    iconTint = colors.transferBlue,
                    label = if (payable) "Fecha del pago" else "Fecha del cobro",
                    value = when (occurredOn) {
                        today -> "Hoy"
                        today.minusDays(1) -> "Ayer · ${occurredOn.format(PAYMENT_DATE_FORMATTER)}"
                        else -> occurredOn.format(PAYMENT_DATE_FORMATTER)
                    },
                    onClick = if (!state.isSaving) ({ showDatePicker = true }) else null,
                    enabled = !state.isSaving,
                    tag = "settlement-date",
                )
            }

            state.errorMessage?.let { message ->
                if (message != inlinePrincipalError && message != inlineInterestError) {
                    SettlementErrorBanner(message)
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun InterestCategoryPicker(
    state: DebtSettlementUiState,
    onInterestCategorySelected: (String) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    var showCategorySheet by rememberSaveable { mutableStateOf(false) }
    val eligible = remember(state.availableInterestCategories) {
        state.availableInterestCategories.filter { it.categoryType in setOf("GENERAL", "EXPENSE") }
    }
    val selectedCategory = remember(eligible, state.selectedInterestCategoryId) {
        eligible.firstOrNull { it.id == state.selectedInterestCategoryId }
    }
    val categoryOptions = remember(eligible) {
        eligible.map { it.toCategoryOption() }
    }
    val canOpenPicker = !state.isSaving && eligible.isNotEmpty()
    val categoryIcon = remember(selectedCategory?.icon) {
        selectedCategory?.icon?.let(::resolveCategoryIcon) ?: Icons.Rounded.Category
    }

    KipuFieldRow(
        icon = categoryIcon,
        iconBg = colors.incomeBg,
        iconTint = colors.primaryDeep,
        label = "Categoría del interés",
        value = when {
            selectedCategory != null -> selectedCategory.name
            eligible.isEmpty() -> "Sin categorías de gasto"
            else -> "Elegir categoría"
        },
        valueMuted = selectedCategory == null,
        onClick = if (canOpenPicker) ({ showCategorySheet = true }) else null,
        enabled = canOpenPicker,
        tag = "settlement-interest-category-selector",
        hint = selectedCategory?.parentName?.let { "En $it" },
        error = if (eligible.isEmpty()) "Crea o sincroniza una categoría de gasto para el interés." else null,
    )

    if (showCategorySheet) {
        PastelCategoryPickerBottomSheet(
            categories = categoryOptions,
            selectedCategoryId = state.selectedInterestCategoryId,
            categoryType = CategoryType.EXPENSE,
            onSelect = { option ->
                onInterestCategorySelected(option.id)
                showCategorySheet = false
            },
            onDismiss = { showCategorySheet = false },
            allowCreate = false,
            directSelectionMode = true,
            title = "Categoría del interés",
            subtitle = "Selecciona la categoría donde se registrará el interés como gasto",
        )
    }
}


@Composable
private fun SettlementErrorBanner(message: String) {
    val colors = rememberCalmEmeraldColors()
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
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = colors.expenseText, modifier = Modifier.size(20.dp))
            Text(
                message,
                color = colors.expenseText,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.weight(1f),
            )
        }
    }
}
