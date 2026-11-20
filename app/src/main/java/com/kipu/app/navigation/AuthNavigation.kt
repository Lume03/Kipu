package com.kipu.app.navigation

import com.kipu.app.feature.accounts.presentation.dashboard.DashboardLoadingSkeleton
import com.kipu.app.ui.component.KipuSkeletonBlock
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.kipu.app.feature.auth.presentation.AuthNavigationEvent
import com.kipu.app.feature.auth.presentation.AuthViewModel
import com.kipu.app.feature.auth.presentation.LocalSessionEntryCurtain
import com.kipu.app.feature.auth.presentation.LoginScreen
import com.kipu.app.feature.auth.presentation.RegisterScreen
import com.kipu.app.feature.auth.presentation.OnboardingScreen
import com.kipu.app.feature.auth.presentation.OnboardingViewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

const val AUTH_LOGIN_ROUTE = "auth/login"
const val AUTH_REGISTER_ROUTE = "auth/register"
const val AUTH_RECOVERY_ROUTE = "auth/recovery"
const val AUTH_START_ROUTE = "auth/start"
const val AUTH_INTRO_ROUTE = "auth/introduction"

fun NavController.navigateToAuthLogin() {
    navigate(AUTH_LOGIN_ROUTE) {
        popUpTo(0) { inclusive = true }
        launchSingleTop = true
    }
}

fun NavGraphBuilder.authDestinations(
    navController: NavController,
    onAuthenticated: (com.kipu.app.feature.auth.presentation.AuthNavigationEvent.NavigateToHome) -> Unit,
) {
    composable(AUTH_START_ROUTE) {
        // Session restore usually lands on "Mi dinero": preview its shape instead of a bare spinner.
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KipuSkeletonBlock(Modifier.size(52.dp), height = 52.dp, cornerRadius = 26.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KipuSkeletonBlock(Modifier.fillMaxWidth(0.3f), height = 12.dp)
                    KipuSkeletonBlock(Modifier.fillMaxWidth(0.5f), height = 22.dp)
                }
                KipuSkeletonBlock(Modifier.size(48.dp), height = 48.dp, cornerRadius = 24.dp)
                KipuSkeletonBlock(Modifier.size(48.dp), height = 48.dp, cornerRadius = 24.dp)
            }
            DashboardLoadingSkeleton()
        }
    }
    composable(AUTH_INTRO_ROUTE) {
        val viewModel: OnboardingViewModel = hiltViewModel()
        val checkpoint by viewModel.checkpoint.collectAsStateWithLifecycle(initialValue = null)
        val saving by viewModel.saving.collectAsStateWithLifecycle()
        val error by viewModel.error.collectAsStateWithLifecycle()
        checkpoint?.let { initial ->
            OnboardingScreen(initialPage = initial.page, onPageChanged = viewModel::savePage,
                saving = saving, error = error, onComplete = {
                    viewModel.complete {
                        navController.navigate(AUTH_LOGIN_ROUTE) {
                            popUpTo(AUTH_INTRO_ROUTE) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                })
        }
    }
    composable(AUTH_LOGIN_ROUTE) {
        val viewModel: AuthViewModel = hiltViewModel()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val deletion: com.kipu.app.feature.portability.AccountDeletionViewModel = hiltViewModel()
        val deletionState by deletion.state.collectAsStateWithLifecycle()
        var dismissRecovery by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            viewModel.navigationEvents.collect { event ->
                when (event) {
                    is AuthNavigationEvent.NavigateToHome -> onAuthenticated(event)
                    is AuthNavigationEvent.NavigateToRegister -> navController.navigate(AUTH_REGISTER_ROUTE)
                    is AuthNavigationEvent.NavigateToRecovery -> navController.navigate(AUTH_RECOVERY_ROUTE)
                    is AuthNavigationEvent.NavigateToConfirmation -> navController.navigate(SETUP_OTP_ROUTE)
                    else -> Unit
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (deletion.recoveryMode && deletionState.request != null && !dismissRecovery) {
                Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp)) {
                    Text("Hay una solicitud de eliminación guardada en este dispositivo. Puedes consultar su resultado aunque la sesión ya haya terminado.")
                    com.kipu.app.feature.portability.AccountDeletionSection(deletion, onCompleted = { dismissRecovery = true })
                    TextButton(onClick = { deletion.cancel(); dismissRecovery = true }) { Text("Ir al acceso") }
                }
            } else {
            LoginScreen(
                uiState = uiState,
                onEmailChanged = viewModel::onEmailChanged,
                onPasswordChanged = viewModel::onPasswordChanged,
                onLoginClick = viewModel::login,
                onRegisterClick = viewModel::register,
                onNavigateToRecovery = { navController.navigate(AUTH_RECOVERY_ROUTE) },
                onDismissExistingAccountDialog = viewModel::dismissExistingAccountDialog,
            )
            }
        }
    }

    composable(AUTH_REGISTER_ROUTE) {
        val viewModel: AuthViewModel = hiltViewModel()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) {
            viewModel.navigationEvents.collect { event ->
                when (event) {
                    is AuthNavigationEvent.NavigateToHome -> onAuthenticated(event)
                    is AuthNavigationEvent.NavigateToLogin -> navController.navigate(AUTH_LOGIN_ROUTE)
                    is AuthNavigationEvent.NavigateToConfirmation -> navController.navigate(SETUP_OTP_ROUTE)
                    else -> Unit
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            RegisterScreen(
                uiState = uiState,
                onEmailChanged = viewModel::onEmailChanged,
                onPasswordChanged = viewModel::onPasswordChanged,
                onRegisterClick = viewModel::register,
                onNavigateToLogin = {
                    navController.navigate(AUTH_LOGIN_ROUTE) {
                        popUpTo(AUTH_LOGIN_ROUTE) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onDismissExistingAccountDialog = viewModel::dismissExistingAccountDialog,
                onLoginClick = viewModel::login,
                onNavigateToRecovery = { navController.navigate(AUTH_RECOVERY_ROUTE) },
            )
        }
    }

    setupDestinations(navController, onAuthenticated)

    composable(AUTH_RECOVERY_ROUTE) {
        val viewModel: com.kipu.app.feature.auth.presentation.RecoveryViewModel = hiltViewModel()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()

        if (uiState.isCodeVerified || uiState.isPasswordResetSuccess) {
            com.kipu.app.feature.auth.presentation.ResetPasswordScreen(
                uiState = uiState,
                onPasswordChanged = viewModel::onNewPasswordChanged,
                onSubmitNewPassword = viewModel::submitNewPassword,
                onNavigateToLogin = { navController.navigateToAuthLogin() },
            )
        } else {
            com.kipu.app.feature.auth.presentation.RecoveryScreen(
                uiState = uiState,
                onEmailChanged = viewModel::onEmailChanged,
                onSubmitRecovery = viewModel::submitRecoveryRequest,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToRegister = { navController.navigate(AUTH_REGISTER_ROUTE) { launchSingleTop = true } },
                onCodeChanged = viewModel::onCodeChanged,
                onVerifyCode = viewModel::verifyCode,
            )
        }
    }
}
