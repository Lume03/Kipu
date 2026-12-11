package com.kipu.app.feature.debts.data.sync

import com.kipu.app.feature.debts.data.local.DebtDao
import com.kipu.app.feature.debts.data.local.DebtInstallmentEntity
import com.kipu.app.feature.notifications.data.local.ReminderEventReconciler
import com.kipu.app.feature.notifications.data.local.ReminderReconciliationCoordinator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LocalDebtReminderReconcilerTest {
    @Test
    fun `reconcile for deleted debt cancels reminders and invalidates installment events`() = runTest {
        val userId = "owner-1"
        val deletedDebtId = "debt-deleted"
        val installment1 = DebtInstallmentEntity(
            id = "inst-1",
            userId = userId,
            debtId = deletedDebtId,
            installmentNumber = 1,
            dueDate = "2026-11-15",
            amountMinor = 5_000L,
        )
        val installment2 = DebtInstallmentEntity(
            id = "inst-2",
            userId = userId,
            debtId = deletedDebtId,
            installmentNumber = 2,
            dueDate = "2026-12-15",
            amountMinor = 5_000L,
        )
        val debtDao = mockk<DebtDao> {
            every { observeSummaries(userId) } returns flowOf(emptyList())
            coEvery { getInstallments(userId, deletedDebtId) } returns listOf(installment1, installment2)
        }
        val scheduler = mockk<DebtReminderScheduler>(relaxed = true)
        val reminderEventReconciler = mockk<ReminderEventReconciler>(relaxed = true)
        val reconciler = LocalDebtReminderReconciler(
            debtDao = debtDao,
            scheduler = scheduler,
            reminderEventReconciler = reminderEventReconciler,
            coordinator = ReminderReconciliationCoordinator(),
        )

        reconciler.reconcile(userId, deletedDebtId)

        verify(exactly = 1) { scheduler.cancelDebt(userId, deletedDebtId) }
        coVerify(exactly = 1) { reminderEventReconciler.invalidateSource(userId, "inst-1", any()) }
        coVerify(exactly = 1) { reminderEventReconciler.invalidateSource(userId, "inst-2", any()) }
    }
}
