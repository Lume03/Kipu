package com.kipu.app.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.content.ContentValues
import com.kipu.app.feature.accounts.domain.model.CreditLiabilityAccountIds

/**
 * Migration 1 -> 2: Adds EP-APS tables for profile caching, preference outbox,
 * device unlock settings, installation permission state, and account source consent,
 * preserving all existing EP-PLA tables without data loss.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `user_profiles` (
                `user_id` TEXT NOT NULL,
                `display_name` TEXT NOT NULL,
                `currency_code` TEXT NOT NULL,
                `time_zone` TEXT,
                `month_start` INTEGER NOT NULL,
                `hide_balances` INTEGER NOT NULL,
                `theme_mode` TEXT NOT NULL,
                `remote_revision` INTEGER NOT NULL,
                `remote_updated_at` INTEGER,
                `sync_state` TEXT NOT NULL,
                `updated_locally_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`)
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `profile_preference_outbox` (
                `operation_id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `expected_revision` INTEGER NOT NULL,
                `payload` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `attempt_count` INTEGER NOT NULL,
                `next_attempt_at` INTEGER,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`operation_id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_profile_preference_outbox_user_id` ON `profile_preference_outbox` (`user_id`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `device_account_settings` (
                `user_id` TEXT NOT NULL,
                `local_unlock_enabled` INTEGER NOT NULL,
                `unlock_authenticators` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`)
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `installation_permission_state` (
                `source` TEXT NOT NULL,
                `device_authorization` TEXT NOT NULL,
                `last_checked_at` INTEGER NOT NULL,
                PRIMARY KEY(`source`)
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `account_source_consent` (
                `user_id` TEXT NOT NULL,
                `source` TEXT NOT NULL,
                `consent_state` TEXT NOT NULL,
                `capability_state` TEXT NOT NULL,
                `explanation_version` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `source`)
            )
        """.trimIndent())
    }
}

/**
 * Migration 2 -> 3: Adds EP-CTA tables for accounts, cards, financial_movements,
 * and instrument_sync_outbox, preserving all existing EP-PLA and EP-APS tables.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. accounts
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `accounts` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `creation_operation_id` TEXT NOT NULL,
                `alias` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `currency` TEXT NOT NULL,
                `preset_id` TEXT,
                `color` TEXT,
                `icon` TEXT,
                `initial_balance_minor_units` INTEGER NOT NULL,
                `opened_at` INTEGER NOT NULL,
                `is_archived` INTEGER NOT NULL,
                `remote_revision` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `id`)
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_accounts_user_id_creation_operation_id` ON `accounts` (`user_id`, `creation_operation_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_user_id_is_archived` ON `accounts` (`user_id`, `is_archived`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_user_id_type` ON `accounts` (`user_id`, `type`)")

        // 2. cards
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `cards` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `creation_operation_id` TEXT NOT NULL,
                `account_id` TEXT,
                `alias` TEXT,
                `type` TEXT NOT NULL,
                `currency` TEXT NOT NULL,
                `network` TEXT NOT NULL,
                `issuer` TEXT NOT NULL,
                `last_four_digits` TEXT NOT NULL,
                `credit_limit_minor_units` INTEGER,
                `billing_day` INTEGER,
                `due_day` INTEGER,
                `preset_id` TEXT,
                `color` TEXT,
                `icon` TEXT,
                `is_archived` INTEGER NOT NULL,
                `remote_revision` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `id`),
                FOREIGN KEY(`user_id`, `account_id`) REFERENCES `accounts`(`user_id`, `id`) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cards_user_id_creation_operation_id` ON `cards` (`user_id`, `creation_operation_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cards_user_id_is_archived_type` ON `cards` (`user_id`, `is_archived`, `type`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cards_user_id_issuer_network_last_four_digits` ON `cards` (`user_id`, `issuer`, `network`, `last_four_digits`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_cards_user_id_account_id` ON `cards` (`user_id`, `account_id`)")

        // 3. financial_movements
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `financial_movements` (
                `id` TEXT NOT NULL,
                `operation_id` TEXT NOT NULL,
                `operation_sequence` INTEGER NOT NULL,
                `user_id` TEXT NOT NULL,
                `kind` TEXT NOT NULL,
                `amount_minor_units` INTEGER NOT NULL,
                `currency` TEXT NOT NULL,
                `account_id` TEXT,
                `card_id` TEXT,
                `opening_account_id` TEXT,
                `effective_at` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `reverses_movement_id` TEXT,
                `adjusts_movement_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `id`),
                FOREIGN KEY(`user_id`, `account_id`) REFERENCES `accounts`(`user_id`, `id`) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_financial_movements_user_id_operation_id_operation_sequence` ON `financial_movements` (`user_id`, `operation_id`, `operation_sequence`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_financial_movements_user_id_opening_account_id` ON `financial_movements` (`user_id`, `opening_account_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_financial_movements_user_id_account_id_status_effective_at` ON `financial_movements` (`user_id`, `account_id`, `status`, `effective_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_financial_movements_user_id_card_id_status_effective_at` ON `financial_movements` (`user_id`, `card_id`, `status`, `effective_at`)")

        // 4. instrument_sync_outbox
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `instrument_sync_outbox` (
                `operation_id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `command_type` TEXT NOT NULL,
                `aggregate_type` TEXT NOT NULL,
                `aggregate_id` TEXT NOT NULL,
                `predecessor_operation_id` TEXT,
                `expected_revision` INTEGER,
                `contract_version` INTEGER NOT NULL,
                `payload_json` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `state` TEXT NOT NULL,
                `attempt_count` INTEGER NOT NULL,
                `next_attempt_at` INTEGER,
                `error_code` TEXT,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `operation_id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_instrument_sync_outbox_user_id_state_next_attempt_at` ON `instrument_sync_outbox` (`user_id`, `state`, `next_attempt_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_instrument_sync_outbox_user_id_aggregate_type_aggregate_id` ON `instrument_sync_outbox` (`user_id`, `aggregate_type`, `aggregate_id`)")
    }
}

/**
 * Migration 3 -> 4: Adds EP-CCO tables for categories, category_presentations,
 * merchant_catalog_cache, category_conflicts, category_sync_outbox, and extends
 * financial_movements with category and merchant classification columns.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. categories
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `categories` (
                `id` TEXT NOT NULL,
                `user_id` TEXT,
                `parent_id` TEXT,
                `origin` TEXT NOT NULL,
                `is_active` INTEGER NOT NULL,
                `remote_revision` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_user_id` ON `categories` (`user_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parent_id` ON `categories` (`parent_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_user_id_is_active` ON `categories` (`user_id`, `is_active`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_origin` ON `categories` (`origin`)")

        // 2. category_presentations
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `category_presentations` (
                `category_id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `icon` TEXT NOT NULL,
                `color` TEXT NOT NULL,
                `remote_revision` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `category_id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_presentations_category_id` ON `category_presentations` (`category_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_presentations_user_id` ON `category_presentations` (`user_id`)")

        // 3. merchant_catalog_cache
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `merchant_catalog_cache` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `normalized_name` TEXT NOT NULL,
                `is_active` INTEGER NOT NULL,
                `version` INTEGER NOT NULL,
                `last_synced_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_merchant_catalog_cache_normalized_name` ON `merchant_catalog_cache` (`normalized_name`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_merchant_catalog_cache_is_active` ON `merchant_catalog_cache` (`is_active`)")

        // 4. category_conflicts
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `category_conflicts` (
                `id` TEXT NOT NULL,
                `category_id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `conflict_type` TEXT NOT NULL,
                `local_version` TEXT NOT NULL,
                `remote_version` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `resolution_operation_id` TEXT,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_conflicts_user_id_status` ON `category_conflicts` (`user_id`, `status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_conflicts_category_id` ON `category_conflicts` (`category_id`)")

        // 5. category_sync_outbox
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `category_sync_outbox` (
                `operation_id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `command_type` TEXT NOT NULL,
                `aggregate_type` TEXT NOT NULL,
                `aggregate_id` TEXT NOT NULL,
                `expected_revision` INTEGER,
                `payload_json` TEXT NOT NULL,
                `payload_hash` TEXT NOT NULL,
                `state` TEXT NOT NULL,
                `attempt_count` INTEGER NOT NULL,
                `next_attempt_at` INTEGER,
                `error_code` TEXT,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `operation_id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_sync_outbox_user_id_state_next_attempt_at` ON `category_sync_outbox` (`user_id`, `state`, `next_attempt_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_sync_outbox_user_id_aggregate_type_aggregate_id` ON `category_sync_outbox` (`user_id`, `aggregate_type`, `aggregate_id`)")

        // 6. Alter financial_movements with classification columns
        db.execSQL("ALTER TABLE `financial_movements` ADD COLUMN `category_id` TEXT")
        db.execSQL("ALTER TABLE `financial_movements` ADD COLUMN `merchant_id` TEXT")
        db.execSQL("ALTER TABLE `financial_movements` ADD COLUMN `merchant_provisional_text` TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_financial_movements_user_id_category_id` ON `financial_movements` (`user_id`, `category_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_financial_movements_merchant_id` ON `financial_movements` (`merchant_id`)")
    }
}

/**
 * Migration 4 -> 5: Adds EP-MOV tables for transactions, ledger_entries,
 * local_command_receipts, movement_outbox, and balance_projections.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 1. transactions
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `transactions` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `type` TEXT NOT NULL,
                `amount_minor` INTEGER NOT NULL,
                `currency_code` TEXT NOT NULL,
                `source_account_id` TEXT,
                `destination_account_id` TEXT,
                `category_id` TEXT,
                `merchant_id` TEXT,
                `occurred_at` INTEGER NOT NULL,
                `note` TEXT,
                `status` TEXT NOT NULL,
                `sync_status` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `id`),
                FOREIGN KEY(`user_id`, `source_account_id`) REFERENCES `accounts`(`user_id`, `id`) ON DELETE SET NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_user_id_occurred_at` ON `transactions` (`user_id`, `occurred_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_user_id_source_account_id_occurred_at` ON `transactions` (`user_id`, `source_account_id`, `occurred_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_user_id_sync_status` ON `transactions` (`user_id`, `sync_status`)")

        // 2. ledger_entries
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `ledger_entries` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `transaction_id` TEXT NOT NULL,
                `account_id` TEXT NOT NULL,
                `role` TEXT NOT NULL,
                `signed_amount_minor` INTEGER NOT NULL,
                `currency_code` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_user_id_transaction_id` ON `ledger_entries` (`user_id`, `transaction_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_ledger_entries_user_id_account_id` ON `ledger_entries` (`user_id`, `account_id`)")

        // 3. local_command_receipts
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `local_command_receipts` (
                `user_id` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `request_hash` TEXT NOT NULL,
                `transaction_id` TEXT,
                `status` TEXT NOT NULL,
                `response_payload` TEXT,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `idempotency_key`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_command_receipts_user_id_transaction_id` ON `local_command_receipts` (`user_id`, `transaction_id`)")

        // 4. movement_outbox
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `movement_outbox` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `idempotency_key` TEXT NOT NULL,
                `aggregate_id` TEXT NOT NULL,
                `payload` TEXT NOT NULL,
                `state` TEXT NOT NULL,
                `attempt_count` INTEGER NOT NULL,
                `next_attempt_at` INTEGER,
                `lease_until` INTEGER,
                `last_error_code` TEXT,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `id`)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_movement_outbox_user_id_state_next_attempt_at` ON `movement_outbox` (`user_id`, `state`, `next_attempt_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_movement_outbox_user_id_aggregate_id` ON `movement_outbox` (`user_id`, `aggregate_id`)")

        // 5. balance_projections
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `balance_projections` (
                `user_id` TEXT NOT NULL,
                `account_id` TEXT NOT NULL,
                `balance_minor` INTEGER NOT NULL,
                `currency_code` TEXT NOT NULL,
                `last_transaction_at` INTEGER,
                `updated_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `account_id`)
            )
        """.trimIndent())
    }
}

/**
 * Migration 5 -> 6: preserve posted account movements in the local ledger.
 * Card-only liability rows remain in financial_movements until the card model is migrated.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.query(
            """SELECT COUNT(*) FROM financial_movements
               WHERE account_id IS NOT NULL AND status = 'POSTED'
                 AND (amount_minor_units < -99999999999999 OR amount_minor_units > 99999999999999)"""
        ).use { cursor ->
            check(cursor.moveToFirst() && cursor.getLong(0) == 0L) {
                "Cannot migrate account movements outside the supported monetary range"
            }
        }

        db.execSQL("ALTER TABLE transactions ADD COLUMN legacy_kind TEXT")
        db.execSQL(
            """INSERT INTO transactions (
                   id, user_id, type, amount_minor, currency_code, source_account_id,
                   destination_account_id, category_id, merchant_id, legacy_kind,
                   occurred_at, note, status, sync_status, created_at, updated_at
               )
               SELECT 'legacy:' || id, user_id,
                   CASE WHEN amount_minor_units < 0 THEN 'EXPENSE' ELSE 'INCOME' END,
                   ABS(amount_minor_units), currency, account_id, NULL,
                   category_id, merchant_id, kind,
                   effective_at / 1000, NULL, 'ACTIVE', 'MIGRATED_LOCAL',
                   created_at / 1000, created_at / 1000
               FROM financial_movements
               WHERE account_id IS NOT NULL AND status = 'POSTED' AND amount_minor_units <> 0"""
        )
        db.execSQL(
            """INSERT INTO ledger_entries (
                   id, user_id, transaction_id, account_id, role,
                   signed_amount_minor, currency_code, created_at
               )
               SELECT 'legacy:' || id, user_id, 'legacy:' || id, account_id,
                   CASE WHEN amount_minor_units < 0 THEN 'SOURCE' ELSE 'DESTINATION' END,
                   amount_minor_units, currency, created_at / 1000
               FROM financial_movements
               WHERE account_id IS NOT NULL AND status = 'POSTED' AND amount_minor_units <> 0"""
        )
        db.execSQL(
            """INSERT OR REPLACE INTO balance_projections (
                   user_id, account_id, balance_minor, currency_code, last_transaction_at, updated_at
               )
               SELECT a.user_id, a.id, COALESCE(SUM(le.signed_amount_minor), 0),
                   a.currency, MAX(le.created_at), CAST(strftime('%s', 'now') AS INTEGER) * 1000
               FROM accounts a
               LEFT JOIN ledger_entries le ON le.user_id = a.user_id AND le.account_id = a.id
               GROUP BY a.user_id, a.id, a.currency"""
        )
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN merchant_provisional_text TEXT")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS movement_sync_checkpoints (
                user_id TEXT NOT NULL PRIMARY KEY,
                sequence INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """.trimIndent())
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS plan_selections (
                user_id TEXT NOT NULL,
                feature_key TEXT NOT NULL,
                revision INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(user_id, feature_key)
            )
        """.trimIndent())
        db.execSQL("""
            CREATE INDEX IF NOT EXISTS index_plan_selections_user_id_updated_at
            ON plan_selections(user_id, updated_at)
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS plan_selection_items (
                user_id TEXT NOT NULL,
                feature_key TEXT NOT NULL,
                resource_id TEXT NOT NULL,
                resource_type TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY(user_id, feature_key, resource_id),
                FOREIGN KEY(user_id, feature_key) REFERENCES plan_selections(user_id, feature_key) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE INDEX IF NOT EXISTS index_plan_selection_items_user_id_feature_key_resource_type
            ON plan_selection_items(user_id, feature_key, resource_type)
        """.trimIndent())
    }
}

/** Legacy categories remain untyped and therefore visible in both category tabs. */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `categories` ADD COLUMN `category_type` TEXT NOT NULL DEFAULT 'GENERAL'",
        )
    }
}

/**
 * Migration 10 -> 11: adds the local projections required by confirmed credit schedules,
 * immutable payment allocations and canonical card transaction metadata.
 */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `cards` ADD COLUMN `personal_tea_bps` INTEGER")
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `card_id` TEXT")
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `operation_kind` TEXT")
        db.execSQL("ALTER TABLE `transactions` ADD COLUMN `installment_count` INTEGER")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_user_id_card_id_occurred_at` ON `transactions` (`user_id`, `card_id`, `occurred_at`)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `credit_installments` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `transaction_id` TEXT NOT NULL,
                `installment_number` INTEGER NOT NULL,
                `due_date` INTEGER NOT NULL,
                `principal_minor` INTEGER NOT NULL,
                `interest_minor` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `revision` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                `deleted_at` INTEGER,
                PRIMARY KEY(`user_id`, `id`),
                FOREIGN KEY(`user_id`, `transaction_id`) REFERENCES `transactions`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_credit_installments_user_id_transaction_id_installment_number` ON `credit_installments` (`user_id`, `transaction_id`, `installment_number`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_credit_installments_user_id_due_date_status` ON `credit_installments` (`user_id`, `due_date`, `status`)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `credit_payment_allocations` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `payment_transaction_id` TEXT NOT NULL,
                `installment_id` TEXT NOT NULL,
                `allocated_minor` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`user_id`, `id`),
                FOREIGN KEY(`user_id`, `payment_transaction_id`) REFERENCES `transactions`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`user_id`, `installment_id`) REFERENCES `credit_installments`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_credit_payment_allocations_user_id_payment_transaction_id` ON `credit_payment_allocations` (`user_id`, `payment_transaction_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_credit_payment_allocations_user_id_installment_id` ON `credit_payment_allocations` (`user_id`, `installment_id`)")

        // Reclassify legacy cash-side card-payment transactions as transfers. The cash
        // ledger debit remains intact, while the old liability movement is folded into
        // a single opening liability below so the balance is not counted twice. Legacy
        // cash transactions use `legacy:<movement id>` as their local transaction ID.
        db.execSQL("""
            UPDATE `transactions`
            SET `type` = 'TRANSFER',
                `card_id` = (
                    SELECT liability.`card_id`
                    FROM `financial_movements` cash
                    JOIN `financial_movements` liability
                      ON liability.`user_id` = cash.`user_id`
                     AND liability.`operation_id` = cash.`operation_id`
                     AND liability.`kind` = 'CARD_PAYMENT_LIABILITY'
                    WHERE cash.`user_id` = `transactions`.`user_id`
                      AND 'legacy:' || cash.`id` = `transactions`.`id`
                      AND cash.`kind` = 'CARD_PAYMENT_CASH'
                    LIMIT 1
                ),
                `operation_kind` = 'CARD_PAYMENT',
                `installment_count` = 1
            WHERE `legacy_kind` = 'CARD_PAYMENT_CASH'
        """.trimIndent())

        // Carry forward the exact net debt the previous app displayed. The old model did
        // not retain purchase schedule details, so use one non-expense opening liability
        // and one principal installment. Future card purchases create normal schedules.
        db.execSQL("""
            INSERT INTO `transactions` (
                `id`,`user_id`,`type`,`amount_minor`,`currency_code`,`occurred_at`,`note`,
                `status`,`sync_status`,`created_at`,`updated_at`,`card_id`,`operation_kind`,`installment_count`
            )
            SELECT 'legacy-credit-balance:' || debt.`user_id` || ':' || debt.`card_id`,
                   debt.`user_id`, 'TRANSFER', debt.`balance_minor`, debt.`currency_code`,
                   debt.`last_effective_at` / 1000, 'Saldo de crédito anterior conservado',
                   'ACTIVE', 'MIGRATED_LOCAL', debt.`last_effective_at` / 1000,
                   debt.`last_effective_at` / 1000, debt.`card_id`, 'LEGACY_CREDIT_BALANCE', 1
            FROM (
                SELECT fm.`user_id`, fm.`card_id`, cards.`currency` AS `currency_code`,
                       SUM(fm.`amount_minor_units`) AS `balance_minor`, MAX(fm.`effective_at`) AS `last_effective_at`
                FROM `financial_movements` fm
                JOIN `cards` cards ON cards.`user_id` = fm.`user_id` AND cards.`id` = fm.`card_id`
                WHERE cards.`type` = 'CREDIT' AND fm.`status` = 'POSTED'
                GROUP BY fm.`user_id`, fm.`card_id`, cards.`currency`
                HAVING SUM(fm.`amount_minor_units`) > 0
            ) debt
            WHERE NOT EXISTS (
                SELECT 1 FROM `transactions` existing
                WHERE existing.`user_id` = debt.`user_id`
                  AND existing.`id` = 'legacy-credit-balance:' || debt.`user_id` || ':' || debt.`card_id`
            )
        """.trimIndent())
        db.execSQL("""
            INSERT INTO `credit_installments` (
                `id`,`user_id`,`transaction_id`,`installment_number`,`due_date`,`principal_minor`,
                `interest_minor`,`status`,`revision`,`created_at`,`updated_at`
            )
            SELECT 'legacy-credit-balance-installment:' || t.`user_id` || ':' || t.`card_id`,
                   t.`user_id`, t.`id`, 1,
                   CAST(julianday(date(t.`occurred_at` / 1000, 'unixepoch')) - 2440587.5 AS INTEGER),
                   t.`amount_minor`, 0, 'PENDING', 1, t.`created_at`, t.`updated_at`
            FROM `transactions` t
            WHERE t.`operation_kind` = 'LEGACY_CREDIT_BALANCE'
              AND NOT EXISTS (
                  SELECT 1 FROM `credit_installments` i WHERE i.`user_id` = t.`user_id` AND i.`transaction_id` = t.`id`
              )
        """.trimIndent())
    }
}

/** Migration 11 -> 12: adds account-scoped notification cache and desired-state sync outbox. */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `app_notifications` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `body` TEXT NOT NULL,
                `notification_type` TEXT NOT NULL,
                `reference_entity_type` TEXT,
                `reference_entity_id` TEXT,
                `is_read` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                `deleted_at` INTEGER,
                `event_payload` TEXT NOT NULL DEFAULT '{}',
                PRIMARY KEY(`user_id`, `id`)
            )""".trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `app_notifications_user_created_idx` ON `app_notifications` (`user_id`, `created_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `app_notifications_user_read_created_idx` ON `app_notifications` (`user_id`, `is_read`, `created_at`)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `notification_sync_outbox` (
                `operation_id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `notification_id` TEXT NOT NULL,
                `is_read` INTEGER,
                `deleted_at` INTEGER,
                `attempt_count` INTEGER NOT NULL,
                `created_at` INTEGER NOT NULL,
                PRIMARY KEY(`operation_id`)
            )""".trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `notification_outbox_owner_notice_uq` ON `notification_sync_outbox` (`user_id`, `notification_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `notification_outbox_owner_created_idx` ON `notification_sync_outbox` (`user_id`, `created_at`)")
    }
}

/** Migration 12 -> 13: stores the nullable visual preset separately from legacy card preset/color/icon fields. */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `cards` ADD COLUMN `style_preset_id` TEXT DEFAULT NULL")
    }
}

/** Migration 13 -> 14: recovers leased instrument commands and retains acknowledged causal predecessors. */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `instrument_sync_outbox` ADD COLUMN `lease_expires_at` INTEGER")
        db.execSQL("UPDATE `instrument_sync_outbox` SET `state` = 'PENDING', `lease_expires_at` = NULL WHERE `state` = 'IN_FLIGHT'")
        db.execSQL("UPDATE `instrument_sync_outbox` SET `predecessor_operation_id` = NULL WHERE `predecessor_operation_id` IS NOT NULL AND NOT EXISTS (SELECT 1 FROM `instrument_sync_outbox` AS predecessor WHERE predecessor.`user_id` = `instrument_sync_outbox`.`user_id` AND predecessor.`operation_id` = `instrument_sync_outbox`.`predecessor_operation_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_instrument_sync_outbox_user_id_state_lease_expires_at` ON `instrument_sync_outbox` (`user_id`, `state`, `lease_expires_at`)")
    }
}

/** Migration 14 -> 15: link credit cards to hidden liability accounts and backfill their ledger effects. */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val cards = db.query(
            "SELECT user_id, id, last_four_digits, currency, created_at, account_id " +
                "FROM cards WHERE type = 'CREDIT' ORDER BY user_id, id",
        )
        cards.use { cursor ->
            val userIndex = cursor.getColumnIndexOrThrow("user_id")
            val cardIndex = cursor.getColumnIndexOrThrow("id")
            val lastFourIndex = cursor.getColumnIndexOrThrow("last_four_digits")
            val currencyIndex = cursor.getColumnIndexOrThrow("currency")
            val createdAtIndex = cursor.getColumnIndexOrThrow("created_at")
            val accountIndex = cursor.getColumnIndexOrThrow("account_id")

            while (cursor.moveToNext()) {
                val userId = cursor.getString(userIndex)
                val cardId = cursor.getString(cardIndex)
                val existingAccountId = if (cursor.isNull(accountIndex)) null else cursor.getString(accountIndex)
                val existingLiabilityId = existingAccountId?.takeIf { candidateId ->
                    db.query(
                        "SELECT 1 FROM accounts WHERE user_id = ? AND id = ? AND type = 'CREDIT_LIABILITY' " +
                            "AND currency = ? AND is_archived = 0 AND initial_balance_minor_units = 0",
                        arrayOf(userId, candidateId, cursor.getString(currencyIndex)),
                    ).use { accountCursor -> accountCursor.moveToFirst() }
                }
                // Preserve valid existing liabilities. Old links to liquid payment
                // accounts stay intact as assets while the card is redirected.
                val accountId = existingLiabilityId ?: CreditLiabilityAccountIds.accountId(userId, cardId)
                val openedAt = cursor.getLong(createdAtIndex)
                val accountValues = ContentValues().apply {
                    put("id", accountId)
                    put("user_id", userId)
                    put("creation_operation_id", CreditLiabilityAccountIds.creationOperationId(userId, cardId))
                    put("alias", "Pasivo tarjeta •••• ${cursor.getString(lastFourIndex)}")
                    put("type", "CREDIT_LIABILITY")
                    put("currency", cursor.getString(currencyIndex))
                    putNull("preset_id")
                    putNull("color")
                    putNull("icon")
                    put("initial_balance_minor_units", 0L)
                    put("opened_at", openedAt)
                    put("is_archived", 0)
                    put("remote_revision", 0L)
                    put("created_at", openedAt)
                    put("updated_at", openedAt)
                }
                db.insert("accounts", android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE, accountValues)

                val linkedAccount = db.query(
                    "SELECT type, currency, is_archived, initial_balance_minor_units FROM accounts WHERE user_id = ? AND id = ?",
                    arrayOf(userId, accountId),
                )
                linkedAccount.use { accountCursor ->
                    check(accountCursor.moveToFirst() &&
                        accountCursor.getString(0) == "CREDIT_LIABILITY" &&
                        accountCursor.getString(1) == cursor.getString(currencyIndex) &&
                        accountCursor.getInt(2) == 0 && accountCursor.getLong(3) == 0L
                    ) { "Credit card $cardId has an incompatible liability account" }
                }
                db.execSQL(
                    "UPDATE cards SET account_id = ? WHERE user_id = ? AND id = ?",
                    arrayOf(accountId, userId, cardId),
                )
            }
        }

        val invalidLinks = db.query(
            "SELECT COUNT(*) FROM cards c LEFT JOIN accounts a ON a.user_id = c.user_id AND a.id = c.account_id " +
                "WHERE c.type = 'CREDIT' AND (a.id IS NULL OR a.type != 'CREDIT_LIABILITY' OR a.currency != c.currency " +
                "OR a.is_archived != 0 OR a.initial_balance_minor_units != 0)",
        )
        invalidLinks.use { cursor ->
            check(cursor.moveToFirst() && cursor.getLong(0) == 0L) { "Credit card liability-account repair is incomplete" }
        }

        val invalidPaymentSchedules = db.query(
            "SELECT COUNT(*) FROM transactions t WHERE t.operation_kind = 'CARD_PAYMENT' " +
                "AND t.status = 'ACTIVE' AND t.sync_status != 'FAILED_PERMANENT' " +
                "AND COALESCE((SELECT SUM(a.allocated_minor) FROM credit_payment_allocations a " +
                "WHERE a.user_id = t.user_id AND a.payment_transaction_id = t.id), 0) != t.amount_minor",
        )
        invalidPaymentSchedules.use { cursor ->
            check(cursor.moveToFirst() && cursor.getLong(0) == 0L) {
                "Active card payment allocations do not match their transaction amounts"
            }
        }

        val invalidExistingLiability = db.query(
            "SELECT COUNT(*) FROM ledger_entries le JOIN transactions t " +
                "ON t.user_id = le.user_id AND t.id = le.transaction_id JOIN cards c " +
                "ON c.user_id = t.user_id AND c.id = t.card_id " +
                "WHERE le.role = 'LIABILITY' AND t.operation_kind IN ('CARD_PURCHASE','CARD_PAYMENT') " +
                "AND (le.account_id != c.account_id OR le.currency_code != c.currency OR " +
                "le.signed_amount_minor != CASE WHEN t.operation_kind = 'CARD_PURCHASE' THEN -t.amount_minor ELSE t.amount_minor END)",
        )
        invalidExistingLiability.use { cursor ->
            check(cursor.moveToFirst() && cursor.getLong(0) == 0L) {
                "Existing card-liability ledger entries conflict with the linked card account"
            }
        }
        val duplicateLiabilityEntries = db.query(
            "SELECT COUNT(*) FROM (SELECT le.user_id, le.transaction_id FROM ledger_entries le " +
                "JOIN transactions t ON t.user_id = le.user_id AND t.id = le.transaction_id " +
                "WHERE le.role = 'LIABILITY' AND t.operation_kind IN ('CARD_PURCHASE','CARD_PAYMENT') " +
                "GROUP BY le.user_id, le.transaction_id HAVING COUNT(*) > 1)",
        )
        duplicateLiabilityEntries.use { cursor ->
            check(cursor.moveToFirst() && cursor.getLong(0) == 0L) {
                "A credit transaction has more than one liability ledger entry"
            }
        }

        db.execSQL(
            "INSERT OR IGNORE INTO ledger_entries " +
                "(id, user_id, transaction_id, account_id, role, signed_amount_minor, currency_code, created_at) " +
                "SELECT 'local:liability:' || t.user_id || ':' || t.id, t.user_id, t.id, c.account_id, 'LIABILITY', " +
                "-t.amount_minor, t.currency_code, t.occurred_at FROM transactions t JOIN cards c " +
                "ON c.user_id = t.user_id AND c.id = t.card_id WHERE t.operation_kind = 'CARD_PURCHASE' " +
                "AND t.status = 'ACTIVE' AND t.sync_status != 'FAILED_PERMANENT' " +
                "AND NOT EXISTS (SELECT 1 FROM ledger_entries le WHERE le.user_id = t.user_id " +
                "AND le.transaction_id = t.id AND le.role = 'LIABILITY')",
        )
        db.execSQL(
            "INSERT OR IGNORE INTO ledger_entries " +
                "(id, user_id, transaction_id, account_id, role, signed_amount_minor, currency_code, created_at) " +
                "SELECT 'local:liability:' || t.user_id || ':' || t.id, t.user_id, t.id, c.account_id, 'LIABILITY', " +
                "t.amount_minor, t.currency_code, t.occurred_at FROM transactions t JOIN cards c " +
                "ON c.user_id = t.user_id AND c.id = t.card_id WHERE t.operation_kind = 'CARD_PAYMENT' " +
                "AND t.status = 'ACTIVE' AND t.sync_status != 'FAILED_PERMANENT' " +
                "AND NOT EXISTS (SELECT 1 FROM ledger_entries le WHERE le.user_id = t.user_id " +
                "AND le.transaction_id = t.id AND le.role = 'LIABILITY')",
        )
        db.execSQL(
            "INSERT OR REPLACE INTO balance_projections " +
                "(user_id, account_id, balance_minor, currency_code, last_transaction_at, updated_at) " +
                "SELECT a.user_id, a.id, COALESCE(SUM(le.signed_amount_minor), 0), a.currency, " +
                "COALESCE(MAX(le.created_at), a.opened_at), a.updated_at FROM accounts a " +
                "LEFT JOIN ledger_entries le ON le.user_id = a.user_id AND le.account_id = a.id " +
                "GROUP BY a.user_id, a.id, a.currency, a.opened_at, a.updated_at",
        )
    }
}

/** Migration 15 -> 16: cache the server merchant category and visual metadata. */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `merchant_catalog_cache` ADD COLUMN `default_category_id` TEXT")
        db.execSQL("ALTER TABLE `merchant_catalog_cache` ADD COLUMN `priority` TEXT NOT NULL DEFAULT 'B'")
        db.execSQL("ALTER TABLE `merchant_catalog_cache` ADD COLUMN `logo_key` TEXT")
        db.execSQL("ALTER TABLE `merchant_catalog_cache` ADD COLUMN `brand_color` TEXT")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_merchant_catalog_cache_default_category_id` " +
                "ON `merchant_catalog_cache` (`default_category_id`)"
        )
    }
}



/** S4: additive snapshots/identities. Financial rows and queued bytes are untouched. */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""ALTER TABLE `transactions` ADD COLUMN `revision` INTEGER NOT NULL DEFAULT 1""")
        db.execSQL("""ALTER TABLE `transactions` ADD COLUMN `acknowledged_revision` INTEGER""")
        db.execSQL("""ALTER TABLE `transactions` ADD COLUMN `current_revision_id` TEXT""")
        db.execSQL("""ALTER TABLE `transactions` ADD COLUMN `source` TEXT""")
        db.execSQL("""ALTER TABLE `local_command_receipts` ADD COLUMN `contract_version` INTEGER NOT NULL DEFAULT 1""")
        db.execSQL("""ALTER TABLE `local_command_receipts` ADD COLUMN `command_type` TEXT NOT NULL DEFAULT 'REGISTER'""")
        db.execSQL("""ALTER TABLE `local_command_receipts` ADD COLUMN `expected_revision` INTEGER""")
        db.execSQL("""ALTER TABLE `local_command_receipts` ADD COLUMN `resulting_revision` INTEGER""")
        db.execSQL("""ALTER TABLE `movement_outbox` ADD COLUMN `contract_version` INTEGER NOT NULL DEFAULT 1""")
        db.execSQL("""ALTER TABLE `movement_outbox` ADD COLUMN `command_type` TEXT NOT NULL DEFAULT 'REGISTER'""")
        db.execSQL("""ALTER TABLE `movement_outbox` ADD COLUMN `expected_revision` INTEGER""")
        db.execSQL("""ALTER TABLE `movement_outbox` ADD COLUMN `depends_on_command_id` TEXT""")
        db.execSQL("""ALTER TABLE `movement_outbox` ADD COLUMN `revision_id` TEXT""")
        db.execSQL("""CREATE TABLE `transaction_revisions` (`user_id` TEXT NOT NULL,`revision_id` TEXT NOT NULL,`transaction_id` TEXT NOT NULL,`command_id` TEXT,`command_type` TEXT NOT NULL,`base_revision` INTEGER NOT NULL,`local_revision` INTEGER NOT NULL,`previous_payload` TEXT,`new_payload` TEXT NOT NULL,`change_reason` TEXT,`provenance` TEXT NOT NULL,`created_at` INTEGER NOT NULL,PRIMARY KEY (`user_id`,`revision_id`),FOREIGN KEY (`user_id`,`transaction_id`) REFERENCES `transactions` (`user_id`,`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        db.execSQL("""CREATE INDEX `index_transaction_revisions_user_id_transaction_id_local_revision` ON `transaction_revisions` (`user_id`,`transaction_id`,`local_revision`)""")
        db.execSQL("""CREATE UNIQUE INDEX `index_transaction_revisions_user_id_transaction_id_revision_id` ON `transaction_revisions` (`user_id`,`transaction_id`,`revision_id`)""")
        db.execSQL("""CREATE TABLE `movement_official_revisions` (`user_id` TEXT NOT NULL,`transaction_id` TEXT NOT NULL,`official_revision` INTEGER NOT NULL,`revision_id` TEXT NOT NULL,`official_revision_id` TEXT NOT NULL,`assigned_at` INTEGER NOT NULL,PRIMARY KEY (`user_id`,`transaction_id`,`official_revision`),FOREIGN KEY (`user_id`,`transaction_id`,`revision_id`) REFERENCES `transaction_revisions` (`user_id`,`transaction_id`,`revision_id`) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        db.execSQL("""CREATE UNIQUE INDEX `index_movement_official_revisions_user_id_official_revision_id` ON `movement_official_revisions` (`user_id`,`official_revision_id`)""")
        db.execSQL("""CREATE INDEX `index_movement_official_revisions_user_id_transaction_id_revision_id` ON `movement_official_revisions` (`user_id`,`transaction_id`,`revision_id`)""")
        db.execSQL("""CREATE TABLE `movement_ledger_effects` (`user_id` TEXT NOT NULL,`command_id` TEXT NOT NULL,`effect_ordinal` INTEGER NOT NULL,`transaction_id` TEXT NOT NULL,`revision_id` TEXT NOT NULL,`ledger_entry_id` TEXT NOT NULL,`reverses_command_id` TEXT,`reverses_effect_ordinal` INTEGER,PRIMARY KEY (`user_id`,`command_id`,`effect_ordinal`),FOREIGN KEY (`user_id`,`transaction_id`,`revision_id`) REFERENCES `transaction_revisions` (`user_id`,`transaction_id`,`revision_id`) ON UPDATE NO ACTION ON DELETE RESTRICT,FOREIGN KEY (`user_id`,`ledger_entry_id`) REFERENCES `ledger_entries` (`user_id`,`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,FOREIGN KEY (`user_id`,`reverses_command_id`,`reverses_effect_ordinal`) REFERENCES `movement_ledger_effects` (`user_id`,`command_id`,`effect_ordinal`) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        db.execSQL("""CREATE INDEX `index_movement_ledger_effects_user_id_transaction_id_revision_id` ON `movement_ledger_effects` (`user_id`,`transaction_id`,`revision_id`)""")
        db.execSQL("""CREATE UNIQUE INDEX `index_movement_ledger_effects_user_id_ledger_entry_id` ON `movement_ledger_effects` (`user_id`,`ledger_entry_id`)""")
        db.execSQL("""CREATE UNIQUE INDEX `index_movement_ledger_effects_user_id_reverses_command_id_reverses_effect_ordinal` ON `movement_ledger_effects` (`user_id`,`reverses_command_id`,`reverses_effect_ordinal`)""")
        db.execSQL("""CREATE TABLE `movement_ledger_aliases` (`user_id` TEXT NOT NULL,`physical_entry_id` TEXT NOT NULL,`command_id` TEXT NOT NULL,`effect_ordinal` INTEGER NOT NULL,PRIMARY KEY (`user_id`,`physical_entry_id`),FOREIGN KEY (`user_id`,`command_id`,`effect_ordinal`) REFERENCES `movement_ledger_effects` (`user_id`,`command_id`,`effect_ordinal`) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        db.execSQL("""CREATE INDEX `index_movement_ledger_aliases_user_id_command_id_effect_ordinal` ON `movement_ledger_aliases` (`user_id`,`command_id`,`effect_ordinal`)""")
        db.execSQL("""CREATE TABLE `movement_conflict_proposals` (`user_id` TEXT NOT NULL,`proposal_id` TEXT NOT NULL,`transaction_id` TEXT NOT NULL,`command_id` TEXT NOT NULL,`base_revision` INTEGER NOT NULL,`proposed_revision_id` TEXT NOT NULL,`proposed_snapshot` TEXT NOT NULL,`local_revision_ids` TEXT NOT NULL,`remote_revision_id` TEXT,`resolution` TEXT NOT NULL,`created_at` INTEGER NOT NULL,`updated_at` INTEGER NOT NULL,PRIMARY KEY (`user_id`,`proposal_id`),FOREIGN KEY (`user_id`,`transaction_id`,`proposed_revision_id`) REFERENCES `transaction_revisions` (`user_id`,`transaction_id`,`revision_id`) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
        db.execSQL("""CREATE UNIQUE INDEX `index_movement_conflict_proposals_user_id_command_id` ON `movement_conflict_proposals` (`user_id`,`command_id`)""")
        db.execSQL("""CREATE INDEX `index_movement_conflict_proposals_user_id_transaction_id_proposed_revision_id` ON `movement_conflict_proposals` (`user_id`,`transaction_id`,`proposed_revision_id`)""")

        // Migration records what exists, not a fictitious remote acknowledgement or compensation.
        val migrationTime = System.currentTimeMillis()
        db.query("SELECT *, hex(user_id) AS owner_hex, hex(id) AS transaction_hex FROM transactions").use { cursor ->
            while (cursor.moveToNext()) {
                val owner = cursor.getString(cursor.getColumnIndexOrThrow("user_id"))
                val transactionId = cursor.getString(cursor.getColumnIndexOrThrow("id"))
                val snapshotId = "migration:" + cursor.getString(cursor.getColumnIndexOrThrow("owner_hex")) +
                    ":" + cursor.getString(cursor.getColumnIndexOrThrow("transaction_hex"))
                val payload = kotlinx.serialization.json.buildJsonObject {
                    for (index in 0 until cursor.columnCount) {
                        val name = cursor.getColumnName(index)
                        if (name == "owner_hex" || name == "transaction_hex") continue
                        put(name, when (cursor.getType(index)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> kotlinx.serialization.json.JsonNull
                            android.database.Cursor.FIELD_TYPE_INTEGER -> kotlinx.serialization.json.JsonPrimitive(cursor.getLong(index))
                            android.database.Cursor.FIELD_TYPE_STRING -> kotlinx.serialization.json.JsonPrimitive(cursor.getString(index))
                            else -> error("Unsupported transaction storage type")
                        })
                    }
                }
                val values = ContentValues().apply {
                    put("user_id",owner); put("revision_id",snapshotId); put("transaction_id",transactionId)
                    putNull("command_id"); put("command_type","MIGRATION_BASELINE")
                    put("base_revision",0L); put("local_revision",1L)
                    putNull("previous_payload"); put("new_payload",payload.toString())
                    putNull("change_reason"); put("provenance","MIGRATION_BASELINE"); put("created_at",migrationTime)
                }
                db.insert("transaction_revisions",android.database.sqlite.SQLiteDatabase.CONFLICT_ABORT,values)
                db.execSQL("UPDATE transactions SET current_revision_id=? WHERE user_id=? AND id=?",
                    arrayOf(snapshotId,owner,transactionId))
            }
        }
        ensureMovementEvidenceGuards(db)
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `feature_access_cache` ADD COLUMN `offline_grant_payload` TEXT")
        db.execSQL("ALTER TABLE `feature_access_cache` ADD COLUMN `offline_grant_signature` TEXT")
        db.execSQL("ALTER TABLE `feature_access_cache` ADD COLUMN `offline_grant_key_id` TEXT")
        db.execSQL("ALTER TABLE `feature_access_cache` ADD COLUMN `offline_anchor_elapsed_ms` INTEGER")
        db.execSQL("ALTER TABLE `feature_access_cache` ADD COLUMN `offline_anchor_boot_count` INTEGER")
    }
}

/** Sprint 5 merchant source preservation and owner-scoped alias/preference state. */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `financial_movements` ADD COLUMN `merchant_raw_text` TEXT")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `merchant_alias_rules` (
                `id` TEXT NOT NULL,
                `user_id` TEXT NOT NULL,
                `normalized_pattern` TEXT NOT NULL,
                `merchant_id` TEXT NOT NULL,
                `remote_revision` INTEGER NOT NULL,
                `deleted_at` INTEGER,
                `updated_at` INTEGER NOT NULL,
                `sync_state` TEXT NOT NULL DEFAULT 'PENDING',
                `sync_error` TEXT,
                PRIMARY KEY(`user_id`, `id`),
                CHECK(`remote_revision` > 0),
                CHECK(length(trim(`normalized_pattern`)) > 0)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_merchant_alias_rules_user_id_normalized_pattern_deleted_at` ON `merchant_alias_rules` (`user_id`, `normalized_pattern`, `deleted_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_merchant_alias_rules_user_id_merchant_id` ON `merchant_alias_rules` (`user_id`, `merchant_id`)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `merchant_category_preferences` (
                `user_id` TEXT NOT NULL,
                `merchant_id` TEXT NOT NULL,
                `id` TEXT NOT NULL,
                `category_id` TEXT NOT NULL,
                `remote_revision` INTEGER NOT NULL,
                `deleted_at` INTEGER,
                `updated_at` INTEGER NOT NULL,
                `sync_state` TEXT NOT NULL DEFAULT 'PENDING',
                `sync_error` TEXT,
                PRIMARY KEY(`user_id`, `merchant_id`),
                CHECK(`remote_revision` > 0)
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_merchant_category_preferences_user_id_category_id` ON `merchant_category_preferences` (`user_id`, `category_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_merchant_category_preferences_user_id_deleted_at` ON `merchant_category_preferences` (`user_id`, `deleted_at`)")
    }
}

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `debts` (
            `id` TEXT NOT NULL,
            `user_id` TEXT NOT NULL,
            `obligation_type` TEXT NOT NULL,
            `counterparty_name` TEXT NOT NULL,
            `total_minor` INTEGER NOT NULL,
            `currency_code` TEXT NOT NULL,
            `opened_on` TEXT NOT NULL,
            `opening_mode` TEXT NOT NULL DEFAULT 'HISTORICAL',
            `due_date` TEXT,
            `reminder_lead_days` INTEGER,
            `notes` TEXT,
            `status` TEXT NOT NULL DEFAULT 'ACTIVE',
            `sync_state` TEXT NOT NULL DEFAULT 'PENDING',
            `revision` INTEGER NOT NULL DEFAULT 1,
            `deleted_at` INTEGER,
            `created_at` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `id`)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_user_id_status_due_date` ON `debts` (`user_id`, `status`, `due_date`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_user_id_updated_at` ON `debts` (`user_id`, `updated_at`)")

        db.execSQL("""CREATE TABLE IF NOT EXISTS `debt_installments` (
            `id` TEXT NOT NULL,
            `user_id` TEXT NOT NULL,
            `debt_id` TEXT NOT NULL,
            `installment_number` INTEGER NOT NULL,
            `due_date` TEXT NOT NULL,
            `amount_minor` INTEGER NOT NULL,
            `status` TEXT NOT NULL DEFAULT 'PLANNED',
            `revision` INTEGER NOT NULL DEFAULT 1,
            `deleted_at` INTEGER,
            `created_at` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `id`),
            FOREIGN KEY(`user_id`, `debt_id`) REFERENCES `debts`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION
        )""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_debt_installments_debt_id_installment_number` ON `debt_installments` (`debt_id`, `installment_number`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_installments_user_id_debt_id_due_date` ON `debt_installments` (`user_id`, `debt_id`, `due_date`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_debt_installments_user_id_debt_id_id` ON `debt_installments` (`user_id`, `debt_id`, `id`)")

        db.execSQL("""CREATE TABLE IF NOT EXISTS `debt_events` (
            `id` TEXT NOT NULL,
            `user_id` TEXT NOT NULL,
            `debt_id` TEXT NOT NULL,
            `transaction_id` TEXT,
            `installment_id` TEXT,
            `event_type` TEXT NOT NULL,
            `amount_minor` INTEGER NOT NULL,
            `principal_delta_minor` INTEGER,
            `occurred_at` INTEGER NOT NULL,
            `created_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `id`),
            FOREIGN KEY(`user_id`, `debt_id`) REFERENCES `debts`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
            FOREIGN KEY(`user_id`, `transaction_id`) REFERENCES `transactions`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
            FOREIGN KEY(`user_id`, `debt_id`, `installment_id`) REFERENCES `debt_installments`(`user_id`, `debt_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_events_user_id_debt_id_occurred_at_id` ON `debt_events` (`user_id`, `debt_id`, `occurred_at`, `id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_events_user_id_transaction_id` ON `debt_events` (`user_id`, `transaction_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_events_user_id_debt_id_installment_id` ON `debt_events` (`user_id`, `debt_id`, `installment_id`)")

        db.execSQL("""CREATE TABLE IF NOT EXISTS `debt_command_outbox` (
            `user_id` TEXT NOT NULL,
            `operation_id` TEXT NOT NULL,
            `debt_id` TEXT NOT NULL,
            `command_type` TEXT NOT NULL,
            `request_hash` TEXT NOT NULL,
            `payload` TEXT NOT NULL,
            `state` TEXT NOT NULL DEFAULT 'PENDING',
            `attempt_count` INTEGER NOT NULL DEFAULT 0,
            `next_attempt_at` INTEGER,
            `lease_until` INTEGER,
            `last_error_code` TEXT,
            `created_at` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `operation_id`)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_command_outbox_user_id_state_next_attempt_at_created_at` ON `debt_command_outbox` (`user_id`, `state`, `next_attempt_at`, `created_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_command_outbox_user_id_debt_id_created_at` ON `debt_command_outbox` (`user_id`, `debt_id`, `created_at`)")

        db.execSQL("""CREATE TABLE IF NOT EXISTS `debt_sync_checkpoints` (
            `user_id` TEXT NOT NULL,
            `sequence` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`)
        )""")

        db.execSQL("""CREATE TABLE `debt_events_new` (
            `id` TEXT NOT NULL,
            `user_id` TEXT NOT NULL,
            `debt_id` TEXT NOT NULL,
            `transaction_id` TEXT,
            `interest_transaction_id` TEXT,
            `installment_id` TEXT,
            `event_type` TEXT NOT NULL,
            `amount_minor` INTEGER NOT NULL,
            `principal_delta_minor` INTEGER,
            `occurred_at` INTEGER NOT NULL,
            `created_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `id`),
            FOREIGN KEY(`user_id`, `debt_id`) REFERENCES `debts`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
            FOREIGN KEY(`user_id`, `transaction_id`) REFERENCES `transactions`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
            FOREIGN KEY(`user_id`, `interest_transaction_id`) REFERENCES `transactions`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
            FOREIGN KEY(`user_id`, `debt_id`, `installment_id`) REFERENCES `debt_installments`(`user_id`, `debt_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION
        )""")
        db.execSQL("""INSERT INTO `debt_events_new` (
            `id`,`user_id`,`debt_id`,`transaction_id`,`interest_transaction_id`,`installment_id`,
            `event_type`,`amount_minor`,`principal_delta_minor`,`occurred_at`,`created_at`
        ) SELECT `id`,`user_id`,`debt_id`,`transaction_id`,NULL,`installment_id`,
            `event_type`,`amount_minor`,`principal_delta_minor`,`occurred_at`,`created_at` FROM `debt_events`""")
        db.execSQL("DROP TABLE `debt_events`")
        db.execSQL("ALTER TABLE `debt_events_new` RENAME TO `debt_events`")
        db.execSQL("CREATE INDEX `index_debt_events_user_id_debt_id_occurred_at_id` ON `debt_events` (`user_id`, `debt_id`, `occurred_at`, `id`)")
        db.execSQL("CREATE INDEX `index_debt_events_user_id_transaction_id` ON `debt_events` (`user_id`, `transaction_id`)")
        db.execSQL("CREATE INDEX `index_debt_events_user_id_interest_transaction_id` ON `debt_events` (`user_id`, `interest_transaction_id`)")
        db.execSQL("CREATE INDEX `index_debt_events_user_id_debt_id_installment_id` ON `debt_events` (`user_id`, `debt_id`, `installment_id`)")
    }
}

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `accounts` ADD COLUMN `linked_account_id` TEXT DEFAULT NULL")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_user_id_linked_account_id` ON `accounts` (`user_id`, `linked_account_id`)")
        db.execSQL("UPDATE `instrument_sync_outbox` SET `payload_json` = REPLACE(`payload_json`, '\"type\":\"DIGITAL_WALLET\"', '\"type\":\"WALLET\"') WHERE `command_type` = 'CREATE_ACCOUNT' AND `aggregate_type` = 'ACCOUNT'")
    }
}

val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS goals (
                id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                name TEXT NOT NULL,
                target_minor INTEGER NOT NULL,
                currency_code TEXT NOT NULL,
                target_date TEXT,
                linked_account_id TEXT,
                icon_key TEXT,
                color_argb INTEGER,
                status TEXT NOT NULL DEFAULT 'ACTIVE',
                revision INTEGER NOT NULL DEFAULT 0,
                sync_state TEXT NOT NULL DEFAULT 'PENDING',
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(user_id, id),
                FOREIGN KEY(user_id, linked_account_id) REFERENCES accounts(user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goals_user_id_status_updated_at ON goals (user_id, status, updated_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goals_user_id_linked_account_id ON goals (user_id, linked_account_id)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS goal_events (
                id TEXT NOT NULL,
                user_id TEXT NOT NULL,
                goal_id TEXT NOT NULL,
                transaction_id TEXT,
                event_type TEXT NOT NULL,
                delta_minor INTEGER NOT NULL,
                currency_code TEXT NOT NULL,
                backing_account_id TEXT,
                operation_id TEXT,
                occurred_at INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY(user_id, id),
                FOREIGN KEY(user_id, goal_id) REFERENCES goals(user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION,
                FOREIGN KEY(user_id, backing_account_id) REFERENCES accounts(user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION,
                FOREIGN KEY(user_id, transaction_id) REFERENCES transactions(user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_events_user_id_goal_id_occurred_at_id ON goal_events (user_id, goal_id, occurred_at, id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_events_user_id_backing_account_id_occurred_at ON goal_events (user_id, backing_account_id, occurred_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_events_user_id_transaction_id ON goal_events (user_id, transaction_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_events_user_id_operation_id ON goal_events (user_id, operation_id)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS goal_command_outbox (
                user_id TEXT NOT NULL,
                operation_id TEXT NOT NULL,
                goal_id TEXT NOT NULL,
                command_type TEXT NOT NULL,
                request_hash TEXT NOT NULL,
                contract_version INTEGER NOT NULL DEFAULT 1,
                expected_revision INTEGER,
                payload TEXT NOT NULL,
                state TEXT NOT NULL DEFAULT 'PENDING',
                attempt_count INTEGER NOT NULL DEFAULT 0,
                next_attempt_at INTEGER,
                lease_until INTEGER,
                last_error_code TEXT,
                result_payload TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(user_id, operation_id),
                FOREIGN KEY(user_id, goal_id) REFERENCES goals(user_id, id) ON UPDATE NO ACTION ON DELETE NO ACTION
            )""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_command_outbox_user_id_state_next_attempt_at_created_at ON goal_command_outbox (user_id, state, next_attempt_at, created_at)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_goal_command_outbox_user_id_goal_id_created_at ON goal_command_outbox (user_id, goal_id, created_at)")

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS goal_sync_checkpoints (
                user_id TEXT NOT NULL,
                sequence INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY(user_id)
            )""",
        )
    }
}

/** Adds recurrence projections and their retry-safe command outbox without touching financial history. */
val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `recurrences` (
            `id` TEXT NOT NULL, `user_id` TEXT NOT NULL, `template_transaction` TEXT NOT NULL,
            `amount_mode` TEXT NOT NULL, `frequency` TEXT NOT NULL, `interval_count` INTEGER NOT NULL,
            `custom_interval_unit` TEXT, `start_date` TEXT NOT NULL, `end_date` TEXT,
            `next_due_date` TEXT NOT NULL, `reminder_lead_days` INTEGER NOT NULL,
            `status` TEXT NOT NULL, `is_active` INTEGER NOT NULL, `revision` INTEGER NOT NULL,
            `deleted_at` INTEGER, `sync_state` TEXT NOT NULL, `sync_error` TEXT,
            `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `id`)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurrences_user_id_status_updated_at` ON `recurrences` (`user_id`, `status`, `updated_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurrences_user_id_next_due_date_status` ON `recurrences` (`user_id`, `next_due_date`, `status`)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `recurrence_command_outbox` (
            `user_id` TEXT NOT NULL, `operation_id` TEXT NOT NULL, `recurrence_id` TEXT NOT NULL,
            `command_type` TEXT NOT NULL, `request_hash` TEXT NOT NULL, `contract_version` INTEGER NOT NULL,
            `expected_revision` INTEGER, `payload` TEXT NOT NULL, `state` TEXT NOT NULL,
            `attempt_count` INTEGER NOT NULL, `next_attempt_at` INTEGER, `lease_until` INTEGER,
            `last_error_code` TEXT, `result_payload` TEXT, `created_at` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL, PRIMARY KEY(`user_id`, `operation_id`)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurrence_command_outbox_user_id_state_next_attempt_at_created_at` ON `recurrence_command_outbox` (`user_id`, `state`, `next_attempt_at`, `created_at`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurrence_command_outbox_user_id_recurrence_id_created_at` ON `recurrence_command_outbox` (`user_id`, `recurrence_id`, `created_at`)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `recurrence_sync_checkpoints` (
            `user_id` TEXT NOT NULL, `sequence` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`)
        )""")
    }
}

/** Adds device-local reminder schedules/events without modifying existing rows or financial history. */
val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `reminder_schedules` (
            `user_id` TEXT NOT NULL, `source_id` TEXT NOT NULL, `event_type` TEXT NOT NULL,
            `due_date` TEXT NOT NULL, `lead_days` INTEGER NOT NULL, `status` TEXT NOT NULL,
            `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `source_id`, `event_type`, `due_date`)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `reminder_schedules_owner_source_status_idx` ON `reminder_schedules` (`user_id`, `source_id`, `status`)")

        db.execSQL("""CREATE TABLE IF NOT EXISTS `local_reminder_events` (
            `id` TEXT NOT NULL, `user_id` TEXT NOT NULL, `source_id` TEXT NOT NULL,
            `event_type` TEXT NOT NULL, `due_date` TEXT NOT NULL, `is_read` INTEGER NOT NULL,
            `deleted_at` INTEGER, `created_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `id`)
        )""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `local_reminder_events_owner_source_type_date_uq` ON `local_reminder_events` (`user_id`, `source_id`, `event_type`, `due_date`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `local_reminder_events_owner_created_idx` ON `local_reminder_events` (`user_id`, `created_at`)")
    }
}

val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `receipt_candidates` (
            `candidate_id` TEXT NOT NULL,
            `owner_id` TEXT NOT NULL,
            `provider` TEXT NOT NULL,
            `amount_minor` INTEGER,
            `occurred_at` INTEGER,
            `recipient` TEXT,
            `reference` TEXT,
            `reference_fingerprint` TEXT,
            `image_fingerprint` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `created_at` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL,
            `is_income` INTEGER,
            PRIMARY KEY(`candidate_id`)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_receipt_candidates_owner_id_status_created_at` ON `receipt_candidates` (`owner_id`, `status`, `created_at`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_receipt_candidates_owner_id_image_fingerprint` ON `receipt_candidates` (`owner_id`, `image_fingerprint`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_receipt_candidates_owner_id_reference_fingerprint` ON `receipt_candidates` (`owner_id`, `reference_fingerprint`)")
    }
}

val MIGRATION_26_27 = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `transaction_links` (
            `user_id` TEXT NOT NULL,
            `source_transaction_id` TEXT NOT NULL,
            `target_transaction_id` TEXT NOT NULL,
            `link_type` TEXT NOT NULL,
            `created_at` INTEGER NOT NULL,
            PRIMARY KEY(`user_id`, `source_transaction_id`, `target_transaction_id`, `link_type`),
            FOREIGN KEY(`user_id`, `source_transaction_id`) REFERENCES `transactions`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION,
            FOREIGN KEY(`user_id`, `target_transaction_id`) REFERENCES `transactions`(`user_id`, `id`) ON UPDATE NO ACTION ON DELETE NO ACTION
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_transaction_links_user_id_source_transaction_id` ON `transaction_links` (`user_id`, `source_transaction_id`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transaction_links_user_id_target_transaction_id` ON `transaction_links` (`user_id`, `target_transaction_id`)")
    }
}

val MIGRATION_27_28 = object : Migration(27, 28) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `merchant_catalog_cache` ADD COLUMN `logo_path` TEXT")
        db.execSQL("ALTER TABLE `merchant_catalog_cache` ADD COLUMN `logo_dark_path` TEXT")
        db.execSQL("ALTER TABLE `merchant_catalog_cache` ADD COLUMN `logo_source` TEXT NOT NULL DEFAULT 'BUNDLED'")
        // Force the next catalog sync to refetch every row so the new logo columns are populated.
        db.execSQL("UPDATE `merchant_catalog_cache` SET `version` = 0")
    }
}

/** EP-AUT capture inbox and HU-34 expected payments. Local-only tables: no outbox, no sync. */
val MIGRATION_28_29 = object : Migration(28, 29) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `capture_source_events` (
            `owner_id` TEXT NOT NULL,
            `event_fingerprint` TEXT NOT NULL,
            `source_package` TEXT NOT NULL,
            `received_at` INTEGER NOT NULL,
            `outcome` TEXT NOT NULL,
            PRIMARY KEY(`owner_id`, `event_fingerprint`)
        )""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `capture_candidates` (
            `id` TEXT NOT NULL,
            `owner_id` TEXT NOT NULL,
            `source_package` TEXT NOT NULL,
            `provider` TEXT NOT NULL,
            `source_event_fingerprint` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `direction` TEXT,
            `amount_minor` INTEGER,
            `currency` TEXT,
            `occurred_at` INTEGER,
            `occurred_at_inferred` INTEGER NOT NULL,
            `merchant_source_text` TEXT,
            `merchant_id` TEXT,
            `category_id` TEXT,
            `card_last4` TEXT,
            `instrument_kind` TEXT,
            `account_id` TEXT,
            `card_id` TEXT,
            `instrument_ambiguous` INTEGER NOT NULL,
            `confidence` TEXT NOT NULL,
            `confidence_reasons` TEXT NOT NULL,
            `credit_mode` TEXT,
            `installment_count` INTEGER,
            `resolved_transaction_id` TEXT,
            `resolution_key` TEXT,
            `evidence_snippet` TEXT,
            `evidence_expires_at` INTEGER,
            `user_corrected_fields` TEXT NOT NULL,
            `created_at` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL,
            `resolved_at` INTEGER,
            `expected_match_state` TEXT,
            `followups_pending` INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY(`id`)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_capture_candidates_owner_id_status_created_at` ON `capture_candidates` (`owner_id`, `status`, `created_at`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_capture_candidates_owner_id_source_event_fingerprint` ON `capture_candidates` (`owner_id`, `source_event_fingerprint`)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `recurrence_expected_payments` (
            `id` TEXT NOT NULL,
            `owner_id` TEXT NOT NULL,
            `recurrence_id` TEXT NOT NULL,
            `due_date` TEXT NOT NULL,
            `expected_amount_minor` INTEGER,
            `currency` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `matched_transaction_id` TEXT,
            `matched_candidate_id` TEXT,
            `created_at` INTEGER NOT NULL,
            `updated_at` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
        )""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_recurrence_expected_payments_owner_id_recurrence_id_due_date` ON `recurrence_expected_payments` (`owner_id`, `recurrence_id`, `due_date`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_recurrence_expected_payments_owner_id_matched_candidate_id` ON `recurrence_expected_payments` (`owner_id`, `matched_candidate_id`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurrence_expected_payments_owner_id_status_due_date` ON `recurrence_expected_payments` (`owner_id`, `status`, `due_date`)")
    }
}

/** PDF review candidates are local-only; neither source document nor password is retained. */
val MIGRATION_29_30 = object : Migration(29, 30) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS `statement_imports` (
            `id` TEXT NOT NULL, `owner_id` TEXT NOT NULL, `statement_fingerprint` TEXT NOT NULL,
            `issuer` TEXT NOT NULL, `card_last_four` TEXT NOT NULL,
            `cycle_start` TEXT NOT NULL, `cycle_end` TEXT NOT NULL, `due_date` TEXT,
            `reconciled_pen` INTEGER, `reconciled_usd` INTEGER, `card_id` TEXT,
            `status` TEXT NOT NULL, `created_at` INTEGER NOT NULL, `expires_at` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
        )""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_statement_imports_owner_id_statement_fingerprint` ON `statement_imports` (`owner_id`, `statement_fingerprint`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_statement_imports_owner_id_status_created_at` ON `statement_imports` (`owner_id`, `status`, `created_at`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_statement_imports_owner_id_id` ON `statement_imports` (`owner_id`, `id`)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `statement_import_lines` (
            `id` TEXT NOT NULL, `import_id` TEXT NOT NULL, `owner_id` TEXT NOT NULL,
            `line_fingerprint` TEXT NOT NULL, `position` INTEGER NOT NULL, `kind` TEXT NOT NULL,
            `process_date` TEXT NOT NULL, `occurred_date` TEXT NOT NULL, `description` TEXT NOT NULL,
            `amount_minor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `installment_count` INTEGER,
            `selected` INTEGER NOT NULL, `category_id` TEXT, `merchant_id` TEXT, `source_account_id` TEXT,
            `possible_duplicate` INTEGER NOT NULL, `status` TEXT NOT NULL, `registered_movement_id` TEXT,
            PRIMARY KEY(`id`), FOREIGN KEY(`owner_id`, `import_id`)
                REFERENCES `statement_imports`(`owner_id`, `id`) ON UPDATE NO ACTION ON DELETE CASCADE
        )""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_statement_import_lines_import_id_line_fingerprint` ON `statement_import_lines` (`import_id`, `line_fingerprint`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_statement_import_lines_owner_id_import_id` ON `statement_import_lines` (`owner_id`, `import_id`)")
    }
}

/** Existing cards adopt Qore boundaries and the operation date as their cycle basis. */
val MIGRATION_30_31 = object : Migration(30, 31) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `cards` ADD COLUMN `closing_day_inclusive` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `cards` ADD COLUMN `cycle_date_basis` TEXT NOT NULL DEFAULT 'OPERATION'")
    }
}

/** Snapshot purchase terms on existing installments; legacy purchases remain interest-free. */
val MIGRATION_31_32 = object : Migration(31, 32) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN purchase_type TEXT NOT NULL DEFAULT 'DIRECT'")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN financing TEXT NOT NULL DEFAULT 'INTEREST_FREE'")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN installments_count INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN tea_bps INTEGER")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN rate_source TEXT")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN rounding_policy TEXT NOT NULL DEFAULT 'LAST_INSTALLMENT_RESIDUAL'")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN billing_closing_date INTEGER")
        db.execSQL("""UPDATE credit_installments SET installments_count = MAX(1,
            COALESCE((SELECT t.installment_count FROM transactions t WHERE t.user_id = credit_installments.user_id
                AND t.id = credit_installments.transaction_id), 1),
            COALESCE((SELECT MAX(other.installment_number) FROM credit_installments other
                WHERE other.user_id = credit_installments.user_id AND other.transaction_id = credit_installments.transaction_id), 1))""")
        db.execSQL("UPDATE credit_installments SET purchase_type = CASE WHEN installments_count = 1 THEN 'DIRECT' ELSE 'INSTALLMENTS' END")
        db.query("""SELECT i.user_id, i.id, i.installment_number, t.occurred_at,
            c.billing_day, c.due_day, c.closing_day_inclusive, c.cycle_date_basis
            FROM credit_installments i JOIN transactions t ON t.user_id = i.user_id AND t.id = i.transaction_id
            JOIN cards c ON c.user_id = t.user_id AND c.id = t.card_id
            WHERE c.billing_day BETWEEN 1 AND 31 AND c.due_day BETWEEN 1 AND 31""").use { rows ->
            while (rows.moveToNext()) {
                val closing = try {
                    val config = com.kipu.app.core.finance.domain.BillingCycleConfiguration(
                        rows.getInt(4), rows.getInt(5), rows.getInt(6) != 0,
                        com.kipu.app.core.finance.domain.CycleDateBasis.fromValue(rows.getString(7)),
                    )
                    val date = java.time.Instant.ofEpochMilli(rows.getLong(3)).atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toLocalDate()
                    val first = com.kipu.app.core.finance.domain.BillingCycleCalculator.cycleForPurchase(config, date)
                    com.kipu.app.core.finance.domain.BillingCycleCalculator.nextCycle(config, first, (rows.getInt(2) - 1).coerceAtLeast(0)).closingDate
                } catch (_: Exception) {
                    // An invalid legacy row must not prevent the database upgrade.
                    null
                }
                db.execSQL("UPDATE credit_installments SET billing_closing_date = ? WHERE user_id = ? AND id = ?",
                    arrayOf<Any?>(closing?.toEpochDay(), rows.getString(0), rows.getString(1)))
            }
        }
        // Cascade remote identity adoption even if a payment was made while the purchase was offline.
        db.execSQL("""CREATE TABLE credit_payment_allocations_v32 (
            id TEXT NOT NULL, user_id TEXT NOT NULL, payment_transaction_id TEXT NOT NULL,
            installment_id TEXT NOT NULL, allocated_minor INTEGER NOT NULL, created_at INTEGER NOT NULL,
            PRIMARY KEY(user_id, id),
            FOREIGN KEY(user_id, payment_transaction_id) REFERENCES transactions(user_id, id) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(user_id, installment_id) REFERENCES credit_installments(user_id, id) ON UPDATE CASCADE ON DELETE CASCADE)""")
        db.execSQL("INSERT INTO credit_payment_allocations_v32 SELECT * FROM credit_payment_allocations")
        db.execSQL("DROP TABLE credit_payment_allocations")
        db.execSQL("ALTER TABLE credit_payment_allocations_v32 RENAME TO credit_payment_allocations")
        db.execSQL("CREATE INDEX index_credit_payment_allocations_user_id_payment_transaction_id ON credit_payment_allocations(user_id, payment_transaction_id)")
        db.execSQL("CREATE INDEX index_credit_payment_allocations_user_id_installment_id ON credit_payment_allocations(user_id, installment_id)")
        ensureCreditInstallmentStatusGuards(db)
        db.execSQL(com.kipu.app.feature.accounts.data.local.REFRESH_CREDIT_INSTALLMENT_STATUSES_SQL.replace("WHERE user_id = :userId AND", "WHERE 1 = 1 AND"))
    }
}

/** Status is an allocation projection, including payment/refund voids made outside card screens. */
fun ensureCreditInstallmentStatusGuards(db: SupportSQLiteDatabase) {
    val refresh = com.kipu.app.feature.accounts.data.local.REFRESH_CREDIT_INSTALLMENT_STATUSES_SQL
    for ((table, columns) in listOf(
        "credit_payment_allocations" to "UPDATE",
        "transactions" to "UPDATE OF status, sync_status",
        "transaction_links" to "UPDATE",
        "credit_installments" to "UPDATE OF principal_minor, interest_minor, financing, deleted_at",
    )) {
        val operations = if (table == "transactions") listOf(columns) else listOf("INSERT", columns, "DELETE")
        for (operation in operations) {
            val reference = if (operation == "DELETE") "OLD" else "NEW"
            val trigger = "credit_installment_status_${table}_${operation.substringBefore(' ').lowercase()}"
            db.execSQL("CREATE TRIGGER IF NOT EXISTS $trigger AFTER $operation ON $table BEGIN " +
                refresh.replace(":userId", "$reference.user_id") + "; END")
        }
    }
}

/** Used by both upgrades and fresh production databases. */
fun ensureMovementEvidenceGuards(db: SupportSQLiteDatabase) {
    for (table in listOf("transaction_revisions","movement_official_revisions","movement_ledger_effects","movement_ledger_aliases")) {
        for (operation in listOf("UPDATE","DELETE")) {
            db.execSQL("CREATE TRIGGER IF NOT EXISTS immutable_${table}_${operation.lowercase()} BEFORE $operation ON $table " +
                "BEGIN SELECT RAISE(ABORT,'Immutable movement evidence'); END")
        }
    }
    for (operation in listOf("INSERT","UPDATE OF current_revision_id")) {
        val suffix = if (operation == "INSERT") "insert" else "update"
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS movement_head_owner_$suffix BEFORE $operation ON transactions
            WHEN NEW.current_revision_id IS NOT NULL AND NOT EXISTS (
                SELECT 1 FROM transaction_revisions r WHERE r.user_id=NEW.user_id AND
                    r.transaction_id=NEW.id AND r.revision_id=NEW.current_revision_id)
            BEGIN SELECT RAISE(ABORT,'Movement snapshot owner mismatch'); END""")
    }
}

class MovementSchemaCallback : androidx.room.RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        ensureMovementEvidenceGuards(db)
        ensureCreditInstallmentStatusGuards(db)
    }
}

val MIGRATION_32_33 = object : Migration(32, 33) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN source TEXT NOT NULL DEFAULT 'CREDIT_CARD'")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN account_reference TEXT")
        db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN possible_own_transfer INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN previous_balance_pen_minor INTEGER")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN account_debits_pen_minor INTEGER")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN account_credits_pen_minor INTEGER")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN closing_balance_pen_minor INTEGER")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN previous_balance_usd_minor INTEGER")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN account_debits_usd_minor INTEGER")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN account_credits_usd_minor INTEGER")
        db.execSQL("ALTER TABLE statement_imports ADD COLUMN closing_balance_usd_minor INTEGER")

    }
}

// Shared 33?34 migration: append additional columns here.
val MIGRATION_33_34 = object : Migration(33, 34) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE capture_candidates ADD COLUMN remember_merchant_alias INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE capture_candidates ADD COLUMN remember_merchant_category INTEGER NOT NULL DEFAULT 1")
        migrateStatementMerchantChoices(db)
    }
}


/** Shared by the unpublished 33?34 upgrade and focused statement schema checks. */
internal fun migrateStatementMerchantChoices(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN suggested_merchant_id TEXT")
        db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN remember_merchant_alias INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN remember_merchant_category INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN original_description TEXT")
        db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN merchant_reviewed INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE statement_import_lines SET original_description=description")
}

/** Owner scope for private merchants; cached global data remains shared. */
val MIGRATION_34_35 = object : androidx.room.migration.Migration(34, 35) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE merchant_catalog_cache ADD COLUMN user_id TEXT")
    }
}


val MIGRATION_35_36 = object : Migration(35, 36) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE receipt_candidates ADD COLUMN fields_edited INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE receipt_candidates SET fields_edited=1 WHERE updated_at != created_at")
        db.execSQL("CREATE TABLE IF NOT EXISTS capture_evidence (owner_id TEXT NOT NULL, source TEXT NOT NULL, event_id TEXT NOT NULL, root TEXT NOT NULL, reference TEXT, separated INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(owner_id, source, event_id))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_capture_evidence_owner_id_reference_source ON capture_evidence(owner_id, reference, source)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_capture_evidence_owner_id_root ON capture_evidence(owner_id, root)")
    }
}

/** Seed historical provenance exactly once, atomically with the upgrade. */
val MIGRATION_36_37 = object : Migration(36, 37) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX index_capture_evidence_owner_id_reference_source")
        db.execSQL("CREATE INDEX index_capture_evidence_owner_id_reference_source ON capture_evidence(owner_id,reference,source)")
        db.execSQL("INSERT OR IGNORE INTO capture_evidence(owner_id,source,event_id,root,reference,separated) SELECT owner_id,'NOTIFICATION:' || source_package,source_event_fingerprint,'capture:' || id,NULL,0 FROM capture_candidates")
        db.query("SELECT owner_id,image_fingerprint,candidate_id,reference FROM receipt_candidates").use { c ->
            while (c.moveToNext()) {
                val reference = com.kipu.app.feature.capture.domain.CaptureCorrelation.reference(c.getString(3))
                db.execSQL("INSERT OR IGNORE INTO capture_evidence(owner_id,source,event_id,root,reference,separated) VALUES(?,'OCR:YAPE',?,?,?,0)", arrayOf(c.getString(0), c.getString(1), "receipt:${c.getString(2)}", reference))
            }
        }
    }
}


/** Repair only the known system expense branches; preserve historical links and custom roots. */
val MIGRATION_37_38 = object : Migration(37, 38) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val roots = "'00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-000000000004','00000000-0000-0000-0000-000000000005','00000000-0000-0000-0000-000000000006','00000000-0000-0000-0000-000000000007','00000000-0000-0000-0000-000000000008','00000000-0000-0000-0000-000000000009','00000000-0000-0000-0000-000000000010','00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000012'"
        db.execSQL("""
            UPDATE categories SET category_type = 'EXPENSE'
            WHERE (origin = 'SYSTEM' AND user_id IS NULL AND parent_id IS NULL AND id IN ($roots))
               OR parent_id IN (SELECT id FROM categories WHERE origin = 'SYSTEM'
                   AND user_id IS NULL AND parent_id IS NULL AND id IN ($roots))
        """.trimIndent())
    }
}

/** Discovery metadata survives process death; logo paths and merchant IDs are preserved. */
val MIGRATION_38_39 = object : Migration(38, 39) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE merchant_catalog_cache ADD COLUMN domain TEXT")
        db.execSQL("ALTER TABLE merchant_catalog_cache ADD COLUMN logo_status TEXT")
        db.execSQL("ALTER TABLE merchant_catalog_cache ADD COLUMN catalog_origin TEXT NOT NULL DEFAULT 'CURATED'")
    }
}

/** Local capture provenance; source remains the independent Yape/Plin payment channel. */
val MIGRATION_39_40 = object : Migration(39, 40) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN capture_source TEXT NOT NULL DEFAULT 'MANUAL'")
        db.execSQL("""UPDATE transactions SET capture_source = 'NOTIFICATION'
            WHERE id IN (SELECT resolved_transaction_id FROM capture_candidates
                WHERE owner_id = transactions.user_id AND resolved_transaction_id IS NOT NULL)""")
        // OCR registration keys are UUID-v3 hashes, not reproducible with SQLite built-ins.
        // Rebuild each existing key once and use the receipt's indexed owner/key lookup.
        db.query("SELECT owner_id, candidate_id FROM receipt_candidates").use { rows ->
            while (rows.moveToNext()) {
                val owner = rows.getString(0)
                val key = com.kipu.app.feature.receipts.domain.receiptRegistrationKey(owner, rows.getString(1))
                db.execSQL("""UPDATE transactions SET capture_source = 'OCR'
                    WHERE user_id = ? AND capture_source = 'MANUAL' AND id IN
                        (SELECT transaction_id FROM local_command_receipts WHERE user_id = ? AND idempotency_key = ?)""",
                    arrayOf(owner, owner, key))
            }
        }
        db.execSQL("CREATE INDEX index_transactions_user_id_capture_source_occurred_at_id ON transactions (user_id, capture_source, occurred_at, id)")
    }
}

/** Replace SQL captured by old triggers and reopen installments with unpaid interest. */
val MIGRATION_40_41 = object : Migration(40, 41) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (table in listOf("credit_payment_allocations", "transactions", "transaction_links", "credit_installments")) {
            for (operation in listOf("insert", "update", "delete")) {
                db.execSQL("DROP TRIGGER IF EXISTS credit_installment_status_${table}_${operation}")
            }
        }
        ensureCreditInstallmentStatusGuards(db)
        db.execSQL(com.kipu.app.feature.accounts.data.local.REFRESH_CREDIT_INSTALLMENT_STATUSES_SQL
            .replace("WHERE user_id = :userId AND", "WHERE 1 = 1 AND"))
    }
}

val MIGRATION_41_42 = object : Migration(41, 42) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN card_last_four TEXT")
    }
}

val MIGRATION_42_43 = object : Migration(42, 43) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE recurrence_expected_payments ADD COLUMN remote_synced INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_43_44 = object : Migration(43, 44) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN deleted_at INTEGER")
        db.execSQL("ALTER TABLE cards ADD COLUMN deleted_at INTEGER")
    }
}

val MIGRATION_44_45 = object : Migration(44, 45) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE debts ADD COLUMN original_loan_principal_minor INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN fixed_payment_minor INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN loan_periodic_rate REAL")
        db.execSQL("ALTER TABLE debts ADD COLUMN loan_installment_count INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN loan_previously_paid INTEGER")
        db.execSQL("ALTER TABLE debts ADD COLUMN loan_frequency TEXT")
        db.execSQL("ALTER TABLE debt_installments ADD COLUMN planned_interest_minor INTEGER")
    }
}

val MIGRATION_45_46 = object : Migration(45, 46) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS assistant_conversation (
                id TEXT NOT NULL PRIMARY KEY, ownerId TEXT NOT NULL, title TEXT NOT NULL,
                createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, origin TEXT NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS index_assistant_conversation_ownerId_updatedAt ON assistant_conversation (ownerId, updatedAt)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS assistant_message (
                id TEXT NOT NULL PRIMARY KEY, conversationId TEXT NOT NULL, role TEXT NOT NULL,
                text TEXT NOT NULL, blocksJson TEXT NOT NULL, toolResultsJson TEXT NOT NULL,
                createdAt INTEGER NOT NULL, status TEXT NOT NULL,
                FOREIGN KEY (conversationId) REFERENCES assistant_conversation (id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS index_assistant_message_conversationId_createdAt ON assistant_message (conversationId, createdAt)")
    }
}

val MIGRATION_47_48 = object : Migration(47, 48) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS movement_receipt_keys (
                owner_id TEXT NOT NULL,
                transaction_id TEXT NOT NULL,
                receipt_key TEXT NOT NULL,
                PRIMARY KEY (owner_id, transaction_id),
                FOREIGN KEY (owner_id, transaction_id) REFERENCES transactions(user_id, id) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS index_movement_receipt_keys_owner_id_receipt_key ON movement_receipt_keys (owner_id, receipt_key)")
    }
}

val MIGRATION_48_49 = object : Migration(48, 49) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN statement_historical INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN statement_billed_at INTEGER")
        db.execSQL("ALTER TABLE credit_installments ADD COLUMN statement_amount_verified INTEGER NOT NULL DEFAULT 0")
        migrateStatementReviewHistory(db)
    }
}

internal fun migrateStatementReviewHistory(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE statement_imports ADD COLUMN bank_total_pen_minor INTEGER")
    db.execSQL("ALTER TABLE statement_imports ADD COLUMN bank_total_usd_minor INTEGER")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN installment_number INTEGER")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN installment_principal_minor INTEGER")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN installment_interest_minor INTEGER")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN installment_billed_minor INTEGER")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN installment_tea_bps INTEGER")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN duplicate_decision TEXT")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN duplicate_target_id TEXT")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN resolution TEXT")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN installments_marked INTEGER NOT NULL DEFAULT 0")
    db.execSQL("ALTER TABLE statement_import_lines ADD COLUMN installments_scheduled INTEGER NOT NULL DEFAULT 0")
}

val MIGRATION_46_47 = object : Migration(46, 47) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE assistant_message ADD COLUMN registeredMovementId TEXT")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS movement_line_items (
                owner_id TEXT NOT NULL, transaction_id TEXT NOT NULL, position INTEGER NOT NULL,
                description TEXT NOT NULL, quantity REAL NOT NULL, amount_minor INTEGER NOT NULL, currency TEXT NOT NULL,
                PRIMARY KEY (owner_id, transaction_id, position),
                FOREIGN KEY (owner_id, transaction_id) REFERENCES transactions (user_id, id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS index_movement_line_items_transaction_id ON movement_line_items (transaction_id)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS movement_line_item_outbox (
                owner_id TEXT NOT NULL, transaction_id TEXT NOT NULL, request_id TEXT NOT NULL, error_code TEXT,
                PRIMARY KEY (owner_id, transaction_id),
                FOREIGN KEY (owner_id, transaction_id) REFERENCES transactions (user_id, id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
    }
}
