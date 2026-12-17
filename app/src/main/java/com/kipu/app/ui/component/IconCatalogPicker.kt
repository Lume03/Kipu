package com.kipu.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import androidx.compose.material.icons.filled.GridView
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kipu.app.ui.theme.KipuTheme
import com.kipu.app.ui.theme.KipuThemePreviews
import com.kipu.app.ui.theme.rememberKipuColors

/**
 * Shared full-screen icon catalog picker used by Goals, Budgets, and Categories.
 * Uses [KipuFullScreenPage] so it never stacks a sheet over another sheet (e.g. inside
 * CategoryFormDialog) and gives full room for search, category chips, and adaptive grid
 * on small screens and large font scales.
 */
@Composable
fun KipuIconCatalogPicker(
    initialIconKey: String,
    onConfirmIcon: (String) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Catálogo de iconos",
    subtitle: String = "Elige un icono",
) {
    val colors = rememberKipuColors()
    val fontScale = LocalDensity.current.fontScale
    val useLargeCells = fontScale >= 1.3f
    val stackActions = fontScale >= 1.8f

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(ICON_CATALOG_ALL_CATEGORY) }
    var tempSelectedKey by rememberSaveable(initialIconKey) { mutableStateOf(initialIconKey) }

    val filteredIcons = remember(searchQuery, selectedCategory) {
        filterKipuIcons(query = searchQuery, category = selectedCategory)
    }
    val hasMatchesInAllCategories = remember(filteredIcons.isEmpty(), searchQuery, selectedCategory) {
        filteredIcons.isEmpty() &&
            selectedCategory != ICON_CATALOG_ALL_CATEGORY &&
            searchQuery.isNotBlank() &&
            filterKipuIcons(query = searchQuery, category = ICON_CATALOG_ALL_CATEGORY).isNotEmpty()
    }
    val selectedItem = remember(tempSelectedKey) { findKipuIconItem(tempSelectedKey) }
    val selectedIconVector = selectedItem?.icon ?: resolveKipuIcon(tempSelectedKey)
    val selectedLabel = selectedItem?.label ?: "Icono actual"
    val selectedCategoryLabel = selectedItem?.category ?: "Icono personalizado"

    KipuFullScreenPage(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        modifier = Modifier.testTag("icon_catalog_picker"),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.inkPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("icon_catalog_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cerrar",
                    tint = colors.inkSecondary,
                )
            }
        }

        // Search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .heightIn(min = 48.dp)
                .testTag("icon_catalog_search_input"),
            placeholder = {
                Text(
                    text = "Buscar: comida, luz, viaje, BCP...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Limpiar búsqueda",
                            tint = colors.inkSecondary,
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surface,
                unfocusedContainerColor = colors.surfaceVariant,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.border,
                focusedTextColor = colors.inkPrimary,
                unfocusedTextColor = colors.inkPrimary,
            ),
        )

        // Category filter: one button that opens a sheet, as in other modules.
        var showCategorySheet by rememberSaveable { mutableStateOf(false) }
        val categoryTint = rememberCalmEmeraldColors().primaryDeep
        val categoryOptions = remember(categoryTint) {
            KipuIconCategories.map { category ->
                val categoryIcon = if (category == ICON_CATALOG_ALL_CATEGORY) {
                    Icons.Default.GridView
                } else {
                    filterKipuIcons(query = "", category = category).firstOrNull()?.icon ?: Icons.Default.GridView
                }
                FilterOption(category, category, categoryIcon, categoryTint, "icon_category_option_$category")
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OptionFilterButton(
                label = if (selectedCategory == ICON_CATALOG_ALL_CATEGORY) "Categoría" else selectedCategory,
                active = selectedCategory != ICON_CATALOG_ALL_CATEGORY,
                description = "Filtrar iconos por categoría: $selectedCategory",
                onClick = { showCategorySheet = true },
                modifier = Modifier.testTag("icon_category_filter"),
            )
            Text(
                text = "${filteredIcons.size} iconos",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
                maxLines = 1,
            )
        }
        if (showCategorySheet) {
            OptionFilterSheet(
                title = "Categoría de iconos",
                options = categoryOptions,
                selected = selectedCategory,
                onSelect = {
                    selectedCategory = it
                    showCategorySheet = false
                },
                onDismiss = { showCategorySheet = false },
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Adaptive icon grid or empty state
        if (filteredIcons.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No encontramos iconos para \"$searchQuery\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (hasMatchesInAllCategories) {
                    OutlinedButton(
                        onClick = { selectedCategory = ICON_CATALOG_ALL_CATEGORY },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.border),
                    ) {
                        Text(
                            text = "Buscar en Todos",
                            color = colors.primaryText,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, colors.border),
                    ) {
                        Text(
                            text = "Limpiar búsqueda",
                            color = colors.primaryText,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (useLargeCells) 104.dp else 76.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("icon_catalog_grid"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredIcons, key = { it.key }) { item ->
                    val isSelected = tempSelectedKey.equals(item.key, ignoreCase = true) ||
                        (selectedItem != null && selectedItem.key == item.key)
                    val tileShape = RoundedCornerShape(12.dp)
                    val contentTint = if (isSelected) colors.onPrimaryContainer else colors.inkPrimary
                    val labelTint = if (isSelected) colors.onPrimaryContainer else colors.inkSecondary

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 84.dp)
                            .clip(tileShape)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) colors.primary else colors.border,
                                shape = tileShape,
                            )
                            .background(if (isSelected) colors.primaryContainer else colors.surface)
                            .clickable(role = Role.RadioButton) { tempSelectedKey = item.key }
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                            }
                            .padding(horizontal = 6.dp, vertical = 10.dp)
                            .testTag("icon_item_${item.key}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = contentTint,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        // Single-word labels shrink to one line instead of breaking mid-word.
                        val singleWord = !item.label.contains(' ')
                        val labelStyle = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = labelTint,
                            textAlign = TextAlign.Center,
                        )
                        BasicText(
                            text = item.label,
                            style = labelStyle,
                            maxLines = if (singleWord) 1 else 2,
                            softWrap = !singleWord,
                            overflow = TextOverflow.Ellipsis,
                            autoSize = if (singleWord) {
                                TextAutoSize.StepBased(
                                    minFontSize = 8.sp,
                                    maxFontSize = labelStyle.fontSize,
                                    stepSize = 0.25.sp,
                                )
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        // Bottom preview & actions
        Surface(
            color = colors.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = colors.border)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Selected preview card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceVariant)
                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("icon_catalog_preview"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = selectedIconVector,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Icono seleccionado: $selectedLabel",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.inkPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Categoría: $selectedCategoryLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Actions
                    if (stackActions) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { onConfirmIcon(tempSelectedKey) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("icon_catalog_confirm_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                ),
                            ) {
                                Text(
                                    text = "Confirmar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("icon_catalog_cancel_button"),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, colors.border),
                            ) {
                                Text(
                                    text = "Cancelar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.inkPrimary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("icon_catalog_cancel_button"),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, colors.border),
                            ) {
                                Text(
                                    text = "Cancelar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.inkPrimary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                )
                            }
                            Button(
                                onClick = { onConfirmIcon(tempSelectedKey) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("icon_catalog_confirm_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primary,
                                    contentColor = colors.onPrimary,
                                ),
                            ) {
                                Text(
                                    text = "Confirmar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@KipuThemePreviews
@Composable
private fun KipuIconCatalogPickerPreview() = KipuTheme {
    KipuIconCatalogPicker(
        initialIconKey = "savings",
        subtitle = "Elige el icono para tu meta",
        onConfirmIcon = {},
        onDismiss = {},
    )
}
