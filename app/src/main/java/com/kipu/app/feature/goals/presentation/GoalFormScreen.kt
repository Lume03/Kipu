package com.kipu.app.feature.goals.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.goals.domain.model.Goal
import com.kipu.app.feature.goals.domain.model.GoalBackingAccount
import com.kipu.app.feature.goals.domain.model.GoalStatus
import com.kipu.app.feature.movements.presentation.AccountBadge
import com.kipu.app.ui.component.KipuAmountCard
import com.kipu.app.ui.component.KipuFieldGroup
import com.kipu.app.ui.component.KipuFieldRow
import com.kipu.app.ui.component.KipuFieldRowDivider
import com.kipu.app.ui.component.KipuOptionalDateField
import com.kipu.app.ui.component.KipuSegmentedControl
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.theme.rememberKipuColors
import com.kipu.app.ui.theme.rememberPlanningColors
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalFormScreen(
    existingGoal: Goal?,
    accounts: List<GoalBackingAccount>,
    isSaving: Boolean,
    errorMessage: String?,
    onNavigateBack: () -> Unit,
    replacementCandidates: List<Goal> = emptyList(),
    currentReserved: Money? = null,
    hasPremiumAccess: Boolean = false,
    accountOptions: List<com.kipu.app.feature.accounts.domain.model.Account> = emptyList(),
    /** Prefill for a new goal; ignored when editing. */
    initialName: String = "",
    initialIconKey: String? = null,
    initialTarget: Long? = null,
    initialCurrency: Currency = Currency.PEN,
    initialDate: LocalDate? = null,
    initialAccountId: String? = null,
    onSave: (goalId: String?, name: String, target: Money, targetDate: LocalDate?, linkedAccountId: String?, replacementGoalId: String?, iconKey: String) -> Unit,
) {
    var iconKey by rememberSaveable(existingGoal?.id) { mutableStateOf(existingGoal?.iconKey ?: initialIconKey ?: "savings") }
    var iconSheetVisible by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable(existingGoal?.id) { mutableStateOf(existingGoal?.name ?: initialName) }
    var amount by rememberSaveable(existingGoal?.id) {
        mutableStateOf((existingGoal?.target?.minorUnits ?: initialTarget)?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty())
    }
    var currency by rememberSaveable(existingGoal?.id) { mutableStateOf((existingGoal?.currency ?: initialCurrency).name) }
    var dateText by rememberSaveable(existingGoal?.id) {
        mutableStateOf((if (existingGoal == null) initialDate else existingGoal.targetDate)?.toString().orEmpty())
    }
    var linkedAccount by rememberSaveable(existingGoal?.id) {
        mutableStateOf(if (existingGoal == null) initialAccountId else existingGoal.linkedAccountId)
    }
    var accountSheetVisible by rememberSaveable { mutableStateOf(false) }
    var pendingAccountId by remember { mutableStateOf<String?>(null) }
    var replacementDialogVisible by rememberSaveable(existingGoal?.id) { mutableStateOf(false) }
    var selectedReplacementId by rememberSaveable(existingGoal?.id) { mutableStateOf<String?>(null) }

    val selectedCurrency = runCatching { Currency.valueOf(currency) }.getOrDefault(Currency.PEN)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val compatibleAccounts = accounts.filter { it.currency == selectedCurrency }
    val parsedTarget = parseGoalTarget(amount, selectedCurrency)
    val parsedDate = dateText.takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    var nameEdited by rememberSaveable(existingGoal?.id) { mutableStateOf(false) }
    var amountEdited by rememberSaveable(existingGoal?.id) { mutableStateOf(false) }
    val nameError = nameEdited && name.isBlank()
    val amountError = amountEdited && parsedTarget == null
    val dateError = dateText.isNotBlank() && parsedDate == null
    val targetExceedsReserved = currentReserved?.let { reserved ->
        reserved.currency == selectedCurrency && parsedTarget?.minorUnits?.let { it > reserved.minorUnits } == true
    } == true
    val requiresReplacement = existingGoal?.status == GoalStatus.COMPLETED && targetExceedsReserved &&
        !hasPremiumAccess && replacementCandidates.count { it.status == GoalStatus.ACTIVE } >= 2
    val canSave = !isSaving && name.isNotBlank() && parsedTarget != null && !dateError
    val kipuColors = rememberKipuColors()
    val planningColors = rememberPlanningColors()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (existingGoal == null) "Nueva meta" else "Editar meta") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Button(
                    onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        if (canSave) {
                            if (requiresReplacement) replacementDialogVisible = true
                            else parsedTarget?.let {
                                onSave(existingGoal?.id, name.trim(), it, parsedDate, linkedAccount, null, iconKey)
                            }
                        }
                    },
                    enabled = canSave,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("goal_save_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (canSave) kipuColors.primary else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (canSave) kipuColors.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    Text(if (isSaving) "Guardando…" else "Guardar meta", fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { iconSheetVisible = true },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, planningColors.borderSubtle),
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier.padding(top = 8.dp).size(56.dp)
                            .testTag("goal_icon_picker")
                            .semantics { contentDescription = "Cambiar icono de la meta" },
                    ) {
                        Icon(goalIcon(iconKey).image, null, Modifier.size(28.dp), tint = planningColors.primaryDeep)
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; nameEdited = true },
                        label = { Text("Nombre de la meta") },
                        placeholder = { Text("Ej. Fondo de viaje") },
                        singleLine = true,
                        isError = nameError,
                        modifier = Modifier.weight(1f).testTag("goal_form_name"),
                        shape = RoundedCornerShape(16.dp),
                    )
                }
                if (nameError) {
                    Text(
                        "Ingresa un nombre para tu meta de ahorro",
                        Modifier.padding(start = 68.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            val amountErrorText = if (amountError) "El monto objetivo debe ser mayor a 0.00" else null
            KipuAmountCard(
                label = "Monto objetivo",
                symbol = selectedCurrency.symbol(),
                amountText = amount,
                onAmountChanged = { value ->
                    amount = value.filter { it.isDigit() || it == '.' || it == ',' }
                    amountEdited = true
                },
                amountColor = planningColors.primaryText,
                inputTag = "goal_form_target",
                accent = amountErrorText?.let { MaterialTheme.colorScheme.error },
                inputModifier = Modifier.semantics {
                    contentDescription = "Monto objetivo en ${selectedCurrency.name}"
                    amountErrorText?.let { error(it) }
                },
                footer = {
                    KipuSegmentedControl(
                        options = listOf(Currency.PEN, Currency.USD),
                        selected = selectedCurrency,
                        onSelect = { selected ->
                            currency = selected.name
                            if (accounts.none { it.id == linkedAccount && it.currency == selected }) linkedAccount = null
                        },
                        label = { it.name },
                    )
                    if (amountErrorText != null) {
                        Text(
                            amountErrorText,
                            Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
            Text(
                "Guardar la meta no mueve dinero de tus cuentas.",
                style = MaterialTheme.typography.bodySmall,
                color = planningColors.secondaryMuted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            KipuFieldGroup {
                KipuOptionalDateField(
                    value = dateText,
                    onValueChange = { dateText = it.take(10) },
                    label = "Fecha objetivo",
                    calendarContentDescription = stringResource(R.string.optional_date_goal_calendar),
                    tag = "goal_form_date",
                    enabled = !isSaving,
                    isError = dateError,
                    compactEmptyValue = "Sin fecha",
                )
                KipuFieldRowDivider()

                val selectedAccount = compatibleAccounts.firstOrNull { it.id == linkedAccount }
                val visual = accountOptions.firstOrNull { it.id.value == selectedAccount?.id }
                val isMasked = LocalBalanceMasked.current
                val balanceHint = selectedAccount?.let {
                    val balance = if (isMasked) {
                        "Saldo libre oculto"
                    } else {
                        val display = formatMoneyTextDisplay(
                            amount = it.available.minorUnits.formatAsMoney(),
                            currencySymbol = it.available.currency.symbol(),
                            isMasked = false,
                        )
                        "Saldo libre: $display"
                    }
                    "${it.currency.name} · $balance"
                }
                KipuFieldRow(
                    icon = if (selectedAccount == null) Icons.Default.Savings else Icons.Default.AccountBalance,
                    iconBg = planningColors.incomeBg,
                    iconTint = planningColors.primaryDeep,
                    label = "Cuenta vinculada",
                    value = selectedAccount?.name ?: "Sin cuenta vinculada",
                    valueMuted = selectedAccount == null,
                    onClick = {
                        pendingAccountId = linkedAccount
                        accountSheetVisible = true
                    },
                    tag = "goal_form_account",
                    hint = balanceHint,
                    leading = visual?.let { account -> { AccountBadge(account) } },
                )
                if (linkedAccount != null) {
                    TextButton(onClick = { linkedAccount = null }, modifier = Modifier.padding(start = 6.dp)) {
                        Text("Quitar cuenta vinculada")
                    }
                }
            }

            if (errorMessage != null) {
                Text(errorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (iconSheetVisible) {
        val columns = if (LocalDensity.current.fontScale >= 1.3f) 3 else 4
        ModalBottomSheet(onDismissRequest = { iconSheetVisible = false }) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Elige un icono", style = MaterialTheme.typography.titleLarge)
                goalIcons.chunked(columns).forEach { options ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        options.forEach { option ->
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .background(if (iconKey == option.key) planningColors.incomeBg else MaterialTheme.colorScheme.surface)
                                    .clickable(role = Role.RadioButton) { iconKey = option.key; iconSheetVisible = false }
                                    .semantics { selected = iconKey == option.key }
                                    .testTag("goal_icon_${option.key}").padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                GoalIconBadge(option.key)
                                Text(option.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                            }
                        }
                        repeat(columns - options.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (accountSheetVisible && accountOptions.isNotEmpty()) {
        val eligibleIds = compatibleAccounts.map { it.id }.toSet()
        com.kipu.app.feature.movements.presentation.AccountSelectorBottomSheet(
            onDismissRequest = { accountSheetVisible = false },
            accounts = accountOptions.filter { it.id.value in eligibleIds },
            selectedAccountId = linkedAccount,
            allowCreditCards = false,
            accountBalances = compatibleAccounts.associate { it.id to it.confirmedBalance },
            balancesLoaded = true, showNewAccountAction = false,
            title = "Vincular cuenta de respaldo",
            subtitle = "Es una referencia para aportar. Vincular no reserva ni mueve dinero.",
            onAccountSelected = { linkedAccount = it.id.value; accountSheetVisible = false },
        )
    } else if (accountSheetVisible) {
        ModalBottomSheet(
            onDismissRequest = { accountSheetVisible = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            var sheetSelection by remember { mutableStateOf(pendingAccountId) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Vincular cuenta de respaldo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Crear una meta no congela fondos. Elegir una cuenta sirve de referencia para sugerirte aportes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { accountSheetVisible = false }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }
                Spacer(Modifier.height(16.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        AccountChoice(
                            title = "Sin cuenta vinculada",
                            subtitle = "Meta virtual independiente",
                            selected = sheetSelection == null,
                            onClick = { sheetSelection = null },
                        )
                    }
                    if (compatibleAccounts.isNotEmpty()) {
                        item {
                            Text(
                                "CUENTAS DISPONIBLES EN TU PERFIL",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
                            )
                        }
                        items(compatibleAccounts, key = { it.id }) { account ->
                            val isMasked = LocalBalanceMasked.current
                            val balanceDisplay = formatMoneyTextDisplay(
                                amount = account.confirmedBalance.minorUnits.formatAsMoney(),
                                currencySymbol = account.confirmedBalance.currency.symbol(),
                                isMasked = isMasked,
                            )
                            AccountChoice(
                                title = account.name,
                                subtitle = "${account.currency.name} · Saldo: $balanceDisplay",
                                isMasked = isMasked,
                                maskedSubtitle = "${account.currency.name} · Saldo oculto",
                                selected = sheetSelection == account.id,
                                onClick = { sheetSelection = account.id },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        linkedAccount = sheetSelection
                        accountSheetVisible = false
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("Confirmar selección") }
            }
        }
    }

    if (replacementDialogVisible) {
        AlertDialog(
            onDismissRequest = { replacementDialogVisible = false; selectedReplacementId = null },
            title = { Text("Elige una meta para bloquear por plan") },
            text = {
                Column {
                    Text("Al reactivar esta meta, una de tus metas activas pasará a estar bloqueada por el plan. Sus reservas e historial se conservarán.")
                    replacementCandidates.filter { it.status == GoalStatus.ACTIVE }.forEach { candidate ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { selectedReplacementId = candidate.id },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedReplacementId == candidate.id,
                                onClick = { selectedReplacementId = candidate.id },
                                modifier = Modifier.testTag("replacement_radio_${candidate.id}"),
                            )
                            Text(candidate.name, modifier = Modifier.testTag("replacement_${candidate.id}"))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedReplacementId != null && !isSaving,
                    onClick = {
                        val id = selectedReplacementId ?: return@TextButton
                        parsedTarget?.let { onSave(existingGoal?.id, name.trim(), it, parsedDate, linkedAccount, id, iconKey) }
                        replacementDialogVisible = false
                    },
                ) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { replacementDialogVisible = false; selectedReplacementId = null }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun AccountChoice(
    title: String,
    subtitle: String,
    selected: Boolean,
    isMasked: Boolean = false,
    maskedSubtitle: String? = null,
    onClick: () -> Unit,
) {
    val colors = rememberKipuColors()
    val desc = if (isMasked && maskedSubtitle != null) "$title. $maskedSubtitle" else "$title. $subtitle"
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { role = Role.RadioButton; contentDescription = desc },
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.selectedSurface else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colors.primary else colors.border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                if (title == "Sin cuenta vinculada") Icons.Default.Savings else Icons.Default.AccountBalance,
                contentDescription = null,
                tint = colors.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, contentDescription = "Seleccionada", tint = colors.onPrimary, modifier = Modifier.size(16.dp))
                }
            } else {
                Box(Modifier.size(24.dp).border(1.5.dp, colors.border, CircleShape))
            }
        }
    }
}

private fun parseGoalTarget(raw: String, currency: Currency): Money? = runCatching {
    val normalized = raw.trim().replace(',', '.')
    val decimal = BigDecimal(normalized).setScale(2, RoundingMode.UNNECESSARY)
    val minor = decimal.movePointRight(2).longValueExact()
    Money(minor, currency).takeIf { it.minorUnits > 0L }
}.getOrNull()

private fun Currency.symbol(): String = if (this == Currency.PEN) "S/" else "$"

private fun Long.formatAsMoney(): String = BigDecimal.valueOf(this, 2).toPlainString()
