package com.kipu.app.feature.categories.presentation

import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.usecase.SearchMerchantCatalog
import com.kipu.app.feature.categories.presentation.components.MerchantPickerViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MerchantPickerViewModelDebounceTest {
    @Test
    fun `search only creates Room flow for the settled query`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val queries = mutableListOf<String>()
            val repository = mockk<CategoriesRepository>()
            every { repository.observeMerchantCatalog() } returns emptyFlow()
            every { repository.observeMerchantCategoryFilters() } returns emptyFlow()
            every { repository.searchMerchants(any()) } answers {
                val query = firstArg<String>()
                flow {
                    queries += query
                    emit(emptyList())
                }
            }
            val viewModel = MerchantPickerViewModel(SearchMerchantCatalog(repository), repository)

            viewModel.onQueryChanged("ca")
            advanceTimeBy(100)
            viewModel.onQueryChanged("cafe")
            advanceTimeBy(299)
            assertEquals(emptyList<String>(), queries)
            advanceTimeBy(1)
            runCurrent()

            assertEquals(listOf("cafe"), queries)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
