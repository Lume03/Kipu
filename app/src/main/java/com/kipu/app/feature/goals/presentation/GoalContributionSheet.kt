package com.kipu.app.feature.goals.presentation

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.text.font.FontWeight
import com.kipu.app.ui.component.KipuCard
import com.kipu.app.ui.component.KipuFilterChip
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.theme.rememberPlanningColors
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.CheckCircle
import com.kipu.app.ui.component.PlanningNotice
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.movements.presentation.AccountBadge
import com.kipu.app.feature.movements.presentation.SelectionIndicator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.kipu.app.feature.movements.presentation.formatAccountSubtitle
import com.kipu.app.feature.goals.domain.model.GoalBackingAccount
import com.kipu.app.feature.goals.domain.model.GoalStatus
import java.math.BigDecimal

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun GoalContributionSheet(
    state: GoalContributionUiState,
    onNavigateBack: () -> Unit,
    onReserve: (amount: Money, backingAccountId: String, confirmTransfer: Boolean, sourceAccountId: String?) -> Unit,
    onWithdraw: (() -> Unit)? = null,
    withdrawalState: GoalDetailUiState? = null,
    onRelease: ((String, Money, String?) -> Unit)? = null,
    initialWithdrawal: Boolean = false,
    onReleaseAchieved: (() -> Unit)? = null,
    onCreateGoal: (() -> Unit)? = null,
    initialBackingAccountId: String? = null,
) {
    val colors = rememberPlanningColors()
    val goal = state.goal
    var withdrawing by rememberSaveable(goal?.id) { mutableStateOf(initialWithdrawal) }
    var releaseAccountId by rememberSaveable(goal?.id) { mutableStateOf(initialBackingAccountId.orEmpty()) }
    var replacementId by rememberSaveable(goal?.id) { mutableStateOf("") }
    var replacementMenu by remember { mutableStateOf(false) }
    val reserves = remember(withdrawalState?.events) {
        withdrawalState?.events.orEmpty().filterNot { it.transactionVoided }.groupBy { it.backingAccountId }
            .mapValues { (_, entries) -> entries.fold(0L) { sum, event -> Math.addExact(sum, event.delta.minorUnits) } }
    }
    val releasable = state.accounts.filter { (reserves[it.id] ?: 0L) > 0L }
    val releaseAccount = releasable.firstOrNull { it.id == releaseAccountId } ?: releasable.firstOrNull()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var amountText by rememberSaveable(goal?.id) { mutableStateOf("") }
    var backingAccountId by rememberSaveable(goal?.id) { mutableStateOf("") }
    var sourceAccountId by rememberSaveable(goal?.id) { mutableStateOf("") }
    var confirmTransfer by rememberSaveable(goal?.id) { mutableStateOf(false) }
    var sourceMenuExpanded by remember { mutableStateOf(false) }
    val accounts = state.accounts.filter { it.currency == goal?.currency }
    val chosenBackingId = backingAccountId.takeIf { id -> accounts.any { it.id == id } }
        ?: goal?.linkedAccountId?.takeIf { id -> accounts.any { it.id == id } }
        ?: accounts.firstOrNull()?.id.orEmpty()
    val selectedBacking = accounts.firstOrNull { it.id == chosenBackingId }
    val selectedSource = accounts.firstOrNull { it.id == sourceAccountId }
    val amount = goal?.let { parseContributionAmount(amountText, it.currency) }
    val effectiveTransfer = confirmTransfer && selectedSource?.id != selectedBacking?.id
    val canReserve = amount != null && chosenBackingId.isNotBlank() &&
        goal.status == GoalStatus.ACTIVE && if (effectiveTransfer) {
            selectedSource != null && selectedSource.available >= amount
        } else {
            selectedBacking?.available?.let { it >= amount } == true
        }

    val maxRelease = reserves[releaseAccount?.id] ?: 0L
    val candidates = withdrawalState?.otherGoals.orEmpty().filter { it.status == GoalStatus.ACTIVE }
    val needsReplacement = goal?.status == GoalStatus.COMPLETED && amount != null &&
        (withdrawalState?.progress?.reserved?.minorUnits ?: 0L) - amount.minorUnits < goal.target.minorUnits &&
        withdrawalState?.hasPremiumAccess == false && candidates.size >= 2
    val canRelease = amount != null && amount.minorUnits <= maxRelease && releaseAccount != null &&
        (!needsReplacement || candidates.any { it.id == replacementId })
    if (!withdrawing && goal?.status == GoalStatus.COMPLETED && state.message != null && withdrawalState != null && !state.isSaving) {
        GoalAchievedScreen(goal, withdrawalState.events, onRelease = onReleaseAchieved ?: onNavigateBack,
            onRetain = onNavigateBack, onCreate = onCreateGoal)
        return
    }
    if (!withdrawing && state.message != null && state.errorMessage == null) {
        AlertDialog(
            onDismissRequest = onNavigateBack,
            containerColor = colors.surfaceCard,
            shape = RoundedCornerShape(28.dp),
            icon = { Icon(Icons.Default.CheckCircle, null, tint = colors.primaryDeep) },
            title = { Text("Aporte guardado", fontWeight = FontWeight.Bold) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.message)
                Text("El dinero queda reservado para ${goal?.name.orEmpty()} y puedes consultar el aporte en su historial.")
            } },
            confirmButton = { TextButton(onClick = onNavigateBack) { Text("Volver a la meta", color = colors.primaryDeep) } },
        )
    }
    Scaffold(
        containerColor = colors.background,
        bottomBar = {
            if (goal != null && !state.isLoading) Surface(color = colors.surfaceCard) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp)) {
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        amount?.let {
                            if (withdrawing) releaseAccount?.let { account -> onRelease?.invoke(account.id, it, replacementId.takeIf { needsReplacement }) }
                            else onReserve(it, chosenBackingId, effectiveTransfer, sourceAccountId.takeIf(String::isNotBlank))
                        }
                    },
                    enabled = !state.isSaving && withdrawalState?.isSaving != true && if (withdrawing) canRelease else canReserve,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(if (withdrawing) "goal_release_confirm" else "goal_contribution_submit"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
                ) {
                    Text(if (state.isSaving || withdrawalState?.isSaving == true) "Guardando…" else if (withdrawing) "Retirar reserva" else if (effectiveTransfer) "Trasladar y reservar" else "Aportar", fontWeight = FontWeight.Bold)
                    if (!state.isSaving && !withdrawing && !effectiveTransfer && amount != null) MoneyText(amount, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
                }
            }
        },
        topBar = {
            TopAppBar(
                title = { Text("${if (withdrawing) "Retirar de" else "Aportar a"} ${goal?.name.orEmpty()}") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                },
            )
        },
    ) { padding ->
        when {
            state.isLoading -> CircularProgressIndicator(Modifier.padding(padding).padding(24.dp))
            goal == null -> Text("No encontramos esta meta.", Modifier.padding(padding).padding(24.dp))
            else -> Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GoalIconBadge(goal.iconKey)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(goal.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row {
                            Text("Objetivo: ", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                            MoneyText(goal.target, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
                        }
                    }
                }
                if (onRelease != null || onWithdraw != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KipuFilterChip(selected = !withdrawing, onClick = { focusManager.clearFocus(); withdrawing = false; amountText = "" },
                            label = { Text("Aportar") }, enabled = goal.status == GoalStatus.ACTIVE,
                            modifier = Modifier.weight(1f).testTag("goal_funds_contribute"))
                        KipuFilterChip(selected = withdrawing, onClick = {
                            focusManager.clearFocus()
                            if (onRelease != null) { withdrawing = true; amountText = "" } else onWithdraw?.invoke()
                        }, label = { Text("Retirar") }, modifier = Modifier.weight(1f).testTag("goal_funds_withdraw"))
                    }
                }
                KipuCard(containerColor = colors.surfaceCard, borderColor = colors.borderSubtle, shape = RoundedCornerShape(20.dp), elevation = 0.dp) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (withdrawing) "¿Cuánto quieres retirar?" else "¿Cuánto quieres aportar?",
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it.filter { char -> char.isDigit() || char == '.' || char == ',' } },
                            placeholder = { Text("0.00", style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), color = colors.secondaryMuted.copy(alpha = 0.6f)) },
                            prefix = { Text(goal.currency.symbol() + " ", color = colors.secondaryMuted, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)) },
                            textStyle = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, color = colors.primaryText, fontFeatureSettings = "tnum"),
                            shape = RoundedCornerShape(16.dp),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedBorderColor = colors.primaryDeep,
                            ),
                            singleLine = true,
                            isError = amountText.isNotBlank() && amount == null,
                            supportingText = {
                                if (amountText.isNotBlank() && amount == null) Text("Introduce un monto mayor que cero, con hasta dos decimales.")
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            modifier = Modifier.fillMaxWidth().testTag("goal_contribution_amount"),
                        )
                    }
                }
                if (withdrawing) {
                    Text("Retirar de la cuenta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    releasable.forEach { account ->
                        GoalAccountRow(account, Money(reserves[account.id] ?: 0L, account.currency),
                            releaseAccount?.id == account.id, "Reservado aquí") { releaseAccountId = account.id }
                    }
                    if (releasable.isEmpty()) PlanningNotice("Sin dinero reservado", "Esta meta no tiene reservas que puedas retirar.")
                    if (amount != null && amount.minorUnits > maxRelease) PlanningNotice("Revisa el importe", "El importe supera lo reservado en esta cuenta para esta meta.", isError = true)
                    if (needsReplacement) {
                        Text("Al retirar, esta meta vuelve a estar activa. Elige qué otra meta se bloqueará por el límite del plan.")
                        GoalPicker(candidates.map { it.id to it.name }, replacementId, { replacementMenu = it }, replacementMenu,
                            testTag = "goal_release_replacement_picker") { replacementId = it }
                    }
                    withdrawalState?.errorMessage?.let { PlanningNotice("No se pudo retirar", it, isError = true) }
                    withdrawalState?.message?.let { PlanningNotice("Cambios guardados", it) }
                    GoalFundsFootnote("El dinero vuelve a tu disponible en la misma cuenta.")
                    androidx.compose.material3.TextButton(onClick = onNavigateBack, modifier = Modifier.testTag("goal_release_cancel")) { Text("Volver a la meta") }
                } else {
                Text("Aportar desde", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Column(Modifier.selectableGroup().testTag("goal_backing_account_picker"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { account ->
                        GoalAccountRow(account, account.available, account.id == chosenBackingId, "Disponible") {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            backingAccountId = account.id
                        }
                    }
                }
                if (accounts.isEmpty()) PlanningNotice("Necesitas una cuenta", "No hay cuentas activas con la misma moneda de esta meta. Agrega una para poder aportar.")
                else if (selectedBacking == null) PlanningNotice("Elige una cuenta", "Selecciona la cuenta desde la que quieres reservar el dinero.")
                if (selectedBacking != null && amount != null && !effectiveTransfer) {
                    if (selectedBacking.available < amount) {
                        PlanningNotice("Saldo insuficiente", "Reduce el aporte o elige otra cuenta.", isError = true)
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Queda disponible", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted, modifier = Modifier.weight(1f))
                            MoneyText(selectedBacking.available.minus(amount), style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                        }
                    }
                }
                GoalTransferSwitchRow(confirmTransfer) { confirmTransfer = it }
                if (confirmTransfer) {
                    AccountChoice(
                        title = "Cuenta origen",
                        accounts = accounts,
                        selectedId = sourceAccountId,
                        expanded = sourceMenuExpanded,
                        onExpand = { sourceMenuExpanded = it },
                        onSelect = { sourceAccountId = it },
                        testTag = "goal_transfer_source_picker",
                    )
                    selectedSource?.let {
                        val isMasked = LocalBalanceMasked.current
                        val amountDisplay = formatMoneyTextDisplay(
                            amount = it.available.minorUnits.asCurrency(),
                            currencySymbol = it.available.currency.symbol(),
                            isMasked = isMasked,
                        )
                        Text(
                            "Saldo libre en origen: $amountDisplay",
                            modifier = Modifier.semantics {
                                if (isMasked) {
                                    contentDescription = "Saldo libre en origen oculto"
                                }
                            },
                        )
                    }
                    if (selectedSource == null) PlanningNotice("Elige la cuenta origen", "Selecciona desde qué cuenta se hará el traslado interno.")
                    else if (amount != null && selectedSource.available < amount) PlanningNotice("Saldo insuficiente en origen", "Reduce el importe o selecciona otra cuenta origen.", isError = true)
                }
                GoalFundsFootnote(
                    if (effectiveTransfer) "El traslado y el aporte se guardan juntos; no es gasto ni ingreso."
                    else "El dinero se queda en tu cuenta; puedes retirarlo cuando quieras.",
                )
                }
                state.errorMessage?.let { PlanningNotice("No se pudo guardar", it, isError = true) }
                state.message?.let { PlanningNotice("Aporte guardado", it) }
                Spacer(Modifier.height(12.dp))

            }
        }
    }
}

@Composable
private fun AccountChoice(
    title: String,
    accounts: List<GoalBackingAccount>,
    selectedId: String,
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    testTag: String,
) {
    val isMasked = LocalBalanceMasked.current
    val selected = accounts.firstOrNull { it.id == selectedId }
    val selectedText = selected?.let {
        val amountDisplay = formatMoneyTextDisplay(
            amount = it.available.minorUnits.asCurrency(),
            currencySymbol = it.available.currency.symbol(),
            isMasked = isMasked,
        )
        "${it.name} · libre $amountDisplay"
    } ?: "Selecciona una cuenta"
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(
            onClick = { onExpand(true) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
                .semantics {
                    if (isMasked && selected != null) {
                        contentDescription = "${selected.name} · libre oculto"
                    }
                },
        ) {
            Text(selectedText)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpand(false) }) {
            accounts.forEach { account ->
                val amountDisplay = formatMoneyTextDisplay(
                    amount = account.available.minorUnits.asCurrency(),
                    currencySymbol = account.available.currency.symbol(),
                    isMasked = isMasked,
                )
                DropdownMenuItem(
                    text = { Text("${account.name} · libre $amountDisplay") },
                    onClick = { onSelect(account.id); onExpand(false) },
                    modifier = Modifier.semantics {
                        if (isMasked) {
                            contentDescription = "${account.name} · libre oculto"
                        }
                    },
                )
            }
        }
    }
}

/** One muted line that explains the effect of the operation, instead of a tinted notice box. */
@Composable
private fun GoalFundsFootnote(text: String) {
    val colors = rememberPlanningColors()
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Info, null, tint = colors.secondaryMuted, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
    }
}

/** Opt-in internal transfer as a labeled switch row; the whole row toggles it. */
@Composable
private fun GoalTransferSwitchRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = rememberPlanningColors()
    Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceCard, border = BorderStroke(1.dp, colors.borderSubtle)) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
                .testTag("goal_transfer_toggle")
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Trasladar desde otra cuenta", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                Text("Mueve dinero entre tus cuentas antes de reservar.", style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
            }
            Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(
                checkedTrackColor = colors.primaryDeep, checkedThumbColor = colors.onPrimaryDeep))
        }
    }
}

private fun parseContributionAmount(raw: String, currency: com.kipu.app.core.finance.domain.model.Currency): Money? =
    MoneyInputParser.parseMinorUnits(raw)?.takeIf { it > 0L }?.let { Money(it, currency) }

private fun Long.asCurrency(): String = BigDecimal.valueOf(this, 2).toPlainString()

/**
 * Account choice on a neutral surface: the selection is the primary border and radio, never a tinted fill.
 * Reuses the shared account badge and radio indicator of the movement account picker.
 */
@Composable
private fun GoalAccountRow(account: GoalBackingAccount, balance: Money, selected: Boolean, label: String, onSelect: () -> Unit) {
    val colors = rememberPlanningColors()
    val masked = LocalBalanceMasked.current
    val subtitle = formatAccountSubtitle(account.accountType, account.currency.name, account.preset)
    val amount = if (masked) "Monto oculto" else "${balance.currency.symbol()} ${com.kipu.app.ui.component.formatMinorUnits(balance.minorUnits)}"
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = colors.surfaceCard,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primaryDeep else colors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .testTag("goal_account_${account.id}")
            .semantics(mergeDescendants = true) {
                contentDescription = "${account.name}. $subtitle. $label: $amount" + if (selected) ". Seleccionada" else ". No seleccionada"
            },
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccountBadge(alias = account.name, type = account.accountType, preset = account.preset)
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    color = colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(balance, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold,
                    color = if (balance.minorUnits < 0L) colors.expenseText else colors.primaryText)
                Text(label, style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
            }
            SelectionIndicator(selected = selected, multiSelect = false)
        }
    }
}
