package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.ViewModel
import com.kipu.app.feature.plans.domain.model.FreePlanLimits
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.debts.data.local.DebtDao
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.model.DebtDueBalance
import com.kipu.app.feature.debts.domain.model.DueStatus
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.plans.data.entitlement.EffectiveEntitlementEvaluator
import com.kipu.app.feature.plans.data.local.FeatureAccessCacheDao
import com.kipu.app.feature.plans.domain.model.OfflineEntitlementLeaseDecision
import java.util.UUID
import com.kipu.app.feature.debts.domain.model.DebtScheduleItem
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.domain.usecase.ObserveUpcomingDues
import kotlinx.coroutines.flow.map
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DebtListUiState(
    val debts: List<DebtSummary> = emptyList(),
    val scheduledInstallments: Map<String, DebtScheduleItem> = emptyMap(),
    val selectedType: DebtObligationType? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val hasPremiumAccess: Boolean = false,
    /** Null when nothing is scheduled: the "Próximos vencimientos" entry stays hidden. */
    val dueHeadline: DueHeadline? = null,
) {
    val activeDebtCount: Int get() = debts.count { it.status == DebtLifecycleStatus.ACTIVE }

    /** UI pre-check of the Basic plan quota; the local data source still enforces it when saving. */
    val freeLimitReached: Boolean get() = !hasPremiumAccess && activeDebtCount >= FREE_ACTIVE_DEBT_LIMIT

    companion object {
        /** Shared between payables and receivables; mirrors DebtLocalDataSource. */
        const val FREE_ACTIVE_DEBT_LIMIT = FreePlanLimits.DEFAULT_DEBTS
    }
}

@HiltViewModel
class DebtListViewModel @Inject constructor(
    repository: DebtRepository,
    debtDao: DebtDao,
    private val sessionCoordinator: SessionCoordinator,
    private val featureAccessCacheDao: FeatureAccessCacheDao,
    private val entitlementEvaluator: EffectiveEntitlementEvaluator,
    private val observeUpcomingDues: ObserveUpcomingDues,
) : ViewModel() {
    private var userId: String? = null

    private val _state = MutableStateFlow(DebtListUiState())
    val state = _state.asStateFlow()

    init {
        // Follow the session: after process death the list is restored before the session is.
        viewModelScope.launch {
            sessionCoordinator.localAccess.collectLatest { access ->
                val ownerId = (access as? LocalAccess.Available)?.userId
                userId = ownerId
                if (ownerId == null) {
                    _state.value = DebtListUiState(isLoading = false, selectedType = _state.value.selectedType)
                    return@collectLatest
                }
                refreshPlanAccess()
                combine(
                    repository.observeDebts(ownerId),
                    debtDao.observeInstallmentHighlights(ownerId),
                    repository.observeDueBalances(ownerId),
                    observeUpcomingDues(ownerId)
                        .map { snapshot -> snapshot.rows.takeIf { rows -> rows.any { it.status != DueStatus.PAID } }?.dueHeadline(snapshot.today) }
                        .catch { emit(null) },
                ) { debts, installments, balances, headline ->
                    val balancesById = balances.associateBy { it.installmentId }
                    val highlights = installments.groupBy { it.debtId }.mapValues { (_, items) ->
                        val selected = items.firstOrNull { it.status == "PENDING" || it.status == "PARTIAL" }
                            ?: items.lastOrNull { it.status == "PAID" }
                        selected?.let { installment ->
                            runCatching {
                                DebtScheduleItem(
                                    id = installment.id,
                                    installmentNumber = installment.installmentNumber,
                                    dueDate = java.time.LocalDate.parse(installment.dueDate),
                                    principalMinor = installment.amountMinor,
                                    status = installment.status,
                                    revision = installment.revision,
                                ).withDueBalance(balancesById[installment.id])
                            }.getOrNull()
                        }
                    }.mapNotNull { (debtId, installment) -> installment?.let { debtId to it } }.toMap()
                    Triple(debts, highlights, headline)
                }
                    .catch { _state.update { it.copy(isLoading = false, errorMessage = "No se pudieron cargar tus deudas.") } }
                    .collect { (debts, highlights, headline) ->
                        _state.update {
                            it.copy(
                                debts = debts, scheduledInstallments = highlights, dueHeadline = headline,
                                isLoading = false, errorMessage = null,
                            )
                        }
                    }
            }
        }
    }

    fun selectType(type: DebtObligationType?) = _state.update { it.copy(selectedType = type) }

    /** Re-reads the verified plan, e.g. when returning from the purchase screen. */
    fun refreshPlanAccess() {
        val ownerId = userId ?: return
        viewModelScope.launch {
            val premium = runCatching { hasVerifiedPremium(ownerId) }.getOrDefault(false)
            _state.update { it.copy(hasPremiumAccess = premium) }
        }
    }

    private suspend fun hasVerifiedPremium(userId: String): Boolean {
        val uuid = runCatching { UUID.fromString(userId) }.getOrNull() ?: return false
        val cache = featureAccessCacheDao.get(uuid) ?: return false
        if (!cache.effectiveTier.equals("PREMIUM", ignoreCase = true)) return false
        return entitlementEvaluator.evaluate(userId, cache) is OfflineEntitlementLeaseDecision.Allowed
    }
}

internal fun DebtScheduleItem.withDueBalance(balance: DebtDueBalance?): DebtScheduleItem =
    if (balance == null) this else copy(
        principalMinor = balance.remainingMinor ?: principalMinor,
        plannedInterestMinor = balance.remainingPlannedInterestMinor ?: plannedInterestMinor,
    )

internal fun DebtSummary.repaymentProgress(): Float {
    val original = originalLoanPrincipalMinor ?: principalMinor
    return if (original <= 0L) 0f else ((original - remainingPrincipalMinor).toFloat() / original).coerceIn(0f, 1f)
}
