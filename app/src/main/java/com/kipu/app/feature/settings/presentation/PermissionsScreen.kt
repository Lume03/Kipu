package com.kipu.app.feature.settings.presentation

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.feature.settings.domain.model.ConsentState
import com.kipu.app.feature.settings.domain.model.DeviceAuthorization
import com.kipu.app.feature.settings.domain.model.PermissionSource
import com.kipu.app.ui.component.KipuChipTone
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuStatusChip
import com.kipu.app.ui.theme.KipuTheme
import com.kipu.app.ui.theme.KipuThemePreviews
import com.kipu.app.ui.theme.rememberCalmEmeraldColors

internal enum class PermissionStatusKind {
    ACTIVE,
    NEEDS_PERMISSION,
    PREMIUM_REQUIRED,
    INACTIVE,
}

internal enum class PermissionTrailingControl {
    SWITCH,
    STATUS_CHIP,
}

internal data class PermissionStatusSpec(
    val kind: PermissionStatusKind,
    val label: String,
    val tone: KipuChipTone,
    val trailingControl: PermissionTrailingControl,
    val showEnableAction: Boolean,
    val showSettingsAction: Boolean,
    val showRevokeAction: Boolean,
)

internal fun resolvePermissionStatus(
    item: PermissionItemUiState,
    isPremiumUser: Boolean,
): PermissionStatusSpec {
    val requiresPremiumUpgrade = item.requiresPremium && !isPremiumUser
    val needsDevicePermission = item.needsAndroidActivation || (
        item.source == PermissionSource.OWN_NOTIFICATIONS &&
            item.consentState == ConsentState.GRANTED &&
            item.deviceAuth != DeviceAuthorization.GRANTED
        )
    return when {
        requiresPremiumUpgrade -> PermissionStatusSpec(
            kind = PermissionStatusKind.PREMIUM_REQUIRED,
            label = "Premium",
            tone = KipuChipTone.NEUTRAL,
            trailingControl = PermissionTrailingControl.STATUS_CHIP,
            showEnableAction = true,
            showSettingsAction = false,
            showRevokeAction = item.consentState == ConsentState.GRANTED,
        )
        needsDevicePermission -> PermissionStatusSpec(
            kind = PermissionStatusKind.NEEDS_PERMISSION,
            label = "Falta permiso",
            tone = KipuChipTone.WARNING,
            trailingControl = PermissionTrailingControl.STATUS_CHIP,
            showEnableAction = false,
            showSettingsAction = true,
            showRevokeAction = item.consentState == ConsentState.GRANTED,
        )
        item.isProcessingAuthorized -> PermissionStatusSpec(
            kind = PermissionStatusKind.ACTIVE,
            label = "Activo",
            tone = KipuChipTone.POSITIVE,
            trailingControl = PermissionTrailingControl.SWITCH,
            showEnableAction = false,
            showSettingsAction = item.source != PermissionSource.YAPE_RECEIPT_OCR,
            showRevokeAction = false,
        )
        else -> PermissionStatusSpec(
            kind = PermissionStatusKind.INACTIVE,
            label = "Inactivo",
            tone = KipuChipTone.NEUTRAL,
            trailingControl = PermissionTrailingControl.SWITCH,
            showEnableAction = false,
            showSettingsAction = item.source != PermissionSource.YAPE_RECEIPT_OCR,
            showRevokeAction = false,
        )
    }
}

internal fun deviceAuthorizationLabel(auth: DeviceAuthorization): String = when (auth) {
    DeviceAuthorization.NOT_APPLICABLE -> "No requiere permiso de Android"
    DeviceAuthorization.GRANTED -> "Concedido en sistema"
    else -> "Desactivado en sistema"
}

internal fun consentStateLabel(state: ConsentState): String =
    if (state == ConsentState.GRANTED) "Consentimiento otorgado" else "Sin consentimiento de cuenta"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(
    viewModel: PermissionsViewModel,
    onNavigateBack: () -> Unit,
    onOpenSettingsIntent: (PermissionSource) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val colors = rememberCalmEmeraldColors()
    var ocrExpandRequest by rememberSaveable { mutableStateOf(0) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refresh()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(state.openSettingsFor) {
        state.openSettingsFor?.let { source ->
            viewModel.onSettingsOpened(source)
            onOpenSettingsIntent(source)
        }
    }

    // OCR local expands inline instead of opening a dialog so all its info and consent live in the row menu.
    LaunchedEffect(state.showRationaleFor) {
        if (state.showRationaleFor == PermissionSource.YAPE_RECEIPT_OCR) {
            ocrExpandRequest += 1
            viewModel.dismissRationale()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Permisos y Automatización",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.primaryText,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = colors.primaryDeep)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PermissionSafetyBanner()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "FUENTES DISPONIBLES",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.secondaryMuted,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .semantics { heading() },
                    )

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surfaceCard,
                        border = BorderStroke(1.dp, colors.borderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            state.items.forEachIndexed { index, item ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 72.dp),
                                        color = colors.borderSubtle,
                                    )
                                }
                                PermissionSourceRow(
                                    item = item,
                                    isPremiumUser = state.isPremiumUser,
                                    onShowRationale = { viewModel.showRationale(item.source) },
                                    onGrantConsent = { viewModel.showRationale(item.source) },
                                    onConfirmInlineConsent = { viewModel.grantConsent(item.source) },
                                    onRevokeConsent = { viewModel.revokeConsent(item.source) },
                                    onOpenSettings = {
                                        viewModel.onSettingsOpened(item.source)
                                        onOpenSettingsIntent(item.source)
                                    },
                                    expandRequest = if (item.source == PermissionSource.YAPE_RECEIPT_OCR) ocrExpandRequest else 0,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Contextual Rationale Sheets (YAPE_RECEIPT_OCR expands inline inside its row menu)
    state.showRationaleFor?.let { source ->
        val item = state.items.find { it.source == source }
        if (item != null && source == PermissionSource.OTHER_APP_NOTIFICATION_CONTENT) {
            com.kipu.app.feature.capture.presentation.CaptureConsentSheet(
                requiresPremium = item.requiresPremium,
                onConsent = { viewModel.grantConsent(source) },
                onDismiss = { viewModel.dismissRationale() },
            )
        } else if (item != null && source == PermissionSource.OWN_NOTIFICATIONS) {
            // KIP-18: visual explainer instead of a plain-text rationale.
            com.kipu.app.feature.notifications.presentation.NotificationsExplainerSheet(
                onEnable = {
                    viewModel.grantConsent(source)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onDismiss = { viewModel.dismissRationale() },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionSourceRow(
    item: PermissionItemUiState,
    isPremiumUser: Boolean,
    onShowRationale: () -> Unit,
    onGrantConsent: () -> Unit,
    onRevokeConsent: () -> Unit,
    onOpenSettings: () -> Unit,
    onConfirmInlineConsent: () -> Unit = {},
    expandRequest: Int = 0,
) {
    val colors = rememberCalmEmeraldColors()
    val scheme = MaterialTheme.colorScheme
    val status = resolvePermissionStatus(item, isPremiumUser)
    val isInlineOcr = item.source == PermissionSource.YAPE_RECEIPT_OCR
    var expanded by rememberSaveable(item.source.name) {
        mutableStateOf(status.kind == PermissionStatusKind.NEEDS_PERMISSION)
    }

    LaunchedEffect(status.kind) {
        if (status.kind == PermissionStatusKind.NEEDS_PERMISSION) {
            expanded = true
        }
    }

    LaunchedEffect(expandRequest) {
        if (expandRequest > 0) {
            expanded = true
        }
    }

    val iconBg = when (status.kind) {
        PermissionStatusKind.ACTIVE -> colors.incomeBg
        PermissionStatusKind.NEEDS_PERMISSION -> colors.warningBg
        PermissionStatusKind.PREMIUM_REQUIRED,
        PermissionStatusKind.INACTIVE,
        -> colors.pillTrack
    }
    val iconTint = when (status.kind) {
        PermissionStatusKind.ACTIVE -> colors.primaryDeep
        PermissionStatusKind.NEEDS_PERMISSION -> colors.warningText
        PermissionStatusKind.PREMIUM_REQUIRED,
        PermissionStatusKind.INACTIVE,
        -> colors.secondaryMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("permission_row_${item.source.name}")
            .semantics {
                contentDescription = "${item.title}. Estado: ${status.label}"
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .testTag("permission_toggle_details_${item.source.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KipuIconTile(
                    icon = item.source.icon(),
                    background = iconBg,
                    tint = iconTint,
                    size = 44.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Text(
                            text = if (expanded) "Ocultar detalles" else "Más info",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primaryDeep,
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = colors.primaryDeep,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            when (status.trailingControl) {
                PermissionTrailingControl.SWITCH -> {
                    val isChecked = status.kind == PermissionStatusKind.ACTIVE
                    Switch(
                        checked = isChecked,
                        onCheckedChange = { checked ->
                            if (checked) {
                                // Require explicit inline confirmation before enabling OCR local.
                                if (isInlineOcr) expanded = true else onGrantConsent()
                            } else {
                                onRevokeConsent()
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onPrimaryDeep,
                            checkedTrackColor = colors.primaryDeep,
                        ),
                        modifier = Modifier
                            .testTag("permission_switch_${item.source.name}")
                            .semantics {
                                contentDescription = if (isChecked) {
                                    "Desactivar ${item.title}"
                                } else {
                                    "Activar ${item.title}"
                                }
                            },
                    )
                }
                PermissionTrailingControl.STATUS_CHIP -> {
                    val isPremium = status.kind == PermissionStatusKind.PREMIUM_REQUIRED
                    KipuStatusChip(
                        text = status.label,
                        tone = status.tone,
                        containerColor = if (isPremium) scheme.primaryContainer else null,
                        contentColor = if (isPremium) scheme.onPrimaryContainer else null,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 3.dp),
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.clickable(role = Role.Button) { expanded = !expanded },
                    )
                }
            }
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (status.kind == PermissionStatusKind.ACTIVE) {
                    KipuStatusChip(
                        text = status.label,
                        tone = KipuChipTone.POSITIVE,
                        contentColor = colors.incomeText,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                if (isInlineOcr) {
                    Text(
                        text = item.rationale,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primaryText,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Dispositivo: ${deviceAuthorizationLabel(item.deviceAuth)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Normal,
                        color = colors.secondaryMuted,
                    )
                    Text(
                        text = "Cuenta: ${consentStateLabel(item.consentState)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Normal,
                        color = colors.secondaryMuted,
                    )
                    if (item.requiresPremium) {
                        Text(
                            text = "Nivel: Requiere Plan Premium",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primaryDeep,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isInlineOcr) {
                        if (!item.isProcessingAuthorized) {
                            Button(
                                onClick = {
                                    expanded = false
                                    onConfirmInlineConsent()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primaryDeep,
                                    contentColor = colors.onPrimaryDeep,
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Text(
                                    text = "Aceptar y Continuar",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            TextButton(
                                onClick = { expanded = false },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Text(
                                    text = "Cerrar",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.secondaryMuted,
                                )
                            }
                        }
                    } else {
                        if (status.showEnableAction) {
                            TextButton(
                                onClick = onGrantConsent,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Text(
                                    text = "Habilitar",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primaryDeep,
                                )
                            }
                        }

                        TextButton(
                            onClick = onShowRationale,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 40.dp),
                        ) {
                            Text(
                                text = "Explicación",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primaryDeep,
                            )
                        }

                        if (status.showSettingsAction) {
                            TextButton(
                                onClick = onOpenSettings,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("permission_open_settings_${item.source.name}")
                                    .semantics {
                                        contentDescription = "Abrir ajustes del sistema"
                                    },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = null,
                                    tint = if (status.kind == PermissionStatusKind.NEEDS_PERMISSION) {
                                        colors.primaryDeep
                                    } else {
                                        colors.secondaryMuted
                                    },
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Abrir ajustes",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (status.kind == PermissionStatusKind.NEEDS_PERMISSION) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Medium
                                    },
                                    color = if (status.kind == PermissionStatusKind.NEEDS_PERMISSION) {
                                        colors.primaryDeep
                                    } else {
                                        colors.secondaryMuted
                                    },
                                )
                            }
                        }

                        if (status.showRevokeAction) {
                            TextButton(
                                onClick = onRevokeConsent,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Text(
                                    text = "Revocar",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.expenseText,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun PermissionSource.icon(): ImageVector = when (this) {
    PermissionSource.OWN_NOTIFICATIONS -> Icons.Outlined.Notifications
    PermissionSource.OTHER_APP_NOTIFICATION_CONTENT -> Icons.Outlined.AccountBalance
    PermissionSource.YAPE_RECEIPT_OCR -> Icons.Outlined.ReceiptLong
}

@Composable
internal fun PermissionSafetyBanner() {
    val colors = rememberCalmEmeraldColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Shield,
            contentDescription = null,
            tint = colors.secondaryMuted,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "Puedes registrar movimientos manualmente sin estos permisos.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryMuted,
        )
    }
}

@KipuThemePreviews
@Composable
private fun PermissionComponentsThemePreview() = KipuTheme {
    val colors = rememberCalmEmeraldColors()
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PermissionSafetyBanner()
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceCard,
            border = BorderStroke(1.dp, colors.borderSubtle),
        ) {
            Column {
                PermissionSourceRow(
                    item = PermissionItemUiState(
                        source = PermissionSource.OWN_NOTIFICATIONS,
                        title = "Notificaciones de Kipu",
                        description = "Recordatorios de presupuesto, vencimientos de deudas y balances.",
                        rationale = "Avisos de ejemplo",
                        deviceAuth = DeviceAuthorization.GRANTED,
                        consentState = ConsentState.GRANTED,
                        isProcessingAuthorized = true,
                    ),
                    isPremiumUser = false,
                    onShowRationale = {},
                    onGrantConsent = {},
                    onRevokeConsent = {},
                    onOpenSettings = {},
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 72.dp),
                    color = colors.borderSubtle,
                )
                PermissionSourceRow(
                    item = PermissionItemUiState(
                        source = PermissionSource.OTHER_APP_NOTIFICATION_CONTENT,
                        title = "Lectura de Notificaciones Bancarias",
                        description = "Sugerir transacciones automáticamente desde notificaciones bancarias.",
                        rationale = "Requiere Premium",
                        deviceAuth = DeviceAuthorization.DENIED,
                        consentState = ConsentState.NOT_EXPLAINED,
                        requiresPremium = true,
                    ),
                    isPremiumUser = false,
                    onShowRationale = {},
                    onGrantConsent = {},
                    onRevokeConsent = {},
                    onOpenSettings = {},
                )
            }
        }
    }
}
