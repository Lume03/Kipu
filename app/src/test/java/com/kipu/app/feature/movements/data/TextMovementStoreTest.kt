package com.kipu.app.feature.movements.data

import com.kipu.app.feature.movements.domain.DraftMerchantDiscovery
import com.kipu.app.feature.movements.domain.DraftMerchantSuggestion
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.model.MovementSource
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TextMovementStoreTest {
    @Test
    fun rejectsPendingMerchantDecisionsBeforeReadingOrWriting() = runTest {
        val store = TextMovementStore(mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk())
        val draft = MovementDraft(date = LocalDate.of(2026, 11, 29), amountMinor = 2500,
            accountId = "account", categoryId = "category")
        for (pending in listOf(
            draft.copy(merchantSuggestion = DraftMerchantSuggestion("JSB", "JVC")),
            draft.copy(merchantDiscovery = DraftMerchantDiscovery.Searching),
            draft.copy(merchantDiscovery = DraftMerchantDiscovery.Choices(emptyList())),
        )) {
            val failure = runCatching {
                store.save("owner", listOf(pending), false, MovementSource.TEXT)
            }.exceptionOrNull()
            assertTrue("Expected an invalid draft, received $failure", failure is IllegalArgumentException)
        }
    }
}
