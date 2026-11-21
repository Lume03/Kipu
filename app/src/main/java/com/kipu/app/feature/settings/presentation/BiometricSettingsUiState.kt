package com.kipu.app.feature.settings.presentation

data class BiometricSettingsUiState(
    val isLoading: Boolean = false,
    val isLocalUnlockEnabled: Boolean = false,
    val hasBiometrics: Boolean = false,
    val hasDeviceCredential: Boolean = false,
    val canAuthenticate: Boolean = false,
    val hasKipuPin: Boolean = false,
    val pinFlow: PinFlowState? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
)

enum class PinFlowKind { CREATE, CHANGE, REMOVE, VERIFY_TO_ENABLE, VERIFY_TO_DISABLE }

enum class PinFlowStep { VERIFY_CURRENT, ENTER_NEW, CONFIRM_NEW }

data class PinFlowState(
    val kind: PinFlowKind,
    val step: PinFlowStep,
    val entered: String = "",
    val firstPin: String? = null,
    val message: String? = null,
    val isError: Boolean = false,
    val errorTick: Int = 0,
    val lockoutMillis: Long = 0L,
)
