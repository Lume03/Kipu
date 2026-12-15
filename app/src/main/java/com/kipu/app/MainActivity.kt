package com.kipu.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.kipu.app.feature.auth.presentation.AuthCallbackViewModel
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.kipu.app.feature.plans.data.sync.PlanEntitlementRefreshCoordinator
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.kipu.app.feature.recurrences.presentation.RecurrenceRegistrationSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.res.stringResource
import com.kipu.app.feature.movements.presentation.MovementEntrySheet
import com.kipu.app.feature.movements.presentation.QuickMovementTextScreen
import com.kipu.app.feature.movements.presentation.TextMovementViewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.NavType
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.kipu.app.navigation.manualMovementDestination
import com.kipu.app.navigation.recurrenceCreateDraftRoute
import com.kipu.app.navigation.budgetCreateDraftRoute
import com.kipu.app.navigation.debtOpeningDraftRoute
import com.kipu.app.navigation.goalCreateDraftRoute
import com.kipu.app.navigation.navigateToManualMovement
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.core.security.LocalAuthenticatorGateway
import com.kipu.app.core.security.LocalLockCoordinator
import com.kipu.app.core.security.LockScreenOverlay
import com.kipu.app.core.security.model.LocalLockState
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.budgets.data.sync.BudgetMaintenanceScheduler
import com.kipu.app.feature.budgets.data.sync.BudgetSyncScheduler
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import com.kipu.app.feature.auth.domain.AuthRepository
import com.kipu.app.feature.auth.presentation.LocalSessionEntryCurtain
import com.kipu.app.feature.auth.presentation.SessionEntryCurtain
import com.kipu.app.feature.auth.presentation.SessionEntryCurtainHost
import com.kipu.app.feature.auth.domain.model.AuthResult
import com.kipu.app.feature.plans.data.local.PlanPreferencesDao
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import com.kipu.app.navigation.ACCOUNTS_DASHBOARD_ROUTE
import com.kipu.app.navigation.AUTH_LOGIN_ROUTE
import com.kipu.app.navigation.AUTH_START_ROUTE
import com.kipu.app.navigation.AUTH_INTRO_ROUTE
import com.kipu.app.feature.auth.data.OnboardingPreferences
import com.kipu.app.navigation.AuthDeepLinkHandler
import com.kipu.app.navigation.DeepLinkResult
import com.kipu.app.navigation.ROOT_TAB_KEY
import com.kipu.app.navigation.RootTab
import com.kipu.app.navigation.dashboardEntryOrNull
import com.kipu.app.navigation.selectRootTab
import com.kipu.app.navigation.appDestinations
import com.kipu.app.feature.debts.data.sync.DebtSyncScheduler
import com.kipu.app.feature.goals.data.sync.GoalsSyncScheduler
import com.kipu.app.feature.plans.data.sync.PlanSyncScheduler
import com.kipu.app.navigation.ANALYSIS_ROUTE
import com.kipu.app.navigation.PLANNING_CREATE_REQUEST_KEY
import com.kipu.app.navigation.PLANNING_LIMITED_TABS_KEY
import com.kipu.app.navigation.PLAN_PURCHASE_ROUTE
import com.kipu.app.navigation.planningLimitedTabs
import com.kipu.app.navigation.PLANNING_ROUTE
import com.kipu.app.navigation.PLANNING_TAB_KEY
import com.kipu.app.navigation.PlanningTab
import com.kipu.app.navigation.KipuNavigationBar
import com.kipu.app.navigation.RootTabMotion
import com.kipu.app.navigation.MOVEMENTS_HISTORY_PATTERN
import com.kipu.app.navigation.MOVEMENTS_HISTORY_ROUTE
import com.kipu.app.navigation.NOTIFICATION_CENTER_ROUTE
import com.kipu.app.navigation.navigateToAccountDetail
import com.kipu.app.navigation.navigateToBudget
import com.kipu.app.navigation.navigateToCalendar
import com.kipu.app.navigation.navigateToCaptureInbox
import com.kipu.app.navigation.navigateToCardDetail
import com.kipu.app.navigation.navigateToDebtDetail
import com.kipu.app.navigation.navigateToGoal
import com.kipu.app.navigation.navigateToPlanning
import com.kipu.app.navigation.navigateToUpcomingDues
import com.kipu.app.navigation.ReceiptShareIntent
import com.kipu.app.navigation.openCamayocWidgetTarget
import com.kipu.app.navigation.navigateToReceiptImport
import com.kipu.app.navigation.navigateToCamayocNotice
import com.kipu.app.feature.assistant.notices.CamayocNoticeTap
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.motion.rememberReducedMotionEnabled
import com.kipu.app.ui.theme.KipuEasingTokens
import com.kipu.app.ui.theme.KipuMotionTokens
import com.kipu.app.ui.theme.KipuTheme
import com.kipu.app.ui.theme.ThemeTransition
import com.kipu.app.ui.theme.LocalStatusBarIconsOverride
import com.kipu.app.ui.theme.StatusBarIconsOverride
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private companion object {
        const val TEXT_MOVEMENT_ROUTE = "movements/write"
        const val TEXT_MOVEMENT_PATTERN = "$TEXT_MOVEMENT_ROUTE?voice={voice}&draft={draft}"
    }
    @Inject lateinit var foregroundSync: com.kipu.app.core.sync.ForegroundSyncCoordinator

    override fun onStart() {
        super.onStart()
        (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.let { foregroundSync.requestSync(it.userId) }
    }

    @Inject lateinit var planEntitlementRefresh: PlanEntitlementRefreshCoordinator

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var sessionCoordinator: SessionCoordinator

    @Inject
    lateinit var budgetMaintenanceScheduler: BudgetMaintenanceScheduler

    @Inject
    lateinit var budgetSyncScheduler: BudgetSyncScheduler

    @Inject
    lateinit var movementSyncScheduler: MovementSyncScheduler

    @Inject
    lateinit var debtSyncScheduler: DebtSyncScheduler

    @Inject
    lateinit var goalsSyncScheduler: GoalsSyncScheduler

    @Inject
    lateinit var planSyncScheduler: PlanSyncScheduler

    @Inject
    lateinit var localLockCoordinator: LocalLockCoordinator

    @Inject
    lateinit var localAuthenticatorGateway: LocalAuthenticatorGateway

    @Inject
    lateinit var kipuPinCredentials: com.kipu.app.core.security.KipuPinCredentials

    @Inject
    lateinit var authDeepLinkHandler: AuthDeepLinkHandler

    @Inject
    lateinit var profileDao: ProfilePreferencesDao

    @Inject
    lateinit var planPreferencesDao: PlanPreferencesDao

    @Inject lateinit var planOnboardingStore: com.kipu.app.feature.auth.data.PlanOnboardingStore

    @Inject
    lateinit var onboardingPreferences: OnboardingPreferences

    @Inject
    lateinit var sessionEntryCurtain: SessionEntryCurtain

    private var pendingDeepLink by mutableStateOf<DeepLinkResult?>(null)
    private var pendingReminderRoute by mutableStateOf<String?>(null)
    /** Where a home screen widget asked to go, e.g. `goal/<id>`; consumed once the session is available. */
    private var pendingWidgetTarget by mutableStateOf<String?>(null)
    private var pendingReceiptUri by mutableStateOf<String?>(null)
    private var pendingCamayocNotice by mutableStateOf<CamayocNoticeTap?>(null)
    private var restorationJob: Job? = null
    private val authCallbackViewModel: AuthCallbackViewModel by viewModels()
    private val textMovementViewModel: TextMovementViewModel by viewModels()

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { planEntitlementRefresh.onForeground() }
        (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.let { access ->
            budgetMaintenanceScheduler.scheduleNow(access.userId)
            budgetSyncScheduler.scheduleSync(access.userId)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(localLockCoordinator)
        enableEdgeToEdge()

        pendingWidgetTarget = if (savedInstanceState == null) widgetTarget(intent)
            else savedInstanceState.getString("pending_widget_target")
        pendingCamayocNotice = CamayocNoticeTap.consume(intent)
            ?: CamayocNoticeTap.restore(savedInstanceState)
        pendingDeepLink = intent?.data?.takeUnless { widgetTarget(intent) != null }?.let { authDeepLinkHandler.handleDeepLink(it) }
        pendingReminderRoute = reminderRoute(intent)
        pendingReceiptUri = if (savedInstanceState != null) {
            savedInstanceState.getString("pending_receipt_uri")
        } else sharedReceiptUri(intent)

        setContent {
            val scope = rememberCoroutineScope()
            val navController = rememberNavController()

            val accessState by sessionCoordinator.localAccess.collectAsStateWithLifecycle()
            val lockState by localLockCoordinator.lockState.collectAsStateWithLifecycle()
            LaunchedEffect(lockState, accessState) {
                val protectionOn = !BuildConfig.DEBUG && (lockState == LocalLockState.LOCKED ||
                    lockState == LocalLockState.UNLOCKING || lockState == LocalLockState.UNLOCKED ||
                    (lockState == LocalLockState.UNKNOWN && accessState is LocalAccess.Protected))
                // Android 13+ can hide the recents thumbnail on its own, so the window only needs FLAG_SECURE
                // while the lock screen is up; once unlocked, screen mirroring and screenshots work again.
                val hideRecentsOnly = android.os.Build.VERSION.SDK_INT >= 33 && lockState == LocalLockState.UNLOCKED
                val secure = protectionOn && !hideRecentsOnly
                if (secure) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!protectionOn)
            }

            LaunchedEffect(accessState) {
                (accessState as? LocalAccess.Available)?.let { access ->
                    // Pull remote changes when the session opens; otherwise a fresh
                    // install only hydrates after the first local write.
                    // Interactive sign-in hydrates and awaits this work under the welcome curtain.
                    if (sessionEntryCurtain.state.value == null) movementSyncScheduler.scheduleSync(access.userId)
                    debtSyncScheduler.schedule(access.userId)
                    goalsSyncScheduler.schedule(access.userId)
                    // A plan choice confirmed before the session existed waits for auth until this runs.
                    runCatching { UUID.fromString(access.userId) }.getOrNull()?.let(planSyncScheduler::enqueue)
                    budgetSyncScheduler.scheduleSync(access.userId)
                    budgetMaintenanceScheduler.scheduleNow(access.userId)
                }
            }

            // Offline unlock makes local access available before the token refresh; the plan choice
            // then waits for auth, so retry it when the remote session becomes valid for the same owner.
            val remoteSession by sessionCoordinator.remoteSession.collectAsStateWithLifecycle()
            LaunchedEffect(remoteSession) {
                val valid = remoteSession as? com.kipu.app.core.session.RemoteSession.Valid ?: return@LaunchedEffect
                val access = accessState as? LocalAccess.Available ?: return@LaunchedEffect
                if (access.userId != valid.userId) return@LaunchedEffect
                runCatching { UUID.fromString(valid.userId) }.getOrNull()?.let(planSyncScheduler::enqueue)
            }

            val currentUserId = when (val access = accessState) {
                is LocalAccess.Available -> access.userId
                is LocalAccess.Protected -> access.userId
                is LocalAccess.NoOwner -> null
            }?.let { runCatching { UUID.fromString(it) }.getOrNull() }

            val profileState = remember(currentUserId) {
                if (currentUserId != null) {
                    profileDao.observeProfile(currentUserId)
                } else {
                    flowOf(null)
                }
            }.collectAsState(initial = null)

            // Light is the default; only an explicit SYSTEM choice follows the device.
            val isDark = when (profileState.value?.themeMode) {
                "DARK" -> true
                "SYSTEM" -> isSystemInDarkTheme()
                else -> false
            }
            val isMasked = profileState.value?.hideBalances ?: false

            var lastKnownUserId by remember { mutableStateOf(currentUserId) }
            LaunchedEffect(currentUserId) {
                if (lastKnownUserId != null && lastKnownUserId != currentUserId) {
                    navController.clearBackStack(ACCOUNTS_DASHBOARD_ROUTE)
                    navController.clearBackStack(MOVEMENTS_HISTORY_PATTERN)
                    navController.clearBackStack(MOVEMENTS_HISTORY_ROUTE)
                }
                lastKnownUserId = currentUserId

            }

            LaunchedEffect(Unit) {
                restorationJob = currentCoroutineContext()[Job]
                val hasActionableDeepLink = pendingDeepLink is DeepLinkResult.ConfirmEmail ||
                    authCallbackViewModel.state.value.handledCallback
                if (hasActionableDeepLink) return@LaunchedEffect
                val restored = authRepository.restoreSession().getOrNull() as? AuthResult.Success
                if (!hasActionableDeepLink) {
                    val destination = if (restored != null) {
                        postAuthDestination(restored.userId) ?: AUTH_LOGIN_ROUTE
                    } else if (onboardingPreferences.checkpoint.first().completed) {
                        AUTH_LOGIN_ROUTE
                    } else AUTH_INTRO_ROUTE
                    navController.currentBackStackEntryFlow
                        .filter { it.destination.route == AUTH_START_ROUTE }.first()
                    navController.navigate(destination) {
                        popUpTo(AUTH_START_ROUTE) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            LaunchedEffect(currentUserId, pendingReminderRoute) {
                val route = pendingReminderRoute
                if (currentUserId != null && route != null && !planOnboardingStore.isSetupPending(currentUserId.toString()) && sessionEntryCurtain.state.value == null) {
                    navController.openReminderRoute(route)
                    pendingReminderRoute = null
                }
            }

            LaunchedEffect(pendingDeepLink) {
                authCallbackViewModel.handle(pendingDeepLink, restorationJob)
            }
            val authCallbackState by authCallbackViewModel.state.collectAsStateWithLifecycle()
            LaunchedEffect(authCallbackState.targetRoute) {
                authCallbackState.targetRoute?.let { destination ->
                    navController.navigate(destination) { popUpTo(0) { inclusive = true } }
                    intent?.data = null
                    pendingDeepLink = null
                    authCallbackViewModel.consumeNavigation()
                }
            }

            // A hand-made theme change froze the old screen; now that the new one is composed it can fade away.
            LaunchedEffect(isDark) { ThemeTransition.onThemeApplied() }

            KipuTheme(darkTheme = isDark) {
                val background = MaterialTheme.colorScheme.background
                // Full-bleed teal screens (sign-in header, welcome screens) ask for light status bar icons.
                val statusBarOverride = remember { StatusBarIconsOverride() }
                val isLightBackground = background.luminance() > 0.5f
                val lightStatusBars = statusBarOverride.lightStatusBars ?: isLightBackground
                SideEffect {
                    val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                    insetsController.isAppearanceLightStatusBars = lightStatusBars
                    insetsController.isAppearanceLightNavigationBars = isLightBackground
                }

                CompositionLocalProvider(
                    LocalBalanceMasked provides isMasked,
                    LocalSessionEntryCurtain provides sessionEntryCurtain,
                    LocalStatusBarIconsOverride provides statusBarOverride,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            val navBackStackEntry by navController.currentBackStackEntryAsState()
                            val currentRoute = navBackStackEntry?.destination?.route
                            LaunchedEffect(accessState, currentRoute) {
                                val owner = (accessState as? LocalAccess.Available)?.userId
                                if (owner != null && isTopLevelRoute(currentRoute)) foregroundSync.requestSync(owner)
                            }
                            LaunchedEffect(accessState) {
                                val owner = (accessState as? LocalAccess.Available)?.userId ?: return@LaunchedEffect
                                lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                                    while (true) {
                                        foregroundSync.requestSync(owner)
                                        kotlinx.coroutines.delay(com.kipu.app.core.sync.ForegroundSyncCoordinator.MIN_INTERVAL_MILLIS)
                                    }
                                }
                            }
                            // Every bottom-bar page lives in the dashboard entry, which keeps the selected page
                            // and Planning's tab; the bar and the (+) button adapt to them.
                            val dashboardHandle = remember(navBackStackEntry) {
                                navBackStackEntry?.takeIf { it.destination.route == ACCOUNTS_DASHBOARD_ROUTE }?.savedStateHandle
                            }
                            val rootTab = dashboardHandle?.getStateFlow(ROOT_TAB_KEY, RootTab.MONEY)
                                ?.collectAsStateWithLifecycle()?.value ?: RootTab.MONEY
                            val planningLimitedTabs = planningLimitedTabs(
                                dashboardHandle?.getStateFlow(PLANNING_LIMITED_TABS_KEY, 0)
                                    ?.collectAsStateWithLifecycle()?.value ?: 0,
                            )
                            val rootTabRoute = if (currentRoute == ACCOUNTS_DASHBOARD_ROUTE) {
                                when (rootTab) {
                                    RootTab.MOVEMENTS -> MOVEMENTS_HISTORY_ROUTE
                                    RootTab.PLANNING -> PLANNING_ROUTE
                                    RootTab.ANALYSIS -> ANALYSIS_ROUTE
                                    else -> ACCOUNTS_DASHBOARD_ROUTE
                                }
                            } else {
                                currentRoute
                            }

                            val isRootDestination = currentRoute == ACCOUNTS_DASHBOARD_ROUTE ||
                                currentRoute == MOVEMENTS_HISTORY_PATTERN ||
                                currentRoute == MOVEMENTS_HISTORY_ROUTE ||
                                currentRoute?.startsWith("movements/history") == true

                            // Wait for auth/onboarding and the local lock before presenting private data.
                            LaunchedEffect(pendingReceiptUri, currentRoute, accessState, lockState) {
                                val uri = pendingReceiptUri
                                val canOpenReceipt = isRootDestination || currentRoute?.startsWith("receipts") == true
                                if (uri != null && canOpenReceipt && accessState is LocalAccess.Available &&
                                    lockState != LocalLockState.LOCKED
                                ) {
                                    navController.navigateToReceiptImport(uri)
                                    pendingReceiptUri = null
                                }
                            }

                            // Draft the notice's question only after unlocking the matching account.
                            val noticeCurtain by sessionEntryCurtain.state.collectAsStateWithLifecycle()
                            LaunchedEffect(pendingCamayocNotice, currentRoute, accessState, lockState, noticeCurtain) {
                                val notice = pendingCamayocNotice ?: return@LaunchedEffect
                                val access = accessState as? LocalAccess.Available ?: return@LaunchedEffect
                                val route = currentRoute ?: return@LaunchedEffect
                                if (lockState == LocalLockState.LOCKED || noticeCurtain != null ||
                                    route.startsWith("auth") || route.startsWith("setup") || route.startsWith("onboarding")
                                ) return@LaunchedEffect
                                pendingCamayocNotice = null
                                if (notice.owner == access.userId) navController.navigateToCamayocNotice(notice.question)
                            }

                            // A widget tap lands on its screen once the session is open and unlocked.
                            val entryCurtain by sessionEntryCurtain.state.collectAsStateWithLifecycle()
                            LaunchedEffect(pendingWidgetTarget, currentRoute, accessState, lockState, entryCurtain) {
                                val target = pendingWidgetTarget
                                val route = currentRoute
                                if (target != null && route != null && accessState is LocalAccess.Available &&
                                    (lockState == LocalLockState.UNLOCKED || lockState == LocalLockState.DISABLED) && entryCurtain == null &&
                                    !route.startsWith("auth") && !route.startsWith("setup") && !route.startsWith("onboarding")
                                ) {
                                    navController.openWidgetTarget(target)
                                    pendingWidgetTarget = null
                                }
                            }

                            val isUserAuthenticated = accessState is LocalAccess.Available || accessState is LocalAccess.Protected
                            val shouldShowBottomBar = isRootDestination && isUserAuthenticated

                            var showMovementEntry by rememberSaveable { mutableStateOf(false) }
                            var showPlanningCreate by rememberSaveable { mutableStateOf(false) }
                            var showRecurrenceForm by rememberSaveable(navBackStackEntry) { mutableStateOf(false) }
                            val movementSnackbar = remember { SnackbarHostState() }
                            val undoTextMovement by textMovementViewModel.undo.collectAsStateWithLifecycle()
                            val undoTextMovementFailed by textMovementViewModel.undoFailed.collectAsStateWithLifecycle()
                            val savedOne = stringResource(R.string.text_movement_saved)
                            val savedSeveral = stringResource(R.string.text_movement_saved_multiple)
                            val undoLabel = stringResource(R.string.text_movement_undo)
                            val undoTextReason = stringResource(R.string.text_movement_undo_reason)
                            val undoVoiceReason = stringResource(R.string.voice_movement_undo_reason)
                            val undoError = stringResource(R.string.text_movement_undo_error)
                            val openMovementForm = {
                                if (rootTabRoute == ANALYSIS_ROUTE) navController.selectRootTab(RootTab.MONEY)
                                navController.currentBackStackEntry?.savedStateHandle?.set("open_register_movement", true)
                            }
                            val openMovementEntry = { voice: Boolean ->
                                showMovementEntry = false
                                textMovementViewModel.discard()
                                navController.navigate("$TEXT_MOVEMENT_ROUTE?voice=$voice") { launchSingleTop = true }
                            }
                            LaunchedEffect(undoTextMovement, accessState) {
                                val notice = undoTextMovement ?: return@LaunchedEffect
                                if ((accessState as? LocalAccess.Available)?.userId != notice.owner) return@LaunchedEffect
                                if (navController.currentDestination?.route == TEXT_MOVEMENT_PATTERN) {
                                    navController.popBackStack()
                                    navController.selectRootTab(RootTab.MOVEMENTS)
                                }
                                val message = if (notice.ids.size == 1) savedOne else savedSeveral
                                if (movementSnackbar.showSnackbar(message, undoLabel, duration = SnackbarDuration.Indefinite) == SnackbarResult.ActionPerformed) {
                                    val reason = if (notice.captureSource == com.kipu.app.feature.movements.domain.model.MovementSource.VOICE) undoVoiceReason else undoTextReason
                                    textMovementViewModel.undoSave(notice, reason)
                                }
                            }
                            LaunchedEffect(undoTextMovementFailed) {
                                if (undoTextMovementFailed) {
                                    movementSnackbar.showSnackbar(undoError)
                                    textMovementViewModel.clearUndoError()
                                }
                            }
                            LaunchedEffect(shouldShowBottomBar, accessState) {
                                if (!shouldShowBottomBar || accessState !is LocalAccess.Available) showMovementEntry = false
                            }
                            LaunchedEffect(shouldShowBottomBar, accessState, rootTabRoute) {
                                if (!shouldShowBottomBar || accessState !is LocalAccess.Available || rootTabRoute != PLANNING_ROUTE) {
                                    showPlanningCreate = false
                                }
                            }

                            var barHeightPx by remember { mutableStateOf(0) }
                            val barHeightDp = with(LocalDensity.current) { barHeightPx.toDp() }
                            val menuOpen = showMovementEntry || showPlanningCreate
                            Scaffold(
                                snackbarHost = { SnackbarHost(movementSnackbar) },
                                modifier = Modifier.fillMaxSize(),
                                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                                bottomBar = {
                                    if (shouldShowBottomBar) {
                                        KipuNavigationBar(
                                            modifier = Modifier.onSizeChanged { barHeightPx = it.height },
                                            registerExpanded = menuOpen,
                                            currentRoute = rootTabRoute,
                                            onNavigateToDinero = { navController.selectRootTab(RootTab.MONEY) },
                                            onNavigateToMovimientos = { navController.selectRootTab(RootTab.MOVEMENTS) },
                                            onNavigateToPlanificacion = { navController.selectRootTab(RootTab.PLANNING) },
                                            onNavigateToAnalisis = { navController.selectRootTab(RootTab.ANALYSIS) },
                                            registerContentDescription = if (rootTabRoute == PLANNING_ROUTE) "Crear" else null,
                                            onRegisterLongClick = if (
                                                !menuOpen && rootTabRoute != PLANNING_ROUTE && accessState is LocalAccess.Available
                                            ) ({ openMovementEntry(true) }) else null,
                                            onRegisterClick = {
                                                if (menuOpen) {
                                                    showMovementEntry = false
                                                    showPlanningCreate = false
                                                } else if (accessState is LocalAccess.Available) {
                                                    if (rootTabRoute == PLANNING_ROUTE) {
                                                        showPlanningCreate = true
                                                    } else {
                                                        showMovementEntry = true
                                                    }
                                                }
                                            },
                                        )
                                    }
                                },
                            ) { innerPadding ->
                                val reducedMotion = rememberReducedMotionEnabled()
                                val navigationOffset = with(LocalDensity.current) { 24.dp.roundToPx() }
                                // Keep this as a getter: root-tab click handlers update selection
                                // immediately before navigating back to the retained dashboard.
                                // A captured Boolean would still describe the outgoing debt tab
                                // while NavHost chooses the incoming transition.
                                val selectedDashboardTabForMotion = {
                                    navController.dashboardEntryOrNull()?.savedStateHandle?.get<Int>(ROOT_TAB_KEY) ?: RootTab.MONEY
                                }
                                // Root tabs keep their short lateral shift. Every other push/pop slides the whole screen:
                                // forward enters from the right over the previous one, back (arrow, button
                                // or gesture) pushes it out to the right revealing the previous screen.
                                val rootTabSpec = tween<IntOffset>(KipuMotionTokens.RootTabSwitchMillis, easing = KipuEasingTokens.Standard)
                                val stackSpec = tween<IntOffset>(KipuMotionTokens.NavStackMillis, easing = KipuEasingTokens.Standard)
                                val stackFadeSpec = tween<Float>(KipuMotionTokens.NavStackMillis, easing = KipuEasingTokens.Standard)
                                val rootFadeSpec = tween<Float>(KipuMotionTokens.RootTabSwitchMillis, easing = KipuEasingTokens.Standard)
                                fun AnimatedContentTransitionScope<NavBackStackEntry>.isRootSwitch() = RootTabMotion.isRootTransition(
                                    initialState.destination.route,
                                    targetState.destination.route,
                                    selectedDashboardTabForMotion(),
                                )
                                fun AnimatedContentTransitionScope<NavBackStackEntry>.rootForward() = RootTabMotion.isForward(
                                    initialState.destination.route,
                                    targetState.destination.route,
                                    selectedDashboardTabForMotion(),
                                )
                                fun AnimatedContentTransitionScope<NavBackStackEntry>.rootEnter(): EnterTransition {
                                    val offset = if (rootForward()) navigationOffset else -navigationOffset
                                    return slideInHorizontally(rootTabSpec) { offset } + fadeIn(rootFadeSpec)
                                }
                                fun AnimatedContentTransitionScope<NavBackStackEntry>.rootExit(): ExitTransition {
                                    val offset = if (rootForward()) -navigationOffset else navigationOffset
                                    return slideOutHorizontally(rootTabSpec) { offset } + fadeOut(rootFadeSpec)
                                }
                                val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
                                    when {
                                        reducedMotion -> EnterTransition.None
                                        isRootSwitch() -> rootEnter()
                                        isTopLevelRoute(targetState.destination.route) -> fadeIn(
                                            animationSpec = tween(KipuMotionTokens.TopLevelMillis, easing = KipuEasingTokens.Decelerate),
                                        )
                                        else -> slideInHorizontally(stackSpec) { it }
                                    }
                                }
                                val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
                                    when {
                                        reducedMotion -> ExitTransition.None
                                        isRootSwitch() -> rootExit()
                                        isTopLevelRoute(targetState.destination.route) -> fadeOut(
                                            animationSpec = tween(KipuMotionTokens.NavExitMillis, easing = KipuEasingTokens.Accelerate),
                                        )
                                        else -> slideOutHorizontally(stackSpec) { -it / 4 } + fadeOut(stackFadeSpec, targetAlpha = 0.6f)
                                    }
                                }
                                val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
                                    when {
                                        reducedMotion -> EnterTransition.None
                                        isRootSwitch() -> rootEnter()
                                        else -> slideInHorizontally(stackSpec) { -it / 4 } + fadeIn(stackFadeSpec, initialAlpha = 0.6f)
                                    }
                                }
                                val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
                                    when {
                                        reducedMotion -> ExitTransition.None
                                        isRootSwitch() -> rootExit()
                                        else -> slideOutHorizontally(stackSpec) { it }
                                    }
                                }
                                NavHost(
                                    navController = navController,
                                    startDestination = AUTH_START_ROUTE,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(innerPadding)
                                        .consumeWindowInsets(innerPadding),
                                    enterTransition = enter,
                                    exitTransition = exit,
                                    popEnterTransition = popEnter,
                                    popExitTransition = popExit,
                                    // The default predictive pop scales the outgoing screen down; the gesture
                                    // seeks the same slide as the in-app back arrow instead.
                                    predictivePopEnterTransition = { popEnter() },
                                    predictivePopExitTransition = { popExit() },
                                ) {
                                    composable(
                                        TEXT_MOVEMENT_PATTERN,
                                        arguments = listOf(
                                            navArgument("voice") { type = NavType.BoolType; defaultValue = false },
                                            navArgument("draft") {
                                                type = NavType.StringType
                                                nullable = true
                                                defaultValue = null
                                            },
                                        ),
                                    ) { entry ->
                                        LaunchedEffect(entry) {
                                            entry.arguments?.getString("draft")?.let(textMovementViewModel::openAssistantBatch)
                                        }
                                        QuickMovementTextScreen(
                                            viewModel = textMovementViewModel,
                                            startWithVoice = entry.arguments?.getBoolean("voice") == true,
                                            onClose = { navController.popBackStack() },
                                            onForm = {
                                                navController.popBackStack()
                                                val tab = navController.dashboardEntryOrNull()
                                                    ?.savedStateHandle?.get<Int>(ROOT_TAB_KEY)
                                                if (tab == RootTab.ANALYSIS) navController.selectRootTab(RootTab.MONEY)
                                                navController.currentBackStackEntry?.savedStateHandle?.set("open_register_movement", true)
                                            },
                                            onActionForm = { action, draftId ->
                                                navController.popBackStack()
                                                when (action) {
                                                    is ActionProposal.Transfer -> navController.navigateToManualMovement(draftId)
                                                    is ActionProposal.Goal -> navController.navigate(goalCreateDraftRoute(draftId))
                                                    is ActionProposal.Budget -> navController.navigate(budgetCreateDraftRoute(draftId))
                                                    is ActionProposal.Debt -> navController.navigate(debtOpeningDraftRoute(action.direction, draftId))
                                                    is ActionProposal.Subscription -> if (action.paidOn != null && !action.income) {
                                                        navController.navigateToManualMovement(draftId, expenseDraft = true)
                                                    } else navController.navigate(recurrenceCreateDraftRoute(draftId))
                                                    is ActionProposal.CreditInstallmentPurchase -> navController.navigateToManualMovement(draftId, expenseDraft = true)
                                                }
                                            },
                                        )
                                    }
                                    manualMovementDestination(navController, sessionCoordinator) { message ->
                                        scope.launch { movementSnackbar.showSnackbar(message) }
                                    }
                                    appDestinations(
                                        navController = navController,
                                        onAuthenticated = { event ->
                                            scope.launch {
                                                if (event.accountCreated) planOnboardingStore.markSetupPending(event.userId)
                                                val destination = postAuthDestination(event.userId) ?: AUTH_LOGIN_ROUTE
                                                if (destination == com.kipu.app.navigation.SETUP_GRAPH_ROUTE) sessionEntryCurtain.dismiss()
                                                navController.openReminderRoute(destination)
                                                if (destination != com.kipu.app.navigation.SETUP_GRAPH_ROUTE) pendingReminderRoute = null
                                                sessionEntryCurtain.expectDestination(
                                                    navController.currentDestination?.route ?: destination,
                                                )
                                            }
                                        },
                                        onSignOut = {
                                            navController.clearBackStack(ACCOUNTS_DASHBOARD_ROUTE)
                                            navController.clearBackStack(MOVEMENTS_HISTORY_PATTERN)
                                            navController.clearBackStack(MOVEMENTS_HISTORY_ROUTE)
                                            navController.navigate(AUTH_LOGIN_ROUTE) {
                                                popUpTo(0) { inclusive = true }
                                            }
                                        },
                                    )
                                }
                            }

                            if (showMovementEntry && shouldShowBottomBar && accessState is LocalAccess.Available && lockState != LocalLockState.LOCKED) {
                                MovementEntrySheet(
                                    barHeight = barHeightDp,
                                    onDismiss = { showMovementEntry = false },
                                    onVoice = { openMovementEntry(true) },
                                    onWrite = { openMovementEntry(false) },
                                    onRecurrence = {
                                        showMovementEntry = false
                                        showRecurrenceForm = true
                                    },
                                    onForm = {
                                        showMovementEntry = false
                                        openMovementForm()
                                    },
                                )
                            }

                            if (showPlanningCreate && shouldShowBottomBar && accessState is LocalAccess.Available && lockState != LocalLockState.LOCKED) {
                                com.kipu.app.navigation.PlanningCreateSheet(
                                    barHeight = barHeightDp,
                                    limitedTabs = planningLimitedTabs,
                                    onSeePlans = {
                                        showPlanningCreate = false
                                        navController.navigate(PLAN_PURCHASE_ROUTE) { launchSingleTop = true }
                                    },
                                    onDismiss = { showPlanningCreate = false },
                                    onSelect = { tab ->
                                        showPlanningCreate = false
                                        navController.currentBackStackEntry?.savedStateHandle?.let { handle ->
                                            handle[PLANNING_TAB_KEY] = tab.ordinal
                                            handle[PLANNING_CREATE_REQUEST_KEY] = true
                                        }
                                    },
                                    onCreateRecurrence = {
                                        showPlanningCreate = false
                                        showRecurrenceForm = true
                                    },
                                    onManageRecurrences = {
                                        showPlanningCreate = false
                                        navController.navigate("recurrences") { launchSingleTop = true }
                                    },
                                )
                            }

                            val recurrenceSource = navBackStackEntry
                            if (showRecurrenceForm && recurrenceSource != null && shouldShowBottomBar &&
                                accessState is LocalAccess.Available && lockState != LocalLockState.LOCKED
                            ) {
                                RecurrenceRegistrationSheet(
                                    viewModel = hiltViewModel(recurrenceSource, key = "recurrence-registration"),
                                    formOptions = hiltViewModel(recurrenceSource, key = "recurrence-form-options"),
                                    onDismiss = { showRecurrenceForm = false },
                                    onSaved = {
                                        showRecurrenceForm = false
                                        scope.launch {
                                            val result = movementSnackbar.showSnackbar(
                                                "Suscripción guardada",
                                                actionLabel = "Ver",
                                                duration = SnackbarDuration.Short,
                                            )
                                            if (result == SnackbarResult.ActionPerformed &&
                                                navController.currentBackStackEntry == recurrenceSource
                                            ) {
                                                navController.navigate("recurrences") { launchSingleTop = true }
                                            }
                                        }
                                    },
                                )
                            }

                            // Covers the first load after a sign-in; the lock screen still goes above it.
                            SessionEntryCurtainHost(sessionEntryCurtain, currentRoute, ACCOUNTS_DASHBOARD_ROUTE)

                            if (lockState != LocalLockState.LOCKED && accessState is LocalAccess.Protected) {
                                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.surface))
                            }
                            if (lockState == LocalLockState.LOCKED) {
                                LockScreenOverlay(
                                    gateway = localAuthenticatorGateway,
                                    pinCredentials = kipuPinCredentials,
                                    ownerId = when (val access = accessState) {
                                        is LocalAccess.Protected -> access.userId
                                        is LocalAccess.Available -> access.userId
                                        else -> null
                                    },
                                    onUnlockSuccess = { localLockCoordinator.unlock() },
                                    onSignOutRequested = {
                                        scope.launch {
                                            authRepository.signOut(explicit = true)
                                            navController.clearBackStack(ACCOUNTS_DASHBOARD_ROUTE)
                                            navController.clearBackStack(MOVEMENTS_HISTORY_PATTERN)
                                            navController.clearBackStack(MOVEMENTS_HISTORY_ROUTE)
                                            navController.navigate(AUTH_LOGIN_ROUTE) {
                                                popUpTo(0) { inclusive = true }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CamayocNoticeTap.consume(intent)?.let { pendingCamayocNotice = it }
        widgetTarget(intent)?.let { pendingWidgetTarget = it }
        pendingDeepLink = intent.data?.takeUnless { widgetTarget(intent) != null }?.let { authDeepLinkHandler.handleDeepLink(it) }
        pendingReminderRoute = reminderRoute(intent)
        sharedReceiptUri(intent)?.let { pendingReceiptUri = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending_widget_target", pendingWidgetTarget)
        outState.putString("pending_receipt_uri", pendingReceiptUri)
        pendingCamayocNotice?.save(outState)
        super.onSaveInstanceState(outState)
    }

    private fun sharedReceiptUri(intent: Intent?): String? {
        val uri = ReceiptShareIntent.imageUri(intent)?.toString()
        if (intent?.action == Intent.ACTION_SEND && uri == null) {
            android.widget.Toast.makeText(this,
                "Comparte una sola imagen legible de Yape. También puedes registrar el movimiento manualmente.",
                android.widget.Toast.LENGTH_LONG).show()
        }
        return uri
    }

    private suspend fun postAuthDestination(rawUserId: String): String? {
        val userId = runCatching { UUID.fromString(rawUserId) }.getOrNull() ?: return null
        return com.kipu.app.navigation.resolvePostAuthDestination(pendingReminderRoute, planOnboardingStore.isPending(rawUserId),
            setupPending = planOnboardingStore.isSetupPending(rawUserId)) {
            (planPreferencesDao.findPreference(userId) != null).also { hasPreference ->
                if (hasPreference) planOnboardingStore.completed(rawUserId)
            }
        }
    }
}


/** `kipu://widget/<target>[/<id>]`, the links the home screen widgets open; null for any other intent. */
private fun widgetTarget(intent: Intent?): String? {
    val uri = intent?.data ?: return null
    if (uri.scheme != "kipu" || uri.host != "widget") return null
    return uri.pathSegments.joinToString("/").takeIf { it.isNotBlank() }
}

private fun NavController.openWidgetTarget(target: String) {
    if (openCamayocWidgetTarget(target)) return
    val parts = target.split("/")
    val id = parts.getOrNull(1)?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }
    when (parts.first()) {
        "money" -> selectRootTab(RootTab.MONEY)
        "movements" -> selectRootTab(RootTab.MOVEMENTS)
        "analysis" -> selectRootTab(RootTab.ANALYSIS)
        "goals" -> navigateToPlanning(PlanningTab.GOALS)
        "budgets" -> navigateToPlanning(PlanningTab.BUDGETS)
        "debts" -> navigateToPlanning(PlanningTab.DEBTS)
        "register" -> {
            selectRootTab(RootTab.MONEY)
            dashboardEntryOrNull()?.savedStateHandle?.set("open_register_movement", true)
        }
        "calendar" -> { selectRootTab(RootTab.MONEY); navigateToCalendar() }
        "dues" -> { selectRootTab(RootTab.MONEY); navigateToUpcomingDues() }
        "capture" -> { selectRootTab(RootTab.MONEY); navigateToCaptureInbox() }
        "goal" -> { selectRootTab(RootTab.MONEY); if (id != null) navigateToGoal(id) else navigateToPlanning(PlanningTab.GOALS) }
        "budget" -> { selectRootTab(RootTab.MONEY); if (id != null) navigateToBudget(id) else navigateToPlanning(PlanningTab.BUDGETS) }
        "debt" -> { selectRootTab(RootTab.MONEY); if (id != null) navigateToDebtDetail(id) else navigateToPlanning(PlanningTab.DEBTS) }
        "card" -> { selectRootTab(RootTab.MONEY); if (id != null) navigateToCardDetail(id) else selectRootTab(RootTab.MONEY) }
        "account" -> { selectRootTab(RootTab.MONEY); if (id != null) navigateToAccountDetail(id) }
        else -> selectRootTab(RootTab.MONEY)
    }
}

private fun reminderRoute(intent: Intent?): String? {
    val uri = intent?.data ?: return null
    if (uri.scheme != "kipu") return null
    val segments = uri.pathSegments
    return when (uri.host) {
        "debts" -> {
            if (segments.size != 2 || segments.firstOrNull() != "detail") return null
            runCatching { UUID.fromString(segments[1]).toString() }.getOrNull()?.let { "debts/detail/$it" }
        }
        // Financial alert notifications open the center on top of the dashboard so back returns home.
        "notifications" -> NOTIFICATION_CENTER_ROUTE.takeIf { segments == listOf("center") }
        // HU-43 review notification: kipu://capture/candidate/{id}
        "capture" -> {
            if (segments.size != 2 || segments.firstOrNull() != "candidate") return null
            runCatching { UUID.fromString(segments[1]).toString() }.getOrNull()?.let { "capture/candidate/$it" }
        }
        else -> null
    }
}

private fun NavController.openReminderRoute(route: String) {
    if (route.startsWith("capture/candidate/")) {
        // Dashboard > inbox > candidate, so back walks out through the inbox.
        navigate(ACCOUNTS_DASHBOARD_ROUTE) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
        navigate("capture/inbox") { launchSingleTop = true }
        navigate(route) { launchSingleTop = true }
    } else if (route == NOTIFICATION_CENTER_ROUTE) {
        navigate(ACCOUNTS_DASHBOARD_ROUTE) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
        navigate(route) { launchSingleTop = true }
    } else {
        navigate(route) {
            popUpTo(0) { inclusive = true }
            launchSingleTop = true
        }
    }
}

private fun isTopLevelRoute(route: String?): Boolean {
    if (route == null) return false
    return route == ACCOUNTS_DASHBOARD_ROUTE ||
        route == MOVEMENTS_HISTORY_PATTERN ||
        route == MOVEMENTS_HISTORY_ROUTE ||
        route.startsWith("movements/history")
}
