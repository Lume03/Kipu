package com.kipu.app.feature.capture.data

import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.capture.domain.CaptureCandidateStatus
import com.kipu.app.feature.capture.domain.CaptureDirection
import com.kipu.app.feature.capture.domain.CaptureRegistrationReceipts
import com.kipu.app.feature.capture.domain.captureCandidate
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.Transaction
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import com.kipu.app.feature.settings.data.local.UserProfileCacheEntity
import io.mockk.coEvery
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureSavedNotifierTest {
    private val owner = UUID.fromString("6f1c2d3e-0000-4000-8000-000000000002")
    private val notices = mutableListOf<String>()
    private val candidate = captureCandidate(owner.toString(), id = "c1").copy(
        status = CaptureCandidateStatus.AUTO_REGISTERED,
        direction = CaptureDirection.EXPENSE,
        amountMinor = 12_345L,
        merchantSourceText = "PLAZA VEA",
        resolutionKey = "key-1",
    )
    private val transaction = Transaction("tx-1", owner.toString(), MovementType.EXPENSE, 12_345L, "PEN", sourceAccountId = "6f1c2d3e-0000-4000-8000-0000000000a1", categoryId = "6f1c2d3e-0000-4000-8000-0000000000c1", occurredAt = 1_797_000_000_000L)

    private fun notifier(profile: UserProfileCacheEntity?): CaptureSavedNotifier {
        val profiles = mockk<ProfilePreferencesDao> { coEvery { findProfile(owner) } returns profile }
        val receipts = CaptureRegistrationReceipts { _, key -> transaction.takeIf { key == "key-1" } }
        return CaptureSavedNotifier(receipts, mockk<AccountDao>(), profiles) { _, _, body -> notices += body }
    }

    @Test fun `saved notice hides the amount when hide balances is on`() = runTest {
        notifier(UserProfileCacheEntity(owner, "Ana", hideBalances = true)).onResolved(candidate, "tx-1")
        val body = notices.single()
        assertEquals(false, body.contains("123"))
        assertEquals(true, body.contains("PLAZA VEA"))
    }

    @Test fun `saved notice masks the amount when the profile is not cached yet`() = runTest {
        notifier(null).onResolved(candidate, "tx-1")
        assertEquals(false, notices.single().contains("123"))
    }

    @Test fun `saved notice shows the amount when hide balances is off`() = runTest {
        notifier(UserProfileCacheEntity(owner, "Ana", hideBalances = false)).onResolved(candidate, "tx-1")
        assertEquals("−S/ 123.45 · PLAZA VEA · BCP", notices.single())
    }
}
