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
    fun registrationEchoDoesNotOverwritePersonalTeaWaitingForAuth() = runTest {
        val hydration = MovementHydration(db.movementDao(), api, db.accountDao(), db.cardDao(), db, session)
        val revisionOne = feedChange(1, "CARD", "visa", cardPayload)
        assertTrue(hydration.applyPage(owner, PullChangesResponseDto(listOf(revisionOne), 1)))
        db.cardDao().updatePersonalTea(owner, "visa", 4550, 2L)
        db.instrumentSyncDao().insert(com.kipu.app.feature.accounts.data.local.InstrumentSyncOutboxEntity(
            operationId = "tea", userId = owner, commandType = "UPDATE_CARD_PERSONAL_TEA",
            aggregateType = "CARD", aggregateId = "visa", payloadJson = "{}", payloadHash = "hash",
            state = "WAITING_FOR_AUTH", createdAt = 2L, updatedAt = 2L,
        ))

        assertTrue(hydration.applyPage(owner, PullChangesResponseDto(listOf(revisionOne.copy(sequence = 2)), 2)))
        assertEquals(4550, db.cardDao().getById(owner, "visa")?.personalTeaBps)
        assertEquals(2L, db.movementDao().getSyncCheckpoint(owner)?.sequence)
    }

    @Test
    fun cardPaymentFeedReplacesOptimisticFifoAllocationAndAdvancesCheckpoint() = runTest {
        val hydration = MovementHydration(db.movementDao(), api, db.accountDao(), db.cardDao(), db, session)
        val source = feedChange(1, "ACCOUNT", "cash",
            """{"id":"cash","alias":"Cash","type":"CASH","currency":"PEN","initial_balance_minor_units":0,"opened_at":"$feedDate"}""")
        val card = feedChange(2, "CARD", "visa", cardPayload)
        val purchase = feedChange(3, "TRANSACTION", "purchase",
            """{"id":"purchase","type":"EXPENSE","operation_kind":"CARD_PURCHASE","card_id":"visa","installment_count":2,"category_id":"category","amount_minor":20000,"currency_code":"PEN","occurred_at":"$feedDate","status":"ACTIVE","ledger_entries":[{"id":"purchase-ledger","account_id":"liability","role":"LIABILITY","signed_amount_minor":-20000,"currency_code":"PEN"}],"installments":[{"id":"first","installment_number":1,"due_date":"2026-12-01","principal_minor":10000},{"id":"second","installment_number":2,"due_date":"2027-01-01","principal_minor":10000}]}""")
        fun payment(sequence: Long, allocations: String) = feedChange(sequence, "TRANSACTION", "payment",
            """{"id":"payment","type":"TRANSFER","operation_kind":"CARD_PAYMENT","card_id":"visa","source_account_id":"cash","amount_minor":10000,"currency_code":"PEN","occurred_at":"$feedDate","status":"ACTIVE","ledger_entries":[{"id":"payment-source","account_id":"cash","role":"SOURCE","signed_amount_minor":-10000,"currency_code":"PEN"},{"id":"payment-liability","account_id":"liability","role":"LIABILITY","signed_amount_minor":10000,"currency_code":"PEN"}],"allocations":$allocations}""")
        val initial = payment(4, """[{"installment_id":"first","amount_minor":10000}]""")
        assertTrue(hydration.applyPage(owner, PullChangesResponseDto(listOf(source, card, purchase, initial), 4)))
        val corrected = payment(5, """[{"installment_id":"first","amount_minor":5000},{"installment_id":"second","amount_minor":5000}]""")
        val next = source.copy(sequence = 6)
        assertTrue(hydration.applyPage(owner, PullChangesResponseDto(listOf(corrected, next), 6)))

        assertEquals(6L, db.movementDao().getSyncCheckpoint(owner)?.sequence)
        assertEquals(mapOf("first" to 5000L, "second" to 5000L),
            db.creditDao().getAllocationsForPayment(owner, "payment").associate { it.installmentId to it.allocatedMinor })
        assertEquals("PARTIAL", db.creditDao().getInstallmentById(owner, "first")?.status)
        assertEquals("PARTIAL", db.creditDao().getInstallmentById(owner, "second")?.status)
    }

    private val feedDate = "2026-11-01T00:00:00Z"
    private val cardPayload
        get() = """{"id":"visa","alias":"Visa","type":"CREDIT","currency":"PEN","account_id":"liability","network":"VISA","issuer":"BCP","last_four_digits":"1234","credit_limit_minor_units":50000,"billing_day":15,"due_day":5,"created_at":"$feedDate"}"""

    private fun feedChange(sequence: Long, type: String, id: String, payload: String) =
        SyncChangeItemDto(sequence, type, id, 1L, "UPSERT", Json.parseToJsonElement(payload))

    @Test
    fun `terminal debt correction does not block unrelated changes and replays opening after discard`() = runTest {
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
        db.debtDao().insertDebt(com.kipu.app.feature.debts.data.local.DebtEntity(
            "debt", owner, "PAYABLE", "Vendor", 1500, "PEN", "2026-11-01", revision = 2, syncState = "CONFLICT",
        ))
        db.movementDao().insertOrUpdateReceipt(LocalCommandReceiptEntity(owner, "correct", "hash",
            transactionId = "opening", status = "CONFLICT", commandType = "CORRECT_DEBT_PRINCIPAL",
            expectedRevision = 1,
            responsePayload = """{"previous_principal_minor":1000,"previous_counterparty_name":"Vendor","previous_due_date":null,"previous_notes":null}""",
        ))
        db.debtOutboxDao().insert(DebtOutboxEntity(owner, "correct", "debt", "CORRECT_DEBT_PRINCIPAL",
            "hash", "{}", state = "CONFLICT", createdAt = 1, updatedAt = 1))

        val other = account.copy(sequence = 4, entityId = "cash-2", payload = Json.parseToJsonElement(
            account.payload.toString().replace("cash", "cash-2"),
        ))
        val page = PullChangesResponseDto(listOf(opening(3, 700), other), 4)
        assertTrue(hydration.applyPage(owner, page))
        assertNotNull(db.accountDao().getById(owner, "cash-2"))
        assertEquals(1000L, db.movementDao().getTransactionById(owner, "opening")?.amountMinor)
        assertEquals(1000L, db.movementDao().getLedgerEntriesForTransaction(owner, "opening").sumOf { it.signedAmountMinor })
        assertEquals(4L, db.movementDao().getSyncCheckpoint(owner)?.sequence)
        val local = com.kipu.app.feature.debts.data.local.DebtLocalDataSource(db, db.debtDao(),
            db.debtOutboxDao(), db.movementDao(), db.accountDao(), db.financialMovementDao(), db.categoryDao())
        assertTrue(local.recoverCommand(owner, "correct", discard = true))
        assertEquals(2L, db.movementDao().getSyncCheckpoint(owner)?.sequence)
        assertFalse(hydration.applyPage(owner, PullChangesResponseDto(listOf(other), 4)))
        assertTrue(hydration.applyPage(owner, page))
        assertEquals(700L, db.movementDao().getTransactionById(owner, "opening")?.amountMinor)
        assertEquals(700L, db.movementDao().getLedgerEntriesForTransaction(owner, "opening").sumOf { it.signedAmountMinor })
        assertEquals(4L, db.movementDao().getSyncCheckpoint(owner)?.sequence)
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
