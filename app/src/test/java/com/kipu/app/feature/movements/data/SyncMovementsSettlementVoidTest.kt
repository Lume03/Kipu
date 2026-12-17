package com.kipu.app.feature.movements.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.core.sync.SharedChangeFeed
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.accounts.data.remote.PullChangesResponseDto
import com.kipu.app.feature.accounts.data.remote.SyncChangeItemDto
import com.kipu.app.feature.categories.data.local.CategoryEntity
import com.kipu.app.feature.debts.data.local.DebtEntity
import com.kipu.app.feature.debts.data.local.DebtInstallmentEntity
import com.kipu.app.feature.debts.data.local.DebtLocalDataSource
import com.kipu.app.feature.debts.data.sync.DebtChangeApplyResult
import com.kipu.app.feature.debts.data.sync.DebtChangeFeedApplier
import com.kipu.app.feature.debts.data.sync.DebtSyncScheduler
import com.kipu.app.feature.debts.domain.model.DebtCommandIdentity
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.domain.model.SettleDebtCommand
import com.kipu.app.feature.movements.data.local.BalanceProjectionStore
import com.kipu.app.feature.movements.data.local.MovementLocalDataSource
import com.kipu.app.feature.movements.data.remote.MovementApi
import com.kipu.app.feature.movements.data.remote.MovementApiResponse
import com.kipu.app.feature.movements.data.remote.ReviseOrVoidTransactionResponseDto
import com.kipu.app.feature.movements.data.sync.SyncMovementsWorker
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncMovementsSettlementVoidTest {
    private val owner = "owner"
    private val debtId = uuid()
    private val account = uuid()
    private val category = uuid()
    private val installment = uuid()
    private lateinit var context: Application
    private lateinit var db: KipuDatabase
    private lateinit var localDebt: DebtLocalDataSource
    private lateinit var localMovement: MovementLocalDataSource
    private lateinit var applier: DebtChangeFeedApplier
    private val debts get() = db.debtDao()
    private val movements get() = db.movementDao()
    private val outbox get() = db.debtOutboxDao()
    private var serverRevision = 1L

    @Before fun setup() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        // This fixture does not exercise the one-time repair or its Android SQLite JSON functions.
        context.getSharedPreferences("movement_contract_recovery", Application.MODE_PRIVATE).edit()
            .putBoolean("wallet-channel-20261021-v4:$owner", true).apply()
        db = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java).allowMainThreadQueries().build()
        localDebt = DebtLocalDataSource(db, debts, outbox, movements, db.accountDao(), db.financialMovementDao(), db.categoryDao())
        localMovement = MovementLocalDataSource(db, movements, BalanceProjectionStore(movements))
        applier = DebtChangeFeedApplier(db, debts, movements)
        db.accountDao().insert(AccountEntity(account, owner, account, "Cash", "CASH", "PEN",
            null, null, null, 0, 1, createdAt = 1, updatedAt = 1))
        db.categoryDao().insertCategory(CategoryEntity(category, owner, null, "CUSTOM",
            categoryType = "EXPENSE", createdAt = 1, updatedAt = 1))
        debts.insertDebt(DebtEntity(debtId, owner, "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01", syncState = "SYNCED"))
        debts.upsertInstallment(DebtInstallmentEntity(installment, owner, debtId, 1, "2026-02-01", 300))
    }

    @After fun close() = db.close()

    @Test fun `real grouped void holds the next settle until worker acknowledgement`() = runBlocking {
        val payment = settle(revision = 1, synced = true, cuota = installment)
        val void = void(payment)
        assertDebt(3, "PENDING")
        apply(debtChange(1, 1), installmentChange(2, 2, "PAID"), debtChange(3, 2))
        assertDebt(3, "PENDING")
        assertEquals("PENDING", debts.getInstallment(owner, debtId, installment)?.status)
        assertTrue(outbox.getRemoteSnapshots(owner, debtId).isEmpty())

        val next = settle(revision = 3, synced = false, cuota = installment)
        assertTrue(outbox.getClaimable(owner, System.currentTimeMillis(), 1).isEmpty())
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals("SYNCED", movements.getOutboxById(owner, void)?.state)
        apply(debtChange(4, 3))
        assertDebt(4, "PENDING")
        acceptNextSettlement(next)
        apply(debtChange(5, 4))
        assertDebt(4, "SYNCED")
        assertTrue(outbox.getRemoteSnapshots(owner, debtId).isEmpty())
    }

    @Test fun `stale rows first pulled after ACK are ignored and each distinct payment adds one revision`() = runBlocking {
        val first = settle(revision = 1, synced = true, cuota = installment, interest = 20)
        val second = settle(revision = 2, synced = true)
        val interest = requireNotNull(debts.getSettlementEventForTransaction(owner, first)?.interestTransactionId)
        void(interest)
        assertDebt(4, "PENDING")
        assertTrue(localVoid(first, expectedRevision = 2L).isDuplicate)
        assertDebt(4, "PENDING")
        void(second)
        assertDebt(5, "PENDING")

        val sync = worker {
            assertEquals(5L, serverRevision)
            apply(installmentChange(1, 2, "PAID"), debtChange(2, 2), debtChange(3, 3))
        }
        assertEquals(ListenableWorker.Result.success(), sync.doWork())
        assertDebt(5, "PENDING")
        assertEquals("PENDING", debts.getInstallment(owner, debtId, installment)?.status)
        assertTrue(outbox.getRemoteSnapshots(owner, debtId).isEmpty())
        apply(installmentChange(4, 3, "PENDING"), debtChange(5, 5))
        assertDebt(5, "SYNCED")
    }

    @Test fun `newer remote debt row during a void hold is parked and ACK preserves the conflict`() = runBlocking {
        val payment = settle(revision = 1, synced = true)
        val void = void(payment)
        // The parent DTO is unchanged, but its new revision can represent other-device ledger activity.
        apply(debtChange(1, 4), debtChange(2, 5))
        assertDebt(3, "CONFLICT")
        val scheduler = mockk<DebtSyncScheduler>(relaxed = true)
        assertEquals(ListenableWorker.Result.success(), worker(scheduler = scheduler).doWork())
        assertEquals("SYNCED", movements.getOutboxById(owner, void)?.state)
        assertDebt(3, "CONFLICT")
        assertEquals(2, outbox.getRemoteSnapshots(owner, debtId).size)
        verify(exactly = 1) { scheduler.schedule(owner) }
    }

    @Test fun `terminal or parked voids are visible but do not strand later debt commands`() = runBlocking {
        val payment = settle(revision = 1, synced = true)
        val void = void(payment)
        val next = settle(revision = 3, synced = false)
        for (state in listOf("CONFLICT", "FAILED_PERMANENT", "BLOCKED")) {
            movements.updateOutboxResult(owner, void, state, null, "TERMINAL_VOID")
            assertEquals(state, movements.getOutboxById(owner, void)?.state)
            val claimable = outbox.getClaimable(owner, System.currentTimeMillis(), 1).single()
            assertEquals(next, claimable.operationId)
            assertEquals(3L, Json.parseToJsonElement(claimable.payload).jsonObject.getValue("expected_revision").jsonPrimitive.long)
        }
        assertEquals(2L, serverRevision) // Release does not rebase or claim that the server applied the void.
    }

    @Test fun `discarding a settlement keeps another payment void pending`() = runBlocking {
        val earlier = settle(revision = 1, synced = true)
        val void = void(earlier)
        val next = settle(revision = 3, synced = false)
        val now = System.currentTimeMillis()
        outbox.updateResult(owner, next, "CONFLICT", 0, null, "DEBT_REVISION_CONFLICT", now)
        debts.updateSyncState(owner, debtId, "CONFLICT")
        assertTrue(localDebt.recoverCommand(owner, next, discard = true))
        assertDebt(3, "PENDING")
        assertEquals("PENDING", movements.getOutboxById(owner, void)?.state)
        assertEquals("DISCARDED", outbox.get(owner, next)?.state)
        assertEquals(0L, movements.calculateLedgerSumForAccount(owner, account))

        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        apply(debtChange(1, 3))
        assertDebt(3, "SYNCED")
    }

    @Test fun `settlement created before a settlement void runs first so expected_revision stays aligned`() = runBlocking {
        val earlier = settle(revision = 1, synced = true)
        val beforeVoid = settle(revision = 2, synced = false)
        val beforeVoidCreatedAt = requireNotNull(outbox.get(owner, beforeVoid)?.createdAt)
        while (System.currentTimeMillis() <= beforeVoidCreatedAt) Thread.sleep(1)
        val void = void(earlier)
        assertDebt(4, "PENDING")

        val scheduler = mockk<DebtSyncScheduler>(relaxed = true)
        assertEquals(ListenableWorker.Result.retry(), worker(scheduler = scheduler).doWork())
        val deferredVoid = requireNotNull(movements.getOutboxById(owner, void))
        assertEquals("RETRY", deferredVoid.state)
        assertEquals("WAITING_PRIOR_DEBT_COMMAND", deferredVoid.lastErrorCode)
        assertEquals(2L, serverRevision)
        verify(exactly = 1) { scheduler.schedule(owner) }

        acceptNextSettlement(beforeVoid)
        assertEquals(3L, serverRevision)
        movements.updateOutboxResult(owner, void, "PENDING", null, null)
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals("SYNCED", movements.getOutboxById(owner, void)?.state)
        assertEquals(4L, serverRevision)
        apply(debtChange(1, 3), debtChange(2, 4))
        assertDebt(4, "SYNCED")
        assertTrue(outbox.getRemoteSnapshots(owner, debtId).isEmpty())
    }

    private suspend fun settle(revision: Long, synced: Boolean, cuota: String? = null, interest: Long = 0): String {
        val id = uuid()
        assertTrue(localDebt.settleDebt(owner, SettleDebtCommand(DebtCommandIdentity(id, "a".repeat(64)), debtId,
            revision, account, 300, installmentId = cuota, interestMinor = interest, interestCategoryId = category,
            occurredAt = 1791000000000L)) is DebtCommandResult.Applied)
        if (synced) {
            acceptNextSettlement(id)
            debts.updateSyncState(owner, debtId, "SYNCED")
            val event = requireNotNull(debts.getSettlementEventForTransaction(owner, id))
            for (leg in listOfNotNull(event.transactionId, event.interestTransactionId)) {
                val transaction = requireNotNull(movements.getTransactionById(owner, leg))
                movements.updateTransaction(transaction.copy(acknowledgedRevision = transaction.revision, syncStatus = "SYNCED"))
            }
        }
        return id
    }

    private suspend fun acceptNextSettlement(id: String) {
        val now = System.currentTimeMillis()
        val claim = outbox.claimPending(owner, now, limit = 1).single()
        assertEquals(id, claim.operationId)
        assertEquals(serverRevision, Json.parseToJsonElement(claim.payload).jsonObject.getValue("expected_revision").jsonPrimitive.long)
        serverRevision += 1
        assertTrue(outbox.completeClaimed(claim, "SYNCED", null, null, now))
    }

    private suspend fun localVoid(id: String, expectedRevision: Long = 1L) =
        localMovement.commitVoidAtomic(owner, MovementRevisionCommand.Void(uuid(), id, expectedRevision), "hash") as MovementMutationResult.Success

    private suspend fun void(id: String): String {
        assertEquals(false, localVoid(id).isDuplicate)
        return movements.getAllOutboxForTransaction(owner, id).single().id
    }

    private suspend fun assertDebt(revision: Long, state: String) {
        val debt = requireNotNull(debts.getDebt(owner, debtId))
        assertEquals(revision, debt.revision)
        assertEquals(state, debt.syncState)
    }

    private suspend fun apply(vararg rows: SyncChangeItemDto) {
        val result = applier.applyPage(owner, PullChangesResponseDto(rows.toList(), rows.last().sequence))
        assertTrue(result.toString(), result is DebtChangeApplyResult.Applied)
    }

    private fun debtChange(sequence: Long, revision: Long) = SyncChangeItemDto(sequence, "DEBT", debtId, revision, "UPSERT",
        Json.parseToJsonElement("""{"id":"$debtId","user_id":"$owner","obligation_type":"PAYABLE","counterparty_name":"Vendor","total_minor":1000,"currency_code":"PEN","opened_on":"2026-01-01","status":"ACTIVE","revision":$revision}"""))

    private fun installmentChange(sequence: Long, revision: Long, state: String) =
        SyncChangeItemDto(sequence, "DEBT_INSTALLMENT", installment, revision, "UPSERT",
            Json.parseToJsonElement("""{"id":"$installment","user_id":"$owner","debt_id":"$debtId","installment_number":1,"due_date":"2026-02-01","amount_minor":300,"status":"$state"}"""))

    private fun worker(scheduler: DebtSyncScheduler = mockk(relaxed = true), pull: suspend () -> Unit = {}): SyncMovementsWorker {
        val api = mockk<MovementApi> {
            coEvery { reviseOrVoidTransaction(any(), owner) } coAnswers {
                serverRevision += 1
                MovementApiResponse.Success(ReviseOrVoidTransactionResponseDto(status = "APPLIED", result = "VOIDED", resultingRevision = 2))
            }
        }
        val coordinator = mockk<SessionCoordinator> {
            every { currentOwner } returns LocalOwner(owner)
            every { remoteSession } returns MutableStateFlow<RemoteSession>(
                RemoteSession.Valid(owner, Instant.now().plusSeconds(3600)),
            )
        }
        val params = mockk<WorkerParameters>(relaxed = true) {
            every { inputData } returns workDataOf(SyncMovementsWorker.KEY_USER_ID to owner)
        }
        val feed = mockk<SharedChangeFeed> { coEvery { pullChanges(owner) } coAnswers { pull(); true } }
        return SyncMovementsWorker(context, params, movements, api, mockk(), db.accountDao(), db.cardDao(),
            db, coordinator, scheduler, feed, mockk())
    }

    private fun uuid() = UUID.randomUUID().toString()
}
