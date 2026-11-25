package com.kipu.app.feature.debts.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.presentation.components.AccountCardThumbnail
import com.kipu.app.ui.component.BrandLogo
import com.kipu.app.ui.component.KipuAmountCard
import com.kipu.app.ui.component.KipuBrand
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.theme.readableContentColor
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import com.kipu.app.ui.theme.rememberKipuColors

internal fun debtCurrencySymbol(currencyCode: String): String = if (currencyCode == "USD") "US$" else "S/"

@Composable
internal fun debtMoney(
    currencyCode: String,
    minor: Long,
    isMasked: Boolean = LocalBalanceMasked.current,
): String = if (isMasked) "${debtCurrencySymbol(currencyCode)} ••••••" else "${debtCurrencySymbol(currencyCode)} ${formatMinorUnits(minor)}"

/** Big amount entry unified with [KipuAmountCard]: label, optional PEN/USD toggle and typed value. */
@Composable
internal fun DebtAmountCard(
    label: String,
    amount: String,
    onAmountChange: (String) -> Unit,
    currencyCode: String,
    modifier: Modifier = Modifier,
    amountColor: Color = MaterialTheme.colorScheme.onSurface,
    accent: Color? = null,
    onCurrencyChange: ((String) -> Unit)? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    tag: String? = null,
    footer: @Composable () -> Unit = {},
) {
    val colors = rememberCalmEmeraldColors()
    KipuAmountCard(
        label = label,
        symbol = debtCurrencySymbol(currencyCode),
        amountText = amount,
        onAmountChanged = onAmountChange,
        amountColor = amountColor,
        inputTag = tag.orEmpty(),
        modifier = modifier,
        enabled = enabled,
        accent = accent,
        inputModifier = Modifier.semantics { contentDescription = label },
        chip = onCurrencyChange?.let { change ->
            { DebtCurrencyToggle(selected = currencyCode, onSelect = change, enabled = enabled) }
        },
        footer = {
            if (supportingText != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
            }
            footer()
        },
    )
}

@Composable
private fun DebtCurrencyToggle(selected: String, onSelect: (String) -> Unit, enabled: Boolean) {
    val colors = rememberCalmEmeraldColors()
    Row(
        Modifier
            .selectableGroup()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.pillTrack)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("PEN", "USD").forEach { currency ->
            val isSelected = currency == selected
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) colors.surfaceCard else Color.Transparent)
                    .selectable(isSelected, enabled = enabled, role = Role.RadioButton) { onSelect(currency) }
                    .semantics {
                        contentDescription = if (currency == "USD") "Moneda dólares (USD)" else "Moneda soles (PEN)"
                    }
                    .padding(horizontal = 14.dp)
                    .testTag("debt-currency-${currency.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = currency,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (isSelected) colors.primaryDeep else colors.secondaryMuted,
                )
            }
        }
    }
}

/** Leading 40.dp badge displaying the account brand logo (Yape, BCP, Efectivo, etc.). */
@Composable
internal fun DebtAccountLeadingBadge(
    option: DebtAccountOption?,
    fallbackBg: Color,
    fallbackTint: Color,
) {
    if (option == null) {
        KipuIconTile(icon = Icons.Rounded.AccountBalanceWallet, background = fallbackBg, tint = fallbackTint, size = 40.dp)
        return
    }
    val preset = AccountPreset.fromId(option.presetId)
    if (option.type == "TRANSPORT_CARD") {
        AccountCardThumbnail(preset = preset, width = 40.dp)
        return
    }
    if (option.type == "CASH" || preset == AccountPreset.CASH) {
        val container = rememberKipuColors().positiveContainer
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Payments,
                contentDescription = null,
                tint = readableContentColor(container),
                modifier = Modifier.size(22.dp),
            )
        }
        return
    }
    val brand = preset
        ?.takeIf { it != AccountPreset.GENERIC && it != AccountPreset.CASH }
        ?.let { KipuBrand.from(it.name) }
        ?: KipuBrand.from(option.name)
    BrandLogo(
        brand = brand,
        fallbackName = option.name,
        contentDescription = null,
        size = 40.dp,
    )
}
