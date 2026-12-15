package com.kipu.app.feature.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.BuildConfig
import com.kipu.app.core.session.PendingChangesRepository
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.auth.domain.AuthRepository
import com.kipu.app.feature.settings.data.sync.ProfileSyncScheduler
import com.kipu.app.feature.settings.domain.ProfilePreferencesRepository
import com.kipu.app.feature.settings.domain.model.ProfilePreferenceDelta
import com.kipu.app.feature.settings.domain.model.ThemeMode
import com.kipu.app.feature.plans.data.entitlement.TestPlanRefresh
import com.kipu.app.feature.plans.data.entitlement.TestPlanRefreshResult
import com.kipu.app.feature.plans.data.local.FeatureAccessCacheDao
import com.kipu.app.feature.plans.data.local.FeatureAccessCacheEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: ProfilePreferencesRepository,
    private val sessionCoordinator: SessionCoordinator,
    private val profileSyncScheduler: ProfileSyncScheduler,
    private val authRepository: AuthRepository,
    private val pendingChangesRepository: PendingChangesRepository,
    private val testPlanRefresh: TestPlanRefresh,
    private val featureAccessCacheDao: FeatureAccessCacheDao,
) : ViewModel() {

    constructor(
        repository: ProfilePreferencesRepository,
        sessionCoordinator: SessionCoordinator,
        profileSyncScheduler: ProfileSyncScheduler,
    ) : this(
        repository = repository,
        sessionCoordinator = sessionCoordinator,
        profileSyncScheduler = profileSyncScheduler,
        authRepository = object : AuthRepository {
            override val cooldownState = kotlinx.coroutines.flow.MutableStateFlow(com.kipu.app.feature.auth.domain.model.CooldownState(0))
            override suspend fun register(credentials: com.kipu.app.feature.auth.domain.model.AuthCredentials) = Result.success(com.kipu.app.feature.auth.domain.model.AuthResult.Success("test"))
            override suspend fun signIn(credentials: com.kipu.app.feature.auth.domain.model.AuthCredentials) = Result.success(com.kipu.app.feature.auth.domain.model.AuthResult.Success("test"))
            override suspend fun signOut(explicit: Boolean): Result<Unit> = Result.success(Unit)
            override suspend fun restoreSession(): Result<com.kipu.app.feature.auth.domain.model.AuthResult?> = Result.success(null)
        },
        pendingChangesRepository = object : PendingChangesRepository {
            override suspend fun count(userId: UUID) = 0
            override suspend fun markWaitingForAuth(userId: UUID) = Unit
        },
        testPlanRefresh = object : TestPlanRefresh {
            override suspend fun refresh() = TestPlanRefreshResult(false, "TEST_PLANS_DISABLED")
        },
        featureAccessCacheDao = object : FeatureAccessCacheDao {
            override suspend fun putVerified(entity: FeatureAccessCacheEntity) = Unit
            override suspend fun get(userId: UUID): FeatureAccessCacheEntity? = null
            override fun observe(userId: UUID) = kotlinx.coroutines.flow.flowOf(null)
        },
    )

    private val _uiState = MutableStateFlow(SettingsUiState(isLoading = true))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()
    private val saveMutex = Mutex()
    private var pendingSaveRequests = 0
    // Only fields the user edited are sent, so an edit never overwrites another device's change to other fields.
    private val dirtyFields = mutableSetOf<ProfileField>()
    private enum class ProfileField { DISPLAY_NAME, CURRENCY, MONTH_START, THEME }

    /** Edited values stay until the save acknowledges them; a profile emission must not replace them. */
    private fun keep(field: ProfileField, current: SettingsUiState): Boolean = current.isSaving || field in dirtyFields

    private val currentUserId: UUID?
        get() = sessionCoordinator.currentOwner?.verifiedUserId?.let {
            runCatching { UUID.fromString(it) }.getOrNull()
        }

    init {
        _uiState.update {
            it.copy(
                testPlanOverridesEnabled = BuildConfig.TEST_PLAN_OVERRIDES_ENABLED,
                testPlanUserId = currentUserId?.toString(),
            )
        }
        val userId = currentUserId
        if (userId != null) {
            viewModelScope.launch {
                featureAccessCacheDao.observe(userId).collect { access ->
                    _uiState.update {
                        it.copy(
                            isDeveloperPlan = access?.source == "SIGNED_DEVELOPER_GRANT",
                            planCard = SettingsPlanCard.from(access),
                            testPlanTier = access?.takeIf { row ->
                                row.source == "TEST_OVERRIDE" || row.source == "SIGNED_TEST_GRANT"
                            }?.effectiveTier,
                        )
                    }
                }
            }
            viewModelScope.launch {
                repository.observeProfile(userId).collectLatest { profile ->
                    if (profile != null) {
                        _uiState.update { current ->
                            current.copy(
                                isLoading = false,
                                displayName = if (keep(ProfileField.DISPLAY_NAME, current)) current.displayName else profile.displayName,
                                currencyCode = if (keep(ProfileField.CURRENCY, current)) current.currencyCode else profile.currencyCode,
                                monthStart = if (keep(ProfileField.MONTH_START, current)) current.monthStart else profile.monthStart,
                                hideBalances = profile.hideBalances,
                                themeMode = if (keep(ProfileField.THEME, current)) current.themeMode else profile.themeMode,
                                syncState = profile.syncState,
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isLoading = false) }
                    }
                }
            }
            viewModelScope.launch {
                repository.refreshProfile(userId)
            }
        } else {
            _uiState.update { it.copy(isLoading = false, errorMessage = "No hay una sesión de usuario activa") }
        }
    }

    fun onDisplayNameChanged(name: String) {
        dirtyFields += ProfileField.DISPLAY_NAME
        _uiState.update { it.copy(displayName = name) }
    }

    fun onCurrencyCodeChanged(code: String) {
        dirtyFields += ProfileField.CURRENCY
        val sanitized = code.trim().uppercase().take(3)
        _uiState.update { it.copy(currencyCode = sanitized) }
    }

    fun onMonthStartChanged(day: Int) {
        dirtyFields += ProfileField.MONTH_START
        val error = if (day in 1..28) null else "El día de inicio de mes debe estar entre 1 y 28"
        _uiState.update { it.copy(monthStart = day, monthStartError = error) }
    }

    fun stepMonthStart(delta: Int) {
        require(delta == -1 || delta == 1)
        val next = _uiState.value.monthStart + delta
        if (next !in 1..28) return
        onMonthStartChanged(next)
        savePreferences()
    }

    fun onThemeModeChanged(mode: ThemeMode) {
        dirtyFields += ProfileField.THEME
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun toggleHideBalances() {
        val userId = currentUserId ?: return
        val currentHide = _uiState.value.hideBalances
        val target = !currentHide
        viewModelScope.launch {
            val result = try {
                repository.setHideBalances(userId, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (result.isSuccess) {
                profileSyncScheduler.scheduleSync(userId)
            } else {
                _uiState.update {
                    it.copy(errorMessage = result.exceptionOrNull()?.message ?: "No se pudo guardar la preferencia")
                }
            }
        }
    }

    fun savePreferences() {
        val userId = currentUserId ?: run {
            _uiState.update { it.copy(errorMessage = "No hay usuario activo para guardar") }
            return
        }

        val state = _uiState.value
        if (state.monthStart !in 1..28) {
            _uiState.update { it.copy(monthStartError = "El día de inicio de mes debe estar entre 1 y 28") }
            return
        }
        if (state.currencyCode.length != 3) {
            _uiState.update { it.copy(errorMessage = "El código de moneda debe tener exactamente 3 letras") }
            return
        }

        pendingSaveRequests += 1
        _uiState.update { it.copy(isSaving = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            saveMutex.withLock {
                val latest = _uiState.value
                val sent = dirtyFields.toSet()
                dirtyFields.clear()
                val delta = ProfilePreferenceDelta(
                    displayName = latest.displayName.takeIf { ProfileField.DISPLAY_NAME in sent },
                    currencyCode = latest.currencyCode.takeIf { ProfileField.CURRENCY in sent },
                    monthStart = latest.monthStart.takeIf { ProfileField.MONTH_START in sent },
                    themeMode = latest.themeMode.takeIf { ProfileField.THEME in sent },
                )
                val result = try {
                    if (delta.isEmpty) Result.success(Unit) else repository.updatePreferences(userId, delta)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                pendingSaveRequests -= 1
                if (result.isSuccess) {
                    if (!delta.isEmpty) profileSyncScheduler.scheduleSync(userId)
                    _uiState.update {
                        it.copy(isSaving = pendingSaveRequests > 0, infoMessage = "Preferencias guardadas correctamente")
                    }
                } else {
                    dirtyFields += sent
                    _uiState.update {
                        it.copy(
                            isSaving = pendingSaveRequests > 0,
                            errorMessage = result.exceptionOrNull()?.message ?: "Error al guardar preferencias",
                        )
                    }
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun refreshTestPlan() {
        if (!BuildConfig.TEST_PLAN_OVERRIDES_ENABLED) return
        if (_uiState.value.testPlanRefreshInProgress) return
        _uiState.update { it.copy(testPlanRefreshInProgress = true, errorMessage = null, infoMessage = null) }
        viewModelScope.launch {
            val result = try {
                testPlanRefresh.refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                TestPlanRefreshResult(false, "REFRESH_UNAVAILABLE")
            }
            _uiState.update {
                it.copy(
                    testPlanRefreshInProgress = false,
                    infoMessage = if (result.success) "Plan actualizado" else null,
                    errorMessage = if (result.success) null else when (result.code) {
                        "TEST_PLANS_DISABLED" -> "Los planes de prueba están deshabilitados en el servidor."
                        "UNAUTHENTICATED" -> "Inicia sesión para actualizar el plan de pruebas."
                        else -> "No se pudo actualizar el plan de pruebas. Tu plan guardado no cambió."
                    },
                )
            }
        }
    }

    fun requestSignOut() {
        val userId = currentUserId ?: return
        viewModelScope.launch {
            val count = runCatching { pendingChangesRepository.count(userId) }.getOrDefault(0)
            _uiState.update { it.copy(showSignOutDialog = true, pendingChangesCount = count) }
        }
    }

    fun dismissSignOutDialog() {
        _uiState.update { it.copy(showSignOutDialog = false) }
    }

    fun confirmSignOut(onSignOutComplete: () -> Unit) {
        _uiState.update { it.copy(showSignOutDialog = false) }
        viewModelScope.launch {
            val result = try {
                authRepository.signOut(explicit = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { onSignOutComplete() },
                onFailure = { _uiState.update { state -> state.copy(errorMessage = "No se pudo cerrar sesión. Intenta nuevamente.") } },
            )
        }
    }
}
