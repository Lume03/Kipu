package com.kipu.app.feature.categories.presentation.merchantrules

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantCategoryPreference
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.MerchantResultItem
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.feature.movements.presentation.PastelCategoryPickerBottomSheet
import com.kipu.app.feature.movements.presentation.PastelDesignTokens
import com.kipu.app.feature.movements.presentation.resolveCatalogIcon
import com.kipu.app.ui.component.KipuFieldRow
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

@Composable
fun MerchantCategoryPreferenceScreen(
    onNavigateBack: () -> Unit,
    viewModel: MerchantCategoryPreferenceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    MerchantCategoryPreferenceContent(
        state = state,
        onMerchantQueryChange = viewModel::onMerchantQueryChange,
        onSelectMerchant = viewModel::onSelectMerchant,
        onSelectCategory = viewModel::onSelectCategory,
        onSave = viewModel::onSave,
        onClear = viewModel::onClear,
        onNavigateBack = onNavigateBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MerchantCategoryPreferenceContent(
    state: MerchantCategoryPreferenceUiState,
    onMerchantQueryChange: (String) -> Unit = {},
    onSelectMerchant: (MerchantCatalogEntry) -> Unit,
    onSelectCategory: (CategoryId) -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit,
    onNavigateBack: () -> Unit = {},
) {
    val colors = rememberCalmEmeraldColors()
    val animationDuration = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) 0 else 160
    }
    val selectedCategory = state.eligibleCategories.firstOrNull { it.category.id == state.selectedCategoryId }?.option
    val selectedCategoryIsEligible = selectedCategory != null
    var showCategoryPicker by rememberSaveable(state.selectedMerchant?.id?.value) { mutableStateOf(false) }
    var savedPreferencesExpanded by rememberSaveable { mutableStateOf(true) }

    val activePreferences = remember(state.allPreferences, state.ownerId) {
        state.allPreferences.filter { it.deletedAt == null && (state.ownerId == null || it.ownerId == state.ownerId) }
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text("Categoría por comercio", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceCard),
            )
        },
        bottomBar = {
            if (state.selectedMerchant != null) {
                Surface(color = colors.surfaceCard, shadowElevation = 8.dp) {
                    Button(
                        onClick = onSave,
                        enabled = !state.isSaving && selectedCategoryIsEligible && !state.needsNewChoice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .navigationBarsPadding()
                            .imePadding()
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(if (state.isSaving) "Guardando…" else "Guardar preferencia")
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "Disponible también en Free.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
                Text(
                    "Solo afecta operaciones futuras.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.borderSubtle),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        KipuIconTile(
                            icon = Icons.Default.Storefront,
                            background = colors.incomeBg,
                            tint = colors.primaryDeep,
                            size = 38.dp,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                "1. Elige un comercio",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText,
                            )
                            Text(
                                "Elige la primera sugerencia para tus próximos movimientos",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryMuted,
                            )
                        }
                    }

                    if (state.selectedMerchant == null) {
                        OutlinedTextField(
                            value = state.merchantQuery,
                            onValueChange = onMerchantQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Buscar en el catálogo") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.merchantQuery.isNotEmpty()) {
                                    IconButton(onClick = { onMerchantQueryChange("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Limpiar búsqueda")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                        )
                    }

                    if (state.selectedMerchant == null) {
                        state.merchants.take(5).forEach { merchant ->
                            MerchantResultItem(
                                entry = merchant,
                                onClick = { onSelectMerchant(merchant) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { role = Role.Button },
                            )
                        }
                    }

                    if (state.selectedMerchant == null && state.merchantQuery.isNotBlank() && state.merchants.isEmpty()) {
                        Text(
                            "No encontramos comercios activos. Revisa el nombre e inténtalo otra vez.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryMuted,
                        )
                    }

                    AnimatedVisibility(
                        visible = state.selectedMerchant != null,
                        enter = fadeIn(tween(animationDuration)) + expandVertically(tween(animationDuration)),
                        exit = fadeOut(tween(animationDuration)) + shrinkVertically(tween(animationDuration)),
                    ) {
                        state.selectedMerchant?.let { merchant ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.pillTrack.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, colors.borderSubtle),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MerchantAvatar(
                                        drawableId = MerchantLogoDrawables.resolve(merchant.logoKey),
                                        remoteLogoUrl = merchant.logoUrl,
                                        remoteDarkLogoUrl = merchant.logoDarkUrl,
                                        profile = getMerchantVisualProfile(merchant.name, merchant.brandColor),
                                        size = 40.dp,
                                    )
                                    Text(
                                        "${merchant.name} ✓",
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryText,
                                    )
                                    OutlinedButton(
                                        onClick = { onMerchantQueryChange("") },
                                        modifier = Modifier.heightIn(min = 42.dp),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text("Cambiar")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = state.selectedMerchant != null,
                enter = fadeIn(tween(animationDuration)) + expandVertically(tween(animationDuration)),
                exit = fadeOut(tween(animationDuration)) + shrinkVertically(tween(animationDuration)),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KipuIconTile(
                                icon = Icons.Default.Category,
                                background = colors.incomeBg,
                                tint = colors.primaryDeep,
                                size = 38.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    "2. Elige una categoría",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText,
                                )
                                Text(
                                    "Solo categorías activas, compatibles y habilitadas en tu plan",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryMuted,
                                )
                            }
                        }

                        val categoryLabel = selectedCategory?.displayName?.replace(" > ", " › ")
                        val categoryColors = PastelDesignTokens.resolvePastelToken(
                            selectedCategory?.name.orEmpty(),
                            selectedCategory?.icon.orEmpty(),
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.pillTrack.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, colors.borderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            KipuFieldRow(
                                icon = resolveCatalogIcon(selectedCategory?.icon ?: "category"),
                                iconBg = categoryColors.containerColor,
                                iconTint = categoryColors.contentColor,
                                label = "Categoría",
                                value = categoryLabel ?: "Elige una categoría",
                                valueMuted = selectedCategory == null,
                                onClick = { showCategoryPicker = true },
                                tag = "merchant_category_picker_open",
                                description = "Categoría: ${categoryLabel ?: "sin elegir"}. Cambiar categoría",
                            )
                        }

                        if (state.eligibleCategories.isEmpty()) {
                            Text(
                                "No hay categorías elegibles. Activa una categoría disponible o elige otro comercio más tarde.",
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.expenseText,
                            )
                        }

                        if (state.existingPreference != null) {
                            OutlinedButton(
                                onClick = onClear,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.expenseBorder),
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = colors.expenseText,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Eliminar preferencia", color = colors.expenseText)
                            }
                        }

                        state.message?.let { message ->
                            Text(
                                message,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (message.contains("no se pudo", ignoreCase = true) || message.contains("ya no está disponible", ignoreCase = true)) {
                                    colors.expenseText
                                } else {
                                    colors.secondaryMuted
                                },
                            )
                        }
                    }
                }
            }

            if (activePreferences.isNotEmpty()) {
                SavedMerchantPreferencesSection(
                    preferences = activePreferences,
                    catalog = state.catalog,
                    eligibleCategories = state.eligibleCategories,
                    selectedMerchantId = state.selectedMerchant?.id,
                    expanded = savedPreferencesExpanded,
                    onToggleExpanded = { savedPreferencesExpanded = !savedPreferencesExpanded },
                    onSelectMerchant = onSelectMerchant,
                    animationDuration = animationDuration,
                )
            }

            Text(
                "La preferencia se ofrece como primera sugerencia. Si una categoría deja de ser válida, tendrás que elegir otra antes de continuar.",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryMuted,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (showCategoryPicker && state.selectedMerchant != null) {
        PastelCategoryPickerBottomSheet(
            categories = state.eligibleCategories.map { it.option },
            selectedCategoryId = state.selectedCategoryId?.value,
            onSelect = { option ->
                onSelectCategory(CategoryId(option.id))
                showCategoryPicker = false
            },
            onCreateCategory = { _, _, _, _, _ -> Result.failure(UnsupportedOperationException()) },
            onDismiss = { showCategoryPicker = false },
            directSelectionMode = true,
            allowCreate = false,
            title = "Elige una categoría",
            subtitle = "Kipu la usará para este comercio en tus próximos movimientos",
        )
    }
}

@Composable
private fun SavedMerchantPreferencesSection(
    preferences: List<MerchantCategoryPreference>,
    catalog: List<MerchantCatalogEntry>,
    eligibleCategories: List<MerchantCategoryChoice>,
    selectedMerchantId: com.kipu.app.feature.categories.domain.model.MerchantId?,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectMerchant: (MerchantCatalogEntry) -> Unit,
    animationDuration: Int,
) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable(role = Role.Button, onClick = onToggleExpanded)
                    .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("saved_merchant_preferences_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                KipuIconTile(
                    icon = Icons.Outlined.Bookmarks,
                    background = colors.incomeBg,
                    tint = colors.primaryDeep,
                    size = 36.dp,
                )
                Text(
                    "Preferencias guardadas",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.primaryText,
                )
                Surface(shape = CircleShape, color = colors.pillTrack) {
                    Text(
                        "${preferences.size}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.secondaryMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = colors.secondaryMuted,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(animationDuration)) + expandVertically(tween(animationDuration)),
                exit = fadeOut(tween(animationDuration)) + shrinkVertically(tween(animationDuration)),
            ) {
                Column {
                    HorizontalDivider(color = colors.borderSubtle)
                    preferences.forEachIndexed { index, pref ->
                        if (index > 0) {
                            HorizontalDivider(Modifier.padding(start = 64.dp), color = colors.borderSubtle)
                        }
                        val merchant = catalog.firstOrNull { it.id == pref.merchantId }
                        val merchantName = merchant?.name ?: "Comercio del catálogo"
                        val categoryChoice = eligibleCategories.firstOrNull { it.category.id == pref.categoryId }
                        val categoryLabel = categoryChoice?.displayName?.replace(" > ", " › ") ?: "Categoría por actualizar"
                        val isSelected = selectedMerchantId == pref.merchantId
                        val categoryColors = PastelDesignTokens.resolvePastelToken(
                            categoryChoice?.option?.name.orEmpty(),
                            categoryChoice?.option?.icon.orEmpty(),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .clickable(enabled = merchant != null, role = Role.Button) {
                                    merchant?.let(onSelectMerchant)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("saved_preference_${pref.merchantId.value}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            MerchantAvatar(
                                drawableId = MerchantLogoDrawables.resolve(merchant?.logoKey),
                                remoteLogoUrl = merchant?.logoUrl,
                                remoteDarkLogoUrl = merchant?.logoDarkUrl,
                                profile = getMerchantVisualProfile(merchantName, merchant?.brandColor),
                                size = 38.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    merchantName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (categoryChoice != null) {
                                        Icon(
                                            imageVector = resolveCatalogIcon(categoryChoice.option.icon),
                                            contentDescription = null,
                                            tint = categoryColors.contentColor,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                    Text(
                                        categoryLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (categoryChoice != null) colors.secondaryMuted else colors.expenseText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = if (isSelected) colors.primaryDeep else colors.secondaryMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
