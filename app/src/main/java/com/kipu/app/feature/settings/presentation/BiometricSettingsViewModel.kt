package com.kipu.app.feature.settings.presentation

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.security.KIPU_PIN_LENGTH
import com.kipu.app.core.security.KipuPinCredentials
import com.kipu.app.core.security.LocalAuthenticatorGateway
import com.kipu.app.core.security.NoKipuPin
import com.kipu.app.core.security.PinAttemptPolicy
import com.kipu.app.core.security.PinVerification
import com.kipu.app.core.security.LocalLockCoordinator
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.settings.data.local.DeviceAccountSettingsDao
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@HiltViewModel
class BiometricSettingsViewModel @Inject constructor(
    private val dao: DeviceAccountSettingsDao,
    private val lockCoordinator: LocalLockCoordinator,
    private val gateway: LocalAuthenticatorGateway,
    private val sessionCoordinator: SessionCoordinator,
    private val pinCredentials: KipuPinCredentials = NoKipuPin,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BiometricSettingsUiState(isLoading = true))
    val uiState: StateFlow<BiometricSettingsUiState> = _uiState.asStateFlow()

    private val currentUserId: UUID?
        get() = sessionCoordinator.currentOwner?.verifiedUserId?.let {
            runCatching { UUID.fromString(it) }.getOrNull()
        }

    init {
        loadSettings()
    }

    fun loadSettings() {
        val userId = currentUserId
        val capability = gateway.getCapability()

        if (userId == null) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    hasBiometrics = capability.hasBiometrics,
                    hasDeviceCredential = capability.hasDeviceCredential,
                    canAuthenticate = capability.canAuthenticate,
                )
            }
            return
        }

        viewModelScope.launch {
            val settings = dao.findSettings(userId)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLocalUnlockEnabled = settings?.localUnlockEnabled == true,
                    hasBiometrics = capability.hasBiometrics,
                    hasDeviceCredential = capability.hasDeviceCredential,
                    canAuthenticate = capability.canAuthenticate,
                    hasKipuPin = pinCredentials.hasPin(userId.toString()),
                )
            }
        }
    }

    fun disableWithoutAuthenticator() {
        val userId = currentUserId ?: return
        if (gateway.getCapability().canAuthenticate) return
        disable(userId)
    }

    private fun disable(userId: UUID) {
        viewModelScope.launch {
            lockCoordinator.setLocalUnlockEnabled(userId, false)
            _uiState.update { it.copy(isLocalUnlockEnabled = false, infoMessage = "Desbloqueo local desactivado") }
        }
    }

    fun toggleLocalUnlock(activity: FragmentActivity? = null) {
        val userId = currentUserId ?: return
        val currentEnabled = _uiState.value.isLocalUnlockEnabled

        if (currentEnabled) {
            if (!gateway.getCapability().canAuthenticate) {
                if (_uiState.value.hasKipuPin) startPinFlow(PinFlowKind.VERIFY_TO_DISABLE)
                return
            }
            val act = activity ?: return
            gateway.authenticate(act, "Desactivar bloqueo local", "Confirma tu identidad") { success, error ->
                if (success) disable(userId)
                else _uiState.update { it.copy(errorMessage = error ?: "Autenticacion cancelada o fallida") }
            }
        } else {
            if (!_uiState.value.canAuthenticate) {
                // Phones without biometrics or a screen lock are protected with Kipu's own PIN.
                startPinFlow(if (_uiState.value.hasKipuPin) PinFlowKind.VERIFY_TO_ENABLE else PinFlowKind.CREATE)
                return
            }

            val act = activity ?: return
            gateway.authenticate(
                activity = act,
                title = "Habilitar Desbloqueo Local",
                subtitle = "Confirma tu identidad para activar la protección de Kipu",
            ) { success, error ->
                if (success) {
                    viewModelScope.launch {
                        lockCoordinator.setLocalUnlockEnabled(userId, true)
                        _uiState.update {
                            it.copy(
                                isLocalUnlockEnabled = true,
                                infoMessage = "Desbloqueo local activado correctamente",
                            )
                        }
                    }
                } else {
                    _uiState.update {
                        it.copy(errorMessage = error ?: "Autenticación cancelada o fallida")
                    }
                }
            }
        }
    }

    fun startPinFlow(kind: PinFlowKind) {
        val needsCurrent = kind != PinFlowKind.CREATE
        _uiState.update {
            it.copy(pinFlow = PinFlowState(kind, if (needsCurrent) PinFlowStep.VERIFY_CURRENT else PinFlowStep.ENTER_NEW))
        }
        refreshLockout()
    }

    fun cancelPinFlow() = _uiState.update { it.copy(pinFlow = null) }

    fun onPinDelete() = updateFlow { it.copy(entered = it.entered.dropLast(1)) }

    fun onPinDigit(digit: Char) {
        val flow = _uiState.value.pinFlow ?: return
        if (flow.lockoutMillis > 0 || flow.entered.length >= KIPU_PIN_LENGTH) return
        val entered = flow.entered + digit
        val cleared = if (flow.isError) flow.copy(isError = false, message = null) else flow
        updateFlow { cleared.copy(entered = entered) }
        if (entered.length == KIPU_PIN_LENGTH) submitPin(entered)
    }

    /** Called every second by the screen while a lockout is showing. */
    fun refreshLockout() {
        val owner = currentUserId?.toString() ?: return
        updateFlow { flow ->
            if (flow.step != PinFlowStep.VERIFY_CURRENT) {
                flow
            } else {
                val remaining = pinCredentials.lockoutRemainingMillis(owner)
                val ended = remaining == 0L && flow.lockoutMillis > 0
                flow.copy(
                    lockoutMillis = remaining,
                    message = if (ended) null else flow.message,
                    isError = if (ended) false else flow.isError,
                )
            }
        }
    }

    private fun submitPin(pin: String) {
        val flow = _uiState.value.pinFlow ?: return
        val userId = currentUserId ?: return
        val owner = userId.toString()
        when (flow.step) {
            PinFlowStep.VERIFY_CURRENT -> when (val result = pinCredentials.verify(owner, pin)) {
                PinVerification.Success -> onCurrentPinVerified(flow, userId)
                is PinVerification.Wrong -> rejectPin(
                    if (result.attemptsBeforeLockout == 1) {
                        "PIN incorrecto. Te queda 1 intento antes de esperar."
                    } else {
                        "PIN incorrecto. Te quedan ${result.attemptsBeforeLockout} intentos."
                    },
                )
                is PinVerification.LockedOut -> {
                    rejectPin(null)
                    updateFlow { it.copy(lockoutMillis = result.remainingMillis) }
                }
                PinVerification.NotSet -> cancelPinFlow()
            }
            PinFlowStep.ENTER_NEW -> if (PinAttemptPolicy.isWeak(pin)) {
                rejectPin("Elige un PIN menos obvio: evita números repetidos o seguidos.")
            } else {
                updateFlow { it.copy(step = PinFlowStep.CONFIRM_NEW, firstPin = pin, entered = "", message = null) }
            }
            PinFlowStep.CONFIRM_NEW -> if (pin != flow.firstPin) {
                updateFlow { it.copy(step = PinFlowStep.ENTER_NEW, firstPin = null) }
                rejectPin("Los PIN no coinciden. Vuelve a crearlo.")
            } else {
                pinCredentials.setPin(owner, pin)
                viewModelScope.launch {
                    if (!_uiState.value.isLocalUnlockEnabled) lockCoordinator.setLocalUnlockEnabled(userId, true)
                    _uiState.update {
                        it.copy(
                            pinFlow = null,
                            hasKipuPin = true,
                            isLocalUnlockEnabled = true,
                            infoMessage = if (flow.kind == PinFlowKind.CHANGE) "PIN actualizado" else "PIN creado. Kipu lo pedirá al abrirse.",
                        )
                    }
                }
            }
        }
    }

    private fun onCurrentPinVerified(flow: PinFlowState, userId: UUID) {
        when (flow.kind) {
            PinFlowKind.CHANGE -> updateFlow { it.copy(step = PinFlowStep.ENTER_NEW, entered = "", message = null) }
            PinFlowKind.REMOVE -> {
                pinCredentials.clear(userId.toString())
                val disableToo = _uiState.value.isLocalUnlockEnabled && !gateway.getCapability().canAuthenticate
                viewModelScope.launch {
                    if (disableToo) lockCoordinator.setLocalUnlockEnabled(userId, false)
                    _uiState.update {
                        it.copy(
                            pinFlow = null,
                            hasKipuPin = false,
                            isLocalUnlockEnabled = it.isLocalUnlockEnabled && !disableToo,
                            infoMessage = if (disableToo) "PIN eliminado y bloqueo desactivado" else "PIN eliminado",
                        )
                    }
                }
            }
            PinFlowKind.VERIFY_TO_ENABLE -> viewModelScope.launch {
                lockCoordinator.setLocalUnlockEnabled(userId, true)
                _uiState.update {
                    it.copy(pinFlow = null, isLocalUnlockEnabled = true, infoMessage = "Desbloqueo local activado correctamente")
                }
            }
            PinFlowKind.VERIFY_TO_DISABLE -> {
                cancelPinFlow()
                disable(userId)
            }
            PinFlowKind.CREATE -> Unit
        }
    }

    /** Keeps the rejected digits visible (red knots) for a moment, then clears them. */
    private fun rejectPin(message: String?) {
        updateFlow { it.copy(isError = true, errorTick = it.errorTick + 1, message = message) }
        val tick = _uiState.value.pinFlow?.errorTick ?: return
        viewModelScope.launch {
            delay(REJECT_FEEDBACK_MILLIS)
            updateFlow { if (it.errorTick == tick) it.copy(entered = "") else it }
        }
    }

    private companion object {
        const val REJECT_FEEDBACK_MILLIS = 900L
    }

    private fun updateFlow(transform: (PinFlowState) -> PinFlowState) =
        _uiState.update { state -> state.pinFlow?.let { state.copy(pinFlow = transform(it)) } ?: state }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }
}
