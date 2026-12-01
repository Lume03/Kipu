package com.kipu.app.feature.assistant.domain

import com.kipu.app.feature.assistant.data.*
import java.math.BigDecimal
import java.math.RoundingMode

internal data class ProductPurchase(val product: String, val merchant: String, val currency: String,
    val quantity: Double, val amount: Long, val avatar: AssistantAvatar? = null)

internal fun productKey(value: String) = agentEntityKey(value).split(" ").joinToString(" ") { word ->
    when {
        word.length > 3 && word.endsWith("ces") -> word.dropLast(3) + "z"
        word.length > 3 && word.endsWith("s") -> word.dropLast(1)
        else -> word
    }
}

private fun searchable(value: String): Set<String> {
    val words = productKey(value).split(" ").toMutableSet()
    if (words.any { it in setOf("bebida", "gaseosa", "cola", "kola", "pepsi", "sprite", "fanta") })
        words.addAll(listOf("gaseosa", "bebida"))
    return words
}

internal fun productReport(all: List<ProductPurchase>, query: String, mode: String): AssistantToolData.Products {
    val rows = all.filter { row ->
        if (mode == "comercio") agentEntityKey(row.merchant) == agentEntityKey(query)
        else searchable(row.product).containsAll(productKey(query).split(" "))
    }
    fun unitPrice(amount: Long, quantity: BigDecimal) =
        AssistantMoney(amount.toBigDecimal().divide(quantity, 0, RoundingMode.HALF_UP).longValueExact())
    fun summarize(merchant: Boolean): List<ProductRow> {
        val groups = rows.groupBy { (if (merchant) agentEntityKey(it.merchant) else productKey(it.product)) to it.currency }
        val result = groups.values.map { lines ->
            val first = lines.first()
            val quantity = lines.sumOf { BigDecimal.valueOf(it.quantity) }
            val total = lines.sumOf { it.amount }
            val avatar = first.avatar
            ProductRow(safeAgentLabel(if (merchant) first.merchant else first.product, "Producto"), first.currency,
                AssistantMoney(total), quantity.toDouble(), unitPrice(total, quantity),
                AssistantMoney(lines.minOf { unitPrice(it.amount, BigDecimal.valueOf(it.quantity)).minorUnits }),
                if (merchant || avatar == null) avatar else AssistantAvatar(categoryId = avatar.categoryId, categoryIcon = avatar.categoryIcon))
        }
        val order = if (merchant && mode == "precio") compareBy<ProductRow> { it.minimo.minorUnits }
            .thenBy { it.promedio.minorUnits } else if (mode == "comercio") compareByDescending { it.cantidad }
            else compareByDescending { it.total.minorUnits }
        return result.sortedWith(compareBy<ProductRow> { it.moneda }.then(order).thenBy { it.nombre }).take(20)
    }
    return AssistantToolData.Products(rows.groupBy { it.currency }.map { (currency, items) ->
        ExpenseTotal(currency, AssistantMoney(items.sumOf { it.amount }))
    }, summarize(false), summarize(true))
}
