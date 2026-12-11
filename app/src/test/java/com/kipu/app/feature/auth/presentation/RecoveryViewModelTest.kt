package com.kipu.app.feature.auth.presentation

import com.kipu.app.feature.auth.domain.CompletePasswordReset
import com.kipu.app.feature.auth.domain.RequestPasswordRecovery
import io.mockk.mockk
import io.mockk.coEvery
import com.kipu.app.feature.auth.domain.VerifyPasswordRecovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecoveryViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private var recoveryResult: Result<Unit> = Result.success(Unit)
    private var requests = 0

    private val fakeRequestRecovery = object : RequestPasswordRecovery(
        authApi = mockk(),
    ) {
        override suspend fun invoke(email: String): Result<Unit> { requests++; return recoveryResult }
    }

    private val fakeVerifyCode = mockk<VerifyPasswordRecovery>()
    private val fakeCompleteReset = mockk<CompletePasswordReset>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `recovery request with invalid email sets email error`() {
        val viewModel = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode)
        viewModel.onEmailChanged("not-an-email")
        viewModel.submitRecoveryRequest()

        assertNotNull(viewModel.uiState.value.emailError)
    }

    @Test
    fun `recovery request with valid email sets request accepted neutrally`() = runTest {
        val viewModel = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode)
        viewModel.onEmailChanged("user@example.com")
        viewModel.submitRecoveryRequest()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isRequestAccepted)
    }

    @Test
    fun `recovery network failure is visible and can be retried`() = runTest {
        recoveryResult = Result.failure(IllegalStateException("Se requiere conexión a internet."))
        val viewModel = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode)
        viewModel.onEmailChanged("user@example.com")

        viewModel.submitRecoveryRequest()
        advanceUntilIdle()

        assertEquals(false, viewModel.uiState.value.isRequestAccepted)
        assertEquals("Se requiere conexión a internet.", viewModel.uiState.value.errorMessage)
        assertEquals(false, viewModel.uiState.value.isLoading)
    }

    @Test
    fun `new password validation rejects short password`() {
        val viewModel = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode)
        viewModel.onNewPasswordChanged("Short1")
        viewModel.submitNewPassword()

        assertNotNull(viewModel.uiState.value.passwordError)
    }

    @Test fun `recovery prevents duplicate sends and allows resend after cooldown`() = runTest {
        val viewModel = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode)
        viewModel.onEmailChanged("user@example.com")
        viewModel.submitRecoveryRequest()
        assertTrue(viewModel.uiState.value.isLoading)
        viewModel.submitRecoveryRequest()
        runCurrent()
        assertTrue(viewModel.uiState.value.isRequestAccepted)
        assertEquals(60, viewModel.uiState.value.resendSeconds)
        viewModel.submitRecoveryRequest()
        assertEquals(1, requests)
        advanceUntilIdle()
        viewModel.submitRecoveryRequest()
        advanceUntilIdle()
        assertEquals(2, requests)
    }

    @Test fun `accepted recovery checkpoint restores without saving passwords`() = runTest {
        val handle = androidx.lifecycle.SavedStateHandle()
        val first = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode, handle)
        first.onEmailChanged("user@example.com")
        first.submitRecoveryRequest()
        advanceUntilIdle()
        first.onCodeChanged("012345")
        val second = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode, handle)
        assertTrue(second.uiState.value.isRequestAccepted)
        assertEquals("user@example.com", second.uiState.value.submittedEmail)
        assertEquals("", second.uiState.value.newPassword)
        assertEquals("", second.uiState.value.code)
        assertEquals(false, second.uiState.value.isCodeVerified)
    }

    @Test fun `failed resend preserves accepted step`() = runTest {
        val viewModel = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode)
        viewModel.onEmailChanged("user@example.com")
        viewModel.submitRecoveryRequest()
        advanceUntilIdle()
        recoveryResult = Result.failure(Exception("Se requiere conexión a internet."))
        viewModel.submitRecoveryRequest()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isRequestAccepted)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }
    @Test fun `failed password reset keeps password for retry`() = runTest {
        coEvery { fakeCompleteReset(null, any()) } returns Result.failure(Exception("Network error"))
        val viewModel = RecoveryViewModel(fakeRequestRecovery, fakeCompleteReset, fakeVerifyCode)
        viewModel.onNewPasswordChanged("StrongPass123!")
        viewModel.submitNewPassword()
        assertEquals("StrongPass123!", viewModel.uiState.value.newPassword)
        advanceUntilIdle()
        assertEquals("StrongPass123!", viewModel.uiState.value.newPassword)
        assertEquals("Network error", viewModel.uiState.value.errorMessage)
    }
}
