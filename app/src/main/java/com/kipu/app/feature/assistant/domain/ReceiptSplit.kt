package com.kipu.app.feature.assistant.domain

import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.feature.assistant.data.ReceiptDetails
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.movements.domain.model.TransactionStatus
import java.time.Instant
import com.kipu.app.feature.movements.domain.MovementDraft

internal fun findReceiptDuplicate(
    draft: MovementDraft, merchant: String?, existing: List<TransactionItem>,
): String? {
    val name = merchant?.takeIf(String::isNotBlank)?.let(MerchantAliasRules::normalize)
    return existing.firstOrNull { item ->
        val movement = item.transaction
        val existingName = (item.merchantName ?: movement.merchantProvisionalText)
            ?.takeIf(String::isNotBlank)?.let(MerchantAliasRules::normalize)
        val merchantMatches = when {
            draft.merchantId != null && movement.merchantId != null -> draft.merchantId == movement.merchantId
            name != null && existingName != null -> name == existingName
            else -> (draft.merchantId == null && name == null) ||
                (movement.merchantId == null && existingName == null)
        }
        movement.status == TransactionStatus.ACTIVE && movement.type == MovementType.EXPENSE &&
            movement.amountMinor == draft.amountMinor && movement.currency == draft.currency?.name &&
            Instant.ofEpochMilli(movement.occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalDate() == draft.date &&
            merchantMatches
    }?.transaction?.id
}

internal fun splitReceipt(
    draft: MovementDraft, receipt: ReceiptDetails, activeCategories: Set<String>,
): List<MovementDraft> {
    val total = draft.amountMinor ?: return emptyList()
    val groups = receipt.items.indices.groupBy { index ->
        receipt.categorias_items.getOrNull(index)?.takeIf(activeCategories::contains) ?: draft.categoryId
    }.mapValues { (_, indices) -> indices.map(receipt.items::get) }
    val positive = groups.filterValues { rows -> rows.sumOf { it.amountMinor } > 0 }
    if (positive.size < 2 || total < positive.size) return emptyList()
    val ordered = positive.entries.sortedByDescending { (_, rows) -> rows.sumOf { it.amountMinor } }
    val adjustments = groups.filterKeys { it !in positive }.values.flatten()
    var difference = total - positive.values.sumOf { rows -> rows.sumOf { it.amountMinor } }
    return ordered.mapIndexed { index, (category, items) ->
        val subtotal = items.sumOf { it.amountMinor }
        val adjustment = difference.coerceAtLeast(1 - subtotal)
        difference -= adjustment
        draft.copy(
            categoryId = category,
            categoryAlternatives = emptyList(),
            amountMinor = subtotal + adjustment,
            amountAlternativeMinor = null,
            lineItems = if (index == 0) items + adjustments else items,
        )
    }
}
