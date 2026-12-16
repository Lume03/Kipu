package com.kipu.app.feature.accounts.presentation.instruments

import com.kipu.app.feature.accounts.domain.model.CardNetwork
import org.junit.Assert.assertEquals
import org.junit.Test

class CreditProductFilterTest {
    @Test fun countsAndSearchCombineWithNetwork() {
        val products = listOf(CatalogProductChoice("Visa Gold", CardNetwork.VISA), CatalogProductChoice("Visa Black", CardNetwork.VISA), CatalogProductChoice("Amex Gold", CardNetwork.AMEX))
        val result = filterCreditProducts(products, CardNetwork.VISA, "gold")
        assertEquals(mapOf(CardNetwork.VISA to 2, CardNetwork.AMEX to 1), result.networkCounts)
        assertEquals(listOf(products[0]), result.products)
        assertEquals(products, filterCreditProducts(products, null, " ").products)
    }
}
