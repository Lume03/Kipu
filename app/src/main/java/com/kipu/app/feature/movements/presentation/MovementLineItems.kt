package com.kipu.app.feature.movements.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.ui.component.KipuBottomSheet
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
private fun LineItemColumns(
    description: String,
    quantity: String,
    amount: String,
    heading: Boolean = false,
    editIcon: (@Composable () -> Unit)? = null,
) {
    val colors = rememberCalmEmeraldColors()
    val style = if (heading) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val color = if (heading) colors.secondaryMuted else colors.primaryText
    val numberStyle = style.copy(fontFeatureSettings = "tnum")
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(description, Modifier.weight(1f), style = style, color = color,
            maxLines = if (editIcon == null) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        Text(quantity, Modifier.weight(0.42f), style = numberStyle, color = color, textAlign = TextAlign.End)
        Text(amount, Modifier.weight(0.72f), style = numberStyle, color = color, textAlign = TextAlign.End)
        editIcon?.invoke()
    }
}

@Composable
internal fun lineItemAmount(minor: Long, currency: String): String =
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
    showTitle: Boolean = true,
) {
    val colors = rememberCalmEmeraldColors()
    val valid = remember(rows) { rows.map(MovementLineItemInput::toItem) }
    val sum = valid.filterNotNull().takeIf { it.isNotEmpty() && it.size == rows.size }?.sumOf { it.amountMinor }
    var editingIndex by rememberSaveable { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) {
            Text(stringResource(R.string.movement_line_items), style = MaterialTheme.typography.titleSmall)
        }
        if (rows.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Box(Modifier.padding(vertical = 10.dp)) {
                        LineItemColumns(
                            stringResource(R.string.movement_line_item_description),
                            stringResource(R.string.movement_line_item_quantity),
                            stringResource(R.string.movement_line_item_amount),
                            heading = true,
                            editIcon = { Spacer(Modifier.size(18.dp)) },
                        )
                    }
                    for ((index, row) in rows.withIndex()) {
                        val editing = editingIndex == index
                        HorizontalDivider(color = colors.borderSubtle)
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .clickable { editingIndex = if (editing) -1 else index }
                                .heightIn(min = 48.dp)
                                .padding(vertical = 6.dp)
                                .testTag("movement_line_item_row_$index"),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            LineItemColumns(
                                row.description.ifBlank { stringResource(R.string.movement_line_item_new) },
                                row.quantity.ifBlank { "?" },
                                row.amountMinor()?.let { lineItemAmount(it, currency) } ?: "?",
                                editIcon = {
                                    Icon(
                                        if (editing) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = if (showError && valid[index] == null) colors.expenseText else colors.secondaryMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        }
                        if (editing) {
                            LineItemFields(
                                row,
                                isInvalid = showError && valid[index] == null,
                                onChange = { onChange(index, it) },
                                onRemove = { editingIndex = -1; onRemove(index) },
                                onDone = { editingIndex = -1 },
                            )
                        }
                    }
                    if (sum != null) {
                        HorizontalDivider(color = colors.borderSubtle)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.movement_line_item_total), Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge)
                            Text(lineItemAmount(sum, currency), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
        if (sum != null && amountMinor != null && sum != amountMinor) {
            Row(
                Modifier.padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = colors.warningText,
                    modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.movement_line_item_mismatch), style = MaterialTheme.typography.bodySmall,
                    color = colors.warningText)
            }
        }
        if (showError) {
            Text(stringResource(R.string.movement_line_item_invalid), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
        if (rows.size < MovementLineItem.MAX_ITEMS) {
            TextButton(onClick = { editingIndex = rows.size; onAdd() }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.movement_line_item_add))
            }
        }
    }
}

@Composable
private fun LineItemFields(
    row: MovementLineItemInput,
    isInvalid: Boolean,
    onChange: (MovementLineItemInput) -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
) {
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { bringIntoView.bringIntoView() }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView).padding(bottom = 4.dp)) {
        OutlinedTextField(
            row.description, { onChange(row.copy(description = it.take(240))) },
            modifier = Modifier.fillMaxWidth().testTag("movement_line_item_description"),
            label = { Text(stringResource(R.string.movement_line_item_description)) },
            singleLine = true, isError = isInvalid,
        )
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                row.quantity, { onChange(row.copy(quantity = it.take(16))) }, Modifier.weight(0.8f),
                label = { Text(stringResource(R.string.movement_line_item_quantity)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            OutlinedTextField(
                row.amount, { onChange(row.copy(amount = it.take(16))) }, Modifier.weight(1f),
                label = { Text(stringResource(R.string.movement_line_item_amount)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                visualTransformation = if (LocalBalanceMasked.current) PasswordVisualTransformation() else VisualTransformation.None,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.movement_line_item_remove))
            }
            TextButton(onClick = onDone) { Text(stringResource(R.string.movement_line_item_done)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MovementProductsSheet(
    rows: List<MovementLineItemInput>,
    amountMinor: Long?,
    currency: String,
    onChange: (List<MovementLineItemInput>) -> Unit,
    onDismiss: () -> Unit,
) {
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("editor_products_sheet").imePadding(),
        header = {
            Text(
                stringResource(R.string.movement_line_item_edit),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        footer = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            ) { Text(stringResource(R.string.movement_line_item_back)) }
        },
    ) {
        Box(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            MovementLineItemsEditor(
                rows = rows,
                amountMinor = amountMinor,
                currency = currency,
                showError = rows.any { it.toItem() == null },
                onAdd = { onChange(rows + MovementLineItemInput()) },
                onChange = { index, item -> onChange(rows.toMutableList().apply { set(index, item) }) },
                onRemove = { index -> onChange(rows.filterIndexed { position, _ -> position != index }) },
                showTitle = false,
            )
        }
    }
}
