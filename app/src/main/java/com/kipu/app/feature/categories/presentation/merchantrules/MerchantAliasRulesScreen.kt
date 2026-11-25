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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Info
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
import androidx.compose.material3.TextButton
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
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.categories.domain.model.MerchantAliasRule
import com.kipu.app.feature.categories.domain.model.MerchantAliasRuleId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.MerchantResultItem
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.ui.component.KipuChipTone
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuStatusChip
import com.kipu.app.ui.component.PlanningNotice
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

@Composable
fun MerchantAliasRulesScreen(
    onNavigateBack: () -> Unit,
    onNavigateToPremium: () -> Unit,
    viewModel: MerchantAliasRulesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    MerchantAliasRulesContent(
        state = state,
        onSourceTextChange = viewModel::onSourceTextChange,
        onMerchantQueryChange = viewModel::onMerchantQueryChange,
        onSelectMerchant = viewModel::onSelectMerchant,
        onConfirmMerchant = viewModel::onConfirmMerchant,
        onSave = viewModel::onSave,
        onEdit = viewModel::onEdit,
        onDelete = viewModel::onDelete,
        onCancelEdit = viewModel::onCancelEdit,
        onNavigateBack = onNavigateBack,
        onNavigateToPremium = onNavigateToPremium,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MerchantAliasRulesContent(
    state: MerchantAliasRulesUiState,
    onSourceTextChange: (String) -> Unit,
    onMerchantQueryChange: (String) -> Unit,
    onSelectMerchant: (MerchantCatalogEntry) -> Unit,
    onConfirmMerchant: () -> Unit = {},
    onSave: () -> Unit,
    onEdit: (MerchantAliasRuleId) -> Unit = {},
    onDelete: (MerchantAliasRuleId) -> Unit,
    onCancelEdit: () -> Unit = {},
    onNavigateBack: () -> Unit = {},
    onNavigateToPremium: () -> Unit = {},
) {
    val colors = rememberCalmEmeraldColors()
    val animationDuration = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) 0 else 160
    }
    var ruleDetailsExpanded by rememberSaveable { mutableStateOf(false) }
    var rulesSectionExpanded by rememberSaveable { mutableStateOf(true) }
    var expandedRuleIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val activeRules = remember(state.rules) { state.rules.filter { it.deletedAt == null } }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text("Reglas de alias", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceCard),
            )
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
            if (!state.isPremiumVerified && state.editingRule == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.surfaceCard,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.incomeBorder),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            KipuIconTile(
                                icon = Icons.Default.WorkspacePremium,
                                background = colors.incomeBg,
                                tint = colors.primaryDeep,
                                size = 38.dp,
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "PREMIUM",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryDeep,
                                )
                                Text(
                                    "Automatiza tus comercios frecuentes",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText,
                                )
                            }
                        }
                        Text(
                            "Crea reglas de alias con Premium. Tus movimientos confirmados nunca cambian.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryMuted,
                        )
                        Button(
                            onClick = onNavigateToPremium,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Ver Premium")
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.borderSubtle),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KipuIconTile(
                                icon = Icons.Default.Link,
                                background = colors.incomeBg,
                                tint = colors.primaryDeep,
                                size = 36.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    if (state.editingRule == null) "Nueva regla" else "Editar regla",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText,
                                )
                                Text(
                                    "Reconoce comercios con el texto exacto de la operación",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryMuted,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = state.sourceText,
                            onValueChange = onSourceTextChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Texto fuente exacto") },
                            supportingText = { Text("Se normalizan mayúsculas, tildes y espacios.") },
                            minLines = 1,
                            maxLines = 2,
                            shape = RoundedCornerShape(12.dp),
                        )

                        if (state.selectedMerchant == null) {
                            OutlinedTextField(
                                value = state.merchantQuery,
                                onValueChange = onMerchantQueryChange,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("Buscar comercio canónico") },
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

                            state.merchants.take(5).forEach { merchant ->
                                MerchantResultItem(
                                    entry = merchant,
                                    onClick = { onSelectMerchant(merchant) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { role = Role.Button },
                                    isSelected = state.candidateMerchant?.id == merchant.id,
                                )
                            }

                            state.candidateMerchant?.let { candidate ->
                                OutlinedButton(
                                    onClick = onConfirmMerchant,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Seleccionar ${candidate.name}")
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = state.selectedMerchant != null,
                            enter = fadeIn(tween(animationDuration)) + expandVertically(tween(animationDuration)),
                            exit = fadeOut(tween(animationDuration)) + shrinkVertically(tween(animationDuration)),
                        ) {
                            state.selectedMerchant?.let { merchant ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.pillTrack.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, colors.borderSubtle),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        MerchantAvatar(
                                            drawableId = MerchantLogoDrawables.resolve(merchant.logoKey),
                                            remoteLogoUrl = merchant.logoUrl,
                                            remoteDarkLogoUrl = merchant.logoDarkUrl,
                                            profile = getMerchantVisualProfile(merchant.name, merchant.brandColor),
                                            size = 38.dp,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Comercio confirmado",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.secondaryMuted,
                                            )
                                            Text(
                                                "Comercio canónico: ${merchant.name}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.primaryText,
                                            )
                                        }
                                        TextButton(onClick = { onMerchantQueryChange("") }) {
                                            Text("Cambiar")
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            onClick = { ruleDetailsExpanded = !ruleDetailsExpanded },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("alias_rule_details_toggle")
                                .semantics {
                                    role = Role.Button
                                    stateDescription = if (ruleDetailsExpanded) "Expandido" else "Contraído"
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = colors.pillTrack.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, colors.borderSubtle),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KipuIconTile(
                                    icon = Icons.Outlined.Info,
                                    background = colors.surfaceCard,
                                    tint = colors.primaryDeep,
                                    size = 32.dp,
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        "Cómo funcionan las reglas",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryText,
                                    )
                                    Text(
                                        "Ejemplos y coincidencias exactas",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.secondaryMuted,
                                    )
                                }
                                Icon(
                                    if (ruleDetailsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = colors.secondaryMuted,
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = ruleDetailsExpanded,
                            enter = fadeIn(tween(animationDuration)) + expandVertically(tween(animationDuration)),
                            exit = fadeOut(tween(animationDuration)) + shrinkVertically(tween(animationDuration)),
                        ) {
                            Column(
                                modifier = Modifier.testTag("alias_rule_details"),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("Ejemplos de reglas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Si creas estas reglas, cada texto normalizado reconocerá el comercio que elegiste.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryMuted,
                                )
                                AliasNormalizationExample(" Izipay* TÁMBO ", "Tambo", "ic_merchant_tambo")
                                AliasNormalizationExample("  BEMBOS  ", "Bembos", "ic_merchant_bembos")
                                PlanningNotice(
                                    title = "1. Se normaliza el texto",
                                    message = "Se unifican mayúsculas, tildes y espacios. La puntuación se conserva y el texto original permanece separado.",
                                )
                                PlanningNotice(
                                    title = "2. Coincidencia exacta",
                                    message = "Si el texto normalizado coincide exactamente con tu regla y el comercio está activo, se reconoce ese comercio.",
                                )
                                PlanningNotice(
                                    title = "Sin coincidencia",
                                    message = "El alias no asigna un comercio. El texto fuente se conserva para revisión.",
                                )
                                PlanningNotice(
                                    title = "Conflicto entre reglas",
                                    message = "Si el mismo texto normalizado apunta a comercios distintos, se requiere revisión manual.",
                                    isError = true,
                                )
                                Text(
                                    "Si Premium o el consentimiento no están vigentes, puedes registrar el movimiento manualmente.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryMuted,
                                )
                            }
                        }

                        Button(
                            onClick = onSave,
                            enabled = !state.isSaving && state.sourceText.isNotBlank() && state.selectedMerchant != null &&
                                (state.isPremiumVerified || state.editingRule != null),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (state.editingRule == null) "Guardar alias" else "Guardar cambios")
                        }

                        if (state.editingRule != null) {
                            OutlinedButton(
                                onClick = onCancelEdit,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Cancelar edición")
                            }
                        }

                        state.message?.let { message ->
                            Text(
                                message,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = if (message.contains("no pudo", ignoreCase = true) || message.contains("no se pudo", ignoreCase = true)) {
                                    colors.expenseText
                                } else {
                                    colors.secondaryMuted
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            // Collapsible "Tus reglas" section + collapsible individual rule rows with canonical merchant logo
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
                            .clickable(role = Role.Button) { rulesSectionExpanded = !rulesSectionExpanded }
                            .semantics { stateDescription = if (rulesSectionExpanded) "Expandido" else "Contraído" }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("alias_rules_section_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        KipuIconTile(
                            icon = Icons.Default.AutoAwesome,
                            background = colors.incomeBg,
                            tint = colors.primaryDeep,
                            size = 36.dp,
                        )
                        Text(
                            "Tus reglas",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText,
                        )
                        Surface(shape = CircleShape, color = colors.pillTrack) {
                            Text(
                                "${activeRules.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.secondaryMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Icon(
                            if (rulesSectionExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (rulesSectionExpanded) "Contraer sección Tus reglas" else "Expandir sección Tus reglas",
                            tint = colors.secondaryMuted,
                        )
                    }

                    AnimatedVisibility(
                        visible = rulesSectionExpanded,
                        enter = fadeIn(tween(animationDuration)) + expandVertically(tween(animationDuration)),
                        exit = fadeOut(tween(animationDuration)) + shrinkVertically(tween(animationDuration)),
                    ) {
                        Column {
                            HorizontalDivider(color = colors.borderSubtle)
                            if (activeRules.isEmpty()) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        "Sin reglas de alias aún",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryText,
                                    )
                                    Text(
                                        "Crea una regla para reconocer textos como Starbucks, Bembos, Tambo o Rappi y elegir su comercio canónico.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.secondaryMuted,
                                    )
                                    Text(
                                        "Solo se aplicará a operaciones futuras.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.secondaryMuted,
                                    )
                                }
                            } else {
                                activeRules.forEachIndexed { index, rule ->
                                    if (index > 0) {
                                        HorizontalDivider(Modifier.padding(start = 64.dp), color = colors.borderSubtle)
                                    }
                                    val merchant = state.catalog.firstOrNull { it.id == rule.merchantId }
                                    val isExpanded = rule.id.value in expandedRuleIds
                                    AliasRuleCollapsibleRow(
                                        rule = rule,
                                        merchant = merchant,
                                        expanded = isExpanded,
                                        animationDuration = animationDuration,
                                        onToggle = {
                                            expandedRuleIds = if (isExpanded) {
                                                ArrayList(expandedRuleIds - rule.id.value)
                                            } else {
                                                ArrayList(expandedRuleIds + rule.id.value)
                                            }
                                        },
                                        onEdit = { onEdit(rule.id) },
                                        onDelete = { onDelete(rule.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AliasNormalizationExample(original: String, merchantName: String, logoKey: String) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.pillTrack.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.borderSubtle),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Nombre original", style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
            Text("«$original»", style = MaterialTheme.typography.bodySmall, color = colors.primaryText)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Se normaliza como",
                    tint = colors.primaryDeep,
                    modifier = Modifier.size(16.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("Nombre normalizado", style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
                    Text(
                        MerchantAliasRules.normalize(original),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primaryText,
                    )
                }
            }
            HorizontalDivider(color = colors.borderSubtle)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                MerchantAvatar(
                    drawableId = MerchantLogoDrawables.resolve(logoKey),
                    remoteLogoUrl = null,
                    profile = getMerchantVisualProfile(merchantName),
                    size = 36.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("Comercio canónico de ejemplo", style = MaterialTheme.typography.labelSmall, color = colors.secondaryMuted)
                    Text(merchantName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.primaryText)
                }
            }
        }
    }
}

@Composable
private fun AliasRuleCollapsibleRow(
    rule: MerchantAliasRule,
    merchant: MerchantCatalogEntry?,
    expanded: Boolean,
    animationDuration: Int,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    val merchantName = merchant?.name ?: "Comercio del catálogo"
    val needsAttention = rule.syncState.name == "CONFLICT" || rule.syncState.name == "FAILED"

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag("alias_rule_row_${rule.id.value}"),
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
                    rule.normalizedPattern,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    merchantName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!expanded && needsAttention) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(colors.expenseCoral, CircleShape),
                )
            }
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Contraer regla" else "Expandir regla",
                tint = colors.secondaryMuted,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(animationDuration)) + expandVertically(tween(animationDuration)),
            exit = fadeOut(tween(animationDuration)) + shrinkVertically(tween(animationDuration)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 64.dp, end = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KipuStatusChip(
                    text = syncStateLabel(rule.syncState.name),
                    tone = syncStateTone(rule.syncState.name),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Editar", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.expenseBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = colors.expenseText,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Eliminar", style = MaterialTheme.typography.labelLarge, color = colors.expenseText)
                    }
                }
            }
        }
    }
}

private fun syncStateLabel(value: String): String = when (value) {
    "SYNCED" -> "Sincronizado"
    "CONFLICT" -> "Requiere revisión"
    "FAILED" -> "Sin sincronizar; intenta de nuevo"
    else -> "Pendiente de sincronización"
}

private fun syncStateTone(value: String): KipuChipTone = when (value) {
    "SYNCED" -> KipuChipTone.POSITIVE
    "CONFLICT", "FAILED" -> KipuChipTone.DANGER
    else -> KipuChipTone.WARNING
}
