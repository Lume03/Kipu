package com.kipu.app.feature.accounts.data.local

import com.kipu.app.core.database.KipuDatabase

internal class InstrumentDeletion(private val database: KipuDatabase) {
    fun hasActiveAffiliatedWallet(owner: String, accountId: String): Boolean =
        exists(
            """SELECT 1 FROM accounts WHERE user_id = ? AND linked_account_id = ?
                AND type = 'DIGITAL_WALLET' AND is_archived = 0 AND (deleted_at IS NULL OR deleted_at < 0)""",
            owner, accountId,
        )

    fun hasHistory(
        owner: String,
        id: String,
        isCard: Boolean,
        liabilityId: String? = null,
        excludedCard: String? = null,
    ): Boolean =
        exists(
            if (isCard) CARD_HISTORY else ACCOUNT_HISTORY,
            owner, id, "\"$id\"", excludedCard,
        ) || liabilityId?.let { hasHistory(owner, it, false, excludedCard = id) } == true

    suspend fun setDeletion(owner: String, id: String, isCard: Boolean, deletedAt: Long?) {
        if (isCard) {
            database.cardDao().setDeletion(owner, id, deletedAt)
            liabilityId(owner, id)?.let { database.accountDao().setDeletion(owner, it, deletedAt) }
        } else {
            database.accountDao().setDeletion(owner, id, deletedAt)
        }
    }

    /** Called in the same Room transaction that applies the receipt or feed change. */
    suspend fun applyPhysicalDeletion(owner: String, id: String, isCard: Boolean) {
        val liability = if (isCard) liabilityId(owner, id) else null
        if (hasHistory(owner, id, isCard, liability)) {
            // A local-only reference may have been added while another device was deleting.
            setDeletion(owner, id, isCard, System.currentTimeMillis() * 1_000L)
            return
        }
        if (isCard) {
            database.cardDao().delete(owner, id)
            liability?.let { deleteAccount(owner, it) }
        } else {
            deleteAccount(owner, id)
        }
    }

    suspend fun liabilityId(owner: String, cardId: String): String? {
        val card = database.cardDao().getById(owner, cardId) ?: return null
        return card.accountId.takeIf { card.type == "CREDIT" }
    }

    private suspend fun deleteAccount(owner: String, id: String) {
        val sql = database.openHelper.writableDatabase
        val openings = sql.query(
            """SELECT m.id FROM financial_movements m JOIN accounts a
                ON a.user_id=m.user_id AND a.id=m.account_id AND a.creation_operation_id=m.operation_id
                WHERE m.user_id=? AND m.account_id=? AND m.opening_account_id=a.id AND m.kind='OPENING' AND m.operation_sequence=0""",
            arrayOf(owner, id),
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        val dao = database.financialMovementDao()
        dao.deleteSyntheticOpeningLedger(owner, "remote:opening:$id")
        for (opening in openings) {
            val legacyId = "legacy:$opening"
            dao.deleteSyntheticOpeningLedger(owner, legacyId)
            sql.execSQL("DELETE FROM transactions WHERE user_id=? AND id=? AND legacy_kind='OPENING'", arrayOf(owner, legacyId))
            sql.execSQL("DELETE FROM financial_movements WHERE user_id=? AND id=?", arrayOf(owner, opening))
        }
        sql.execSQL("DELETE FROM balance_projections WHERE user_id=? AND account_id=?", arrayOf(owner, id))
        database.accountDao().delete(owner, id)
    }

    private fun exists(sql: String, vararg args: String?): Boolean =
        database.openHelper.readableDatabase.query(sql, args).use { it.moveToFirst() }

    private companion object {
        val SHARED_HISTORY = """
            UNION ALL SELECT 1 FROM recurrences, target WHERE user_id=owner AND instr(template_transaction, quoted_id)>0
            UNION ALL SELECT 1 FROM transaction_revisions, target WHERE user_id=owner
                AND (instr(previous_payload, quoted_id)>0 OR instr(new_payload, quoted_id)>0)
            UNION ALL SELECT 1 FROM movement_conflict_proposals, target WHERE user_id=owner AND instr(proposed_snapshot, quoted_id)>0
            UNION ALL SELECT 1 FROM instrument_sync_outbox, target WHERE user_id=owner
                AND command_type NOT IN ('DELETE_INSTRUMENT','DELETE_UNUSED_CARD')
                AND state NOT IN ('SYNCED','DISCARDED') AND (aggregate_id=target.id OR instr(payload_json, quoted_id)>0)
            UNION ALL SELECT 1 FROM movement_outbox, target WHERE user_id=owner
                AND state NOT IN ('SYNCED','DISCARDED') AND instr(payload, quoted_id)>0
            UNION ALL SELECT 1 FROM goal_command_outbox, target WHERE user_id=owner
                AND state NOT IN ('APPLIED','DUPLICATE','DISCARDED') AND instr(payload, quoted_id)>0
            UNION ALL SELECT 1 FROM debt_command_outbox, target WHERE user_id=owner
                AND state NOT IN ('APPLIED','DUPLICATE','DISCARDED') AND instr(payload, quoted_id)>0
            UNION ALL SELECT 1 FROM recurrence_command_outbox, target WHERE user_id=owner
                AND state NOT IN ('APPLIED','DUPLICATE','DISCARDED') AND instr(payload, quoted_id)>0
            UNION ALL SELECT 1 FROM budget_sync_outbox, target WHERE user_id=owner
                AND state NOT IN ('COMPLETED','DISCARDED') AND instr(payload_json, quoted_id)>0
        """.trimIndent()

        val ACCOUNT_HISTORY = """
            WITH target(owner, id, quoted_id, excluded_card) AS (VALUES (?, ?, ?, ?)),
            opening AS (
                SELECT 'legacy:' || m.id AS legacy_id, m.id FROM financial_movements m
                JOIN target ON m.user_id=owner AND m.account_id=target.id
                JOIN accounts a ON a.user_id=owner AND a.id=target.id AND a.creation_operation_id=m.operation_id
                WHERE m.kind='OPENING' AND m.opening_account_id=target.id AND m.operation_sequence=0
            )
            SELECT 1 FROM financial_movements m, target WHERE m.user_id=owner
                AND (m.account_id=target.id OR m.opening_account_id=target.id)
                AND m.id NOT IN (SELECT id FROM opening)
            UNION ALL SELECT 1 FROM transactions t, target WHERE t.user_id=owner
                AND (t.source_account_id=target.id OR t.destination_account_id=target.id)
                AND NOT (t.legacy_kind IS 'OPENING' AND t.id IN (SELECT legacy_id FROM opening))
            UNION ALL SELECT 1 FROM ledger_entries le, target WHERE le.user_id=owner AND le.account_id=target.id
                AND le.id != 'remote:opening:' || target.id
                AND le.id NOT IN (SELECT legacy_id FROM opening)
            UNION ALL SELECT 1 FROM accounts a, target WHERE a.user_id=owner AND a.linked_account_id=target.id
            UNION ALL SELECT 1 FROM cards c, target WHERE c.user_id=owner AND c.account_id=target.id
                AND c.id IS NOT target.excluded_card
            UNION ALL SELECT 1 FROM goals g, target WHERE g.user_id=owner AND g.linked_account_id=target.id
            UNION ALL SELECT 1 FROM goal_events e, target WHERE e.user_id=owner AND e.backing_account_id=target.id
            UNION ALL SELECT 1 FROM capture_candidates c, target WHERE c.owner_id=owner AND c.account_id=target.id
            UNION ALL SELECT 1 FROM statement_import_lines l, target WHERE l.owner_id=owner AND l.source_account_id=target.id
            $SHARED_HISTORY
            LIMIT 1
        """.trimIndent()

        val CARD_HISTORY = """
            WITH target(owner, id, quoted_id, excluded_card) AS (VALUES (?, ?, ?, ?))
            SELECT 1 FROM financial_movements m, target WHERE m.user_id=owner AND m.card_id=target.id
            UNION ALL SELECT 1 FROM transactions t, target WHERE t.user_id=owner AND t.card_id=target.id
            UNION ALL SELECT 1 FROM capture_candidates c, target WHERE c.owner_id=owner AND c.card_id=target.id
            UNION ALL SELECT 1 FROM statement_imports s, target WHERE s.owner_id=owner AND s.card_id=target.id
            $SHARED_HISTORY
            LIMIT 1
        """.trimIndent()
    }
}
