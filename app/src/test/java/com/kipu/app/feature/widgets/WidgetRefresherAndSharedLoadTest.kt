package com.kipu.app.feature.widgets

import android.content.Context
import com.kipu.app.core.logging.SecureLog
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.model.FinancialDashboardData
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.analytics.data.AnalyticsRepository
import com.kipu.app.feature.analytics.domain.AnalyticsOverview
import com.kipu.app.feature.analytics.domain.ObserveAnalyticsOverview
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.GetBudgetConsumption
import com.kipu.app.feature.budgets.presentation.BudgetAppearanceStore
import com.kipu.app.feature.budgets.presentation.BudgetCategoryOptionsSource
import com.kipu.app.feature.capture.data.local.CaptureCandidateDao
import com.kipu.app.feature.debts.domain.model.UpcomingDuesSnapshot
import com.kipu.app.feature.debts.domain.usecase.ObserveUpcomingDues
import com.kipu.app.feature.goals.domain.GoalRepository
import com.kipu.app.feature.home.domain.NetWorthSummary
import com.kipu.app.feature.home.domain.ObserveNetWorthSummary
import com.kipu.app.feature.plans.data.entitlement.CachedOwnerPlanAccess
import com.kipu.app.feature.plans.data.entitlement.EffectiveEntitlementEvaluator
import com.kipu.app.feature.plans.data.local.FeatureAccessCacheDao
import com.kipu.app.feature.plans.data.local.FeatureAccessCacheEntity
import com.kipu.app.feature.plans.domain.model.OfflineEntitlementLeaseDecision
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import com.kipu.app.feature.widgets.data.WidgetDataProvider
import com.kipu.app.feature.widgets.data.WidgetSessionStore
import com.kipu.app.feature.widgets.data.WidgetState
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetRefresherAndSharedLoadTest {

    @Test
    fun liveRefreshRecoversFromUpstreamAndRedrawErrorsAndStopsOnCancellation() = runTest {
        mockkObject(SecureLog)
        every { SecureLog.w(any(), any(), any()) } just Runs
        try {
            val owner = UUID.randomUUID().toString()
            val localAccess = MutableStateFlow<LocalAccess>(LocalAccess.Available(owner, RemoteSession.Absent))
            val session = mockk<SessionCoordinator> {
                every { this@mockk.localAccess } returns localAccess
            }
            val dashboardTriggers = MutableSharedFlow<FinancialDashboardData>()
            var dashboardSubscriptions = 0
            val dashboard = mockk<ObserveFinancialDashboard>()
            every { dashboard.invoke() } returns flow {
                dashboardSubscriptions++
                if (dashboardSubscriptions == 1) {
                    throw IllegalStateException("transient upstream error")
                }
                emit(mockk(relaxed = true))
                dashboardTriggers.collect { emit(it) }
            }
            val dues = mockk<ObserveUpcomingDues>()
            every { dues.invoke(owner) } returns flowOf(UpcomingDuesSnapshot(emptyList(), emptyList(), LocalDate.of(2026, 12, 1)))
            val goals = mockk<GoalRepository>()
            every { goals.observeGoals(owner) } returns flowOf(emptyList())
            val captureDao = mockk<CaptureCandidateDao>()
            every { captureDao.observePending(owner) } returns flowOf(emptyList())
            val profileDao = mockk<ProfilePreferencesDao>()
            every { profileDao.observeProfile(UUID.fromString(owner)) } returns flowOf(null)

            val refresher = WidgetRefresher(
                context = mockk<Context>(relaxed = true),
                session = session,
                store = mockk<WidgetSessionStore>(relaxed = true),
                dataProvider = mockk<WidgetDataProvider>(relaxed = true),
                dashboard = dashboard,
                dues = dues,
                goals = goals,
                captureDao = captureDao,
                profileDao = profileDao,
            )

            var redrawAttempts = 0
            var successfulRedraws = 0
            val job = launch {
                refresher.observeLiveUpdates(debounceMillis = 10L, retryDelayMillis = 100L) {
                    redrawAttempts++
                    if (redrawAttempts == 1) throw RuntimeException("transient glance failure")
                    successfulRedraws++
                }
            }

            // First subscription fails -> retryWhen waits retryDelayMillis and resubscribes.
            advanceTimeBy(150L)
            runCurrent()
            assertEquals(2, dashboardSubscriptions)
            assertEquals(1, redrawAttempts)
            assertEquals(0, successfulRedraws)

            // Second emission after redraw failure must still be delivered (flow stayed alive).
            dashboardTriggers.emit(mockk(relaxed = true))
            advanceTimeBy(50L)
            runCurrent()
            assertEquals(2, redrawAttempts)
            assertEquals(1, successfulRedraws)

            // Cancellation terminates the collector cleanly.
            job.cancel()
            runCurrent()
            assertTrue(job.isCancelled)
        } finally {
            unmockkObject(SecureLog)
        }
    }

    @Test
    fun withSharedLoadBuildsSnapshotOnceAcrossRepeatedLoadsAndReloadsAfterwards() = runTest {
        val owner = UUID.randomUUID().toString()
        val session = mockk<WidgetSessionStore>()
        every { session.locked } returns false
        every { session.ownerId } returns owner

        val profileDao = mockk<ProfilePreferencesDao>()
        coEvery { profileDao.findProfile(UUID.fromString(owner)) } returns null

        var overviewBuilds = 0
        val overview = mockk<ObserveAnalyticsOverview>()
        every { overview.invoke(owner, any(), any()) } returns flow {
            overviewBuilds++
            emit(AnalyticsOverview.Empty)
        }

        val dues = mockk<ObserveUpcomingDues>()
        every { dues.invoke(owner) } returns flowOf(UpcomingDuesSnapshot(emptyList(), emptyList(), LocalDate.of(2026, 12, 1)))

        val netWorth = mockk<ObserveNetWorthSummary>()
        every { netWorth.invoke(owner) } returns flowOf(NetWorthSummary.NoData)

        val analytics = mockk<AnalyticsRepository>()
        every { analytics.observe(owner, any()) } returns flowOf(emptyList())
        every { analytics.observeIncomes(owner, any()) } returns flowOf(emptyList())

        val budgets = mockk<BudgetRepository>()
        coEvery { budgets.listBudgets(owner) } returns emptyList()

        val categoryOptions = mockk<BudgetCategoryOptionsSource>()
        every { categoryOptions.observe(owner) } returns flowOf(emptyList())

        val goals = mockk<GoalRepository>()
        every { goals.observeGoals(owner) } returns flowOf(emptyList())

        val captureDao = mockk<CaptureCandidateDao>()
        every { captureDao.observePending(owner) } returns flowOf(emptyList())
        coEvery { captureDao.all(owner) } returns emptyList()

        val cacheDao = mockk<FeatureAccessCacheDao>()
        var cache: FeatureAccessCacheEntity? = FeatureAccessCacheEntity(UUID.fromString(owner), 1, "PREMIUM")
        coEvery { cacheDao.get(UUID.fromString(owner)) } coAnswers { cache }
        var lease: OfflineEntitlementLeaseDecision = OfflineEntitlementLeaseDecision.Allowed(1)
        val evaluator = EffectiveEntitlementEvaluator { evaluatedOwner, entry ->
            assertEquals(owner, evaluatedOwner)
            if (entry != null) lease else OfflineEntitlementLeaseDecision.PremiumRequired
        }
        // The widget has a persisted owner even before the app session exists.
        val planAccess = CachedOwnerPlanAccess(cacheDao, evaluator)

        val provider = WidgetDataProvider(
            session = session,
            profileDao = profileDao,
            overview = overview,
            dues = dues,
            netWorth = netWorth,
            analytics = analytics,
            budgets = budgets,
            consumption = mockk<GetBudgetConsumption>(relaxed = true),
            categoryOptions = categoryOptions,
            budgetAppearance = mockk<BudgetAppearanceStore>(relaxed = true),
            goals = goals,
            captureDao = captureDao,
            planAccess = planAccess,
            zone = ZoneOffset.UTC,
        )

        val states = provider.withSharedLoad {
            (1..10).map { provider.load() }
        }
        assertEquals(1, overviewBuilds)
        assertTrue("Expected Ready, got ${states.first()}", states.first() is WidgetState.Ready)
        states.forEach { assertSame(states.first(), it) }

        // Outside withSharedLoad, load() builds a fresh state.
        val after = provider.load()
        assertTrue(after is WidgetState.Ready)
        assertEquals(2, overviewBuilds)
        assertTrue((after as WidgetState.Ready).data.captures.premium)

        lease = OfflineEntitlementLeaseDecision.RevalidationRequired(OfflineEntitlementLeaseDecision.Reason.LEASE_EXPIRED)
        assertEquals(false, (provider.load() as WidgetState.Ready).data.captures.premium)
        cache = null
        lease = OfflineEntitlementLeaseDecision.Allowed(1)
        assertEquals(false, (provider.load() as WidgetState.Ready).data.captures.premium)
    }
}
