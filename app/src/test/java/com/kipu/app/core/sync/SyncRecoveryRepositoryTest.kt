package com.kipu.app.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.debts.data.local.DebtOutboxEntity
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
