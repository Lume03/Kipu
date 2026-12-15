package com.kipu.app.feature.categories.presentation

import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.MerchantAliasRule
import com.kipu.app.feature.categories.domain.model.MerchantAliasRuleId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.usecase.DeleteMerchantAliasRule
import com.kipu.app.feature.categories.domain.usecase.SaveMerchantAliasRule
import com.kipu.app.feature.categories.presentation.merchantrules.MerchantAliasRulesViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MerchantAliasRulesViewModelTest {
    @Test
    fun `merchant lookup waits for the settled query`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = UserId.generate()
            val queries = mutableListOf<String>()
            val repository = mockk<CategoriesRepository>()
            every { repository.observeMerchantAliasRules(owner) } returns flowOf(emptyList())
            every { repository.observePremiumVerified(owner) } returns flowOf(true)
            every { repository.observeMerchantCatalog() } returns flowOf(emptyList())
            every { repository.searchMerchants(any()) } answers {
                val query = firstArg<String>()
                flow { queries += query; emit(emptyList()) }
            }
            val session = mockk<SessionCoordinator>()
            every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner.value, RemoteSession.Absent))
            val viewModel = MerchantAliasRulesViewModel(repository, session, mockk(), mockk())
            runCurrent()

            viewModel.onMerchantQueryChange("ca")
            advanceTimeBy(100)
            viewModel.onMerchantQueryChange("cafe")
            advanceTimeBy(299)
            assertEquals(emptyList<String>(), queries)
            advanceTimeBy(1)
            runCurrent()

            assertEquals(listOf("cafe"), queries)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `english exception maps to Spanish message with explicit error flag and double tap is ignored`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = UserId.generate()
            val merchant = MerchantCatalogEntry(MerchantId.generate(), "Tambo", "tambo")
            val repository = mockk<CategoriesRepository>()
            every { repository.observeMerchantAliasRules(owner) } returns flowOf(emptyList())
            every { repository.observePremiumVerified(owner) } returns flowOf(true)
            every { repository.observeMerchantCatalog() } returns flowOf(listOf(merchant))
            val session = mockk<SessionCoordinator>()
            every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner.value, RemoteSession.Absent))

            val deferredSave = CompletableDeferred<Result<MerchantAliasRule>>()
            val saveRule = mockk<SaveMerchantAliasRule>()
            coEvery { saveRule(owner, any(), merchant, merchant.id, null) } coAnswers { deferredSave.await() }
            val deleteRule = mockk<DeleteMerchantAliasRule>()
            coEvery { deleteRule(owner, any()) } returns Result.failure(IllegalStateException("No active owner session"))

            val vm = MerchantAliasRulesViewModel(repository, session, saveRule, deleteRule)
            advanceUntilIdle()

            vm.onSourceTextChange("TAMBO PERU")
            vm.onSelectMerchant(merchant)
            vm.onConfirmMerchant()

            // Double tap while save is in flight must trigger only one command.
            vm.onSave()
            vm.onSave()
            runCurrent()
            assertTrue(vm.uiState.value.isSaving)

            deferredSave.complete(Result.failure(IllegalStateException("Category does not belong to the active owner")))
            advanceUntilIdle()

            coVerify(exactly = 1) { saveRule(owner, any(), merchant, merchant.id, null) }
            assertFalse(vm.uiState.value.isSaving)
            assertTrue(vm.uiState.value.isError)
            assertNotNull(vm.uiState.value.message)
            assertFalse(vm.uiState.value.message!!.contains("does not belong"))

            vm.onDelete(MerchantAliasRuleId.generate())
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isError)
            assertEquals("No hay una sesión activa. Vuelve a intentarlo.", vm.uiState.value.message)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
