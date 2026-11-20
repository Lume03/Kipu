package com.kipu.app.feature.auth.presentation

import com.kipu.app.navigation.AUTH_LOGIN_ROUTE
import com.kipu.app.navigation.DeepLinkResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthCallbackViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun confirmationCancelsSessionRestorationAndOpensLogin() = runTest {
        val restore = launch { awaitCancellation() }
        val viewModel = AuthCallbackViewModel()
        viewModel.handle(DeepLinkResult.ConfirmEmail, restore)
        advanceUntilIdle()
        assertTrue(restore.isCancelled)
        assertEquals(AUTH_LOGIN_ROUTE, viewModel.state.value.targetRoute)
        viewModel.consumeNavigation()
        assertNull(viewModel.state.value.targetRoute)
        assertTrue(viewModel.state.value.handledCallback)
    }

    @Test fun invalidLinkLeavesNavigationUntouched() = runTest {
        val viewModel = AuthCallbackViewModel()
        viewModel.handle(DeepLinkResult.InvalidOrConsumed, null)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.handledCallback)
        assertNull(viewModel.state.value.targetRoute)
    }
}
