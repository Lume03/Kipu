package com.kipu.app.feature.auth.domain

import com.kipu.app.feature.auth.data.remote.AuthApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import com.kipu.app.feature.auth.data.remote.ApiResponse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletePasswordResetTest {
    @Test
    fun `password cannot change without a verified recovery session`() = runTest {
        val api = mockk<AuthApi>()
        val useCase = CompletePasswordReset(api)

        val result = useCase(null, "ValidPassword123!")

        assertTrue(result.exceptionOrNull() is RecoveryCodeException)
        coVerify(exactly = 0) { api.updateRecoveryPassword(any(), any()) }
    }

    @Test
    fun `reset sends the password exactly as typed like login and register`() = runTest {
        val api = mockk<AuthApi>()
        coEvery { api.updateRecoveryPassword(any(), any()) } returns ApiResponse.Success(Unit)
        val decomposed = "CaféPass123!"

        assertTrue(CompletePasswordReset(api)("token", decomposed).isSuccess)

        coVerify(exactly = 1) { api.updateRecoveryPassword("token", decomposed) }
    }
}
