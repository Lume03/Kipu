package com.kipu.app.feature.plans.data

import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.core.logging.SecureLog
import com.kipu.app.feature.plans.data.local.PlanPreferencesDao
import com.kipu.app.feature.plans.data.remote.*
import com.kipu.app.feature.plans.data.sync.PlanSyncScheduler
import com.kipu.app.feature.plans.domain.*
import com.kipu.app.feature.plans.domain.model.*
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*

class OfflineFirstPlanPreferencesRepository @Inject constructor(private val dao: PlanPreferencesDao, private val sessions: AuthenticatedSessionProvider, private val api: PlanSelectionApi, private val scheduler: PlanSyncScheduler, private val clock: Clock, private val planOnboarding: com.kipu.app.feature.auth.data.PlanOnboardingStore) : PlanPreferencesRepository {
    private val eligibilityState = MutableStateFlow(TrialEligibilitySnapshot.UNKNOWN)
    override val eligibility: StateFlow<TrialEligibilitySnapshot> = eligibilityState
    override val currentPreference: Flow<PlanSelection?> = flow { val s = sessions.currentSession(); if (s == null) emit(null) else emitAll(dao.observePreference(s.userId).map { it?.selection }) }
    override suspend fun getTrialEligibility(): TrialEligibilitySnapshot { refreshEligibility(); return eligibilityState.value }
    override suspend fun refreshEligibility() {
        val session = sessions.currentSession() ?: return
        eligibilityState.value = when (val result = api.eligibility(session.accessToken)) {
            is ApiResult.Success -> try {
                result.value.toDomain()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                TrialEligibilitySnapshot.UNKNOWN
            }
            is ApiResult.Failure -> TrialEligibilitySnapshot.UNKNOWN
        }
    }
    override suspend fun confirmSelection(selection: PlanSelection, operationId: UUID) {
        val session = requireNotNull(sessions.currentSession())
        dao.confirmSelection(session.userId, selection, clock.instant(), operationId)
        try {
            planOnboarding.completed(session.userId.toString())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // The onboarding marker is advisory; a failed preferences commit must not undo plan selection.
            SecureLog.e("OfflineFirstPlanPreferencesRepository", "Could not persist the completed plan onboarding marker", error)
        }
        scheduler.enqueue(session.userId)
    }
}
