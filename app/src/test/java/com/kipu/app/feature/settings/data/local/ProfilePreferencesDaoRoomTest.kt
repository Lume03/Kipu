package com.kipu.app.feature.settings.data.local

import com.kipu.app.testing.CreditDatabaseFixture
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProfilePreferencesDaoRoomTest {
    private lateinit var f: CreditDatabaseFixture
    private val owner = UUID.fromString("61000000-0000-4000-8000-000000000001")
    private val now = Instant.parse("2026-12-15T12:00:00Z")

    @Before fun setUp() { f = CreditDatabaseFixture() }
    @After fun tearDown() = f.close()

    private fun row(status: String, createdAt: Instant) = ProfilePreferenceOutboxEntity(
        operationId = UUID.randomUUID(), userId = owner, expectedRevision = 1L,
        payload = """{"theme_mode":"DARK"}""", status = status, createdAt = createdAt, updatedAt = createdAt,
    )

    @Test fun `a permanently failed command does not block later valid edits`() = runBlocking {
        val dao = f.db.profilePreferencesDao()
        dao.insertOutbox(row("FAILED_PERMANENT", now))
        val later = row("PENDING", now.plusSeconds(1))
        dao.insertOutbox(later)

        assertEquals(later.operationId, dao.claim(owner, now.plusSeconds(5))?.operationId)
    }

    @Test fun `an earlier pending command still blocks later ones`() = runBlocking {
        val dao = f.db.profilePreferencesDao()
        val first = row("PENDING", now)
        dao.insertOutbox(first)
        dao.insertOutbox(row("PENDING", now.plusSeconds(1)))

        assertEquals(first.operationId, dao.claim(owner, now.plusSeconds(5))?.operationId)
        assertNull(dao.claim(owner, now.plusSeconds(5)))
    }
}
