package com.kipu.app.core.session

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.accounts.data.local.InstrumentSyncOutboxEntity
import com.kipu.app.feature.debts.data.local.DebtOutboxEntity
import com.kipu.app.feature.movements.data.local.MovementOutboxEntity
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class PendingChangesRepositoryImplTest {
    private lateinit var db: KipuDatabase
    private val owner = UUID.randomUUID()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private fun repository() = PendingChangesRepositoryImpl(
        db.planPreferencesDao(), db.profilePreferencesDao(), db.instrumentSyncDao(),
        setOf(ModuleOutboxPendingChanges(db)),
    )

    @Test fun notificationAndReceiptQueuesStaySendableAfterSignOutMarking() = runBlocking {
        val id = owner.toString()
        db.notificationSyncOutboxDao().upsert(
            com.kipu.app.feature.notifications.data.local.NotificationSyncOutboxEntity(
                "notice-op", id, "notice", true, null, createdAt = java.time.Instant.EPOCH,
            ),
        )
        db.movementDao().insertTransaction(com.kipu.app.feature.movements.data.local.TransactionEntity(
            "receipt-tx", id, "INCOME", 100L, "PEN", occurredAt = 1L, syncStatus = "SYNCED",
        ))
        val items = db.movementLineItemDao()
        items.enqueue(com.kipu.app.feature.movements.data.local.MovementLineItemCommand(id, "receipt-tx", "receipt-op"))

        assertEquals(2, repository().count(owner))
        repository().markWaitingForAuth(owner)
        assertEquals("notice-op", db.notificationSyncOutboxDao().getPending(id).single().operationId)
        assertEquals("receipt-op", items.ready(id).single().requestId)
        db.notificationSyncOutboxDao().delete("notice-op")
        items.acknowledge(id, "receipt-tx", "receipt-op")
        assertEquals(0, repository().count(owner))
    }

    @Test fun unsyncedModuleOutboxesAreCountedAndMarkedWaitingForAuth() = runBlocking {
        val id = owner.toString()
        db.movementDao().insertOutbox(MovementOutboxEntity("m1", id, "key", "tx", "{}", state = "PENDING"))
        db.movementDao().insertOutbox(MovementOutboxEntity("m2", id, "key2", "tx2", "{}", state = "SYNCED"))
        db.debtOutboxDao().insert(DebtOutboxEntity(id, "op-debt", "debt", "EDIT_DEBT_DETAILS", "hash", "{}",
            state = "RETRY", createdAt = 1, updatedAt = 1))
        db.instrumentSyncDao().insert(InstrumentSyncOutboxEntity("op-instrument", id, "CREATE_ACCOUNT", "ACCOUNT", "acc",
            payloadJson = "{}", payloadHash = "h", state = "PENDING", createdAt = 1, updatedAt = 1))

        val repository = repository()
        assertEquals(3, repository.count(owner))

        repository.markWaitingForAuth(owner)

        assertEquals("WAITING_FOR_AUTH", db.movementDao().getOutboxById(id, "m1")?.state)
        assertEquals("SYNCED", db.movementDao().getOutboxById(id, "m2")?.state)
        assertEquals("WAITING_FOR_AUTH", db.debtOutboxDao().get(id, "op-debt")?.state)
        assertEquals("WAITING_FOR_AUTH", db.instrumentSyncDao().getByOperationId(id, "op-instrument")?.state)
        assertEquals(3, repository.count(owner))
    }
}
