package com.kipu.app.feature.settings.presentation

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kipu.app.core.security.KipuPinHero
import com.kipu.app.core.security.KipuPinKeypad
import com.kipu.app.core.security.KipuPinTone
import com.kipu.app.ui.theme.KipuModalSystemBars
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiometricSettingsScreen(
    viewModel: BiometricSettingsViewModel,
    onNavigateBack: () -> Unit,
    onContinue: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val colors = rememberCalmEmeraldColors()
    var confirmDisable by remember { mutableStateOf(false) }
    if (confirmDisable) {
        AlertDialog(
            onDismissRequest = { confirmDisable = false },
            title = { Text("Desactivar bloqueo local") },
            text = { Text("El dispositivo ya no puede autenticarte. ¿Quieres desactivar la protección local?") },
            confirmButton = { TextButton(onClick = { confirmDisable = false; viewModel.disableWithoutAuthenticator() }) { Text("Desactivar") } },
            dismissButton = { TextButton(onClick = { confirmDisable = false }) { Text("Cancelar") } },
        )
    }

    // Fingerprints are enrolled in Android's settings; re-read the capability when the user comes back.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.loadSettings()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }
    LaunchedEffect(state.infoMessage) {
        state.infoMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessages()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Bloqueo local", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.primaryDeep)
            }
        } else {
            BiometricSettingsContent(
                state = state,
                onToggleLocalUnlock = {
                    val activity = context.findFragmentActivity()
                    if (state.isLocalUnlockEnabled && !state.canAuthenticate && !state.hasKipuPin) confirmDisable = true
                    else viewModel.toggleLocalUnlock(activity)
                },
                onCreatePin = { viewModel.startPinFlow(PinFlowKind.CREATE) },
                onEnrollFingerprint = { context.openFingerprintEnrollment() },
                onChangePin = { viewModel.startPinFlow(PinFlowKind.CHANGE) },
                onRemovePin = { viewModel.startPinFlow(PinFlowKind.REMOVE) },
                onContinue = onContinue,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            )
        }
    }

    state.pinFlow?.let { flow ->
        PinFlowDialog(
            flow = flow,
            onDigit = viewModel::onPinDigit,
            onDelete = viewModel::onPinDelete,
            onTick = viewModel::refreshLockout,
            onDismiss = viewModel::cancelPinFlow,
        )
    }
}

@Composable
internal fun BiometricSettingsContent(
    state: BiometricSettingsUiState,
    onToggleLocalUnlock: () -> Unit,
    onContinue: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onCreatePin: () -> Unit = {},
    onChangePin: () -> Unit = {},
    onRemovePin: () -> Unit = {},
    onEnrollFingerprint: () -> Unit = {},
) {
    val colors = rememberCalmEmeraldColors()
    val canEnable = state.canAuthenticate || state.hasKipuPin || !state.isLocalUnlockEnabled
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Hero: what the lock does and whether it is on, with the master switch.
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(colors.heroGradientStart, colors.heroGradientEnd)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(48.dp).background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Protege tus saldos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "Kipu se bloquea al abrirse y tras 1 minuto en segundo plano.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (state.isLocalUnlockEnabled) "Bloqueo activado" else "Bloqueo desactivado",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.isLocalUnlockEnabled,
                    onCheckedChange = { onToggleLocalUnlock() },
                    enabled = canEnable,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.primaryDeep,
                        checkedTrackColor = Color.White,
                        uncheckedTrackColor = Color.White.copy(alpha = 0.25f),
                        uncheckedThumbColor = Color.White,
                        uncheckedBorderColor = Color.Transparent,
                    ),
                )
            }
        }

        SectionLabel("Cómo desbloquear")
        Group {
            MethodRow(
                icon = Icons.Outlined.Fingerprint,
                title = "Huella o bloqueo del teléfono",
                subtitle = when {
                    state.hasBiometrics -> "Disponible en este teléfono"
                    state.hasDeviceCredential -> "Sin huella; se usa el bloqueo de pantalla"
                    else -> "No configurado en este teléfono"
                },
                active = state.canAuthenticate,
            )
            if (!state.hasBiometrics) {
                ActionRow(Icons.Outlined.Fingerprint, "Configurar huella en el teléfono", onEnrollFingerprint)
            }
            HorizontalDivider(Modifier.padding(start = 72.dp), color = colors.borderSubtle)
            MethodRow(
                icon = Icons.Outlined.Dialpad,
                title = "PIN de Kipu",
                subtitle = if (state.hasKipuPin) "6 dígitos · solo en este teléfono" else "Útil si tu teléfono no tiene huella",
                active = state.hasKipuPin,
            )
        }

        if (state.hasKipuPin) {
            Group {
                ActionRow(Icons.Outlined.LockReset, "Cambiar PIN", onChangePin)
                HorizontalDivider(Modifier.padding(start = 72.dp), color = colors.borderSubtle)
                ActionRow(Icons.Outlined.Close, "Quitar PIN", onRemovePin, destructive = true)
            }
        } else {
            Button(
                onClick = onCreatePin,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(Icons.Outlined.Dialpad, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text("Crear PIN de 6 dígitos", fontWeight = FontWeight.SemiBold)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.secondaryMuted, modifier = Modifier.padding(top = 2.dp).size(16.dp))
            Text(
                "Kipu no guarda tu huella. El PIN se guarda cifrado solo en este teléfono y no reemplaza tu contraseña.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryMuted,
            )
        }

        if (onContinue != null) {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (!state.isLocalUnlockEnabled && (state.canAuthenticate || state.hasKipuPin)) onToggleLocalUnlock()
                    else if (!state.isLocalUnlockEnabled) onCreatePin()
                    else onContinue()
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(if (state.isLocalUnlockEnabled) "Continuar" else "Activar bloqueo", fontWeight = FontWeight.SemiBold)
            }
            if (!state.isLocalUnlockEnabled) {
                TextButton(onClick = onContinue, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Saltar por ahora", color = colors.secondaryMuted)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Full-screen PIN entry for creating, changing, removing or confirming with the Kipu PIN. */
@Composable
private fun PinFlowDialog(
    flow: PinFlowState,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onTick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    LaunchedEffect(flow.lockoutMillis > 0) {
        while (flow.lockoutMillis > 0) {
            delay(1_000)
            onTick()
        }
    }
    val (title, hint) = when (flow.step) {
        PinFlowStep.VERIFY_CURRENT -> "Ingresa tu PIN actual" to when (flow.kind) {
            PinFlowKind.REMOVE -> "Confirma para quitar el PIN de este teléfono."
            PinFlowKind.VERIFY_TO_DISABLE -> "Confirma para desactivar el bloqueo."
            PinFlowKind.VERIFY_TO_ENABLE -> "Confirma para activar el bloqueo."
            else -> "Primero confirma que eres tú."
        }
        PinFlowStep.ENTER_NEW -> "Crea tu PIN" to "Elige 6 dígitos que recuerdes y que no sean obvios."
        PinFlowStep.CONFIRM_NEW -> "Repite tu PIN" to "Escríbelo otra vez para confirmarlo."
    }
    val stepIndex = when (flow.step) {
        PinFlowStep.VERIFY_CURRENT -> null
        PinFlowStep.ENTER_NEW -> 1
        PinFlowStep.CONFIRM_NEW -> 2
    }
    val lockedOut = flow.lockoutMillis > 0
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = onDismiss)
        KipuModalSystemBars()
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KipuPinHero(
                title = title,
                message = if (lockedOut) "Demasiados intentos. Espera ${formatWait(flow.lockoutMillis)}." else flow.message ?: hint,
                filled = flow.entered.length,
                tone = if (flow.isError || lockedOut) KipuPinTone.Error else KipuPinTone.Idle,
                errorTick = flow.errorTick,
                trailingLabel = stepIndex?.let { "Paso $it de 2" },
            )
            Spacer(Modifier.height(20.dp))
            KipuPinKeypad(
                enabled = !lockedOut,
                onDigit = onDigit,
                onDelete = onDelete,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                Text("Cancelar", color = colors.secondaryMuted, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = rememberCalmEmeraldColors().secondaryMuted,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp).semantics { heading() },
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) { Column { content() } }
}

@Composable
private fun MethodRow(icon: ImageVector, title: String, subtitle: String, active: Boolean) {
    val colors = rememberCalmEmeraldColors()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(42.dp).background(if (active) colors.incomeBg else colors.pillTrack, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (active) colors.primaryDeep else colors.secondaryMuted, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.primaryText)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.secondaryMuted)
        }
        Text(
            if (active) "Listo" else "—",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (active) colors.incomeText else colors.secondaryMuted,
            modifier = Modifier.alpha(if (active) 1f else 0.6f),
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, onClick: () -> Unit, destructive: Boolean = false) {
    val colors = rememberCalmEmeraldColors()
    val tint = if (destructive) colors.expenseText else colors.primaryDeep
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = tint, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.secondaryMuted)
    }
}

private fun formatWait(ms: Long): String {
    val total = (ms + 999) / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

/**
 * Opens Android's fingerprint enrollment. Android asks for a screen lock first when there is none;
 * older versions and OEMs without the enrollment screen fall back to security settings.
 */
private fun Context.openFingerprintEnrollment() {
    val enroll = when {
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R ->
            android.content.Intent(android.provider.Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                android.provider.Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG,
            )
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P ->
            @Suppress("DEPRECATION") android.content.Intent(android.provider.Settings.ACTION_FINGERPRINT_ENROLL)
        else -> android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
    }
    try {
        startActivity(enroll)
    } catch (_: android.content.ActivityNotFoundException) {
        startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS))
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
