package com.kipu.app.feature.recurrences.data.sync

import com.kipu.app.feature.notifications.data.KIPU_NOTIFICATION_COLOR
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.data.sync.DebtNotificationPermissionChecker
import com.kipu.app.feature.notifications.data.local.LocalReminderEventDao
import com.kipu.app.feature.notifications.data.local.LocalReminderEventEntity
import com.kipu.app.feature.notifications.data.local.ReminderScheduleDao
import com.kipu.app.feature.notifications.data.local.ReminderScheduleEntity
import com.kipu.app.feature.notifications.data.local.ReminderReconciliationCoordinator
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import kotlinx.coroutines.flow.first
import com.kipu.app.feature.recurrences.data.local.RecurrenceDao
import com.kipu.app.feature.recurrences.domain.schedule.RecurrenceScheduleCalculator
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import com.kipu.app.feature.recurrences.data.local.RecurrenceEntity
import com.kipu.app.ui.component.formatShortSpanishDate

internal fun formatRecurrenceReminderDate(date: LocalDate): String = formatShortSpanishDate(date, includeYear = false)

@HiltWorker
class RecurrenceReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val recurrenceDao: RecurrenceDao,
    private val sessionCoordinator: SessionCoordinator,
    private val permissionChecker: DebtNotificationPermissionChecker,
    private val reminderScheduleDao: ReminderScheduleDao,
    private val localReminderEventDao: LocalReminderEventDao,
    private val coordinator: ReminderReconciliationCoordinator,
    private val expectedPayments: ExpectedPaymentStore,
    private val scheduler: RecurrenceReminderScheduler,
    private val clock: Clock = Clock.systemUTC(),
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result = coordinator.exclusive { runReminder() }

    private suspend fun runReminder(): Result {
        val userId = inputData.getString(KEY_USER_ID)?.takeIf(String::isNotBlank) ?: return Result.failure()
        val recurrenceId = inputData.getString(KEY_RECURRENCE_ID)?.takeIf(String::isNotBlank) ?: return Result.failure()
        val dueDate = inputData.getString(KEY_DUE_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return Result.failure()
        // Keep leadDays=0 suppressed until the notifications contract defines delivery.
        val leadDays = inputData.getInt(KEY_LEAD_DAYS, -1)
        if (sessionCoordinator.currentOwner?.verifiedUserId != userId) return Result.success()

        val recurrence = recurrenceDao.get(userId, recurrenceId) ?: return Result.success()
        if (recurrence.status == "ACTIVE" && recurrence.isActive && recurrence.deletedAt == null && recurrence.syncState != "SYNCED") {
            if (runAttemptCount <= MAX_RETRY_ATTEMPTS) return Result.retry()
            // Keep a future wakeup; receipt/feed reconciliation can replace it sooner.
            scheduleCurrentRule(recurrence, LocalDate.now(clock.withZone(LIMA_BUSINESS_ZONE)))
            return Result.success()
        }
        if (recurrence.status != "ACTIVE" || !recurrence.isActive || recurrence.deletedAt != null ||
            recurrence.reminderLeadDays != leadDays ||
            leadDays !in 1..30 || recurrence.endDate?.let { dueDate > LocalDate.parse(it) } == true
        ) return Result.success()

        val nextDueDate = LocalDate.parse(recurrence.nextDueDate)
        val anchor = LocalDate.parse(recurrence.startDate)
        val end = recurrence.endDate?.let(LocalDate::parse)
        val isDueOnSchedule = RecurrenceScheduleCalculator.nextOccurrence(
            anchor, recurrence.frequency, recurrence.intervalCount,
            recurrence.customIntervalUnit, true, end, dueDate,
        ) == dueDate
        val today = LocalDate.now(clock.withZone(LIMA_BUSINESS_ZONE))
        if (dueDate < nextDueDate || !isDueOnSchedule || dueDate < today) {
            val nextFrom = maxOf(nextDueDate, today)
            val next = RecurrenceScheduleCalculator.nextOccurrence(
                anchor, recurrence.frequency, recurrence.intervalCount,
                recurrence.customIntervalUnit, true, end, nextFrom,
            )
            if (next != null) scheduler.scheduleNext(RecurrenceReminderRequest(userId, recurrenceId, next, leadDays))
            return Result.success()
        }
        val latest = recurrenceDao.get(userId, recurrenceId)
        if (latest != recurrence) {
            if (runAttemptCount <= MAX_RETRY_ATTEMPTS) return Result.retry()
            if (latest != null) scheduleCurrentRule(latest, today)
            return Result.success()
        }
        val nextFrom = maxOf(dueDate.plusDays(1), today)
        val next = RecurrenceScheduleCalculator.nextOccurrence(anchor, recurrence.frequency, recurrence.intervalCount,
            recurrence.customIntervalUnit, true, end, nextFrom)
        if (next != null) scheduler.scheduleNext(RecurrenceReminderRequest(userId, recurrenceId, next, leadDays))

        if (expectedPayments.observeByRecurrence(userId, recurrenceId).first().any {
                it.dueDate == dueDate && it.status != ExpectedPaymentStatus.EXPECTED
            }) return Result.success()

        if (LocalDate.now(clock.withZone(LIMA_BUSINESS_ZONE)) > dueDate) return Result.success()
        if (recurrenceDao.get(userId, recurrenceId) != recurrence) return Result.success()
        val now = Instant.now()
        reminderScheduleDao.cancelReplacedSchedules(userId, recurrenceId, dueDate.toString(), now)
        reminderScheduleDao.upsert(
            ReminderScheduleEntity(
                userId = userId,
                sourceId = recurrenceId,
                dueDate = dueDate.toString(),
                leadDays = leadDays,
                updatedAt = now,
            ),
        )
        reminderScheduleDao.markDelivered(
            userId, recurrenceId, ReminderScheduleEntity.BILLING_DUE, dueDate.toString(), now,
        )
        localReminderEventDao.tombstoneReplacedEvents(userId, recurrenceId, dueDate.toString(), now)
        localReminderEventDao.upsert(
            LocalReminderEventEntity(
                id = localReminderId(userId, recurrenceId, dueDate.toString()),
                userId = userId,
                sourceId = recurrenceId,
                dueDate = dueDate.toString(),
                createdAt = now,
            ),
        )
        if (LocalDate.now(clock.withZone(LIMA_BUSINESS_ZONE)) > dueDate || sessionCoordinator.currentOwner?.verifiedUserId != userId || recurrenceDao.get(userId, recurrenceId) != recurrence || !permissionChecker.canPostDebtReminder()) {
            return Result.success()
        }

        createChannel()
        try {
            NotificationManagerCompat.from(applicationContext).notify(
                "recurrence-reminder:$userId:$recurrenceId",
                0,
                NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(com.kipu.app.R.drawable.ic_stat_kipu).setColor(KIPU_NOTIFICATION_COLOR)
                    .setContentTitle("Recordatorio de recurrencia")
                    .setContentText("Tienes un movimiento recurrente planificado para el ${formatRecurrenceReminderDate(dueDate)}.")
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .addExtras(android.os.Bundle().apply { putString(KEY_DUE_DATE, dueDate.toString()) })
                    .build(),
            )
        } catch (_: SecurityException) {
            // Permission can be revoked after the check; local persistence is already complete.
        }
        return Result.success()
    }

    private fun scheduleCurrentRule(rule: RecurrenceEntity, today: LocalDate) {
        if (rule.status != "ACTIVE" || !rule.isActive || rule.deletedAt != null || rule.reminderLeadDays !in 1..30) return
        val next = RecurrenceScheduleCalculator.nextOccurrence(
            LocalDate.parse(rule.startDate), rule.frequency, rule.intervalCount, rule.customIntervalUnit,
            true, rule.endDate?.let(LocalDate::parse), maxOf(LocalDate.parse(rule.nextDueDate), today.plusDays(rule.reminderLeadDays.toLong() + 1)),
        ) ?: return
        scheduler.scheduleNext(RecurrenceReminderRequest(rule.userId, rule.id, next, rule.reminderLeadDays))
    }

    private fun createChannel() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Recordatorios de recurrencias", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun localReminderId(userId: String, sourceId: String, dueDate: String): String {
        fun encode(value: String): ByteArray {
            val bytes = value.toByteArray(Charsets.UTF_8)
            return ByteBuffer.allocate(Int.SIZE_BYTES + bytes.size).putInt(bytes.size).put(bytes).array()
        }
        val digest = MessageDigest.getInstance("SHA-256")
        listOf(userId, sourceId, ReminderScheduleEntity.BILLING_DUE, dueDate)
            .map(::canonicalTuplePart)
            .forEach { digest.update(encode(it)) }
        return "local-reminder:v1:" + digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun canonicalTuplePart(value: String): String = runCatching { UUID.fromString(value).toString() }.getOrDefault(value)

    companion object {
        private const val MAX_RETRY_ATTEMPTS = 5
        const val KEY_USER_ID = "recurrence_reminder_user_id"
        const val KEY_RECURRENCE_ID = "recurrence_reminder_id"
        const val KEY_DUE_DATE = "recurrence_reminder_due_date"
        const val KEY_LEAD_DAYS = "recurrence_reminder_lead_days"
        const val CHANNEL_ID = "recurrence-reminders"
    }
}
