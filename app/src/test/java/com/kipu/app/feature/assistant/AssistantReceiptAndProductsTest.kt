package com.kipu.app.feature.assistant

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.assistant.data.ReceiptDetails
import com.kipu.app.feature.assistant.data.parseSunatQr
import com.kipu.app.feature.assistant.domain.ProductPurchase
import com.kipu.app.feature.assistant.domain.productReport
import com.kipu.app.feature.assistant.domain.splitReceipt
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AssistantReceiptAndProductsTest {
    private val today = LocalDate.of(2026, 12, 1)
    private val qr = "20131312955|03|B001|00000123|3.82|25.00|30/11/2026|0|-|hash"

    @Test fun sunatQrValidatesIssuerMoneyAndDateAndDropsBuyerFields() {
        val result = requireNotNull(parseSunatQr(qr, today))
        assertEquals("123", result.numero)
        assertEquals("2026-11-30", result.fecha)
        assertEquals("25.00", result.total)
        assertNull(parseSunatQr(qr.replace("20131312955", "20131312956"), today))
        assertNull(parseSunatQr(qr.replace("30/11/2026", "31/11/2026"), today))
        assertNull(parseSunatQr(qr.replace("|3.82|", "|26|"), today))
        assertNull(parseSunatQr(qr.replace("|B001|", "|F001|"), today))
    }

    @Test fun productQueriesNormalizeAndGroupWithWeightedUnitPrices() {
        val all = listOf(
            ProductPurchase("Léche", "Tambó", "PEN", 2.0, 800),
            ProductPurchase("Leches", "Tambo", "PEN", 1.0, 300),
            ProductPurchase("Leche", "Otro", "PEN", 1.0, 200),
            ProductPurchase("Leche", "Otro", "USD", 1.0, 100),
            ProductPurchase("Pepsi", "Tambo", "PEN", 1.0, 500),
        )
        val report = productReport(all, "LECHES", "precio")
        assertEquals(listOf("Otro", "Tambó"), report.comercios.filter { it.moneda == "PEN" }.map { it.nombre })
        assertEquals(367L, report.comercios.first { it.nombre == "Tambó" }.promedio.minorUnits)
        assertEquals(300L, report.comercios.first { it.nombre == "Tambó" }.minimo.minorUnits)
        assertEquals(1300L, report.totales.first { it.moneda == "PEN" }.total.minorUnits)
        assertEquals("Pepsi", productReport(all, "gaseosas", "gasto").productos.single().nombre)
        assertEquals("Léche", productReport(all, "TAMBO", "comercio").productos.first().nombre)
        assertTrue(productReport(all, "pan", "gasto").totales.isEmpty())
    }

    @Test fun splittingKeepsEveryProductAndPreservesTheOfficialTotal() {
        val lines = listOf(MovementLineItem("Leche", 1.0, 800), MovementLineItem("Jabón", 1.0, 200),
            MovementLineItem("Descuento", 1.0, -100))
        val draft = MovementDraft(amountMinor = 850, date = today, accountId = "cash", merchantId = "tambo",
            categoryId = "food", currency = Currency.PEN, receiptKey = "20131312955/B001-123")
        val receipt = ReceiptDetails(Currency.PEN, items = lines, categorias_items = listOf("food", "home", null))
        val split = splitReceipt(draft, receipt, setOf("food", "home"))
        assertEquals(listOf("food", "home"), split.map { it.categoryId })
        assertEquals(lines.toSet(), split.flatMap { it.lineItems }.toSet())
        assertEquals(850L, split.sumOf { requireNotNull(it.amountMinor) })
        assertTrue(split.all { it.accountId == draft.accountId && it.merchantId == draft.merchantId &&
            it.date == draft.date && it.receiptKey == draft.receiptKey })
        assertTrue(splitReceipt(draft, receipt, setOf("food")).isEmpty())
    }
}
