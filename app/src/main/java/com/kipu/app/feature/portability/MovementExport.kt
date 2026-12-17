package com.kipu.app.feature.portability

import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.feature.movements.data.local.TransactionEntity
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Stable CSV representation; money remains in integer minor units. */
object MovementExport {
    fun csv(owner: String, transactions: List<TransactionEntity>): String = buildString {
        require(owner.isNotBlank())
        append("id,type,amount_minor,currency_code,occurred_at,note,source_account_id,destination_account_id,card_id,category_id,merchant_id,status\r\n")
        transactions.asSequence().filter { it.userId == owner }.sortedBy { it.id }.forEach { item ->
            val occurredAt = Instant.ofEpochMilli(item.occurredAt).atZone(LIMA_BUSINESS_ZONE)
            append(listOf(item.id, item.type, item.amountMinor.toString(), item.currencyCode,
                DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(occurredAt), item.note.orEmpty(), item.sourceAccountId.orEmpty(),
                item.destinationAccountId.orEmpty(), item.cardId.orEmpty(), item.categoryId.orEmpty(),
                item.merchantId.orEmpty(), item.status).joinToString(",") { escape(it) })
            append("\r\n")
        }
    }

    private fun escape(value: String): String {
        val safe = if (value.firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }
}
