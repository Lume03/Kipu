package com.kipu.app.feature.movements.data

import android.app.Application
import androidx.room.Room
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.SessionCoordinatorImpl
import com.kipu.app.feature.assistant.data.AssistantConversation
import com.kipu.app.feature.assistant.data.AssistantMessageEntity
import com.kipu.app.feature.assistant.presentation.AssistantProposalState
import com.kipu.app.feature.assistant.presentation.proposalState
import com.kipu.app.feature.movements.data.local.LocalCommandReceiptEntity
import com.kipu.app.feature.movements.data.local.MovementOutboxEntity
import com.kipu.app.feature.movements.data.local.TransactionEntity
import com.kipu.app.feature.movements.data.remote.MovementApi
import com.kipu.app.feature.movements.data.remote.MovementApiResponse
import com.kipu.app.feature.movements.data.remote.RemoteMovementLineItem
import com.kipu.app.feature.movements.data.remote.ReplaceMovementLineItemsResponse
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import com.kipu.app.feature.movements.domain.model.MovementFinancialState
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import com.kipu.app.feature.movements.domain.model.MovementRevisionHead
import com.kipu.app.feature.movements.domain.model.MovementRevisionPayload
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.presentation.MovementLineItemInput
import io.mockk.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class MovementLineItemStoreTest {
    private val owner = "owner"
    private val transaction = TransactionEntity("expense", owner, "EXPENSE", 1200, "PEN", occurredAt = 1)
    private val lines = listOf(MovementLineItem("Café", 0.125, 1300), MovementLineItem("Descuento", 1.0, -100))
    private val revision = MovementRevisionCommand.Revise(
        idempotencyKey = UUID.randomUUID().toString(),
        transactionId = transaction.id,
        expectedRevision = 1,
        payload = MovementRevisionPayload(MovementType.EXPENSE, null, 1200, "PEN", "account", occurredAt = 1),
    )
    private val success = MovementMutationResult.Success(
        MovementRevisionHead(transaction.id, owner, revision.payload, MovementFinancialState.REVISED, 2),
        isDuplicate = false,
    )

    @Test fun editsRemainAvailableUntilSavedAndAReopenedProposalCannotRegisterAgain() = runBlocking {
        val db = database()
        try {
            val scheduler = mockk<MovementSyncScheduler>(relaxed = true)
            val store = MovementLineItemStore(db, session(), mockk(), scheduler)
            val history = db.assistantHistoryDao()
            history.insert(AssistantConversation("chat", owner, "Boleta", 1, 1, "movimientos"))
            history.insert(AssistantMessageEntity("proposal", "chat", "asistente", "", "[]", "[]", 1, "ready"))

            assertEquals(null, store.register<String?>(owner, "proposal", null, save = { null }) { emptyList() })
            assertEquals(AssistantProposalState.Idle, history.open(owner, "chat").first().single().proposalState(false))

            val invalid = lines + MovementLineItem("", 1.0, 1)
            val failed = runCatching {
                store.register(owner, "proposal", false, save = {
                    db.movementDao().insertTransaction(transaction)
                    true
                }) { listOf(transaction.id to invalid) }
            }
            assertTrue(failed.isFailure)
            assertNull(db.movementDao().getTransactionById(owner, transaction.id))
            assertTrue(history.isActionReady(owner, "proposal"))

            assertTrue(store.register(owner, "proposal", false, save = {
                db.movementDao().insertTransaction(transaction)
                true
            }) { listOf(transaction.id to lines) })
            assertEquals(AssistantProposalState.Registered(transaction.id),
                history.open(owner, "chat").first().single().proposalState(false))

            assertFalse(store.register(owner, "proposal", false, save = {
                fail("A settled proposal must not reach the register use case")
                true
            }) { emptyList() })
            assertEquals(lines, store.observe(owner, transaction.id).first())
            verify(exactly = 1) { scheduler.scheduleSync(owner) }
        } finally {
            db.close()
        }
    }

    @Test fun waitsForParentAndReconcilesWithTheRemoteSnapshot() = runBlocking {
        val db = database()
        try {
            val api = mockk<MovementApi>()
            val store = MovementLineItemStore(db, session(), api, mockk(relaxed = true))
            store.register(owner, null, false, save = {
                db.movementDao().insertTransaction(transaction.copy(syncStatus = "PENDING"))
                true
            }) { listOf(transaction.id to lines) }
            val command = requireNotNull(db.movementLineItemDao().command(owner, transaction.id))
            assertFalse(store.push(owner))
            store.refresh(owner, transaction.id)
            coVerify(exactly = 0) { api.replaceLineItems(any(), any(), any(), any()); api.fetchLineItems(any(), any()) }

            db.movementDao().updateTransactionSyncStatus(owner, transaction.id, "SYNCED")
            val payload = lines.mapIndexed { i, it -> RemoteMovementLineItem(i, it.description, it.quantity, it.amountMinor, "PEN") }
            coEvery { api.replaceLineItems(owner, transaction.id, command.requestId, payload) } returns
                MovementApiResponse.Success(ReplaceMovementLineItemsResponse("DUPLICATE"))
            assertTrue(store.push(owner))
            assertNull(db.movementLineItemDao().command(owner, transaction.id))
            coVerify(exactly = 1) { api.replaceLineItems(owner, transaction.id, command.requestId, payload) }

            val updated = payload.first().copy(amountMinor = 1200)
            coEvery { api.fetchLineItems(owner, transaction.id) } returns MovementApiResponse.Success(listOf(updated))
            store.refresh(owner, transaction.id)
            assertEquals(listOf(updated.item), store.observe(owner, transaction.id).first())
            assertTrue(store.observe("other", transaction.id).first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test fun editorRoundTripsDiscountsAndRejectsInvalidAmounts() {
        lines.forEach { assertEquals(it, MovementLineItemInput.from(it).toItem()) }
        assertEquals(125, MovementLineItemInput("Pan", "0,125", "1,25").toItem()?.amountMinor?.toInt())
        assertEquals(5_000L, MovementLineItemInput("Pan", "1", "50.").toItem()?.amountMinor)
        assertNull(MovementLineItemInput("Pan", "1", "50.000").toItem())
        assertNull(MovementLineItemInput("Pan", "1", "1,000").toItem())
        assertEquals(-550L, MovementLineItemInput("Pan", "1", "-5.50").toItem()?.amountMinor)
        assertNull(MovementLineItemInput("Pan", "1", "1,259").toItem())
        assertNull(MovementLineItemInput("Pan", "0", "1,25").toItem())
    }

    @Test fun clearingProductsWaitsForTheSpecificRevisionAndPushesAnEmptySnapshot() = runBlocking {
        val db = database()
        try {
            val api = mockk<MovementApi>()
            val store = MovementLineItemStore(db, session(), api, mockk(relaxed = true))
            store.register(owner, null, false, save = {
                db.movementDao().insertTransaction(transaction.copy(syncStatus = "SYNCED"))
                true
            }) { listOf(transaction.id to lines) }
            val outbox = MovementOutboxEntity(
                id = "revision-outbox", userId = owner, idempotencyKey = revision.idempotencyKey,
                aggregateId = transaction.id, commandType = "REVISE_TRANSACTION", payload = "{}",
                attemptCount = 0, nextAttemptAt = null, leaseUntil = null, lastErrorCode = null,
            )

            assertEquals(success, store.revise(owner, revision, lines, emptyList()) {
                // A successful local revision commits its receipt alongside the outbox row.
                db.movementDao().insertOrUpdateReceipt(LocalCommandReceiptEntity(
                    userId = owner,
                    idempotencyKey = revision.idempotencyKey,
                    requestHash = "revision-hash",
                    transactionId = transaction.id,
                    status = "APPLIED",
                    commandType = "REVISE_TRANSACTION",
                ))
                db.movementDao().insertOutbox(outbox)
                success
            })
            assertEquals(emptyList<MovementLineItem>(), store.cachedSnapshot(owner, transaction.id))
            assertFalse(store.push(owner))
            db.movementDao().updateOutboxResult(owner, outbox.id, "CONFLICT", null, null)
            assertTrue(store.push(owner))
            coVerify(exactly = 0) { api.replaceLineItems(any(), any(), any(), any()) }

            db.movementDao().updateOutboxResult(owner, outbox.id, "SYNCED", null, null)
            coEvery { api.replaceLineItems(owner, transaction.id, revision.idempotencyKey, emptyList()) } returns
                MovementApiResponse.Success(ReplaceMovementLineItemsResponse("APPLIED"))
            assertTrue(store.push(owner))
            coVerify(exactly = 1) { api.replaceLineItems(owner, transaction.id, revision.idempotencyKey, emptyList()) }
            assertNull(db.movementLineItemDao().command(owner, transaction.id))
        } finally {
            db.close()
        }
    }

    @Test fun staleOrRejectedRevisionKeepsThePreviousReceiptAndItsCommand() = runBlocking {
        val db = database()
        try {
            val store = MovementLineItemStore(db, session(), mockk(), mockk(relaxed = true))
            store.register(owner, null, false, save = {
                db.movementDao().insertTransaction(transaction)
                true
            }) { listOf(transaction.id to lines) }
            val originalCommand = db.movementLineItemDao().command(owner, transaction.id)

            val stale = store.revise(owner, revision, emptyList(), emptyList()) {
                error("A stale receipt must not commit a revision")
            }
            assertEquals(MovementMutationResult.Rejected("LINE_ITEMS_CHANGED"), stale)
            val rejected = MovementMutationResult.Rejected("INVALID_REFERENCE")
            assertEquals(rejected, store.revise(owner, revision, lines, emptyList()) { rejected })
            assertEquals(lines, store.cachedSnapshot(owner, transaction.id))
            assertEquals(originalCommand, db.movementLineItemDao().command(owner, transaction.id))
        } finally {
            db.close()
        }
    }

    private fun database() = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), KipuDatabase::class.java).build()
    private suspend fun session() = SessionCoordinatorImpl().apply {
        setActiveOwner(owner)
        resolveLocalProtection(owner, isLocked = false)
    }
}
