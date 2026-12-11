package com.kipu.app.feature.budgets.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class BudgetDaoTest {
    private val userId = "owner-1"
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: KipuDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun close() {
        db.close()
    }

    @Test
    fun `observeFailedCommands returns FAILED_PERMANENT CONFLICT and WAITING_FOR_AUTH rows only`() = runTest {
        val dao = db.budgetDao()
        val states = listOf("PENDING", "FAILED_PERMANENT", "COMPLETED", "CONFLICT", "WAITING_FOR_AUTH")
        states.forEachIndexed { index, state ->
            dao.insertOutboxIfAbsent(
                BudgetSyncOutboxEntity(
                    operationId = "op-$state",
                    userId = userId,
                    commandType = "UPSERT_BUDGET",
                    aggregateId = "budget-$index",
                    expectedRevision = 1L,
                    payloadJson = "{}",
                    state = state,
                    sequence = (index + 1).toLong(),
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            )
        }
        dao.insertOutboxIfAbsent(
            BudgetSyncOutboxEntity(
                operationId = "op-other-user",
                userId = "owner-2",
                commandType = "UPSERT_BUDGET",
                aggregateId = "budget-other",
                expectedRevision = 1L,
                payloadJson = "{}",
                state = "CONFLICT",
                sequence = 99L,
                createdAt = 100L,
                updatedAt = 100L,
            ),
        )

        val observed = dao.observeFailedCommands(userId).first()
        assertEquals(
            listOf("op-FAILED_PERMANENT", "op-CONFLICT", "op-WAITING_FOR_AUTH"),
            observed.map { it.operationId },
        )
    }
}
