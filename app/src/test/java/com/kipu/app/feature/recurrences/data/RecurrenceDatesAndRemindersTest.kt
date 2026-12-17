package com.kipu.app.feature.recurrences.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.*
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.capture.domain.*
import com.kipu.app.feature.debts.data.sync.DebtNotificationPermissionChecker
import com.kipu.app.feature.notifications.data.local.*
import com.kipu.app.feature.recurrences.data.local.*
import com.kipu.app.feature.recurrences.data.sync.*
import com.kipu.app.feature.recurrences.domain.*
import com.kipu.app.feature.recurrences.domain.model.*
import io.mockk.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class RecurrenceDatesAndRemindersTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = Clock.fixed(Instant.parse("2026-11-01T02:00:00Z"), ZoneOffset.UTC)
    private val store = mockk<ExpectedPaymentStore>(relaxed = true) {
        every { observeByRecurrence(any(), any()) } returns flowOf(emptyList())
    }
    private val dao = mockk<RecurrenceDao>()
    private val events = mockk<LocalReminderEventDao>(relaxed = true)
    private val schedules = mockk<ReminderScheduleDao>(relaxed = true)
    private val reminderScheduler = mockk<RecurrenceReminderScheduler>(relaxed = true)
    private val repository = mockk<RecurrenceRepository>(relaxed = true)
    private val session = mockk<SessionCoordinator> { every { currentOwner } returns LocalOwner("owner") }

    @Test fun expectedPaymentKeepsLimasCurrentOccurrenceAfterUtcChangesDay() = runTest {
        val payment = slot<ExpectedPayment>()
        coEvery { store.insertIfAbsent(capture(payment)) } returns true
        val rule = rule().copy(startDate = LocalDate.parse("2026-10-31"), nextDueDate = LocalDate.parse("2026-10-31"))
        GenerateExpectedPayments(store, clock).invoke(rule)
        assertEquals(LocalDate.parse("2026-10-31"), payment.captured.dueDate)
        assertEquals(1200L, payment.captured.expectedAmountMinor)
    }

    @Test fun previewExpectedAndReminderUseSameNextDueDateAtUtcBoundary() = runTest {
        val payment = slot<ExpectedPayment>()
        coEvery { store.insertIfAbsent(capture(payment)) } returns true
        val preview = RecurrenceLifecycleUseCase(mockk(), clock).previewResume(rule().copy(status = RecurrenceStatus.PAUSED))
        GenerateExpectedPayments(store, clock).invoke(rule())
        val manager = mockk<WorkManager>(relaxed = true)
        val request = slot<OneTimeWorkRequest>()
        every { manager.enqueueUniqueWork(any(), any(), capture(request)) } returns mockk(relaxed = true)
        WorkManagerRecurrenceReminderScheduler(context, manager, clock).schedule(RecurrenceReminderRequest("owner", "rule", preview.firstFutureDueDate, 1))
        assertEquals(LocalDate.parse("2026-11-01"), preview.firstFutureDueDate)
        assertEquals(preview.firstFutureDueDate, payment.captured.dueDate)
        assertEquals("2026-11-01", request.captured.workSpec.input.getString(RecurrenceReminderWorker.KEY_DUE_DATE))
    }

    @Test fun reminderDelayUsesLimaNineAndInjectedClock() {
        val manager = mockk<WorkManager>(relaxed = true)
        val request = slot<OneTimeWorkRequest>()
        every { manager.enqueueUniqueWork(any(), any(), capture(request)) } returns mockk(relaxed = true)
        WorkManagerRecurrenceReminderScheduler(context, manager, clock).schedule(RecurrenceReminderRequest("owner", "rule", LocalDate.parse("2026-11-02"), 1))
        assertEquals(43_200_000L, request.captured.workSpec.initialDelay)
    }

    @Test fun pendingReminderRetriesRatherThanEndingChain() = runTest {
        coEvery { dao.get("owner", "rule") } returns entity().copy(syncState = "PENDING")
        assertEquals(ListenableWorker.Result.retry(), worker().doWork())
    }

    @Test fun ownerMismatchStopsWithoutDelivering() = runTest {
        every { session.currentOwner } returns LocalOwner("other")
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        coVerify(exactly = 0) { dao.get(any(), any()); events.upsert(any()); schedules.upsert(any()) }
    }

    @Test fun pendingAndChangedRulesStopRetryingAfterLimit() = runTest {
        coEvery { dao.get("owner", "rule") } returns entity().copy(syncState = "PENDING")
        assertEquals(ListenableWorker.Result.success(), worker(attempts = 6).doWork())
        coVerify(exactly = 1) { repository.reconcileOwnerReminder("owner", "rule") }
        coEvery { dao.get("owner", "rule") } returnsMany listOf(entity(), entity().copy(revision = 2))
        assertEquals(ListenableWorker.Result.retry(), worker(attempts = 5).doWork())
        coEvery { dao.get("owner", "rule") } returnsMany listOf(entity(), entity().copy(revision = 2))
        assertEquals(ListenableWorker.Result.success(), worker(attempts = 6).doWork())
        coVerify(exactly = 2) { repository.reconcileOwnerReminder("owner", "rule") }
        coVerify(exactly = 0) { events.upsert(any()) }
    }

    @Test fun cancelOwnerCancelsOnlyThatOwnersTaggedWork() {
        val manager = mockk<WorkManager>(relaxed = true)
        WorkManagerRecurrenceReminderScheduler(context, manager, clock).cancelOwner("owner")
        verify(exactly = 1) { manager.cancelAllWorkByTag("recurrence-reminder-owner:owner") }
    }

    @Test fun pastDueReminderIsSkippedAndNextOccurrenceScheduled() = runTest {
        coEvery { dao.get("owner", "rule") } returns entity()
        val late = Clock.fixed(Instant.parse("2026-11-03T15:00:00Z"), ZoneOffset.UTC)
        assertEquals(ListenableWorker.Result.success(), worker(workerClock = late).doWork())
        verify { reminderScheduler.scheduleNext(RecurrenceReminderRequest("owner", "rule", LocalDate.parse("2026-12-01"), 1)) }
        coVerify(exactly = 0) { events.upsert(any()); schedules.upsert(any()) }
    }

    @Test fun reminderFormatsReadableSpanishDate() {
        assertEquals("20 dic", formatRecurrenceReminderDate(LocalDate.parse("2026-12-20")))
    }

    @Test fun pendingConflictedAndFailedActiveRulesNeverCreateReminderEvents() = runTest {
        for (state in listOf("CONFLICT", "FAILED")) {
            coEvery { dao.get("owner", "rule") } returns entity().copy(syncState = state)
            assertEquals(ListenableWorker.Result.retry(), worker().doWork())
        }
        coVerify(exactly = 0) { events.upsert(any()) }
        coVerify(exactly = 0) { schedules.upsert(any()) }
    }

    @Test fun serverConfirmedActiveRuleCreatesReminderEvent() = runTest {
        coEvery { dao.get("owner", "rule") } returns entity()
        assertTrue(worker().doWork() is ListenableWorker.Result.Success)
        coVerify(exactly = 1) { events.upsert(any()) }
    }


    /** HU-34 E4: Free blocks capture association, but expected payments and reminders remain. */
    @Test fun freeCaptureGateDoesNotSuppressExpectedPaymentOrReminder() = runTest {
        val freeGate = FakeCaptureAccessGate("owner", CaptureAccessDecision.PremiumRequired)
        assertEquals(CaptureAccessDecision.PremiumRequired, freeGate.evaluate("owner"))
        val expected = slot<ExpectedPayment>()
        coEvery { store.insertIfAbsent(capture(expected)) } returns true
        coEvery { dao.get("owner", "rule") } returns entity()
        GenerateExpectedPayments(store, clock)(rule())
        assertEquals(ExpectedPaymentStatus.EXPECTED, expected.captured.status)
        assertNull(expected.captured.matchedTransactionId)
        assertTrue(worker().doWork() is ListenableWorker.Result.Success)
        coVerify(exactly = 1) { events.upsert(any()) }
        assertEquals(1, freeGate.evaluations)
    }

    @Test fun staleDueDateSchedulesNextReminderFromNextDueDateWithoutNotifying() = runTest {
        val futureNextDue = maxOf(
            LocalDate.parse("2027-01-01"),
            LocalDate.now(ZoneId.of("America/Lima")).plusMonths(2).withDayOfMonth(1),
        )
        coEvery { dao.get("owner", "rule") } returns entity().copy(nextDueDate = futureNextDue.toString())
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        coVerify(exactly = 1) { dao.get("owner", "rule") }
        verify(exactly = 1) {
            reminderScheduler.scheduleNext(
                RecurrenceReminderRequest("owner", "rule", futureNextDue, 1),
            )
        }
        coVerify(exactly = 0) { events.upsert(any()) }
        coVerify(exactly = 0) { schedules.upsert(any()) }
    }

    private fun worker(attempts: Int = 0, workerClock: Clock = clock) = RecurrenceReminderWorker(
        context, mockk<WorkerParameters> {
            every { inputData } returns workDataOf(
                RecurrenceReminderWorker.KEY_USER_ID to "owner", RecurrenceReminderWorker.KEY_RECURRENCE_ID to "rule",
                RecurrenceReminderWorker.KEY_DUE_DATE to "2026-11-01", RecurrenceReminderWorker.KEY_LEAD_DAYS to 1,
            )
            every { runAttemptCount } returns attempts
        }, dao, session, object : DebtNotificationPermissionChecker { override fun canPostDebtReminder() = false },
        schedules, events, ReminderReconciliationCoordinator(), store, reminderScheduler, workerClock, dagger.Lazy { repository },
    )
    private fun entity() = RecurrenceEntity(
        "rule", "owner", "{}", "FIXED", "MONTHLY", 1, null, "2026-10-01", null, "2026-11-01", 1,
        "ACTIVE", true, 1, syncState = "SYNCED", createdAt = 1, updatedAt = 1,
    )
    private fun rule() = RecurrenceRule(
        "rule", "owner", buildJsonObject { put("amount_minor", 1200L); put("currency_code", "PEN") },
        "FIXED", "MONTHLY", 1, null, LocalDate.parse("2026-10-01"), null, LocalDate.parse("2026-11-01"), 1,
        RecurrenceStatus.ACTIVE, 1, RecurrenceSyncState.SYNCED, Instant.EPOCH, Instant.EPOCH,
    )
}
