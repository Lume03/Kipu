package com.kipu.app.feature.accounts.presentation.detail

import com.kipu.app.feature.accounts.presentation.instruments.WalletProviderPicker
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kipu.app.core.finance.domain.MoneyInputParser
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.presentation.components.AccountCardThumbnail
import com.kipu.app.feature.accounts.presentation.components.CardArtCatalog
import com.kipu.app.feature.accounts.presentation.components.InstrumentCardPreview
import com.kipu.app.feature.accounts.presentation.components.AccountIdentityIcon
import com.kipu.app.feature.accounts.presentation.components.accountSurfaceColor
import com.kipu.app.ui.component.BrandLogo
import com.kipu.app.ui.component.KipuBottomSheet
import com.kipu.app.ui.component.KipuBrand
import com.kipu.app.ui.component.KipuSkeletonBlock
import com.kipu.app.ui.component.loadingSemantics
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.feature.movements.presentation.privateAmount
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.kipu.app.ui.component.symbol
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

private fun Account.subtitle(): String {
    val institution = AccountPreset.normalizedFor(type, preset)?.takeIf { it != AccountPreset.CASH && it != AccountPreset.GENERIC }?.defaultName
    return when (type) {
        AccountType.CASH -> "${currency.name} · en bolsillo"
        AccountType.DIGITAL_WALLET -> "${institution ?: "Billetera digital"} · ${currency.name}"
        AccountType.SAVINGS -> listOfNotNull(institution, "Ahorros", currency.name).joinToString(" · ")
        AccountType.BANK -> listOfNotNull(institution, "Corriente", currency.name).joinToString(" · ")
        AccountType.TRANSPORT_CARD -> "${institution ?: "Tarjeta de transporte"} · ${currency.name}"
        AccountType.CREDIT_LIABILITY -> "Pasivo de tarjeta · ${currency.name}"
    }
}

/** C1-C3: logo, kind, institution line, current balance and the shared-balance tag of a wallet. */
@Composable
internal fun AccountSummaryCard(
    account: Account,
    currentBalance: Money?,
    linkedAccount: Account?,
    affiliatedWallets: List<Account>,
    modifier: Modifier = Modifier,
) {
    val colors = rememberCalmEmeraldColors()
    val textColor = colors.primaryText
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = accountSurfaceColor(account)),
        modifier = modifier.fillMaxWidth().testTag("account_summary_card"),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccountIdentityIcon(account, size = 56.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = account.alias,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                    )
                    Text(
                        text = account.subtitle(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryMuted,
                    )
                }
            }
            CardArtCatalog.forAccountPreset(account.preset)?.let { art ->
                InstrumentCardPreview(
                    title = account.alias,
                    instrumentType = if (account.type == AccountType.TRANSPORT_CARD) "Tarjeta de transporte" else "Billetera digital",
                    subtitle = account.preset?.defaultName.orEmpty(),
                    lastFourDigits = account.cardLastFour,
                    cardArt = art,
                    showCardHardware = false,
                )
            }
            if (currentBalance != null) {
                Text(
                    text = if (account.isArchived) "Saldo actual · Cuenta archivada" else "Saldo disponible",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                )
                MoneyText(
                    money = currentBalance,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = textColor,
                )
            } else if (account.isArchived) {
                Text("Saldo inicial registrado", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = textColor)
                MoneyText(
                    money = account.initialBalance,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = textColor,
                )
            }
            if (linkedAccount != null) {
                SharedBalanceTag("Comparte el saldo de ${linkedAccount.alias}")
            }
            affiliatedWallets.forEach { wallet ->
                SharedBalanceTag("${wallet.alias} comparte este saldo")
            }
        }
    }
}

@Composable
private fun SharedBalanceTag(text: String) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, colors.borderSubtle),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.primaryText,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
internal fun AccountQuickActions(
    onMovements: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (onMovements == null) return
    val colors = rememberCalmEmeraldColors()
    Surface(
        onClick = onMovements,
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = modifier.fillMaxWidth().testTag("account_view_movements"),
    ) {
        Row(
            Modifier.padding(16.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ReceiptLong, null, tint = colors.primaryText)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Ver movimientos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = colors.primaryText)
        }
    }
}

@Composable
internal fun TransportQuickActions(onRecharge: () -> Unit, onRegisterFare: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onRecharge, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text("Recargar")
        }
        OutlinedButton(onClick = onRegisterFare, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text("Registrar pasaje")
        }
    }
}

@Composable
internal fun AdjustCurrentBalanceRow(enabled: Boolean, onAdjust: () -> Unit) {
    OutlinedButton(
        onClick = onAdjust,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("adjust_current_balance"),
    ) {
        Text("Ajustar saldo actual", fontWeight = FontWeight.SemiBold)
    }
}

/** C4-C5: alias, institution (not for cash) and the save action, all inside one card. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountPresentationCard(
    account: Account,
    alias: String,
    aliasError: String?,
    onAliasChange: (String) -> Unit,
    selectedPreset: AccountPreset?,
    onPresetSelected: (AccountPreset) -> Unit,
    isInstitutionMenuExpanded: Boolean,
    onInstitutionMenuExpandedChange: (Boolean) -> Unit,
    isSubmitting: Boolean,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    debitDigitsField: (@Composable () -> Unit)? = null,
    debitDigitsValid: Boolean = true,
    unavailableWalletProviders: Set<AccountPreset> = emptySet(),
) {
    val colors = rememberCalmEmeraldColors()
    val selectablePresets = AccountPreset.selectableFor(account.type).filter { preset ->
        account.type != AccountType.DIGITAL_WALLET ||
            (preset.requiresCardLastFour == (account.preset?.requiresCardLastFour == true) &&
                (preset != AccountPreset.LEMON || account.currency == com.kipu.app.core.finance.domain.model.Currency.PEN))
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = alias,
                onValueChange = onAliasChange,
                label = { Text(if (account.type == AccountType.TRANSPORT_CARD) "Nombre / alias (opcional)" else "Nombre de la cuenta") },
                singleLine = true,
                isError = aliasError != null,
                supportingText = aliasError?.let { { Text(it) } },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("account_alias"),
            )
            if (account.type == AccountType.CASH) {
                ReadOnlyKindRow(
                    icon = Icons.Rounded.Payments,
                    text = "Cuenta de efectivo · ${account.currency.name}",
                    modifier = Modifier.testTag("cash_presentation"),
                )
            } else if (account.type == AccountType.DIGITAL_WALLET) {
                Text("Proveedor", style = MaterialTheme.typography.titleSmall, color = colors.primaryText)
                WalletProviderPicker(
                    providers = selectablePresets,
                    selected = selectedPreset,
                    unavailable = unavailableWalletProviders,
                    onSelect = onPresetSelected,
                    enabled = !isSubmitting,
                    modifier = Modifier.testTag("account_preset_selector"),
                )
            } else if (selectablePresets.isNotEmpty()) {
                ExposedDropdownMenuBox(
                    expanded = isInstitutionMenuExpanded,
                    onExpandedChange = onInstitutionMenuExpandedChange,
                    modifier = Modifier.fillMaxWidth().testTag("account_preset_selector"),
                ) {
                    OutlinedTextField(
                        value = selectablePresets.firstOrNull { it == selectedPreset }?.defaultName.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(when (account.type) {
                            AccountType.TRANSPORT_CARD -> "Tarjeta"
                            else -> "Institución"
                        }) },
                        leadingIcon = {
                            if (account.type == AccountType.TRANSPORT_CARD) {
                                AccountCardThumbnail(selectedPreset, width = 36.dp)
                            } else BrandLogo(
                                brand = selectedPreset?.let { KipuBrand.from(it.name) },
                                fallbackName = selectedPreset?.defaultName ?: account.alias,
                                contentDescription = null,
                                size = 28.dp,
                            )
                        },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isInstitutionMenuExpanded) },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                            .testTag("account_institution_selector"),
                    )
                    ExposedDropdownMenu(
                        expanded = isInstitutionMenuExpanded,
                        onDismissRequest = { onInstitutionMenuExpandedChange(false) },
                    ) {
                        selectablePresets.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text(preset.defaultName) },
                                leadingIcon = {
                                    if (account.type == AccountType.TRANSPORT_CARD) AccountCardThumbnail(preset, width = 44.dp)
                                    else BrandLogo(
                                        brand = KipuBrand.from(preset.name),
                                        fallbackName = preset.defaultName,
                                        contentDescription = null,
                                        size = 28.dp,
                                    )
                                },
                                onClick = { onPresetSelected(preset) },
                                modifier = Modifier.testTag("account_preset_${preset.name.lowercase()}"),
                            )
                        }
                    }
                }
            }
            debitDigitsField?.invoke()
            Button(
                onClick = onSave,
                enabled = !isSubmitting && (alias.isNotBlank() || account.type == AccountType.TRANSPORT_CARD) && debitDigitsValid && selectedPreset !in unavailableWalletProviders,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("save_account_presentation"),
            ) {
                Text(if (isSubmitting) "Guardando..." else "Guardar cambios", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ReadOnlyKindRow(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        color = colors.incomeBg,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = colors.incomeText)
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.incomeText,
                modifier = Modifier.weight(1f),
            )

        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CurrentBalanceAdjustmentSheet(
    accountAlias: String?,
    currentBalance: Money,
    effectiveOpeningMinor: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    var amountText by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    val onAmountChange: (String) -> Unit = {
        amountText = it
        submitted = false
    }
    val input = amountText.trim()
    val realMinor = if (input.startsWith('-')) {
        MoneyInputParser.parseMinorUnits(input.drop(1))?.let { -it }
    } else {
        MoneyInputParser.parseMinorUnits(input)
    }
    val adjustment = realMinor?.let { CurrentBalanceAdjustment(currentBalance.minorUnits, it, effectiveOpeningMinor) }
    val amountError = if (submitted) {
        when {
            adjustment == null -> "Ingresa un importe válido con hasta dos decimales."
            adjustment.correctedOpeningMinor < 0L ->
                "Ese saldo es demasiado bajo para ajustarlo. Revisa los movimientos de la cuenta."
            adjustment.correctedOpeningMinor > Money.MAX_MONEY_MINOR ->
                "Ese saldo supera el importe que Kipu puede ajustar."
            else -> null
        }
    } else {
        null
    }
    val difference = adjustment?.differenceMinor
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        header = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Ajustar saldo actual",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                }
            }
        },
        footer = {
            Button(
                onClick = {
                    if (adjustment != null && adjustment.correctedOpeningMinor in 0..Money.MAX_MONEY_MINOR) {
                        if (adjustment.differenceMinor == 0L) onDismiss() else onConfirm(adjustment.correctedOpeningMinor)
                    } else {
                        submitted = true
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp).testTag("apply_balance_adjustment"),
            ) { Text("Aplicar ajuste", fontWeight = FontWeight.Bold) }
        },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (accountAlias != null) {
                Text(accountAlias, style = MaterialTheme.typography.titleSmall)
            }
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Saldo en Kipu", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    MoneyText(currentBalance, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
            OutlinedTextField(
                value = amountText,
                onValueChange = onAmountChange,
                label = { Text("Saldo real hoy") },
                prefix = { Text(currentBalance.currency.symbol() + " ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                visualTransformation = if (LocalBalanceMasked.current) PasswordVisualTransformation() else VisualTransformation.None,
                isError = amountError != null,
                supportingText = amountError?.let { { Text(it) } },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("real_balance_amount")
                    .privateAmount(LocalBalanceMasked.current, true, "Saldo real oculto", onAmountChange),
            )
            if (difference != null && difference != 0L) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Diferencia", style = MaterialTheme.typography.bodyMedium, color = colors.secondaryMuted)
                    MoneyText(
                        amount = (if (difference > 0) "+" else "-") + formatMinorUnits(kotlin.math.abs(difference)),
                        currencySymbol = currentBalance.currency.symbol(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (difference > 0) colors.incomeText else colors.expenseText,
                    )
                }
            }
            Surface(shape = RoundedCornerShape(14.dp), color = colors.incomeBg) {
                Text(
                    text = "Kipu registra un ajuste por la diferencia; tus movimientos no cambian.",
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.incomeText,
                )
            }
            Spacer(Modifier.size(4.dp))
        }
    }
}

/** C10 / T loading: placeholders shaped like the final content, announced once to TalkBack. */
@Composable
internal fun AccountDetailSkeleton(isCard: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .testTag("account_detail_loading")
            .loadingSemantics("Cargando detalle"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.size(4.dp))
        KipuSkeletonBlock(Modifier.fillMaxWidth(), height = if (isCard) 204.dp else 160.dp, cornerRadius = 24.dp)
        if (isCard) {
            KipuSkeletonBlock(Modifier.fillMaxWidth(), height = 220.dp, cornerRadius = 22.dp)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(3) { KipuSkeletonBlock(Modifier.weight(1f), height = 72.dp, cornerRadius = 18.dp) }
            }
            KipuSkeletonBlock(Modifier.fillMaxWidth(), height = 180.dp, cornerRadius = 20.dp)
        }
        KipuSkeletonBlock(Modifier.fillMaxWidth(), height = 52.dp, cornerRadius = 16.dp)
    }
}
