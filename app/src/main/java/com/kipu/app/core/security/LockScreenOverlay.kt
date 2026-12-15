package com.kipu.app.core.security

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.kipu.app.R
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import com.kipu.app.ui.component.KipuBottomSheet
import kotlinx.coroutines.delay

@Composable
fun LockScreenOverlay(
    gateway: LocalAuthenticatorGateway,
    onUnlockSuccess: () -> Unit,
    onSignOutRequested: () -> Unit,
    modifier: Modifier = Modifier,
    pinCredentials: KipuPinCredentials = NoKipuPin,
    ownerId: String? = null,
) {
    val context = LocalContext.current
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val capability = remember { gateway.getCapability() }
    val pinOwner = ownerId?.takeIf { pinCredentials.hasPin(it) }

    fun triggerPrompt() {
        if (!capability.canAuthenticate) {
            errorMessage = "No hay un método de desbloqueo disponible. Cierra sesión para volver a entrar."
            return
        }
        val activity = context as? FragmentActivity ?: return
        gateway.authenticate(
            activity = activity,
            title = "Desbloquear Kipu",
            subtitle = "Confirma tu identidad para acceder a tus finanzas",
        ) { success, error ->
            if (success) {
                errorMessage = null
                onUnlockSuccess()
            } else {
                errorMessage = error ?: "No se pudo desbloquear. Intenta nuevamente."
            }
        }
    }

    // With a Kipu PIN, only biometrics are offered automatically; the phone's own lock stays one tap away.
    LaunchedEffect(Unit) {
        if (pinOwner == null || capability.hasBiometrics) triggerPrompt()
    }

    if (pinOwner != null) {
        PinLockContent(
            pinCredentials = pinCredentials,
            ownerId = pinOwner,
            biometricError = errorMessage,
            leadingKey = when {
                capability.hasBiometrics -> ({ KipuPinIconKey(Icons.Outlined.Fingerprint, "Usar huella", ::triggerPrompt) })
                capability.hasDeviceCredential -> ({ KipuPinIconKey(Icons.Outlined.PhonelinkLock, "Usar el bloqueo del teléfono", ::triggerPrompt) })
                else -> null
            },
            onUnlockSuccess = onUnlockSuccess,
            onForgotPin = {
                pinCredentials.clear(pinOwner)
                onSignOutRequested()
            },
            onSignOutRequested = onSignOutRequested,
            modifier = modifier,
        )
    } else {
        var confirmSignOut by remember { mutableStateOf(false) }
        LockScreenContent(
            errorMessage = errorMessage,
            onUnlockClick = ::triggerPrompt,
            onSignOutRequested = { confirmSignOut = true },
            modifier = modifier,
        )
        if (confirmSignOut) {
            LockConfirmationSheet(
                title = "¿Cerrar sesión?",
                body = "Saldrás de tu cuenta en este teléfono. Para volver a entrar necesitarás tu correo y contraseña.",
                confirmLabel = "Cerrar sesión",
                onConfirm = { confirmSignOut = false; onSignOutRequested() },
                onDismiss = { confirmSignOut = false },
            )
        }
    }
}

@Composable
private fun PinLockContent(
    pinCredentials: KipuPinCredentials,
    ownerId: String,
    biometricError: String?,
    leadingKey: (@Composable () -> Unit)?,
    onUnlockSuccess: () -> Unit,
    onForgotPin: () -> Unit,
    onSignOutRequested: () -> Unit,
    modifier: Modifier,
) {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var errorTick by remember { mutableIntStateOf(0) }
    var lockoutMs by remember { mutableLongStateOf(pinCredentials.lockoutRemainingMillis(ownerId)) }
    var confirmForgot by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var unlocked by remember { mutableStateOf(false) }
    val reducedMotion = com.kipu.app.ui.motion.rememberReducedMotionEnabled()

    // Let the success animation play before handing control back to the app.
    LaunchedEffect(unlocked) {
        if (unlocked) {
            delay(if (reducedMotion) 350 else 1_450)
            onUnlockSuccess()
        }
    }

    // Show the rejected knots in red for a moment, then untie them.
    LaunchedEffect(errorTick) {
        if (errorTick > 0) {
            delay(900)
            pin = ""
        }
    }

    LaunchedEffect(lockoutMs > 0) {
        while (lockoutMs > 0) {
            delay(1_000)
            lockoutMs = pinCredentials.lockoutRemainingMillis(ownerId)
        }
        if (isError && message?.startsWith("Demasiados") == true) {
            message = null
            isError = false
        }
    }

    fun submit(value: String) {
        when (val result = pinCredentials.verify(ownerId, value)) {
            PinVerification.Success -> { isError = false; message = null; unlocked = true }
            is PinVerification.Wrong -> {
                isError = true
                errorTick++
                message = if (result.attemptsBeforeLockout == 1) "PIN incorrecto. Te queda 1 intento antes de esperar."
                else "PIN incorrecto. Te quedan ${result.attemptsBeforeLockout} intentos."
            }
            is PinVerification.LockedOut -> {
                isError = true
                errorTick++
                lockoutMs = result.remainingMillis
            }
            PinVerification.NotSet -> {
                isError = true
                message = "No hay un PIN guardado. Usa el bloqueo del teléfono o cierra sesión."
                pin = ""
            }
        }
    }

    val lockedOut = lockoutMs > 0
    val tone = when {
        unlocked -> KipuPinTone.Success
        lockedOut -> KipuPinTone.Warning
        isError -> KipuPinTone.Error
        else -> KipuPinTone.Idle
    }
    val colors = rememberCalmEmeraldColors()
    Box(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KipuPinHero(
                title = when {
                    unlocked -> "¡Hola de nuevo!"
                    lockedOut -> "Demasiados intentos"
                    else -> "Ingresa tu PIN"
                },
                message = when {
                    unlocked -> "Tus finanzas están listas"
                    lockedOut -> "Espera ${formatWait(lockoutMs)} para volver a intentar"
                    else -> message ?: "Desbloquea Kipu"
                },
                filled = pin.length,
                tone = tone,
                errorTick = errorTick,
            )
            if (biometricError != null && !unlocked) {
                KipuPinMessage(biometricError, isError = true, modifier = Modifier.padding(horizontal = 32.dp))
            }
            Spacer(Modifier.height(20.dp))
            if (unlocked) {
                Spacer(Modifier.height(48.dp))
                Text("Abriendo Kipu", color = colors.secondaryMuted, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            } else {
                KipuPinKeypad(
                    enabled = !lockedOut,
                    onDigit = { digit ->
                        if (pin.length < KIPU_PIN_LENGTH) {
                            if (isError) { isError = false; message = null }
                            pin += digit
                            if (pin.length == KIPU_PIN_LENGTH) submit(pin)
                        }
                    },
                    onDelete = { pin = pin.dropLast(1) },
                    leadingKey = leadingKey,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { confirmForgot = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("¿Olvidaste tu PIN?", color = colors.primaryDeep, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { confirmSignOut = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Cerrar sesión", color = colors.secondaryMuted)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmForgot) {
        LockConfirmationSheet(
            title = "¿Olvidaste tu PIN?",
            body = "Cierra sesión y vuelve a entrar con tu correo y contraseña. Luego podrás crear un PIN nuevo. Tus datos sincronizados no se pierden.",
            confirmLabel = "Cerrar sesión y restablecer",
            onConfirm = { confirmForgot = false; onForgotPin() },
            onDismiss = { confirmForgot = false },
        )
    }
    if (confirmSignOut) {
        LockConfirmationSheet(
            title = "¿Cerrar sesión?",
            body = "Saldrás de tu cuenta en este teléfono. Para volver a entrar necesitarás tu correo y contraseña.",
            confirmLabel = "Cerrar sesión",
            onConfirm = { confirmSignOut = false; onSignOutRequested() },
            onDismiss = { confirmSignOut = false },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun LockConfirmationSheet(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = rememberCalmEmeraldColors()
    KipuBottomSheet(
        onDismissRequest = onDismiss,
        header = {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = colors.primaryText,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        },
        footer = {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB42F2F), contentColor = Color.White),
                    shape = RoundedCornerShape(27.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                ) { Text(confirmLabel, fontWeight = FontWeight.Bold) }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Cancelar", color = colors.primaryText, fontWeight = FontWeight.Bold)
                }
            }
        },
    ) {
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryMuted,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}

@Composable
internal fun LockScreenContent(
    errorMessage: String?,
    onUnlockClick: () -> Unit,
    onSignOutRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberCalmEmeraldColors()
    LockScaffold(modifier, subtitle = "Confirma tu huella o el bloqueo de tu teléfono para ver tus saldos.") {
        Spacer(Modifier.height(40.dp))
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(28.dp)).background(colors.incomeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = colors.primaryDeep, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(16.dp))
        KipuPinMessage(errorMessage, isError = errorMessage != null, modifier = Modifier.padding(horizontal = 32.dp))
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onUnlockClick,
            colors = ButtonDefaults.buttonColors(containerColor = colors.primaryDeep, contentColor = colors.onPrimaryDeep),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.padding(horizontal = 32.dp).fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Text("Desbloquear", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onSignOutRequested, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Cerrar sesión", color = colors.secondaryMuted)
        }
    }
}

/** Opaque, touch-consuming barrier with Kipu's brand header; [content] sits below it. */
@Composable
private fun LockScaffold(modifier: Modifier, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = rememberCalmEmeraldColors()
    Box(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(colors.heroGradientStart, colors.heroGradientEnd)))
                    .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val logoShape = RoundedCornerShape(12.dp)
                    Image(
                        painterResource(R.drawable.kipu_logo), null,
                        Modifier.size(40.dp).clip(logoShape).border(2.dp, Color.White.copy(alpha = 0.92f), logoShape),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("Kipu", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Outlined.Lock, contentDescription = "Aplicación bloqueada", tint = Color.White.copy(alpha = 0.85f))
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Kipu está protegido",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(subtitle, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Start)
                }
            }
            content()
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun formatWait(ms: Long): String {
    val total = (ms + 999) / 1000
    return "%d:%02d".format(total / 60, total % 60)
}
