package com.kipu.app.feature.assistant.notices

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kipu.app.core.di.BusinessZone
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.security.KeystoreEncryptedSessionStorage
import com.kipu.app.core.security.StoredAuthSession
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.analytics.data.AnalyticsRepository
import com.kipu.app.feature.analytics.domain.AnalyticsPeriod
import com.kipu.app.feature.budgets.data.local.BudgetDao
import com.kipu.app.feature.budgets.data.local.toDomain
import com.kipu.app.feature.budgets.domain.GetBudgetConsumption
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import com.kipu.app.feature.widgets.data.WidgetSessionStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

internal fun scheduleCamayocNotices(context: Context) {
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "camayoc-notices",
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<CamayocNoticeWorker>(1, TimeUnit.HOURS).build(),
    )
}

@HiltWorker
class CamayocNoticeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val session: SessionCoordinator,
    private val widgetSession: WidgetSessionStore,
    private val sessionStorage: KeystoreEncryptedSessionStorage,
    private val analytics: AnalyticsRepository,
    private val budgets: BudgetDao,
    private val consumption: GetBudgetConsumption,
    private val profiles: ProfilePreferencesDao,
    @BusinessZone private val zone: ZoneId,
) : CoroutineWorker(context, parameters) {
    private val delivery = CamayocNoticeDelivery(context)

    override suspend fun doWork(): Result = try {
        evaluate()
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Result.retry()
    }

    private suspend fun evaluate() {
        if (!delivery.canPost()) return
        val owner = activeOwner() ?: return
        val now = LocalDateTime.now(zone)
        val today = now.toLocalDate()
        val history = delivery.history(owner)
        if (history.lastDay?.let { today <= it } == true || waitingForWeeklyWindow(now)) return

        val weeklySpending = if (weeklyWindow(now)) spending(owner, today) else null
        val candidate = weeklySpending?.weekly()?.takeIf { history.eligible(today, it.key) }
            ?: budgetAlert(owner, today, history)
            ?: (weeklySpending ?: spending(owner, today)).pace().firstOrNull { history.eligible(today, it.key) }
            ?: return
        val masked = profiles.findProfile(UUID.fromString(owner))?.hideBalances ?: true
        if (activeOwner() != owner || LocalDate.now(zone) != today) return
        delivery.post(owner, today, candidate, masked)
    }

    private suspend fun activeOwner(): String? = when (val access = session.localAccess.value) {
        is LocalAccess.Available -> access.userId
        is LocalAccess.Protected -> null
        // WorkManager can start a fresh process before the foreground session is restored.
        LocalAccess.NoOwner -> widgetSession.ownerId?.takeUnless { widgetSession.locked }?.takeIf { owner ->
            sessionStorage.load()?.let(StoredAuthSession::parse)?.userId == owner &&
                widgetSession.ownerId == owner && !widgetSession.locked && session.localAccess.value == access
        }
    }

    private suspend fun spending(owner: String, today: LocalDate): NoticeSpending {
        val period = AnalyticsPeriod(NoticeSpending.historyStart(today), today, zone)
        val rows = analytics.observe(owner, period).first()
        val names = analytics.observeFilterOptions(owner).first().categories.associate { it.id to it.name }
        return NoticeSpending(today, zone, rows, names)
    }

    private suspend fun budgetAlert(owner: String, today: LocalDate, history: NoticeHistory): CamayocNotice? {
        for (budget in budgets.listBudgets(owner).map { it.toDomain() }) {
            if (!budget.isActive || !history.eligible(today, "budget/${budget.id}")) continue
            val coin = Currency.entries.firstOrNull { it.name == budget.currency } ?: continue
            val period = budgets.listPeriods(owner, budget.id).map { it.toDomain() }
                .firstOrNull { today in it.interval } ?: continue
            val current = consumption.forPeriod(budget.currency, period, zone)
            budgetNotice(budget.id, budget.name, coin, current.consumption)?.let { return it }
        }
        return null
    }
}
