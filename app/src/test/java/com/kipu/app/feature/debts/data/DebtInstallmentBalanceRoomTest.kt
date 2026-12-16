package com.kipu.app.feature.debts.data

import android.content.Context
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.accounts.data.remote.PullChangesResponseDto
import com.kipu.app.feature.accounts.data.remote.SyncChangeItemDto
import com.kipu.app.feature.debts.data.local.DebtLocalDataSource
import com.kipu.app.feature.debts.data.local.DebtOutboxEntity
import com.kipu.app.feature.debts.data.sync.DebtChangeApplyResult
import com.kipu.app.feature.debts.data.sync.DebtChangeFeedApplier
import com.kipu.app.feature.debts.domain.model.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertTrue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.debts.data.local.DebtEntity
import com.kipu.app.feature.debts.data.local.DebtEventEntity
import com.kipu.app.feature.debts.data.local.DebtInstallmentEntity
import com.kipu.app.feature.movements.data.local.MovementOutboxEntity
import com.kipu.app.feature.movements.data.local.TransactionEntity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DebtInstallmentBalanceRoomTest {
    @Test fun `pending settlement void defers older debt and installment rows until acknowledged`() = runBlocking {
        val db = testDatabase()
        try {
            val dao = db.debtDao()
            dao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01",
                revision = 3, loanInstallmentCount = 5))
            dao.upsertInstallment(DebtInstallmentEntity("quota", "owner", "debt", 1, "2026-02-01", 1000,
                status = "PENDING", revision = 3))
            seedSettlementVoid(db)
            val applier = DebtChangeFeedApplier(db, dao, db.movementDao())
            val installment = SyncChangeItemDto(1, "DEBT_INSTALLMENT", "quota", 1, "UPSERT", Json.parseToJsonElement(
                """{"id":"quota","user_id":"owner","debt_id":"debt","installment_number":1,"due_date":"2026-02-01","amount_minor":1000,"status":"PAID"}""",
            ))
            val changes = listOf(installment, debtChange(2, 1, 1000), debtChange(3, 2, 1000))
            assertEquals(DebtChangeApplyResult.Applied(3, 3),
                applier.applyPage("owner", PullChangesResponseDto(changes, 3)))
            assertEquals("PENDING", dao.getDebt("owner", "debt")?.syncState)
            assertTrue(db.debtOutboxDao().getRemoteSnapshots("owner", "debt").isEmpty())
            assertEquals("PENDING", dao.getInstallment("owner", "debt", "quota")?.status)
            assertEquals(3L, dao.getInstallment("owner", "debt", "quota")?.revision)

            db.movementDao().updateOutboxResult("owner", "void", "SYNCED", null, null)
            assertEquals(DebtChangeApplyResult.Applied(4, 1), applier.applyPage("owner", feed(debtChange(4, 3, 1000))))
            assertEquals("SYNCED", dao.getDebt("owner", "debt")?.syncState)
            assertEquals(3L, dao.getDebt("owner", "debt")?.revision)
        } finally { db.close() }
    }

    @Test fun `a later settlement waits for its debt void but the void cannot block its own prerequisite`() = runBlocking {
        val db = testDatabase()
        try {
            val debtId = java.util.UUID.randomUUID().toString()
            val account = java.util.UUID.randomUUID().toString()
            db.accountDao().insert(AccountEntity(account, "owner", account, "Cash", "CASH", "PEN",
                null, null, null, 0, 1, createdAt = 1, updatedAt = 1))
            db.debtDao().insertDebt(DebtEntity(debtId, "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01",
                revision = 3))
            seedSettlementVoid(db, debtId)
            val outbox = db.debtOutboxDao()
            val opening = DebtOutboxEntity("owner", "payment", debtId, "SETTLE_DEBT", "hash", "{}",
                createdAt = 2, updatedAt = 2)
            outbox.insert(opening)
            assertEquals("payment", outbox.claimPending("owner", 3).single().operationId)
            outbox.updateResult("owner", "payment", "SYNCED", 0, null, null, 3)

            val first = identity()
            val second = identity()
            val local = local(db)
            assertTrue(local.settleDebt("owner", SettleDebtCommand(first, debtId, 3, account, 100, occurredAt = 1))
                is DebtCommandResult.Applied)
            assertTrue(local.settleDebt("owner", SettleDebtCommand(second, debtId, 4, account, 100, occurredAt = 1))
                is DebtCommandResult.Applied)
            val now = System.currentTimeMillis()
            assertTrue(outbox.claimPending("owner", now).isEmpty())
            db.movementDao().updateOutboxResult("owner", "void", "SYNCED", null, null)
            for ((operationId, serverRevision) in listOf(first.operationId to 3L, second.operationId to 4L)) {
                val claimed = outbox.claimPending("owner", now + 1).single()
                assertEquals(operationId, claimed.operationId)
                val expectedRevision = Json.parseToJsonElement(claimed.payload).jsonObject
                    .getValue("expected_revision").jsonPrimitive.long
                assertEquals(serverRevision, expectedRevision)
                assertTrue(outbox.completeClaimed(claimed, "SYNCED", null, null, now + 2))
            }
        } finally { db.close() }
    }

    private suspend fun seedSettlementVoid(db: KipuDatabase, debtId: String = "debt") {
        db.movementDao().insertTransactions(listOf(
            TransactionEntity("payment", "owner", "EXPENSE", 300, "PEN", occurredAt = 1, status = "VOIDED"),
            TransactionEntity("interest", "owner", "EXPENSE", 20, "PEN", occurredAt = 1, status = "VOIDED"),
        ))
        db.debtDao().insertEvent(DebtEventEntity("event", "owner", debtId, transactionId = "payment",
            interestTransactionId = "interest", eventType = "PAYMENT", amountMinor = 300, occurredAt = 1))
        db.movementDao().insertOutbox(MovementOutboxEntity("void", "owner", "void-cmd", "interest", "{}",
            commandType = "VOID_TRANSACTION", createdAt = 2, updatedAt = 2))
    }

    @Test fun `historical disbursement amount follows newer parent across feed pages`() = runBlocking {
        val db = testDatabase()
        try {
            val dao = db.debtDao()
            dao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01",
                syncState = "SYNCED", loanInstallmentCount = 5))
            dao.insertEvent(DebtEventEntity("opening", "owner", "debt", eventType = "DISBURSEMENT",
                amountMinor = 1000, principalDeltaMinor = 0, occurredAt = 0))
            val applier = DebtChangeFeedApplier(db, dao, db.movementDao())
            val event = SyncChangeItemDto(1, "DEBT_EVENT", "opening", 1, "UPSERT", Json.parseToJsonElement(
                """{"id":"opening","user_id":"owner","debt_id":"debt","event_type":"DISBURSEMENT","amount_minor":900,"principal_delta_minor":0,"occurred_at":"1970-01-01T00:00:00Z"}""",
            ))
            assertEquals(DebtChangeApplyResult.Applied(1, 1), applier.applyPage("owner", feed(event)))
            assertEquals(1000L, dao.getEvent("owner", "opening")?.amountMinor)
            assertEquals(DebtChangeApplyResult.Applied(2, 1), applier.applyPage("owner", feed(debtChange(2, 2, 900))))
            assertEquals(900L, dao.getEvent("owner", "opening")?.amountMinor)
            val reused = event.copy(sequence = 3, payload = Json.parseToJsonElement(
                event.payload.toString().replace("1970-01-01", "1970-01-02"),
            ))
            assertEquals(DebtChangeApplyResult.Rejected("DEBT_EVENT_ID_REUSED"), applier.applyPage("owner", feed(reused)))
            assertEquals(2L, dao.getSyncCheckpoint("owner")?.sequence)
        } finally { db.close() }
    }

    @Test fun `old and equal debt revisions do not overwrite or conflict with queued details edits`() = runBlocking {
        val db = testDatabase()
        try {
            val dao = db.debtDao()
            dao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Local", 1000, "PEN", "2026-01-01", revision = 3))
            val queued = DebtOutboxEntity("owner", "edit", "debt", "EDIT_DEBT_DETAILS", "hash", "{}", createdAt = 1, updatedAt = 1)
            db.debtOutboxDao().insert(queued)
            val applier = DebtChangeFeedApplier(db, dao, db.movementDao())
            for ((sequence, revision) in listOf(1L to 2L, 2L to 3L)) {
                assertEquals(DebtChangeApplyResult.Applied(sequence, 1), applier.applyPage("owner", feed(debtChange(sequence, revision, 1000))))
                assertEquals("Local", dao.getDebt("owner", "debt")?.counterpartyName)
                assertEquals("PENDING", dao.getDebt("owner", "debt")?.syncState)
                assertEquals("PENDING", db.debtOutboxDao().get("owner", "edit")?.state)
            }
        } finally { db.close() }
    }

    @Test fun `discarding rejected settlement rolls back debt installment movement ledger and projection`() = runBlocking {
        val db = testDatabase()
        try {
            val dao = db.debtDao()
            val debtId = "11111111-1111-4111-8111-111111111111"
            val operationId = "22222222-2222-4222-8222-222222222222"
            val account = "33333333-3333-4333-8333-333333333333"
            val installment = "44444444-4444-4444-8444-444444444444"
            val now = java.time.Instant.parse("2026-11-30T00:00:00Z").toEpochMilli()
            db.accountDao().insert(AccountEntity(account, "owner", account, "Cash", "CASH", "PEN",
                null, null, null, 0, now, createdAt = now, updatedAt = now))
            dao.insertDebt(DebtEntity(debtId, "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01",
                syncState = "SYNCED"))
            dao.insertInstallments(listOf(DebtInstallmentEntity(installment, "owner", debtId, 1, "2026-12-01", 1000, status = "PENDING")))
            val local = DebtLocalDataSource(db, dao, db.debtOutboxDao(), db.movementDao(), db.accountDao(),
                db.financialMovementDao(), db.categoryDao())
            val command = SettleDebtCommand(DebtCommandIdentity(operationId, "a".repeat(64)), debtId, 1, account,
                300, installmentId = installment, occurredAt = now)
            assertTrue(local.settleDebt("owner", command) is DebtCommandResult.Applied)
            assertEquals(-300L, db.financialMovementDao().getAccountBalance("owner", account))
            db.debtOutboxDao().updateResult("owner", operationId, "FAILED_PERMANENT", 1, null, "REJECTED", now)
            val movementDao = db.movementDao()
            movementDao.insertOutbox(MovementOutboxEntity("waiting-void", "owner", "void-cmd", operationId, "{}",
                commandType = "VOID_TRANSACTION", state = "RETRY", nextAttemptAt = now + 1000,
                lastErrorCode = "WAITING_DEBT_SETTLEMENT"))
            movementDao.insertOutbox(MovementOutboxEntity("parked-void", "owner", "parked-cmd", operationId, "{}",
                commandType = "VOID_TRANSACTION", state = "CONFLICT", lastErrorCode = "DEBT_SETTLEMENT_DEPENDENCY_FAILED"))
            assertTrue(local.recoverCommand("owner", operationId, discard = true))
            val restored = requireNotNull(dao.observeSummary("owner", debtId).first())
            assertEquals(1000L, restored.remainingPrincipalMinor)
            assertEquals(1L, restored.revision)
            assertEquals("SYNCED", restored.syncState)
            assertEquals("PENDING", dao.getInstallment("owner", debtId, installment)?.status)
            assertEquals("VOIDED", db.movementDao().getTransactionById("owner", operationId)?.status)
            assertEquals("VOIDED", db.financialMovementDao().getById("owner", operationId)?.status)
            assertEquals(0L, db.movementDao().getLedgerEntriesForTransaction("owner", operationId).sumOf { it.signedAmountMinor })
            assertEquals(0L, db.financialMovementDao().getAccountBalance("owner", account))
            assertEquals("DISCARDED", db.debtOutboxDao().get("owner", operationId)?.state)
            assertEquals("REJECTED", db.movementDao().getReceipt("owner", operationId)?.status)
            for (id in listOf("waiting-void", "parked-void")) {
                val void = requireNotNull(movementDao.getOutboxById("owner", id))
                assertEquals("DISCARDED", void.state)
                assertNull(void.nextAttemptAt)
                assertNull(void.leaseUntil)
            }
        } finally { db.close() }
    }

    @Test fun `discard after optimistic revision collision restores the checkpointed remote debt`() = runBlocking {
        val db = testDatabase()
        try {
            val dao = db.debtDao()
            val debtId = java.util.UUID.randomUUID().toString()
            val edit = identity()
            dao.insertDebt(DebtEntity(debtId, "owner", "PAYABLE", "Original", 1000, "PEN", "2026-01-01", syncState = "SYNCED"))
            val local = local(db)
            assertTrue(local.editDebtDetails("owner", debtId, DebtDescriptionPatch("Local", null, null, 1), edit)
                is DebtDetailsEditResult.Applied)

            val applier = DebtChangeFeedApplier(db, dao, db.movementDao())
            for (revision in 1L..2L) {
                val change = debtChange(revision, revision, 1000)
                val remote = change.copy(entityId = debtId, payload = Json.parseToJsonElement(
                    change.payload.toString().replace("debt", debtId).replace("Vendor", "Remote"),
                ))
                assertTrue(applier.applyPage("owner", feed(remote)) is DebtChangeApplyResult.Applied)
            }
            assertEquals(2L, dao.getSyncCheckpoint("owner")?.sequence)
            assertEquals("Local", dao.getDebt("owner", debtId)?.counterpartyName)
            db.debtOutboxDao().updateResult("owner", edit.operationId, "CONFLICT", 1, null, "STALE", 3)
            assertTrue(local.recoverCommand("owner", edit.operationId, discard = true))
            val restored = requireNotNull(dao.getDebt("owner", debtId))
            assertEquals("Remote", restored.counterpartyName)
            assertEquals(2L, restored.revision)
            assertEquals("SYNCED", restored.syncState)
            assertTrue(db.debtOutboxDao().getRemoteSnapshots("owner", debtId).isEmpty())
        } finally { db.close() }
    }

    @Test fun `discarding a conflicting details edit preserves changed and new installments from a checkpointed remote recalculation`() = runBlocking {
        val db = testDatabase()
        try {
            val dao = db.debtDao()
            val debtId = java.util.UUID.randomUUID().toString()
            val edit = identity()
            dao.insertDebt(DebtEntity(debtId, "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01",
                syncState = "SYNCED", loanInstallmentCount = 1))
            dao.insertInstallments(listOf(DebtInstallmentEntity("first", "owner", debtId, 1, "2026-02-01",
                1000, status = "PENDING")))
            val local = local(db)
            assertTrue(local.editDebtDetails("owner", debtId, DebtDescriptionPatch("Local", null, null, 1), edit)
                is DebtDetailsEditResult.Applied)

            val recalculation = listOf(
                SyncChangeItemDto(1, "DEBT_INSTALLMENT", "first", 2, "UPSERT", Json.parseToJsonElement(
                    """{"id":"first","user_id":"owner","debt_id":"$debtId","installment_number":1,"due_date":"2026-02-01","amount_minor":600,"status":"PENDING"}""",
                )),
                SyncChangeItemDto(2, "DEBT_INSTALLMENT", "second", 1, "UPSERT", Json.parseToJsonElement(
                    """{"id":"second","user_id":"owner","debt_id":"$debtId","installment_number":2,"due_date":"2026-03-01","amount_minor":600,"status":"PENDING"}""",
                )),
                debtChange(3, 2, 1200).let {
                    it.copy(entityId = debtId, payload = Json.parseToJsonElement(
                        it.payload.toString().replace("\"id\":\"debt\"", "\"id\":\"$debtId\"")
                            .replace("\"loan_installment_count\":5", "\"loan_installment_count\":2"),
                    ))
                },
            )
            val applier = DebtChangeFeedApplier(db, dao, db.movementDao())
            assertEquals(DebtChangeApplyResult.Applied(3, 3),
                applier.applyPage("owner", PullChangesResponseDto(recalculation, 3)))
            assertEquals(3L, dao.getSyncCheckpoint("owner")?.sequence)

            db.debtOutboxDao().updateResult("owner", edit.operationId, "CONFLICT", 1, null, "STALE", 4)
            assertTrue(local.recoverCommand("owner", edit.operationId, discard = true))
            val restored = requireNotNull(dao.getDebt("owner", debtId))
            assertEquals(1200L, restored.totalMinor)
            assertEquals(2L, restored.revision)
            assertEquals(2, restored.loanInstallmentCount)
            assertEquals("Vendor", restored.counterpartyName)
            val installments = dao.getInstallments("owner", debtId)
            assertEquals(listOf("first", "second"), installments.map { it.id })
            assertEquals(listOf(600L, 600L), installments.map { it.amountMinor })
            assertEquals(listOf(2L, 1L), installments.map { it.revision })
            assertEquals(listOf("PENDING", "PENDING"), installments.map { it.status })
            assertEquals(3L, dao.getSyncCheckpoint("owner")?.sequence)
        } finally { db.close() }
    }

    @Test fun `discarding an edit rolls back a dependent principal correction but not in reverse order`() = runBlocking {
        val db = testDatabase()
        try {
            val local = local(db)
            val debtId = java.util.UUID.randomUUID().toString()
            val account = java.util.UUID.randomUUID().toString()
            val open = identity()
            val edit = identity()
            val correct = identity()
            val day = java.time.LocalDate.of(2026, 1, 1)
            db.accountDao().insert(AccountEntity(account, "owner", account, "Cash", "CASH", "PEN",
                null, null, null, 0, 1, createdAt = 1, updatedAt = 1))
            assertTrue(local.openDebt("owner", OpenDebtCommand(open, debtId, DebtObligationType.PAYABLE,
                "Original", 1000, "PEN", day, DebtOpeningMode.NEW_CASH_FLOW, accountId = account), true)
                is DebtCommandResult.Applied)
            db.debtOutboxDao().updateResult("owner", open.operationId, "SYNCED", 0, null, null, 1)
            db.debtDao().updateSyncState("owner", debtId, "SYNCED")
            val opening = requireNotNull(db.movementDao().getReceipt("owner", open.operationId)?.transactionId)
            val initial = requireNotNull(db.movementDao().getTransactionById("owner", opening))
            db.movementDao().updateTransaction(initial.copy(syncStatus = "SYNCED", acknowledgedRevision = initial.revision))
            assertTrue(local.editDebtDetails("owner", debtId, DebtDescriptionPatch("Local", null, null, 1), edit)
                is DebtDetailsEditResult.Applied)
            assertTrue(local.editDebtDetails("owner", debtId, DebtDescriptionPatch("Local", null, null, 2, 1500), correct)
                is DebtDetailsEditResult.Applied)
            assertEquals(1500L, db.financialMovementDao().getAccountBalance("owner", account))
            db.debtOutboxDao().updateResult("owner", edit.operationId, "CONFLICT", 1, null, "STALE", 2)
            db.debtOutboxDao().updateResult("owner", correct.operationId, "BLOCKED", 0, null, null, 2)
            db.debtDao().updateSyncState("owner", debtId, "CONFLICT")
            org.junit.Assert.assertFalse(local.recoverCommand("owner", correct.operationId, discard = true))
            assertEquals("CONFLICT", db.debtDao().getDebt("owner", debtId)?.syncState)
            assertTrue(local.recoverCommand("owner", edit.operationId, discard = true))
            assertEquals("Original", db.debtDao().getDebt("owner", debtId)?.counterpartyName)
            assertEquals(1L, db.debtDao().getDebt("owner", debtId)?.revision)
            assertEquals("SYNCED", db.debtDao().getDebt("owner", debtId)?.syncState)
            assertEquals(1000L, db.movementDao().getTransactionById("owner", opening)?.amountMinor)
            assertEquals("SYNCED", db.movementDao().getTransactionById("owner", opening)?.syncStatus)
            assertEquals(1000L, db.financialMovementDao().getAccountBalance("owner", account))
            for (command in listOf(edit, correct)) {
                assertEquals("DISCARDED", db.debtOutboxDao().get("owner", command.operationId)?.state)
                assertEquals("REJECTED", db.movementDao().getReceipt("owner", command.operationId)?.status)
            }
        } finally { db.close() }
    }

    private fun identity() = DebtCommandIdentity(java.util.UUID.randomUUID().toString(), "a".repeat(64))

    private fun local(db: KipuDatabase) = DebtLocalDataSource(db, db.debtDao(), db.debtOutboxDao(),
        db.movementDao(), db.accountDao(), db.financialMovementDao(), db.categoryDao())

    private fun feed(change: SyncChangeItemDto) = PullChangesResponseDto(listOf(change), change.sequence)

    private fun debtChange(sequence: Long, revision: Long, amount: Long) = SyncChangeItemDto(
        sequence, "DEBT", "debt", revision, "UPSERT", Json.parseToJsonElement(
            """{"id":"debt","user_id":"owner","obligation_type":"PAYABLE","counterparty_name":"Vendor","total_minor":$amount,"currency_code":"PEN","opened_on":"2026-01-01","status":"ACTIVE","revision":$revision,"loan_installment_count":5}""",
        ),
    )

    private fun testDatabase() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java,
    ).allowMainThreadQueries().build()

    @Test fun `remaining excludes voided payments`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = db.debtDao()
            dao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01"))
            dao.insertInstallments(listOf(DebtInstallmentEntity("installment", "owner", "debt", 1, "2026-02-01", 1000)))
            db.movementDao().insertTransactions(listOf(
                TransactionEntity("active", "owner", "EXPENSE", 300, "PEN", occurredAt = 1),
                TransactionEntity("void", "owner", "EXPENSE", 200, "PEN", occurredAt = 2, status = "VOIDED"),
            ))
            dao.insertEvents(listOf(
                DebtEventEntity("a", "owner", "debt", transactionId = "active", installmentId = "installment", eventType = "PAYMENT", amountMinor = 300, occurredAt = 1),
                DebtEventEntity("b", "owner", "debt", transactionId = "void", installmentId = "installment", eventType = "PAYMENT", amountMinor = 200, occurredAt = 2),
            ))
            assertEquals(700L, dao.getInstallmentRemaining("owner", "debt", "installment"))
        } finally { db.close() }
    }

    @Test fun `remaining planned interest excludes interest on a voided partial payment`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = db.debtDao()
            dao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01"))
            dao.insertInstallments(listOf(
                DebtInstallmentEntity("first", "owner", "debt", 7, "2026-02-01", 1000, status = "PARTIAL", plannedInterestMinor = 75),
            ))
            db.movementDao().insertTransactions(listOf(
                TransactionEntity("principal", "owner", "EXPENSE", 300, "PEN", occurredAt = 1),
                TransactionEntity("interest", "owner", "EXPENSE", 20, "PEN", occurredAt = 1),
                TransactionEntity("void-principal", "owner", "EXPENSE", 200, "PEN", occurredAt = 2, status = "VOIDED"),
                TransactionEntity("void-interest", "owner", "EXPENSE", 60, "PEN", occurredAt = 2, status = "VOIDED"),
            ))
            dao.insertEvents(listOf(
                DebtEventEntity("a", "owner", "debt", "principal", "interest", "first", "PAYMENT", 300, occurredAt = 1),
                DebtEventEntity("b", "owner", "debt", "void-principal", "void-interest", "first", "PAYMENT", 200, occurredAt = 2),
            ))
            val balance = dao.observeDueBalances("owner").first().single()
            assertEquals(700L, balance.remainingMinor)
            assertEquals(55L, balance.remainingPlannedInterestMinor)
        } finally { db.close() }
    }

    @Test fun `recalculating fixed loan repairs cancelled installments and preserves stable installment ids`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val localDataSource = com.kipu.app.feature.debts.data.local.DebtLocalDataSource(
                database = db,
                debtDao = db.debtDao(),
                debtOutboxDao = db.debtOutboxDao(),
                movementDao = db.movementDao(),
                accountDao = db.accountDao(),
                financialMovementDao = db.financialMovementDao(),
                categoryDao = db.categoryDao(),
            )
            val nextDue = java.time.LocalDate.of(2026, 12, 15)
            val loan = requireNotNull(com.kipu.app.feature.debts.domain.calculateFixedInstallmentLoan(200_000, 9, 26_844, 6, nextDue))
            val debtId = "11111111-1111-4111-8111-111111111111"
            val userId = "22222222-2222-4222-8222-222222222222"
            val i7Id = "77777777-7777-4777-8777-777777777777"
            val i8Id = "88888888-8888-4888-8888-888888888888"
            val i9Id = "99999999-9999-4999-8999-999999999999"

            db.debtDao().insertDebt(
                DebtEntity(
                    id = debtId,
                    userId = userId,
                    obligationType = "PAYABLE",
                    counterpartyName = "Yape Crédito",
                    totalMinor = 74_557L,
                    currencyCode = "PEN",
                    openedOn = "2026-11-25",
                    dueDate = "2026-12-15",
                    openingMode = "HISTORICAL",
                    originalLoanPrincipalMinor = 200_000L,
                    fixedPaymentMinor = 26_844L,
                    loanPeriodicRate = loan.periodicRate,
                    loanInstallmentCount = 9,
                    loanPreviouslyPaid = 6,
                    loanFrequency = "MONTHLY",
                    revision = 2L,
                ),
            )
            db.debtDao().insertInstallments(
                listOf(
                    DebtInstallmentEntity(i7Id, userId, debtId, 7, "2026-12-15", 23_895L, status = "CANCELLED", revision = 2L, plannedInterestMinor = 2_949L),
                    DebtInstallmentEntity(i8Id, userId, debtId, 8, "2027-01-15", 24_840L, status = "CANCELLED", revision = 2L, plannedInterestMinor = 2_004L),
                    DebtInstallmentEntity(i9Id, userId, debtId, 9, "2027-02-15", 25_822L, status = "CANCELLED", revision = 2L, plannedInterestMinor = 1_021L),
                ),
            )

            val command = com.kipu.app.feature.debts.domain.model.SetDebtScheduleCommand(
                identity = com.kipu.app.feature.debts.domain.model.DebtCommandIdentity(
                    operationId = "33333333-3333-4333-8333-333333333333",
                    requestHash = com.kipu.app.feature.debts.domain.DebtCommandHasher.sha256("recalc-fixed-loan-test"),
                ),
                debtId = debtId,
                expectedRevision = 2L,
                reminderLeadDays = 2,
                installments = loan.pending.map { item ->
                    com.kipu.app.feature.debts.domain.model.DebtScheduleItem(
                        id = java.util.UUID.randomUUID().toString(),
                        installmentNumber = item.number,
                        dueDate = item.dueDate,
                        principalMinor = item.principalMinor,
                        plannedInterestMinor = item.interestMinor,
                    )
                },
                fixedLoan = loan,
                nextDueDate = nextDue,
            )
            val result = localDataSource.setDebtSchedule(userId, command)
            org.junit.Assert.assertTrue(result is com.kipu.app.feature.debts.domain.model.DebtCommandResult.Applied)

            val repaired = db.debtDao().getInstallments(userId, debtId)
            assertEquals(listOf(7, 8, 9), repaired.map { it.installmentNumber })
            assertEquals(listOf(i7Id, i8Id, i9Id), repaired.map { it.id })
            assertEquals(listOf("PENDING", "PENDING", "PENDING"), repaired.map { it.status })
            assertEquals(listOf(3L, 3L, 3L), repaired.map { it.revision })
            assertEquals(listOf(2_949L, 2_004L, 1_021L), repaired.map { it.plannedInterestMinor })

            val partial = repaired.first().copy(status = "PARTIAL")
            db.debtDao().upsertInstallment(partial)
            val unsupported = command.copy(
                expectedRevision = 3, identity = DebtCommandIdentity(java.util.UUID.randomUUID().toString(), "a".repeat(64)),
            )
            assertEquals(DebtCommandResult.Rejected("FIXED_LOAN_PARTIAL_RECALC_UNSUPPORTED"),
                localDataSource.setDebtSchedule(userId, unsupported))
            assertEquals(partial, db.debtDao().getInstallment(userId, debtId, i7Id))
            assertEquals(3L, db.debtDao().getDebt(userId, debtId)?.revision)
            org.junit.Assert.assertNull(db.debtOutboxDao().get(userId, unsupported.identity.operationId))
        } finally { db.close() }
    }
}
