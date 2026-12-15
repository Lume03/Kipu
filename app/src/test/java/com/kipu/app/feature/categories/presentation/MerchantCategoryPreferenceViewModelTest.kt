package com.kipu.app.feature.categories.presentation

import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.*
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.*
import com.kipu.app.feature.categories.domain.usecase.*
import com.kipu.app.feature.categories.presentation.merchantrules.MerchantCategoryPreferenceViewModel
import io.mockk.*
import io.mockk.coVerify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MerchantCategoryPreferenceViewModelTest {
    @Test fun `merchant lookup waits for the settled query`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = UserId.generate()
            val queries = mutableListOf<String>()
            val repository = mockk<CategoriesRepository>()
            every { repository.observeMerchantCatalog() } returns flowOf(emptyList())
            every { repository.observeCategories(owner) } returns flowOf(emptyList())
            every { repository.observeCategoryPresentations(owner) } returns flowOf(emptyList())
            every { repository.observeMerchantCategoryPreferences(owner) } returns flowOf(emptyList())
            every { repository.searchMerchants(any()) } answers {
                val query = firstArg<String>()
                flow { queries += query; emit(emptyList()) }
            }
            val session = mockk<SessionCoordinator>()
            every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner.value, RemoteSession.Absent))
            val viewModel = MerchantCategoryPreferenceViewModel(repository, session, mockk(), mockk())
            runCurrent()

            viewModel.onMerchantQueryChange("ca")
            advanceTimeBy(100)
            viewModel.onMerchantQueryChange("cafe")
            advanceTimeBy(299)
            assertEquals(emptyList<String>(), queries)
            advanceTimeBy(1)
            runCurrent()

            assertEquals(listOf("cafe"), queries)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `refresh preserves an unsaved choice and follows remote preference after save`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = UserId.generate()
            val first = Category(CategoryId.generate(), owner, null, CategoryOrigin.CUSTOM, true, categoryType=CategoryType.EXPENSE)
            val draft = first.copy(id=CategoryId.generate())
            val merchant = MerchantCatalogEntry(MerchantId.generate(), "Shop", "shop")
            val preference = MerchantCategoryPreference(owner, merchant.id, first.id)
            val preferences = MutableStateFlow(listOf(preference))
            val repository = mockk<CategoriesRepository>()
            every { repository.observeMerchantCatalog() } returns flowOf(listOf(merchant))
            every { repository.observeCategories(owner) } returns flowOf(listOf(first,draft))
            every { repository.observeCategoryPresentations(owner) } returns flowOf(emptyList())
            every { repository.observeMerchantCategoryPreferences(owner) } returns preferences
            val session = mockk<SessionCoordinator>()
            every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner.value,RemoteSession.Absent))
            val save = mockk<SetMerchantCategoryPreference>()
            coEvery { save(owner,merchant.id,draft.id) } returns Result.success(preference.copy(categoryId=draft.id))
            val vm = MerchantCategoryPreferenceViewModel(repository,session,save,mockk(relaxed=true))
            runCurrent()
            vm.onSelectMerchant(merchant)
            vm.onSelectCategory(draft.id)
            preferences.value = listOf(preference.copy(revision=2))
            runCurrent()
            assertEquals(draft.id,vm.uiState.value.selectedCategoryId)
            vm.onSave()
            runCurrent()
            preferences.value = listOf(preference.copy(categoryId=draft.id,revision=3))
            runCurrent()
            assertEquals(draft.id,vm.uiState.value.selectedCategoryId)
            preferences.value = listOf(preference.copy(revision=4))
            runCurrent()
            assertEquals(first.id,vm.uiState.value.selectedCategoryId)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `onSelectMerchant updates existingPreference, onClear keeps form on failure, and onSave guards double tap`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val owner = UserId.generate()
            val cat = Category(CategoryId.generate(), owner, null, CategoryOrigin.CUSTOM, true, categoryType = CategoryType.EXPENSE)
            val merchantA = MerchantCatalogEntry(MerchantId.generate(), "Shop A", "shop a")
            val merchantB = MerchantCatalogEntry(MerchantId.generate(), "Shop B", "shop b")
            val prefA = MerchantCategoryPreference(owner, merchantA.id, cat.id)
            val repository = mockk<CategoriesRepository>()
            every { repository.observeMerchantCatalog() } returns flowOf(listOf(merchantA, merchantB))
            every { repository.observeCategories(owner) } returns flowOf(listOf(cat))
            every { repository.observeCategoryPresentations(owner) } returns flowOf(emptyList())
            every { repository.observeMerchantCategoryPreferences(owner) } returns flowOf(listOf(prefA))
            val session = mockk<SessionCoordinator>()
            every { session.localAccess } returns MutableStateFlow(LocalAccess.Available(owner.value, RemoteSession.Absent))

            val deferredSave = CompletableDeferred<Result<MerchantCategoryPreference>>()
            val save = mockk<SetMerchantCategoryPreference>()
            coEvery { save(owner, merchantB.id, cat.id) } coAnswers { deferredSave.await() }
            val delete = mockk<DeleteMerchantCategoryPreference>()
            coEvery { delete(owner, merchantA.id) } returns Result.failure(IllegalStateException("Preference revision changed"))

            val vm = MerchantCategoryPreferenceViewModel(repository, session, save, delete)
            runCurrent()

            vm.onSelectMerchant(merchantA)
            assertEquals(prefA, vm.uiState.value.existingPreference)
            assertEquals(cat.id, vm.uiState.value.selectedCategoryId)

            // Failed clear must preserve form fields and expose Spanish error + isError flag.
            vm.onClear()
            runCurrent()
            assertEquals(prefA, vm.uiState.value.existingPreference)
            assertEquals(cat.id, vm.uiState.value.selectedCategoryId)
            assertTrue(vm.uiState.value.isError)
            assertFalse(vm.uiState.value.message!!.contains("revision changed"))

            // Switching to merchant B must clear stale existingPreference.
            vm.onSelectMerchant(merchantB)
            assertNull(vm.uiState.value.existingPreference)
            assertNull(vm.uiState.value.selectedCategoryId)

            // Double tap onSave must invoke setPreference only once.
            vm.onSelectCategory(cat.id)
            vm.onSave()
            vm.onSave()
            runCurrent()
            assertTrue(vm.uiState.value.isSaving)
            deferredSave.complete(Result.success(MerchantCategoryPreference(owner, merchantB.id, cat.id)))
            runCurrent()
            coVerify(exactly = 1) { save(owner, merchantB.id, cat.id) }
            assertFalse(vm.uiState.value.isError)
        } finally { Dispatchers.resetMain() }
    }
}
