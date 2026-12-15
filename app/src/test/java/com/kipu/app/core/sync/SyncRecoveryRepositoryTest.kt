package com.kipu.app.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.data.local.DebtOutboxEntity
import com.kipu.app.feature.goals.data.local.GoalEntity
import com.kipu.app.feature.goals.data.local.GoalOutboxEntity
import com.kipu.app.feature.goals.data.sync.GoalsSyncScheduler
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class SyncRecoveryRepositoryTest {
    @Test fun laterTerminalCommandWinsOverOlderRetry() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            for ((position, state) in listOf("RETRY", "CONFLICT").withIndex()) {
                db.debtOutboxDao().insert(DebtOutboxEntity(
                    "owner", state, "debt", "EDIT_DEBT_DETAILS", "hash", "{}",
                    state = state, createdAt = position.toLong(), updatedAt = position.toLong(),
                ))
            }
            val repo = SyncRecoveryRepository(db, mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk())
            val issue = repo.observe("owner").first().single()
            assertEquals(SyncModule.DEBT, issue.module)
            assertEquals("debt", issue.entityId)
            assertEquals("CONFLICT", issue.commandId)
            assertFalse(issue.retryable)
        } finally { db.close() }
    }

    @Test fun goalRetryWorksFromEveryStateTheNoticeOffersRetry() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val remote = RemoteSession.Valid("owner", java.time.Instant.now().plusSeconds(3600))
            val session = io.mockk.mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", remote))
            }
            val scheduler = io.mockk.mockk<GoalsSyncScheduler>(relaxed = true)
            db.goalDao().upsertGoal(GoalEntity("goal", "owner", "Meta", 100, "PEN", status = "ACTIVE", revision = 1,
                syncState = "PENDING", createdAt = 1, updatedAt = 1))
            val repo = SyncRecoveryRepository(db, session, mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), scheduler)
            for ((index, state) in listOf("WAITING_FOR_AUTH", "ERROR", "RETRY", "RETRYABLE").withIndex()) {
                val id = "op-$index"
                db.goalOutboxDao().insert(GoalOutboxEntity("owner", id, "goal", "CONTRIBUTE", "hash-$index",
                    payload = "{}", state = state, createdAt = index.toLong(), updatedAt = index.toLong()))
                val issue = repo.observe("owner").first().single { it.commandId == id }
                assertTrue(state, issue.retryable)
                assertTrue(state, repo.recover("owner", issue, discard = false))
                assertEquals(state, "PENDING", db.goalOutboxDao().get("owner", id)?.state)
            }
            verify(atLeast = 1) { scheduler.schedule("owner") }
        } finally { db.close() }
    }
}
