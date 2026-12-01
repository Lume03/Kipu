package com.kipu.app.feature.movements.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.formatMinorUnits
import com.kipu.app.ui.component.formatMoneyTextDisplay
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.math.BigDecimal

@Composable
internal fun MovementLineItemsTable(items: List<MovementLineItem>, currency: String, initiallyExpanded: Boolean) {
    val colors = rememberCalmEmeraldColors()
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    var showAll by rememberSaveable { mutableStateOf(!initiallyExpanded) }
    val visibleItems = if (showAll) items else items.take(4)
    Surface(shape = RoundedCornerShape(14.dp), color = colors.pillTrack, contentColor = colors.primaryText) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.movement_line_item_count, items.size, items.size),
                    Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                )
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
            }
            if (expanded) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineItemColumns(
                        stringResource(R.string.movement_line_item_description),
                        stringResource(R.string.movement_line_item_quantity),
                        stringResource(R.string.movement_line_item_amount),
                        heading = true,
                    )
                    HorizontalDivider(color = colors.borderSubtle)
                    for (item in visibleItems) {
                        LineItemColumns(item.description, BigDecimal.valueOf(item.quantity).stripTrailingZeros().toPlainString(),
                            lineItemAmount(item.amountMinor, currency))
                    }
                    HorizontalDivider(color = colors.borderSubtle)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.movement_line_item_total), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(lineItemAmount(items.sumOf { it.amountMinor }, currency), textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (items.size > visibleItems.size) {
                        val remaining = items.size - visibleItems.size
                        TextButton(onClick = { showAll = true }) {
                            Text(pluralStringResource(R.plurals.assistant_receipt_items_more, remaining, remaining))
                        }
                    } else if (initiallyExpanded && items.size > 4) {
                        TextButton(onClick = { showAll = false }) { Text(stringResource(R.string.assistant_receipt_items_less)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LineItemColumns(description: String, quantity: String, amount: String, heading: Boolean = false) {
    val colors = rememberCalmEmeraldColors()
    val style = if (heading) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val color = if (heading) colors.secondaryMuted else colors.primaryText
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(description, Modifier.weight(1f), style = style, color = color)
        Text(quantity, Modifier.weight(0.42f), style = style, color = color, textAlign = TextAlign.End)
        Text(amount, Modifier.weight(0.72f), style = style, color = color, textAlign = TextAlign.End)
    }
}

@Composable
private fun lineItemAmount(minor: Long, currency: String): String =
    formatMoneyTextDisplay(formatMinorUnits(minor), if (currency == "PEN") "S/" else "$", LocalBalanceMasked.current)

@Composable
internal fun MovementLineItemsEditor(
    rows: List<MovementLineItemInput>,
    amountMinor: Long?,
    currency: String,
    showError: Boolean,
    onAdd: () -> Unit,
    onChange: (Int, MovementLineItemInput) -> Unit,
    onRemove: (Int) -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val valid = rows.map { it.toItem() }
    val sum = valid.filterNotNull().takeIf { it.isNotEmpty() && it.size == rows.size }?.sumOf { it.amountMinor }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.movement_line_items), style = MaterialTheme.typography.titleSmall)
        for ((index, row) in rows.withIndex()) {
            Column(
                Modifier.fillMaxWidth().background(colors.pillTrack, RoundedCornerShape(14.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        row.description, { onChange(index, row.copy(description = it.take(240))) },
                        modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.movement_line_item_description)) },
                        singleLine = true, isError = showError && valid[index] == null,
                    )
                    IconButton(onClick = { onRemove(index) }) {
                        Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.movement_line_item_remove))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        row.quantity, { onChange(index, row.copy(quantity = it.take(16))) }, Modifier.weight(0.8f),
                        label = { Text(stringResource(R.string.movement_line_item_quantity)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        row.amount, { onChange(index, row.copy(amount = it.take(16))) }, Modifier.weight(1f),
                        label = { Text(stringResource(R.string.movement_line_item_amount)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
        }
        if (sum != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.movement_line_item_total), style = MaterialTheme.typography.bodyMedium)
                Text(lineItemAmount(sum, currency), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            if (amountMinor != null && sum != amountMinor) {
                Text(stringResource(R.string.movement_line_item_mismatch), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(10.dp)).padding(10.dp))
            }
        }
        if (showError) {
            Text(stringResource(R.string.movement_line_item_invalid), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        if (rows.size < MovementLineItem.MAX_ITEMS) {
            TextButton(onClick = onAdd) { Text(stringResource(R.string.movement_line_item_add)) }
        }
    }
}
