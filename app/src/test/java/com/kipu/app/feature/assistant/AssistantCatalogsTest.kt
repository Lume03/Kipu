package com.kipu.app.feature.assistant

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.assistant.data.AssistantCatalogs
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.DraftCategory
import com.kipu.app.feature.movements.domain.MovementDraftContext
import io.mockk.coEvery
import io.mockk.mockk
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantCatalogsTest {
    @Test fun filtersPrivateLabelsAndInvalidIdsAndKeepsMentionedMerchantWithinLimit() = runTest {
        val store = mockk<TextMovementStore>()
        val accounts = listOf(DraftAccount("private", "1234 5678 9012 3456", Currency.PEN)) +
            (1..110).map { DraftAccount("account-$it", "Cuenta $it", Currency.PEN) }
        val categories = listOf(DraftCategory("invalid id", "Comida"), DraftCategory("private", "qa@example.test")) +
            (1..110).map { DraftCategory("category-$it", "Categoría $it") }
        val merchants = (1..110).map { MerchantCatalogEntry(MerchantId("merchant-$it"), "Local $it", "local $it") }
        coEvery { store.loadContext("owner") } returns MovementDraftContext(LocalDate.of(2026, 11, 30),
            categories + categories, accounts + accounts,
            merchants + MerchantCatalogEntry(MerchantId("disabled"), "Local", "local", isActive = false))
        val result = AssistantCatalogs(store).load("owner", "USD", "Comí en Local 110")
        assertEquals((1..100).map { "account-$it" }, result.cuentas.map { it.id })
        assertEquals((1..100).map { "category-$it" }, result.categorias.map { it.id })
        assertEquals(100, result.comercios.size)
        assertEquals("merchant-110", result.comercios.first().id)
        assertEquals(listOf("PEN", "USD"), result.monedas)
        assertEquals("USD", result.moneda)
    }
}
