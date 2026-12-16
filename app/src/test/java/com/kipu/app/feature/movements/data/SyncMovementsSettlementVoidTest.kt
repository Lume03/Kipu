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
import com.kipu.app.feature.debts.data.local.DebtEntity
import com.kipu.app.feature.debts.data.local.DebtEventEntity
import com.kipu.app.feature.debts.data.sync.DebtSyncScheduler
import com.kipu.app.feature.movements.data.local.MovementOutboxEntity
import com.kipu.app.feature.movements.data.local.TransactionEntity
import com.kipu.app.feature.movements.data.remote.MovementApi
import com.kipu.app.feature.movements.data.remote.MovementApiResponse
import com.kipu.app.feature.movements.data.remote.ReviseOrVoidTransactionResponseDto
import com.kipu.app.feature.movements.data.sync.SyncMovementsWorker
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncMovementsSettlementVoidTest {
    @Test fun `void acknowledgement schedules debt sync without clearing an existing debt conflict`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        // This fixture does not exercise the one-time repair or its Android SQLite JSON functions.
        context.getSharedPreferences("movement_contract_recovery", Application.MODE_PRIVATE).edit()
            .putBoolean("wallet-channel-20261021-v4:owner", true).apply()
        val db = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java).allowMainThreadQueries().build()
        try {
            val movementDao = db.movementDao()
            val debtDao = db.debtDao()
            debtDao.insertDebt(DebtEntity("debt", "owner", "PAYABLE", "Vendor", 1000, "PEN", "2026-01-01",
                revision = 3, syncState = "CONFLICT"))
            movementDao.insertTransaction(TransactionEntity("payment", "owner", "EXPENSE", 300, "PEN",
                occurredAt = 1, status = "VOIDED"))
            debtDao.insertEvent(DebtEventEntity("event", "owner", "debt", transactionId = "payment",
                eventType = "PAYMENT", amountMinor = 300, occurredAt = 1))
            movementDao.insertOutbox(MovementOutboxEntity("void", "owner", "void-cmd", "payment",
                """{"contract_version":1,"command_type":"VOID_TRANSACTION","idempotency_key":"void-cmd","transaction_id":"payment","expected_revision":1,"request_hash":"hash"}""",
                commandType = "VOID_TRANSACTION", expectedRevision = 1))
            val api = mockk<MovementApi> {
                coEvery { reviseOrVoidTransaction(any(), "owner") } returns MovementApiResponse.Success(
                    ReviseOrVoidTransactionResponseDto(status = "APPLIED", result = "VOIDED", resultingRevision = 2),
                )
            }
            val coordinator = mockk<SessionCoordinator> {
                every { currentOwner } returns LocalOwner("owner")
                every { remoteSession } returns MutableStateFlow<RemoteSession>(
                    RemoteSession.Valid("owner", Instant.now().plusSeconds(3600)),
                )
            }
            val params = mockk<WorkerParameters>(relaxed = true) {
                every { inputData } returns workDataOf(SyncMovementsWorker.KEY_USER_ID to "owner")
            }
            val scheduler = mockk<DebtSyncScheduler>(relaxed = true)
            val feed = mockk<SharedChangeFeed> { coEvery { pullChanges("owner") } returns true }
            val worker = SyncMovementsWorker(context, params, movementDao, api, mockk(), db.accountDao(), db.cardDao(),
                db, coordinator, scheduler, feed, mockk())

            assertEquals(ListenableWorker.Result.success(), worker.doWork())
            assertEquals("SYNCED", movementDao.getOutboxById("owner", "void")?.state)
            assertEquals("CONFLICT", debtDao.getDebt("owner", "debt")?.syncState)
            verify(exactly = 1) { scheduler.schedule("owner") }
        } finally { db.close() }
    }
}
