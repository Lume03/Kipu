package com.kipu.app.feature.movements.data.local

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.kipu.app.feature.movements.domain.model.MovementFinancialState
import com.kipu.app.feature.movements.domain.model.MovementHistoryQuery

// Legacy transaction rows project ledger facts with "legacy:" followed by the fact ID.
// Classify a correction through its opening anchor and operation, even when its adjustment amount is zero.
internal const val VISIBLE_MOVEMENT_HISTORY = """
    COALESCE(transactions.legacy_kind, '') != 'OPENING'
    AND (
        COALESCE(transactions.legacy_kind, '') NOT IN ('ADJUSTMENT', 'REVERSAL')
        OR transactions.id NOT GLOB 'legacy:*'
        OR NOT EXISTS (
            SELECT 1 FROM financial_movements fact
            JOIN financial_movements adjustment ON adjustment.user_id = fact.user_id
              AND adjustment.operation_id = fact.operation_id
              AND adjustment.account_id = fact.account_id AND adjustment.kind = 'ADJUSTMENT'
            JOIN financial_movements opening ON opening.user_id = adjustment.user_id
              AND opening.id = adjustment.adjusts_movement_id AND opening.kind = 'OPENING'
            WHERE fact.user_id = transactions.user_id AND fact.id = SUBSTR(transactions.id, 8)
        )
    )
"""

object MovementQuerySqlBuilder {
    fun build(userId: String, query: MovementHistoryQuery): SupportSQLiteQuery {
        val sql = StringBuilder("SELECT * FROM transactions")
        val args = mutableListOf<Any>()
        appendFilters(sql, args, userId, query, includeCursor = true)

        val fetchLimit = query.limit + 1
        sql.append(" ORDER BY occurred_at DESC, id DESC LIMIT ?")
        args.add(fetchLimit)
        return SimpleSQLiteQuery(sql.toString(), args.toTypedArray())
    }

    fun buildCount(userId: String, query: MovementHistoryQuery): SupportSQLiteQuery {
        val sql = StringBuilder("SELECT COUNT(*) AS total_count FROM transactions")
        val args = mutableListOf<Any>()
        appendFilters(sql, args, userId, query, includeCursor = false)
        return SimpleSQLiteQuery(sql.toString(), args.toTypedArray())
    }

    fun buildNetFlow(userId: String, query: MovementHistoryQuery): SupportSQLiteQuery {
        val sql = StringBuilder(
            "SELECT UPPER(currency_code) AS currency_code, " +
                "SUM(CASE WHEN type = 'INCOME' THEN amount_minor ELSE -amount_minor END) AS net_amount_minor " +
                "FROM transactions"
        )
        val args = mutableListOf<Any>()
        appendFilters(sql, args, userId, query, includeCursor = false)
        // A revised movement still represents its current financial effect. Revisions replace
        // the payload while preserving the transaction row, so they remain part of net flow.
        sql.append(" AND status IN ('ACTIVE', 'CONFIRMED', 'REVISED')")
        sql.append(" AND type != 'TRANSFER'")
        sql.append(" AND (legacy_kind IS NULL OR legacy_kind NOT IN ('OPENING', 'ADJUSTMENT', 'REVERSAL', 'CARD_PAYMENT_CASH'))")
        sql.append(" AND COALESCE(UPPER(operation_kind), UPPER(legacy_kind), '') NOT IN ('DEBT_DISBURSEMENT', 'DEBT_PAYMENT', 'REFUND')")
        sql.append(" GROUP BY UPPER(currency_code)")
        return SimpleSQLiteQuery(sql.toString(), args.toTypedArray())
    }

    private fun appendFilters(
        sql: StringBuilder,
        args: MutableList<Any>,
        userId: String,
        query: MovementHistoryQuery,
        includeCursor: Boolean,
    ) {
        sql.append(" WHERE user_id = ? AND ").append(VISIBLE_MOVEMENT_HISTORY)
        if (query.advancedCriteria?.financialStates?.contains(MovementFinancialState.LEGACY_FAILED) != true) {
            sql.append(" AND status != 'FAILED'")
        }
        args.add(userId)

        if (query.advancedCriteria?.hasInstrumentSelection != true) {
            query.contextAccountId?.let { accountId ->
                sql.append(" AND (source_account_id = ? OR destination_account_id = ?)")
                args.add(accountId)
                args.add(accountId)
            }
            query.contextPaymentChannel?.let { channel ->
                sql.append(" AND source = ?")
                args.add(channel.name)
            }
        }

        // Date range
        if (query.fromInclusive != null) {
            sql.append(" AND occurred_at >= ?")
            args.add(query.fromInclusive)
        }
        if (query.toExclusive != null) {
            sql.append(" AND occurred_at < ?")
            args.add(query.toExclusive)
        }

        // Types
        if (query.types.isNotEmpty()) {
            val placeholders = query.types.joinToString(",") { "?" }
            sql.append(" AND type IN ($placeholders)")
            query.types.forEach { args.add(it.name) }
        }

        // Search text across merchant provisional, note, category name, catalog merchant name, or source account alias.
        val text = query.queryText?.trim()
        if (!text.isNullOrBlank()) {
            val pattern = "%$text%"
            sql.append(
                " AND (" +
                    "merchant_provisional_text LIKE ? " +
                    "OR note LIKE ? " +
                    "OR category_id IN (SELECT category_id FROM category_presentations WHERE user_id = ? AND name LIKE ?) " +
                    "OR merchant_id IN (SELECT id FROM merchant_catalog_cache WHERE name LIKE ?) " +
                    "OR source_account_id IN (SELECT id FROM accounts WHERE user_id = ? AND alias LIKE ?)" +
                    ")"
            )
            args.add(pattern)
            args.add(pattern)
            args.add(userId)
            args.add(pattern)
            args.add(pattern)
            args.add(userId)
            args.add(pattern)
        }

        // Advanced criteria
        val adv = query.advancedCriteria
        if (adv != null) {
            if (adv.hasInstrumentSelection) {
                val instruments = buildList {
                    if (adv.accountIds.isNotEmpty()) {
                        val placeholders = adv.accountIds.joinToString(",") { "?" }
                        add("source_account_id IN ($placeholders)")
                        add("destination_account_id IN ($placeholders)")
                        args.addAll(adv.accountIds)
                        args.addAll(adv.accountIds)
                    }
                    if (adv.cardIds.isNotEmpty()) {
                        val placeholders = adv.cardIds.joinToString(",") { "?" }
                        add("card_id IN ($placeholders)")
                        args.addAll(adv.cardIds)
                    }
                    if (adv.paymentChannels.isNotEmpty()) {
                        val placeholders = adv.paymentChannels.joinToString(",") { "?" }
                        add("source IN ($placeholders)")
                        args.addAll(adv.paymentChannels.map { it.name })
                    }
                }
                sql.append(instruments.joinToString(" OR ", " AND (", ")"))
            }
            if (adv.categoryIds.isNotEmpty()) {
                val placeholders = adv.categoryIds.joinToString(",") { "?" }
                sql.append(" AND category_id IN ($placeholders)")
                adv.categoryIds.forEach { args.add(it) }
            }
            if (adv.merchantIds.isNotEmpty()) {
                val placeholders = adv.merchantIds.joinToString(",") { "?" }
                sql.append(" AND (merchant_id IN ($placeholders) OR merchant_provisional_text IN ($placeholders))")
                adv.merchantIds.forEach { args.add(it) }
                adv.merchantIds.forEach { args.add(it) }
            }
            if (adv.sources.isNotEmpty()) {
                val placeholders = adv.sources.joinToString(",") { "?" }
                sql.append(" AND capture_source IN ($placeholders)")
                adv.sources.forEach { args.add(it.name) }
            }
            if (adv.minAmountMinor != null) {
                sql.append(" AND amount_minor >= ?")
                args.add(adv.minAmountMinor)
            }
            if (adv.maxAmountMinor != null) {
                sql.append(" AND amount_minor <= ?")
                args.add(adv.maxAmountMinor)
            }
            if (!adv.currency.isNullOrBlank()) {
                sql.append(" AND currency_code = ?")
                args.add(adv.currency)
            }
            if (adv.financialStates.isNotEmpty()) {
                val statuses = adv.financialStates.flatMap { state ->
                    when (state) {
                        MovementFinancialState.CONFIRMED -> listOf("ACTIVE", "CONFIRMED")
                        MovementFinancialState.LEGACY_FAILED -> listOf("FAILED")
                        MovementFinancialState.REVISED -> listOf("REVISED")
                        MovementFinancialState.VOIDED -> listOf("VOIDED")
                    }
                }.distinct()
                val placeholders = statuses.joinToString(",") { "?" }
                sql.append(" AND status IN ($placeholders)")
                statuses.forEach(args::add)
            }
            if (adv.syncStatuses.isNotEmpty()) {
                val placeholders = adv.syncStatuses.joinToString(",") { "?" }
                sql.append(" AND sync_status IN ($placeholders)")
                adv.syncStatuses.forEach { args.add(it.name) }
            }
        }

        // Keyset Pagination Cursor: (occurred_at < cursor.occurredAt) OR (occurred_at == cursor.occurredAt AND id < cursor.transactionId)
        if (includeCursor && query.cursor != null) {
            sql.append(" AND (occurred_at < ? OR (occurred_at = ? AND id < ?))")
            args.add(query.cursor.occurredAt)
            args.add(query.cursor.occurredAt)
            args.add(query.cursor.transactionId)
        }

    }
}
