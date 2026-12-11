package com.kipu.app.feature.movements.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.remote.FinancialApiResponse
import com.kipu.app.feature.accounts.data.remote.FinancialInstrumentsApi
import com.kipu.app.feature.accounts.data.remote.PullChangesRequestDto
import com.kipu.app.feature.accounts.data.remote.PullChangesResponseDto
import com.kipu.app.feature.accounts.data.remote.SyncChangeItemDto
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import com.kipu.app.feature.debts.data.local.DebtOutboxEntity
import com.kipu.app.feature.movements.data.local.LocalCommandReceiptEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class MovementHydrationRefundTest {
    private val owner = "5d88af4d-6bf2-4b75-8a43-ac7db0182fca"
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: KipuDatabase
    private val session = mockk<SessionCoordinator> { every { currentOwner } returns LocalOwner(owner) }
    private val api = mockk<FinancialInstrumentsApi>()

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun close() {
        db.close()
    }

    @Test
    fun `pending debt principal correction defers opening hydration and ledger until resolved`() = runTest {
        val hydration = MovementHydration(db.movementDao(), api, db.accountDao(), db.cardDao(), db, session)
        val date = "2026-11-01T00:00:00Z"
        val account = SyncChangeItemDto(1, "ACCOUNT", "cash", 1, "UPSERT", Json.parseToJsonElement(
            """{"id":"cash","alias":"Cash","type":"CASH","currency":"PEN","initial_balance_minor_units":0,"opened_at":"$date"}""",
        ))
        fun opening(sequence: Long, amount: Long) = SyncChangeItemDto(sequence, "TRANSACTION", "opening", sequence - 1,
            "UPSERT", Json.parseToJsonElement(
                """{"id":"opening","type":"INCOME","operation_kind":"DEBT_DISBURSEMENT","amount_minor":$amount,"currency_code":"PEN","destination_account_id":"cash","occurred_at":"$date","status":"ACTIVE","ledger_entries":[{"id":"ledger","account_id":"cash","role":"DESTINATION","signed_amount_minor":$amount,"currency_code":"PEN"}]}""",
            ))
        assertTrue(hydration.applyPage(owner, PullChangesResponseDto(listOf(account, opening(2, 1000)), 2)))
        db.movementDao().insertOrUpdateReceipt(LocalCommandReceiptEntity(owner, "correct", "hash",
            transactionId = "opening", status = "PENDING", commandType = "CORRECT_DEBT_PRINCIPAL"))
        db.debtOutboxDao().insert(DebtOutboxEntity(owner, "correct", "debt", "CORRECT_DEBT_PRINCIPAL",
            "hash", "{}", createdAt = 1, updatedAt = 1))

        val page = PullChangesResponseDto(listOf(opening(3, 700)), 3)
        assertFalse(hydration.applyPage(owner, page))
        assertEquals(1000L, db.movementDao().getTransactionById(owner, "opening")?.amountMinor)
        assertEquals(1000L, db.movementDao().getLedgerEntriesForTransaction(owner, "opening").sumOf { it.signedAmountMinor })
        assertEquals(2L, db.movementDao().getSyncCheckpoint(owner)?.sequence)

        db.debtOutboxDao().updateResult(owner, "correct", "DISCARDED", 0, null, null, 2)
        assertTrue(hydration.applyPage(owner, page))
        assertEquals(700L, db.movementDao().getTransactionById(owner, "opening")?.amountMinor)
        assertEquals(700L, db.movementDao().getLedgerEntriesForTransaction(owner, "opening").sumOf { it.signedAmountMinor })
        assertEquals(3L, db.movementDao().getSyncCheckpoint(owner)?.sequence)
    }

    @Test
    fun `historical refund without refund_purchase_id hydrates successfully with no link`() = runTest {
        val changes = listOf(
            SyncChangeItemDto(
                sequence = 1L,
                entityType = "ACCOUNT",
                entityId = "cash",
                revision = 1L,
                operation = "UPSERT",
                payload = Json.parseToJsonElement(
                    """{"id":"cash","alias":"Caja","type":"CASH","currency":"PEN","initial_balance_minor_units":0,"opened_at":"2026-11-01T00:00:00Z"}""",
                ),
            ),
            SyncChangeItemDto(
                sequence = 2L,
                entityType = "TRANSACTION",
                entityId = "refund-1",
                revision = 1L,
                operation = "UPSERT",
                payload = Json.parseToJsonElement(
                    """{"id":"refund-1","type":"INCOME","operation_kind":"REFUND","amount_minor":1500,"currency_code":"PEN","destination_account_id":"cash","occurred_at":"2026-11-01T00:00:00Z","status":"ACTIVE","statement_historical":true,"ledger_entries":[]}""",
                ),
            ),
        )
        coEvery { api.pullChanges(any(), any()) } answers {
            val cursor = firstArg<PullChangesRequestDto>().afterSequence
            FinancialApiResponse.Success(
                PullChangesResponseDto(
                    changes = changes.filter { it.sequence > cursor },
                    nextSequence = maxOf(cursor, changes.last().sequence),
                ),
            )
        }

        val hydration = MovementHydration(db.movementDao(), api, db.accountDao(), db.cardDao(), db, session)
        assertTrue(hydration.hydrateFully(owner))

        val stored = db.movementDao().getTransactionById(owner, "refund-1")
        assertNotNull(stored)
        assertEquals("REFUND", stored!!.operationKind)
        assertTrue(stored.statementHistorical)
        assertNull(db.transactionLinkDao().getByRefundId(owner, "refund-1"))
    }
}
