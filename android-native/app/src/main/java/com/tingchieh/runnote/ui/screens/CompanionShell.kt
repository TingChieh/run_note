package com.tingchieh.runnote.ui.screens

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tingchieh.runnote.R
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.cache.accountKeyOf
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.FlushResult
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.TreadmillPhase
import com.tingchieh.runnote.ui.appearance.AppearanceRoute
import com.tingchieh.runnote.ui.appearance.formatAppearanceSummary
import com.tingchieh.runnote.ui.companion.ActivitiesViewModel
import com.tingchieh.runnote.ui.companion.ActivityDetailViewModel
import com.tingchieh.runnote.ui.companion.DashboardViewModel
import com.tingchieh.runnote.ui.companion.FootprintsViewModel
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.OfflineSupport
import com.tingchieh.runnote.ui.companion.SyncViewModel
import com.tingchieh.runnote.ui.components.AvatarBitmapMemoryCache
import com.tingchieh.runnote.ui.components.RunNoteMotionSpecs
import com.tingchieh.runnote.ui.components.formatSyncTime
import com.tingchieh.runnote.ui.daily.DAILY_PRIVACY_SUMMARY
import com.tingchieh.runnote.ui.daily.DailyHealthRoute
import com.tingchieh.runnote.ui.daily.DailyHealthSupport
import com.tingchieh.runnote.ui.daily.WellbeingRetryEffects
import com.tingchieh.runnote.ui.goals.GoalsScreen
import com.tingchieh.runnote.ui.goals.GoalsViewModel
import com.tingchieh.runnote.ui.goals.goalsSummaryText
import com.tingchieh.runnote.ui.health.HealthPrivacySheet
import com.tingchieh.runnote.ui.health.HealthRoute
import com.tingchieh.runnote.ui.health.openHealthSettings
import com.tingchieh.runnote.ui.medications.MedicationsRoute
import com.tingchieh.runnote.ui.navigation.LocalRunNoteStandardContentPadding
import com.tingchieh.runnote.ui.navigation.RunNoteNavDestination
import com.tingchieh.runnote.ui.navigation.RunNotePrimaryFabState
import com.tingchieh.runnote.ui.navigation.RunNoteScaffold
import com.tingchieh.runnote.ui.navigation.RunNoteTopBarAction
import com.tingchieh.runnote.ui.navigation.RunNoteTopBarConfig
import com.tingchieh.runnote.ui.navigation.RunNoteTopBarGlassIconButton
import com.tingchieh.runnote.ui.profile.ProfileRoute
import com.tingchieh.runnote.ui.profile.ProfileSection
import com.tingchieh.runnote.ui.recording.RecordRoute
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.recording.activeSessionFor
import com.tingchieh.runnote.ui.recording.activeTreadmillSessionFor
import com.tingchieh.runnote.ui.recording.formatElapsed
import com.tingchieh.runnote.ui.recording.formatKm
import com.tingchieh.runnote.ui.report.WellbeingReportRoute
import com.tingchieh.runnote.ui.server.ServerSettingsRoute
import com.tingchieh.runnote.ui.server.ServerSettingsSupport
import com.tingchieh.runnote.ui.shoes.ShoeDetailScreen
import com.tingchieh.runnote.ui.shoes.ShoeDetailState
import com.tingchieh.runnote.ui.shoes.ShoeEditSheet
import com.tingchieh.runnote.ui.shoes.ShoesScreen
import com.tingchieh.runnote.ui.shoes.ShoesViewModel
import com.tingchieh.runnote.ui.strength.StrengthDetailScreen
import com.tingchieh.runnote.ui.strength.StrengthDetailState
import com.tingchieh.runnote.ui.strength.StrengthEditorScreen
import com.tingchieh.runnote.ui.strength.StrengthListActions
import com.tingchieh.runnote.ui.strength.StrengthPendingScreen
import com.tingchieh.runnote.ui.strength.StrengthTemplateSheet
import com.tingchieh.runnote.ui.strength.StrengthRetryEffects
import com.tingchieh.runnote.ui.strength.StrengthScreen
import com.tingchieh.runnote.ui.strength.StrengthSupport
import com.tingchieh.runnote.ui.strength.StrengthViewModel
import com.tingchieh.runnote.ui.strength.strengthSummaryText
import com.tingchieh.runnote.ui.shoes.shoesSummaryText
import com.tingchieh.runnote.ui.theme.AppearancePreferenceStore
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.trends.WellbeingTrendsRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

@Composable
private fun StandardShellInset(
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val padding = LocalRunNoteStandardContentPadding.current
    Box(
        modifier = if (enabled) {
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
        } else {
            Modifier.fillMaxSize()
        },
        content = content,
    )
}

enum class CompanionTab(
    val route: String,
    val label: String,
    @DrawableRes val iconRes: Int,
    val testTag: String,
) {
    Dashboard("dashboard", "今天", R.drawable.ic_rn_home, "nav_tab_dashboard"),
    Activities("activities", "记录", R.drawable.ic_rn_calendar_list, "nav_tab_activities"),
    Health("health", "健康", R.drawable.ic_rn_health, "nav_tab_health"),
    Account("account", "我的", R.drawable.ic_rn_user, "nav_tab_account"),
}

private const val ROUTE_ACTIVITY_DETAIL = "activity/{activityId}"
private const val ARG_ACTIVITY_ID = "activityId"
private const val ROUTE_FOOTPRINTS = "footprints"
private const val ARG_MEDICATIONS_DATE = "date"
private const val ROUTE_MEDICATIONS = "health/medications?$ARG_MEDICATIONS_DATE={$ARG_MEDICATIONS_DATE}"
private const val ROUTE_TRENDS = "health/trends"
private const val ROUTE_REPORT = "health/report"
private const val ROUTE_RECORD = "record"
private const val ROUTE_SERVER = "server"
private const val ROUTE_APPEARANCE = "appearance"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_USERNAME = "profile/username"
private const val ROUTE_PASSWORD = "profile/password"
private const val ROUTE_GOALS = "goals"
private const val ROUTE_SHOES = "shoes"
private const val ARG_SHOE_ID = "shoeId"
private const val ROUTE_SHOE_DETAIL = "shoes/{$ARG_SHOE_ID}"
private const val ROUTE_STRENGTH = "strength"
private const val ROUTE_STRENGTH_NEW = "strength/new"
private const val ARG_STRENGTH_WORKOUT_ID = "strengthWorkoutId"
private const val ROUTE_STRENGTH_WORKOUT = "strength/workout/{$ARG_STRENGTH_WORKOUT_ID}"
private const val ARG_STRENGTH_PENDING_KEY = "strengthPendingKey"
private const val ROUTE_STRENGTH_PENDING = "strength/pending/{$ARG_STRENGTH_PENDING_KEY}"
private val STRENGTH_ROUTES: Set<String> = setOf(ROUTE_STRENGTH, ROUTE_STRENGTH_NEW, ROUTE_STRENGTH_WORKOUT, ROUTE_STRENGTH_PENDING)

private val TOP_LEVEL_ROUTES: Set<String> = CompanionTab.entries.mapTo(mutableSetOf()) { it.route }
private val CONTAINER_TRANSFORM_ROUTES: Set<String> = setOf(ROUTE_FOOTPRINTS, ROUTE_RECORD)

private fun topLevelTabIndex(route: String?): Int =
    CompanionTab.entries.indexOfFirst { it.route == route }

@Composable
fun CompanionShell(
    authState: AuthUiState.Authenticated,
    repository: CompanionRepository,
    onRefreshSession: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    sessionViewModelStoreOwner: ViewModelStoreOwner? = null,
    navController: NavHostController = rememberNavController(),
    offlineSupport: OfflineSupport? = null,
    healthDataSource: HealthDataSource? = null,
    recordingSupport: RecordingSupport? = null,
    openRecordingRequest: Int = 0,
    serverSettings: ServerSettingsSupport? = null,
    onSwitchServer: (String?) -> Boolean = { false },
    dailyHealthSupport: DailyHealthSupport? = null,
    strengthSupport: StrengthSupport? = null,
    appearanceStore: AppearancePreferenceStore? = null,
    onProfileUpdated: (MobileUser) -> Unit = {},
    onPasswordChanged: () -> Unit = {},
    dashboardClock: Clock = Clock.systemDefaultZone(),
) {
    val fixed = RunNoteTheme.fixed
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isPushedRoute = currentRoute == ROUTE_ACTIVITY_DETAIL || currentRoute == ROUTE_FOOTPRINTS ||
        currentRoute == ROUTE_MEDICATIONS || currentRoute == ROUTE_TRENDS ||
        currentRoute == ROUTE_REPORT || currentRoute == ROUTE_RECORD || currentRoute == ROUTE_SERVER ||
        currentRoute == ROUTE_APPEARANCE || currentRoute == ROUTE_PROFILE ||
        currentRoute == ROUTE_USERNAME || currentRoute == ROUTE_PASSWORD ||
        currentRoute == ROUTE_GOALS || currentRoute == ROUTE_SHOES || currentRoute == ROUTE_SHOE_DETAIL ||
        currentRoute in STRENGTH_ROUTES
    val isFullScreenRecord = currentRoute == ROUTE_RECORD

    // Scope all companion ViewModels to the authenticated session store (owned by AuthViewModel
    // in production, or a local disposable store in standalone tests) so logout / expiration
    // clears all state and cancels in-flight coroutines immediately.
    val localFallbackStoreOwner = remember(authState.authSessionEpoch, authState.session.serverUrl, authState.session.user.id) {
        if (sessionViewModelStoreOwner == null) {
            object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = ViewModelStore()
            }
        } else {
            null
        }
    }
    if (localFallbackStoreOwner != null) {
        DisposableEffect(localFallbackStoreOwner) {
            onDispose { localFallbackStoreOwner.viewModelStore.clear() }
        }
    }
    val activeStoreOwner = sessionViewModelStoreOwner ?: requireNotNull(localFallbackStoreOwner)

    val healthAvailable = healthDataSource != null || dailyHealthSupport != null
    val sessionKey = "${authState.authSessionEpoch}|${authState.session.serverUrl}|${authState.session.user.id}"
    DisposableEffect(sessionKey) {
        onDispose { AvatarBitmapMemoryCache.clear() }
    }
    val dashboardVm: DashboardViewModel = viewModel(
        viewModelStoreOwner = activeStoreOwner,
        key = "dashboard_$sessionKey",
        factory = DashboardViewModel.factory(
            repository = repository,
            timezoneId = authState.session.user.timezone,
            healthDataSource = healthDataSource,
            healthAvailable = healthAvailable,
            clock = dashboardClock,
        ),
    )
    val dashboardState by dashboardVm.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(authState.session.user.timezone) {
        dashboardVm.updateTimezone(authState.session.user.timezone)
    }
    val activitiesVm: ActivitiesViewModel = viewModel(
        viewModelStoreOwner = activeStoreOwner,
        key = "activities_$sessionKey",
        factory = ActivitiesViewModel.factory(
            repository = repository,
            timezoneId = authState.session.user.timezone,
            clock = dashboardClock,
        ),
    )
    val activitiesState by activitiesVm.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(authState.session.user.timezone) {
        activitiesVm.updateTimezone(authState.session.user.timezone)
    }
    val goalsVm: GoalsViewModel = viewModel(
        viewModelStoreOwner = activeStoreOwner,
        key = "goals_$sessionKey",
        factory = GoalsViewModel.factory(repository, onWeeklyGoalSaved = dashboardVm::applySavedWeeklyGoal),
    )
    val goalsState by goalsVm.uiState.collectAsStateWithLifecycle()
    val shoesVm: ShoesViewModel = viewModel(
        viewModelStoreOwner = activeStoreOwner,
        key = "shoes_$sessionKey",
        factory = ShoesViewModel.factory(repository),
    )
    val shoesState by shoesVm.uiState.collectAsStateWithLifecycle()
    var showActivitiesFilterSheet by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var detailTitle by remember(sessionKey) { mutableStateOf<String?>(null) }
    var detailHasContent by remember(sessionKey) { mutableStateOf(false) }
    var detailFullScreenMap by remember(sessionKey) { mutableStateOf(false) }
    var detailHasUnsavedEdit by remember(sessionKey) { mutableStateOf(false) }
    var detailMoreMenuExpanded by remember(sessionKey) { mutableStateOf(false) }
    var detailEditTrigger by remember(sessionKey) { mutableIntStateOf(0) }
    var detailDeleteTrigger by remember(sessionKey) { mutableIntStateOf(0) }
    var detailBackRequestTrigger by remember(sessionKey) { mutableIntStateOf(0) }
    var medicationsEditorOpen by remember(sessionKey) { mutableStateOf(false) }
    var medicationsCloseEditorTrigger by remember(sessionKey) { mutableIntStateOf(0) }
    var healthMenuExpanded by remember(sessionKey) { mutableStateOf(false) }
    var showHealthExplanation by rememberSaveable(sessionKey) { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(currentRoute) {
        if (currentRoute != ROUTE_ACTIVITY_DETAIL) {
            detailTitle = null
            detailHasContent = false
            detailFullScreenMap = false
            detailHasUnsavedEdit = false
            detailMoreMenuExpanded = false
        }
        if (currentRoute != ROUTE_MEDICATIONS) {
            medicationsEditorOpen = false
        }
    }
    val isFullScreenContent = isFullScreenRecord || (currentRoute == ROUTE_ACTIVITY_DETAIL && detailFullScreenMap)
    val footprintsVm: FootprintsViewModel = viewModel(
        viewModelStoreOwner = activeStoreOwner,
        key = "footprints_$sessionKey",
        factory = FootprintsViewModel.factory(repository),
    )

    val syncVm: SyncViewModel? = offlineSupport?.let { support ->
        viewModel(
            viewModelStoreOwner = activeStoreOwner,
            key = "sync_$sessionKey",
            factory = SyncViewModel.factory(support.sync),
        )
    }
    val syncState = syncVm?.uiState?.collectAsStateWithLifecycle()?.value
    val servingCache = offlineSupport?.servingCache?.collectAsStateWithLifecycle()?.value ?: false
    val requestSync: () -> Unit = { syncVm?.requestSync() }
    if (offlineSupport != null && syncVm != null) {
        // Foreground only: start on return, cancel on leaving, retry when a network appears.
        LifecycleEventEffect(Lifecycle.Event.ON_START) { syncVm.requestSync() }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { syncVm.onBackground() }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(offlineSupport, syncVm, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                offlineSupport.networkAvailable.collect { syncVm.requestSync() }
            }
        }
    }
    val revision = syncState?.revision ?: 0
    var appliedRevision by rememberSaveable(sessionKey) { mutableIntStateOf(0) }
    LaunchedEffect(revision) {
        if (revision > appliedRevision) {
            dashboardVm.refresh()
            activitiesVm.refresh()
            footprintsVm.refresh()
        }
        appliedRevision = revision
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val syncError = syncState?.errorMessage
    LaunchedEffect(syncError, isFullScreenRecord) {
        if (isFullScreenRecord) {
            snackbarHostState.currentSnackbarData?.dismiss()
            return@LaunchedEffect
        }
        if (syncError != null) {
            val result = snackbarHostState.showSnackbar(
                message = "同步失败：$syncError",
                actionLabel = "重试",
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                requestSync()
            }
        }
    }

    val isOnTodayRoute = currentRoute == null || currentRoute == CompanionTab.Dashboard.route
    LaunchedEffect(dashboardState.refreshErrorEvent, isOnTodayRoute, isFullScreenRecord) {
        val event = dashboardState.refreshErrorEvent ?: return@LaunchedEffect
        if (isFullScreenRecord || !isOnTodayRoute) {
            dashboardVm.dismissRefreshError(event.id)
            return@LaunchedEffect
        }
        val result = snackbarHostState.showSnackbar(
            message = event.message,
            actionLabel = "重试",
            duration = SnackbarDuration.Short,
        )
        dashboardVm.dismissRefreshError(event.id)
        if (result == SnackbarResult.ActionPerformed) {
            dashboardVm.refresh()
            requestSync()
        }
    }

    val isOnActivitiesRoute = currentRoute == CompanionTab.Activities.route
    LaunchedEffect(activitiesState.refreshErrorEvent, isOnActivitiesRoute, isFullScreenRecord) {
        val event = activitiesState.refreshErrorEvent ?: return@LaunchedEffect
        if (isFullScreenRecord || !isOnActivitiesRoute) {
            activitiesVm.dismissRefreshError(event.id)
            return@LaunchedEffect
        }
        val result = snackbarHostState.showSnackbar(
            message = event.message,
            actionLabel = "重试",
            duration = SnackbarDuration.Short,
        )
        activitiesVm.dismissRefreshError(event.id)
        if (result == SnackbarResult.ActionPerformed) {
            activitiesVm.refresh()
            requestSync()
        }
    }

    val visibleTabs = remember(healthAvailable) {
        if (healthAvailable) {
            CompanionTab.entries
        } else {
            CompanionTab.entries.filter { it != CompanionTab.Health }
        }
    }

    var dashboardScrollToTopTrigger by remember { mutableIntStateOf(0) }
    var activitiesScrollToTopTrigger by remember { mutableIntStateOf(0) }
    var healthScrollToTopTrigger by remember { mutableIntStateOf(0) }
    var accountScrollToTopTrigger by remember { mutableIntStateOf(0) }

    val navigateToTab: (CompanionTab) -> Unit = { tab ->
        val liveRoute = navController.currentDestination?.route ?: currentRoute
        if (liveRoute == tab.route) {
            when (tab) {
                CompanionTab.Dashboard -> dashboardScrollToTopTrigger++
                CompanionTab.Activities -> activitiesScrollToTopTrigger++
                CompanionTab.Health -> healthScrollToTopTrigger++
                CompanionTab.Account -> accountScrollToTopTrigger++
            }
        } else if (tab != CompanionTab.Health || healthAvailable) {
            navController.navigate(tab.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val openActivityDetail: (String) -> Unit = { activityId ->
        navController.navigate("activity/$activityId") {
            launchSingleTop = true
        }
    }

    val openFootprints: () -> Unit = {
        navController.navigate(ROUTE_FOOTPRINTS) {
            launchSingleTop = true
        }
    }

    val openHealth: (() -> Unit)? = if (healthAvailable) {
        { navigateToTab(CompanionTab.Health) }
    } else {
        null
    }

    val openServerSettings: (() -> Unit)? = serverSettings?.let {
        { navController.navigate(ROUTE_SERVER) { launchSingleTop = true } }
    }

    val openAppearance: (() -> Unit)? = appearanceStore?.let {
        { navController.navigate(ROUTE_APPEARANCE) { launchSingleTop = true } }
    }

    val openProfile: () -> Unit = {
        navController.navigate(ROUTE_PROFILE) { launchSingleTop = true }
    }

    val openUsername: () -> Unit = {
        navController.navigate(ROUTE_USERNAME) { launchSingleTop = true }
    }

    val openPassword: () -> Unit = {
        navController.navigate(ROUTE_PASSWORD) { launchSingleTop = true }
    }

    val openGoals: () -> Unit = {
        goalsVm.resetForm()
        navController.navigate(ROUTE_GOALS) { launchSingleTop = true }
    }

    val openShoes: () -> Unit = {
        shoesVm.resetForm()
        navController.navigate(ROUTE_SHOES) { launchSingleTop = true }
    }

    val appearancePreference = appearanceStore?.preference?.collectAsStateWithLifecycle()?.value

    val accountKey = remember(authState.session.serverUrl, authState.session.user.id) { accountKeyOf(authState.session) }
    val strengthViewModel: @Composable (StrengthSupport) -> StrengthViewModel = { support ->
        viewModel(
            viewModelStoreOwner = activeStoreOwner,
            key = "strength_$sessionKey",
            factory = StrengthViewModel.factory(accountKey, support, authState.session.user.timezone),
        )
    }
    val openStrength: (() -> Unit)? = strengthSupport?.let {
        { navController.navigate(ROUTE_STRENGTH) { launchSingleTop = true } }
    }
    val openRecord: (() -> Unit)? = recordingSupport?.let {
        { navController.navigate(ROUTE_RECORD) { launchSingleTop = true } }
    }
    val recordingSnapshot = recordingSupport?.controller?.state?.collectAsStateWithLifecycle()?.value
    val activeRecording = recordingSnapshot?.let { activeSessionFor(it, accountKey) }
    val uploadQueue = recordingSupport?.uploader?.state?.collectAsStateWithLifecycle()?.value
        ?.takeIf { it.accountKey == accountKey }
    val treadmillSnapshot = recordingSupport?.treadmill?.controller?.state?.collectAsStateWithLifecycle()?.value
    val activeTreadmill = treadmillSnapshot?.let { activeTreadmillSessionFor(it, accountKey) }
    val treadmillQueue = recordingSupport?.treadmill?.uploader?.state?.collectAsStateWithLifecycle()?.value
        ?.takeIf { it.accountKey == accountKey }
    val strengthQueue = strengthSupport?.uploader?.state?.collectAsStateWithLifecycle()?.value
        ?.takeIf { it.accountKey == accountKey }
    val anyRecordingActive = activeRecording != null || activeTreadmill != null
    val pendingUploadTotal: Int? = if (uploadQueue != null || treadmillQueue != null || strengthQueue != null) {
        (uploadQueue?.waitingCount ?: 0) + (treadmillQueue?.waitingCount ?: 0) + (strengthQueue?.waiting?.size ?: 0)
    } else {
        null
    }
    var treadmillNowElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(activeTreadmill?.sessionId, activeTreadmill?.phase) {
        if (activeTreadmill?.phase == TreadmillPhase.RECORDING) {
            while (true) {
                treadmillNowElapsedMs = SystemClock.elapsedRealtime()
                delay(1_000L - (treadmillNowElapsedMs % 1_000L).coerceIn(0L, 999L))
            }
        } else if (activeTreadmill != null) {
            treadmillNowElapsedMs = SystemClock.elapsedRealtime()
        }
    }
    if (strengthSupport != null) {
        StrengthRetryEffects(strengthSupport, accountKey)
    }
    if (dailyHealthSupport != null) {
        WellbeingRetryEffects(dailyHealthSupport, accountKey)
    }
    if (recordingSupport != null) {
        RecordingUploadEffects(
            support = recordingSupport,
            accountKey = accountKey,
            onUploadSucceeded = { syncVm?.requestSync() },
        )
        LaunchedEffect(openRecordingRequest) {
            if (openRecordingRequest > 0) openRecord?.invoke()
        }
    }

    val destinations = remember(visibleTabs) {
        visibleTabs.map { tab ->
            RunNoteNavDestination(
                route = tab.route,
                label = tab.label,
                iconRes = tab.iconRes,
                testTag = tab.testTag,
            )
        }
    }

    // StartRun appears on Today only (top bar pill on Compact, rail header otherwise); the live
    // recording pill stays visible across all top-level tabs and the pushed Footprints page.
    val supportsStartRunFab = currentRoute == CompanionTab.Dashboard.route
    val primaryFab: RunNotePrimaryFabState = when {
        openRecord == null -> RunNotePrimaryFabState.Hidden
        activeRecording != null && (!isPushedRoute || currentRoute == ROUTE_FOOTPRINTS) -> {
            val statusPrefix = if (activeRecording.phase == RecordingPhase.RECORDING) "● 记录中" else "‖ 记录已暂停"
            val railPrefix = if (activeRecording.phase == RecordingPhase.RECORDING) "● 记录中" else "‖ 已暂停"
            val km = formatKm(activeRecording.distanceM)
            RunNotePrimaryFabState.RecordingInProgress(
                text = "$statusPrefix · $km km · 返回",
                railShortText = "$railPrefix\n$km km",
                onClick = openRecord,
            )
        }
        activeTreadmill != null && (!isPushedRoute || currentRoute == ROUTE_FOOTPRINTS) -> {
            val statusPrefix = if (activeTreadmill.phase == TreadmillPhase.RECORDING) "● 跑步机" else "‖ 跑步机已暂停"
            val railPrefix = if (activeTreadmill.phase == TreadmillPhase.RECORDING) "● 跑步机" else "‖ 已暂停"
            val elapsed = formatElapsed(activeTreadmill.elapsedMs(treadmillNowElapsedMs))
            RunNotePrimaryFabState.RecordingInProgress(
                text = "$statusPrefix · $elapsed · 返回",
                railShortText = "$railPrefix\n$elapsed",
                onClick = openRecord,
            )
        }
        supportsStartRunFab -> RunNotePrimaryFabState.StartRun(onClick = openRecord)
        else -> RunNotePrimaryFabState.Hidden
    }

    val syncAction: RunNoteTopBarAction? = syncState?.let { state ->
        val isOffline = state.isOffline || servingCache
        when {
            state.isSyncing -> RunNoteTopBarAction(
                iconRes = R.drawable.ic_rn_refresh,
                contentDescription = "正在同步…",
                testTag = "shell_sync_action",
                tint = when {
                    state.errorMessage != null -> fixed.error
                    isOffline -> fixed.warning
                    else -> null
                },
                enabled = false,
                onClick = {},
                liveRegion = LiveRegionMode.Polite,
            )
            state.errorMessage != null -> RunNoteTopBarAction(
                iconRes = R.drawable.ic_rn_refresh,
                contentDescription = "同步失败：${state.errorMessage}，点按重试",
                testTag = "shell_sync_action",
                tint = fixed.error,
                enabled = true,
                onClick = requestSync,
                liveRegion = LiveRegionMode.Polite,
            )
            isOffline -> RunNoteTopBarAction(
                iconRes = R.drawable.ic_rn_cloud_off,
                contentDescription = "离线模式，显示本机缓存（上次同步：${formatSyncTime(state.lastSuccessAtMs)}），点按重新同步",
                testTag = "shell_sync_action",
                tint = fixed.warning,
                enabled = true,
                onClick = {
                    requestSync()
                    snackbarScope.launch {
                        val lastSync = formatSyncTime(state.lastSuccessAtMs)
                        val result = snackbarHostState.showSnackbar(
                            message = "离线模式 · 上次同步：$lastSync",
                            actionLabel = "重新同步",
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            requestSync()
                        }
                    }
                },
                liveRegion = LiveRegionMode.Polite,
            )
            else -> null
        }
    }

    val refreshAction: RunNoteTopBarAction? = when (currentRoute) {
        CompanionTab.Dashboard.route -> {
            if (syncAction == null) {
                RunNoteTopBarAction(
                    iconRes = R.drawable.ic_rn_refresh,
                    contentDescription = "刷新",
                    testTag = "shell_refresh_action",
                    onClick = {
                        dashboardVm.refresh()
                        requestSync()
                    },
                )
            } else {
                null
            }
        }
        CompanionTab.Activities.route -> {
            if (syncAction == null) {
                RunNoteTopBarAction(
                    iconRes = R.drawable.ic_rn_refresh,
                    contentDescription = "刷新",
                    testTag = "shell_refresh_action",
                    onClick = {
                        activitiesVm.refresh()
                        requestSync()
                    },
                )
            } else {
                null
            }
        }
        ROUTE_FOOTPRINTS -> {
            if (syncAction == null) {
                RunNoteTopBarAction(
                    iconRes = R.drawable.ic_rn_refresh,
                    contentDescription = "刷新",
                    testTag = "shell_refresh_action",
                    onClick = {
                        footprintsVm.refresh()
                        requestSync()
                    },
                )
            } else {
                null
            }
        }
        else -> null
    }

    val filterTopBarAction: RunNoteTopBarAction? = if (currentRoute == CompanionTab.Activities.route) {
        RunNoteTopBarAction(
            iconRes = R.drawable.ic_rn_filter,
            contentDescription = if (activitiesState.hasActiveFilter) "筛选（已启用筛选）" else "筛选",
            testTag = "records_filter_action",
            showBadge = activitiesState.hasActiveFilter,
            onClick = { showActivitiesFilterSheet = true },
            label = "筛选",
            emphasized = activitiesState.hasActiveFilter,
        )
    } else {
        null
    }

    val footprintsTopBarAction: RunNoteTopBarAction? = if (currentRoute == CompanionTab.Activities.route) {
        RunNoteTopBarAction(
            iconRes = R.drawable.ic_rn_map,
            contentDescription = "足迹地图",
            testTag = "records_footprints_action",
            onClick = openFootprints,
            label = "足迹",
        )
    } else {
        null
    }

    // The strength routes share one view model; its state drives their top bars and Snackbars.
    val strengthRouteVm = if (strengthSupport != null && currentRoute in STRENGTH_ROUTES) strengthViewModel(strengthSupport) else null
    val strengthRouteState = strengthRouteVm?.state?.collectAsStateWithLifecycle()?.value
    var strengthDetailMenuExpanded by remember(sessionKey, backStackEntry?.id) { mutableStateOf(false) }
    val strengthMessage = strengthRouteState?.message
    LaunchedEffect(strengthMessage) {
        if (strengthMessage != null) {
            strengthRouteVm?.consumeMessage()
            snackbarHostState.showSnackbar(message = strengthMessage, duration = SnackbarDuration.Short)
        }
    }

    val topBarConfig: RunNoteTopBarConfig? = when (currentRoute) {
        ROUTE_RECORD -> null
        ROUTE_ACTIVITY_DETAIL -> if (detailFullScreenMap) {
            null
        } else {
            RunNoteTopBarConfig(
                title = detailTitle ?: "活动详情",
                navigationBackTag = "activity_detail_back_button",
                onNavigateBack = {
                    if (detailHasUnsavedEdit) {
                        detailBackRequestTrigger++
                    } else {
                        navController.popBackStack()
                    }
                },
                overflowMenu = if (detailHasContent) {
                    {
                        val scheme = MaterialTheme.colorScheme
                        Box {
                            RunNoteTopBarGlassIconButton(
                                iconRes = R.drawable.ic_rn_more_vert,
                                contentDescription = "更多操作",
                                onClick = { detailMoreMenuExpanded = true },
                                modifier = Modifier.testTag("activity_detail_more_button"),
                            )
                            DropdownMenu(
                                expanded = detailMoreMenuExpanded,
                                onDismissRequest = { detailMoreMenuExpanded = false },
                                containerColor = scheme.surfaceContainerHigh,
                            ) {
                                DropdownMenuItem(
                                    text = { Text(text = "编辑", style = MaterialTheme.typography.bodyLarge) },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_rn_edit),
                                            contentDescription = null,
                                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                                        )
                                    },
                                    onClick = {
                                        detailMoreMenuExpanded = false
                                        detailEditTrigger++
                                    },
                                    modifier = Modifier.testTag("activity_detail_action_edit"),
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "删除",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = fixed.error,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_rn_delete),
                                            contentDescription = null,
                                            tint = fixed.error,
                                            modifier = Modifier.size(RunNoteTheme.iconSizes.control),
                                        )
                                    },
                                    onClick = {
                                        detailMoreMenuExpanded = false
                                        detailDeleteTrigger++
                                    },
                                    modifier = Modifier.testTag("activity_detail_action_delete"),
                                )
                            }
                        }
                    }
                } else {
                    null
                },
            )
        }
        // Footprints floats its own bar over the full-screen map.
        ROUTE_FOOTPRINTS -> null
        ROUTE_MEDICATIONS -> RunNoteTopBarConfig(
            title = "用药",
            navigationBackTag = "medications_back",
            onNavigateBack = {
                if (medicationsEditorOpen) {
                    medicationsCloseEditorTrigger++
                } else {
                    navController.popBackStack()
                }
            },
        )
        ROUTE_TRENDS -> RunNoteTopBarConfig(
            title = "趋势",
            navigationBackTag = "trends_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_REPORT -> RunNoteTopBarConfig(
            title = "总结",
            navigationBackTag = "report_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_SERVER -> RunNoteTopBarConfig(
            title = "服务器",
            navigationBackTag = "server_settings_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_APPEARANCE -> RunNoteTopBarConfig(
            title = "外观",
            navigationBackTag = "appearance_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_PROFILE -> RunNoteTopBarConfig(
            title = ProfileSection.BASIC.title,
            navigationBackTag = "profile_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_USERNAME -> RunNoteTopBarConfig(
            title = ProfileSection.USERNAME.title,
            navigationBackTag = "username_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_PASSWORD -> RunNoteTopBarConfig(
            title = ProfileSection.PASSWORD.title,
            navigationBackTag = "password_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_GOALS -> RunNoteTopBarConfig(
            title = "跑步目标",
            navigationBackTag = "goals_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_SHOES -> RunNoteTopBarConfig(
            title = "跑鞋",
            navigationBackTag = "shoes_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_SHOE_DETAIL -> RunNoteTopBarConfig(
            title = "跑鞋详情",
            navigationBackTag = "shoe_detail_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_STRENGTH -> RunNoteTopBarConfig(
            title = "力量训练",
            navigationBackTag = "strength_back",
            onNavigateBack = { navController.popBackStack() },
        )
        ROUTE_STRENGTH_NEW -> {
            val editor = strengthRouteState?.editor
            RunNoteTopBarConfig(
                title = editor?.templateName ?: "力量训练",
                navigationBackTag = "strength_editor_back",
                onNavigateBack = { navController.popBackStack() },
                actions = listOfNotNull(
                    strengthRouteVm?.let { vm ->
                        RunNoteTopBarAction(
                            iconRes = R.drawable.ic_rn_check,
                            contentDescription = "完成训练",
                            testTag = "strength_finish",
                            onClick = vm.editorActions.onFinish,
                            enabled = editor?.canFinish == true && strengthRouteState?.saving != true,
                            label = "完成",
                            emphasized = true,
                        )
                    },
                ),
            )
        }
        ROUTE_STRENGTH_WORKOUT -> {
            val workoutId = backStackEntry?.arguments?.getString(ARG_STRENGTH_WORKOUT_ID)
            val active = strengthRouteState?.detail?.takeIf { it.id == workoutId && !it.deleting }
            val detail = (active?.content as? Loadable.Content)?.data
            val online = strengthRouteState?.isOnline == true
            RunNoteTopBarConfig(
                title = detail?.title ?: "训练详情",
                navigationBackTag = "strength_detail_back",
                onNavigateBack = { navController.popBackStack() },
                overflowMenu = if (detail != null) {
                    {
                        Box {
                            RunNoteTopBarGlassIconButton(
                                iconRes = R.drawable.ic_rn_more_vert,
                                contentDescription = "更多操作",
                                onClick = { strengthDetailMenuExpanded = true },
                                modifier = Modifier.testTag("strength_detail_more"),
                            )
                            DropdownMenu(
                                expanded = strengthDetailMenuExpanded,
                                onDismissRequest = { strengthDetailMenuExpanded = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                StrengthMenuItem(
                                    text = if (online) "存为模板" else "存为模板（需联网）",
                                    iconRes = R.drawable.ic_rn_calendar_list,
                                    enabled = online,
                                    tag = "strength_detail_save_template",
                                ) {
                                    strengthDetailMenuExpanded = false
                                    strengthRouteVm?.openTemplateSheet()
                                }
                                StrengthMenuItem(
                                    text = if (online) "删除" else "删除（需联网）",
                                    iconRes = R.drawable.ic_rn_delete,
                                    enabled = online,
                                    danger = true,
                                    tag = "strength_detail_delete",
                                ) {
                                    strengthDetailMenuExpanded = false
                                    strengthRouteVm?.requestDeleteWorkout()
                                }
                            }
                        }
                    }
                } else {
                    null
                },
            )
        }
        ROUTE_STRENGTH_PENDING -> RunNoteTopBarConfig(
            title = "本机记录",
            navigationBackTag = "strength_pending_back",
            onNavigateBack = { navController.popBackStack() },
        )
        else -> {
            val activeTab = visibleTabs.firstOrNull { it.route == currentRoute } ?: CompanionTab.Dashboard
            RunNoteTopBarConfig(
                title = activeTab.label,
                subtitle = if (activeTab == CompanionTab.Dashboard) dashboardState.todaySubtitle else null,
                actions = listOfNotNull(footprintsTopBarAction, filterTopBarAction, syncAction, refreshAction),
                overflowMenu = if (activeTab == CompanionTab.Health) {
                    {
                        HealthOverflowMenu(
                            expanded = healthMenuExpanded,
                            onExpandedChange = { healthMenuExpanded = it },
                            onOpenSettings = healthDataSource?.let { { openHealthSettings(context) } },
                            onOpenExplanation = { showHealthExplanation = true },
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
    if (showHealthExplanation && currentRoute == CompanionTab.Health.route) {
        HealthPrivacySheet(
            onDismiss = { showHealthExplanation = false },
            wellbeingNote = dailyHealthSupport?.let { DAILY_PRIVACY_SUMMARY },
        )
    }

    val reduceMotion = RunNoteTheme.reduceMotion
    val tabFadeMs = if (reduceMotion) 0 else RunNoteTheme.motion.destinationFadeMs
    val pushMs = if (reduceMotion) 0 else RunNoteTheme.motion.sharedAxisMs
    val containerMs = if (reduceMotion) 0 else RunNoteTheme.motion.containerTransformMs
    val decel = RunNoteMotionSpecs.emphasizedDecelerate
    val accel = RunNoteMotionSpecs.emphasizedAccelerate
    val std = RunNoteMotionSpecs.standardEasing

    RunNoteScaffold(
        destinations = destinations,
        currentRoute = currentRoute,
        onSelectDestination = { dest ->
            CompanionTab.entries.firstOrNull { it.route == dest.route }?.let(navigateToTab)
        },
        topBar = topBarConfig,
        primaryFab = primaryFab,
        showNavigationChrome = !isPushedRoute,
        fullScreenContent = isFullScreenContent,
        // Keep the NavHost container edge-to-edge and apply the shell's stable top-bar padding
        // per barred destination so exiting screens never jump into the status bar when pushing
        // edge-to-edge routes (Footprints, Record, fullscreen route map).
        edgeToEdgeContent = true,
        snackbarHostState = snackbarHostState,
        topBarScrollResetTrigger = dashboardScrollToTopTrigger +
            activitiesScrollToTopTrigger +
            healthScrollToTopTrigger +
            accountScrollToTopTrigger,
        modifier = modifier,
    ) {
        // Provide the session-scoped ViewModelStoreOwner to NavHost so NavControllerViewModel and
        // per-destination back-stack entries (including ActivityDetailViewModel) are also cleared
        // immediately when authentication ends instead of leaking into MainActivity's store.
        CompositionLocalProvider(LocalViewModelStoreOwner provides activeStoreOwner) {
            NavHost(
                navController = navController,
                startDestination = CompanionTab.Dashboard.route,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    val fromRoute = initialState.destination.route
                    val toRoute = targetState.destination.route
                    val fromTop = fromRoute in TOP_LEVEL_ROUTES
                    val toTop = toRoute in TOP_LEVEL_ROUTES
                    when {
                        reduceMotion -> EnterTransition.None
                        fromTop && toTop -> {
                            val dir = if (topLevelTabIndex(toRoute) >= topLevelTabIndex(fromRoute)) 1 else -1
                            slideInHorizontally(tween(tabFadeMs, easing = decel)) { (it / 20) * dir } +
                                scaleIn(tween(tabFadeMs, easing = decel), initialScale = 0.985f) +
                                fadeIn(tween(tabFadeMs, easing = std))
                        }
                        toRoute in CONTAINER_TRANSFORM_ROUTES ->
                            scaleIn(tween(containerMs, easing = decel), initialScale = 0.94f) +
                                fadeIn(tween((containerMs * 0.7f).toInt(), easing = std))
                        else -> slideInHorizontally(tween(pushMs, easing = decel)) { it / 5 } +
                            fadeIn(tween((pushMs * 0.8f).toInt(), easing = std))
                    }
                },
                exitTransition = {
                    val fromRoute = initialState.destination.route
                    val toRoute = targetState.destination.route
                    val fromTop = fromRoute in TOP_LEVEL_ROUTES
                    val toTop = toRoute in TOP_LEVEL_ROUTES
                    when {
                        reduceMotion -> ExitTransition.None
                        fromTop && toTop -> {
                            val dir = if (topLevelTabIndex(toRoute) >= topLevelTabIndex(fromRoute)) -1 else 1
                            slideOutHorizontally(tween((tabFadeMs * 0.8f).toInt(), easing = accel)) { (it / 28) * dir } +
                                fadeOut(tween((tabFadeMs * 0.8f).toInt(), easing = std))
                        }
                        toRoute in CONTAINER_TRANSFORM_ROUTES ->
                            scaleOut(tween((containerMs * 0.7f).toInt(), easing = accel), targetScale = 0.97f) +
                                fadeOut(tween((containerMs * 0.6f).toInt(), easing = std))
                        else -> slideOutHorizontally(tween(pushMs, easing = decel)) { -it / 10 } +
                            scaleOut(tween(pushMs, easing = decel), targetScale = 0.97f) +
                            fadeOut(tween((pushMs * 0.7f).toInt(), easing = std))
                    }
                },
                popEnterTransition = {
                    val fromRoute = initialState.destination.route
                    val toRoute = targetState.destination.route
                    val fromTop = fromRoute in TOP_LEVEL_ROUTES
                    val toTop = toRoute in TOP_LEVEL_ROUTES
                    when {
                        reduceMotion -> EnterTransition.None
                        fromTop && toTop -> {
                            val dir = if (topLevelTabIndex(toRoute) >= topLevelTabIndex(fromRoute)) 1 else -1
                            slideInHorizontally(tween(tabFadeMs, easing = decel)) { (it / 20) * dir } +
                                fadeIn(tween(tabFadeMs, easing = std))
                        }
                        fromRoute in CONTAINER_TRANSFORM_ROUTES ->
                            scaleIn(tween(containerMs, easing = decel), initialScale = 0.97f) +
                                fadeIn(tween((containerMs * 0.7f).toInt(), easing = std))
                        else -> slideInHorizontally(tween(pushMs, easing = decel)) { -it / 10 } +
                            scaleIn(tween(pushMs, easing = decel), initialScale = 0.97f) +
                            fadeIn(tween((pushMs * 0.8f).toInt(), easing = std))
                    }
                },
                popExitTransition = {
                    val fromRoute = initialState.destination.route
                    val toRoute = targetState.destination.route
                    val fromTop = fromRoute in TOP_LEVEL_ROUTES
                    val toTop = toRoute in TOP_LEVEL_ROUTES
                    when {
                        reduceMotion -> ExitTransition.None
                        fromTop && toTop -> fadeOut(tween((tabFadeMs * 0.8f).toInt(), easing = std))
                        fromRoute in CONTAINER_TRANSFORM_ROUTES ->
                            scaleOut(tween((containerMs * 0.8f).toInt(), easing = accel), targetScale = 0.94f) +
                                fadeOut(tween((containerMs * 0.7f).toInt(), easing = std))
                        else -> slideOutHorizontally(tween(pushMs, easing = accel)) { it / 5 } +
                            fadeOut(tween((pushMs * 0.75f).toInt(), easing = std))
                    }
                },
            ) {
                composable(CompanionTab.Dashboard.route) {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { dashboardVm.onTodayVisible() }
                    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { dashboardVm.onHealthHidden() }
                    DisposableEffect(dashboardVm) {
                        onDispose { dashboardVm.onHealthHidden() }
                    }
                    StandardShellInset {
                        DashboardScreen(
                            state = dashboardState,
                            onRefresh = {
                                dashboardVm.refresh()
                                requestSync()
                            },
                            onRetryWeekSummary = dashboardVm::retryWeekSummary,
                            onRetryWeeklyGoal = dashboardVm::retryWeeklyGoal,
                            onRetryStreaks = dashboardVm::retryStreaks,
                            onRetryCalendar = dashboardVm::retryCalendar,
                            onRetryRecentActivities = dashboardVm::retryRecentActivities,
                            onRetryFootprintProvinces = dashboardVm::retryFootprintProvinces,
                            onRetryHealth = dashboardVm::retryHealth,
                            onSelectDayBar = dashboardVm::selectDayBar,
                            onActivityClick = openActivityDetail,
                            onViewAllActivities = { navigateToTab(CompanionTab.Activities) },
                            onStartRun = openRecord,
                            onOpenHealth = openHealth,
                            onOpenFootprints = openFootprints,
                            isOffline = (syncState?.isOffline == true) || servingCache,
                            lastSyncLabel = syncState?.let { formatSyncTime(it.lastSuccessAtMs) },
                            onDismissRefreshError = dashboardVm::dismissRefreshError,
                            externalSnackbarManaged = true,
                            scrollToTopTrigger = dashboardScrollToTopTrigger,
                        )
                    }
                }

                composable(CompanionTab.Activities.route) {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { activitiesVm.syncMonthIfChanged() }
                    StandardShellInset {
                        ActivitiesScreen(
                            state = activitiesState,
                            onRefresh = {
                                activitiesVm.refresh()
                                requestSync()
                            },
                            onRetry = activitiesVm::loadInitial,
                            onSelectCategory = activitiesVm::selectCategory,
                            onSelectMonth = activitiesVm::selectMonth,
                            onClearFilters = activitiesVm::clearFilters,
                            onLoadMore = activitiesVm::loadMore,
                            onActivityClick = openActivityDetail,
                            isOffline = (syncState?.isOffline == true) || servingCache,
                            lastSyncLabel = syncState?.let { formatSyncTime(it.lastSuccessAtMs) },
                            showFilterSheet = showActivitiesFilterSheet,
                            onDismissFilterSheet = { showActivitiesFilterSheet = false },
                            onOpenFilters = { showActivitiesFilterSheet = true },
                            onDismissRefreshError = activitiesVm::dismissRefreshError,
                            externalSnackbarManaged = true,
                            scrollToTopTrigger = activitiesScrollToTopTrigger,
                        )
                    }
                }

                composable(ROUTE_FOOTPRINTS) {
                    val state by footprintsVm.uiState.collectAsStateWithLifecycle()
                    FootprintsScreen(
                        state = state,
                        onSelectMode = footprintsVm::selectMode,
                        onSelectAllYears = footprintsVm::selectAllYears,
                        onSelectYear = footprintsVm::selectYear,
                        onPreviousYear = footprintsVm::previousYear,
                        onNextYear = footprintsVm::nextYear,
                        onRefresh = {
                            footprintsVm.refresh()
                            requestSync()
                        },
                        onRetryFootprints = footprintsVm::retryFootprints,
                        onRetryProvinces = footprintsVm::retryProvinces,
                        onOpenActivitiesTab = {
                            navController.popBackStack()
                            if (navController.currentDestination?.route != CompanionTab.Activities.route) {
                                navigateToTab(CompanionTab.Activities)
                            }
                        },
                        onActivityClick = openActivityDetail,
                        onBack = { navController.popBackStack() },
                        topBarActions = listOfNotNull(
                            syncAction,
                            refreshAction.takeIf { currentRoute == ROUTE_FOOTPRINTS },
                        ),
                        viewState = footprintsVm.viewState,
                        isOffline = (syncState?.isOffline == true) || servingCache,
                        lastSyncLabel = syncState?.let { formatSyncTime(it.lastSuccessAtMs) },
                    )
                }

                composable(CompanionTab.Account.route) {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                        goalsVm.load()
                        shoesVm.loadLists()
                    }
                    StandardShellInset {
                        AccountScreen(
                            state = authState,
                            onRefreshSession = onRefreshSession,
                            onLogout = onLogout,
                            lastSyncLabel = syncState?.let { formatSyncTime(it.lastSuccessAtMs) },
                            onOpenHealth = openHealth,
                            recordingInProgress = anyRecordingActive,
                            pendingUploadCount = pendingUploadTotal,
                            onOpenServerSettings = openServerSettings,
                            scrollToTopTrigger = accountScrollToTopTrigger,
                            onOpenProfile = openProfile,
                            onOpenUsername = openUsername,
                            onOpenPassword = openPassword,
                            onOpenAppearance = openAppearance,
                            appearanceSummary = appearancePreference?.let { formatAppearanceSummary(it) },
                            loadAvatarBytes = { url -> repository.getAvatarBytes(url) },
                            onOpenShoes = openShoes,
                            shoesSummary = shoesSummaryText(shoesState.lists),
                            onOpenGoals = openGoals,
                            goalsSummary = goalsSummaryText(goalsState.goals),
                            onOpenStrength = openStrength,
                            strengthSummary = strengthSupport?.let { support ->
                                val strengthState by strengthViewModel(support).state.collectAsStateWithLifecycle()
                                strengthSummaryText(strengthState)
                            },
                            strengthSessionActive = strengthSupport?.let { support ->
                                val strengthState by strengthViewModel(support).state.collectAsStateWithLifecycle()
                                strengthState.sessionActive
                            } == true,
                        )
                    }
                }

                if (strengthSupport != null) {
                    composable(ROUTE_STRENGTH) {
                        val vm = strengthViewModel(strengthSupport)
                        val state by vm.state.collectAsStateWithLifecycle()
                        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
                        StandardShellInset {
                            val openEditor = { navController.navigate(ROUTE_STRENGTH_NEW) { launchSingleTop = true } }
                            StrengthScreen(
                                state = state,
                                isOnline = state.isOnline,
                                actions = StrengthListActions(
                                    onContinue = openEditor,
                                    onStartBlank = {
                                        vm.startBlank()
                                        openEditor()
                                    },
                                    onStartTemplate = { template ->
                                        vm.startTemplate(template)
                                        openEditor()
                                    },
                                    onDiscardSession = vm::discardSession,
                                    onDeleteTemplate = vm::deleteTemplate,
                                    onOpenWorkout = { id -> navController.navigate("strength/workout/$id") { launchSingleTop = true } },
                                    onOpenPending = { key -> navController.navigate("strength/pending/$key") { launchSingleTop = true } },
                                    onRetryList = vm::refresh,
                                    onRetryUpload = vm::retryUpload,
                                    onDiscardUpload = vm::discardUpload,
                                ),
                                nowMs = strengthSupport.wallClock(),
                            )
                        }
                    }
                    composable(ROUTE_STRENGTH_NEW) { entry ->
                        val vm = strengthViewModel(strengthSupport)
                        val state by vm.state.collectAsStateWithLifecycle()
                        val saved by vm.saved.collectAsStateWithLifecycle()
                        val savedOnEntry = remember { vm.saved.value }
                        LaunchedEffect(Unit) { vm.onEditorOpened() }
                        // The workout in progress reaches disk before the app can be killed in the background.
                        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.persistNow() }
                        LaunchedEffect(saved) {
                            if (saved != savedOnEntry && navController.currentBackStackEntry?.id == entry.id) {
                                navController.popBackStack()
                            }
                        }
                        StandardShellInset {
                            StrengthEditorScreen(
                                state = state,
                                today = java.time.LocalDate.now(strengthSupport.zone()),
                                actions = vm.editorActions,
                                onDiscard = {
                                    vm.discardSession()
                                    navController.popBackStack()
                                },
                            )
                        }
                    }
                    composable(
                        route = ROUTE_STRENGTH_WORKOUT,
                        arguments = listOf(navArgument(ARG_STRENGTH_WORKOUT_ID) { type = NavType.StringType }),
                    ) { entry ->
                        val workoutId = entry.arguments?.getString(ARG_STRENGTH_WORKOUT_ID).orEmpty()
                        val vm = strengthViewModel(strengthSupport)
                        val state by vm.state.collectAsStateWithLifecycle()
                        val deleted by vm.deleted.collectAsStateWithLifecycle()
                        val deletedOnEntry = remember { vm.deleted.value }
                        LaunchedEffect(workoutId) { vm.openDetail(workoutId) }
                        LaunchedEffect(deleted) {
                            if (deleted != deletedOnEntry && navController.currentBackStackEntry?.id == entry.id) {
                                navController.popBackStack()
                            }
                        }
                        val detail = state.detail.takeIf { it.id == workoutId } ?: StrengthDetailState(id = workoutId)
                        StandardShellInset {
                            StrengthDetailScreen(
                                detail = detail,
                                isOnline = state.isOnline,
                                onRetry = vm::retryDetail,
                                onConfirmDelete = vm::deleteWorkout,
                                onCancelDelete = vm::cancelDeleteWorkout,
                            )
                        }
                        state.templateSheet?.takeIf { state.detail.id == workoutId }?.let { sheet ->
                            StrengthTemplateSheet(
                                sheet = sheet,
                                onName = vm::onTemplateName,
                                onSave = vm::saveTemplate,
                                onDismiss = vm::dismissTemplateSheet,
                            )
                        }
                    }
                    composable(
                        route = ROUTE_STRENGTH_PENDING,
                        arguments = listOf(navArgument(ARG_STRENGTH_PENDING_KEY) { type = NavType.StringType }),
                    ) { entry ->
                        val key = entry.arguments?.getString(ARG_STRENGTH_PENDING_KEY).orEmpty()
                        val vm = strengthViewModel(strengthSupport)
                        val state by vm.state.collectAsStateWithLifecycle()
                        StandardShellInset {
                            StrengthPendingScreen(item = state.queue.items.firstOrNull { it.idempotencyKey == key }) { id ->
                                navController.navigate("strength/workout/$id") {
                                    popUpTo(ROUTE_STRENGTH_PENDING) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        }
                    }
                }

                composable(ROUTE_GOALS) {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { goalsVm.load() }
                    StandardShellInset {
                        GoalsScreen(
                            state = goalsState,
                            onInput = goalsVm::onInput,
                            onSave = goalsVm::save,
                            onRetry = goalsVm::load,
                        )
                    }
                }

                composable(ROUTE_SHOES) {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { shoesVm.loadLists() }
                    StandardShellInset {
                        ShoesScreen(
                            state = shoesState,
                            onRetry = shoesVm::loadLists,
                            onAddShoe = shoesVm::startCreate,
                            onOpenShoe = { shoeId ->
                                shoesVm.resetForm()
                                navController.navigate("shoes/$shoeId") { launchSingleTop = true }
                            },
                        )
                    }
                    shoesState.editor?.takeIf { it.shoeId == null }?.let { editor ->
                        ShoeEditSheet(
                            editor = editor,
                            onFormChange = shoesVm::onFormChange,
                            onSave = shoesVm::saveEditor,
                            onClose = shoesVm::closeEditor,
                        )
                    }
                }

                composable(
                    route = ROUTE_SHOE_DETAIL,
                    arguments = listOf(navArgument(ARG_SHOE_ID) { type = NavType.StringType }),
                ) { entry ->
                    val shoeId = entry.arguments?.getString(ARG_SHOE_ID).orEmpty()
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { shoesVm.openShoe(shoeId) }
                    val detail = shoesState.detail?.takeIf { it.shoeId == shoeId } ?: ShoeDetailState(shoeId)
                    LaunchedEffect(detail.isDeleted) {
                        // Only while this page is the one on screen; the user may have left already.
                        if (detail.isDeleted && navController.currentBackStackEntry?.id == entry.id) {
                            navController.popBackStack()
                        }
                    }
                    StandardShellInset {
                        ShoeDetailScreen(
                            state = detail,
                            onRetry = { shoesVm.openShoe(shoeId) },
                            onEdit = shoesVm::startEdit,
                            onSetRetired = shoesVm::setRetired,
                            onDelete = shoesVm::deleteShoe,
                        )
                    }
                    shoesState.editor?.takeIf { it.shoeId == shoeId }?.let { editor ->
                        ShoeEditSheet(
                            editor = editor,
                            onFormChange = shoesVm::onFormChange,
                            onSave = shoesVm::saveEditor,
                            onClose = shoesVm::closeEditor,
                        )
                    }
                }

                if (appearanceStore != null) {
                    composable(ROUTE_APPEARANCE) {
                        StandardShellInset {
                            AppearanceRoute(store = appearanceStore)
                        }
                    }
                }

                composable(ROUTE_PROFILE) {
                    StandardShellInset {
                        ProfileRoute(
                            section = ProfileSection.BASIC,
                            repository = repository,
                            serverUrl = authState.session.serverUrl,
                            sessionKey = sessionKey,
                            viewModelStoreOwner = activeStoreOwner,
                            onProfileUpdated = onProfileUpdated,
                            onPasswordChanged = onPasswordChanged,
                        )
                    }
                }

                composable(ROUTE_USERNAME) {
                    StandardShellInset {
                        ProfileRoute(
                            section = ProfileSection.USERNAME,
                            repository = repository,
                            serverUrl = authState.session.serverUrl,
                            sessionKey = sessionKey,
                            viewModelStoreOwner = activeStoreOwner,
                            onProfileUpdated = onProfileUpdated,
                            onPasswordChanged = onPasswordChanged,
                        )
                    }
                }

                composable(ROUTE_PASSWORD) {
                    StandardShellInset {
                        ProfileRoute(
                            section = ProfileSection.PASSWORD,
                            repository = repository,
                            serverUrl = authState.session.serverUrl,
                            sessionKey = sessionKey,
                            viewModelStoreOwner = activeStoreOwner,
                            onProfileUpdated = onProfileUpdated,
                            onPasswordChanged = onPasswordChanged,
                        )
                    }
                }

                if (serverSettings != null) {
                    composable(ROUTE_SERVER) {
                        StandardShellInset {
                            ServerSettingsRoute(
                                support = serverSettings,
                                switchServer = onSwitchServer,
                                onClose = { navController.popBackStack() },
                                recordingInProgress = anyRecordingActive,
                            )
                        }
                    }
                }

                if (recordingSupport != null) {
                    composable(ROUTE_RECORD) {
                        RecordRoute(
                            support = recordingSupport,
                            accountKey = accountKey,
                            timezone = authState.session.user.timezone,
                            onBack = { navController.popBackStack() },
                            onActivityUploaded = { syncVm?.requestSync() },
                        )
                    }
                }

                if (dailyHealthSupport != null) {
                    val medications = dailyHealthSupport.medications
                    val openReport: () -> Unit = {
                        navController.navigate(ROUTE_REPORT) { launchSingleTop = true }
                    }
                    composable(CompanionTab.Health.route) {
                        StandardShellInset {
                            DailyHealthRoute(
                                support = dailyHealthSupport,
                                accountKey = accountKey,
                                healthSource = healthDataSource,
                                onOpenMedications = medications?.let {
                                    { day -> navController.navigate("health/medications?$ARG_MEDICATIONS_DATE=$day") { launchSingleTop = true } }
                                },
                                onOpenTrends = {
                                    navController.navigate(ROUTE_TRENDS) { launchSingleTop = true }
                                },
                                onOpenReport = openReport,
                                scrollToTopTrigger = healthScrollToTopTrigger,
                            )
                        }
                    }
                    composable(ROUTE_TRENDS) {
                        StandardShellInset {
                            WellbeingTrendsRoute(
                                remote = dailyHealthSupport.wellbeing,
                                isOnline = dailyHealthSupport.isOnline,
                                accountKey = accountKey,
                                onOpenReport = openReport,
                            )
                        }
                    }
                    composable(ROUTE_REPORT) {
                        StandardShellInset {
                            WellbeingReportRoute(
                                remote = dailyHealthSupport.wellbeing,
                                isOnline = dailyHealthSupport.isOnline,
                                accountKey = accountKey,
                                accountTimezone = authState.session.user.timezone,
                                clock = dailyHealthSupport.clock,
                            )
                        }
                    }
                    if (medications != null) {
                        composable(
                            route = ROUTE_MEDICATIONS,
                            arguments = listOf(
                                navArgument(ARG_MEDICATIONS_DATE) {
                                    type = NavType.StringType
                                    nullable = true
                                },
                            ),
                        ) { entry ->
                            val day = entry.arguments?.getString(ARG_MEDICATIONS_DATE)
                                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                                ?: LocalDate.now()
                            StandardShellInset {
                                MedicationsRoute(
                                    remote = medications,
                                    isOnline = dailyHealthSupport.isOnline,
                                    accountKey = accountKey,
                                    initialDate = day,
                                    accountTimezone = authState.session.user.timezone,
                                    clock = dailyHealthSupport.clock,
                                    onEditorOpenChange = { medicationsEditorOpen = it },
                                    closeEditorTrigger = medicationsCloseEditorTrigger,
                                )
                            }
                        }
                    }
                } else if (healthDataSource != null) {
                    composable(CompanionTab.Health.route) {
                        StandardShellInset {
                            HealthRoute(
                                source = healthDataSource,
                                onBack = { navController.popBackStack() },
                                showBackButton = false,
                                scrollToTopTrigger = healthScrollToTopTrigger,
                            )
                        }
                    }
                }

                composable(
                    route = ROUTE_ACTIVITY_DETAIL,
                    arguments = listOf(navArgument(ARG_ACTIVITY_ID) { type = NavType.StringType }),
                ) { entry ->
                    val activityId = entry.arguments?.getString(ARG_ACTIVITY_ID).orEmpty()
                    val detailVm: ActivityDetailViewModel = viewModel(
                        key = "detail_${sessionKey}_$activityId",
                        factory = ActivityDetailViewModel.factory(activityId, repository),
                    )
                    val state by detailVm.uiState.collectAsStateWithLifecycle()
                    val loadedActivity = (state.activity as? Loadable.Content)?.data
                    LaunchedEffect(loadedActivity?.title, loadedActivity != null) {
                        detailTitle = loadedActivity?.title
                        detailHasContent = loadedActivity != null
                    }
                    // Leave from state, not from the delete callback: after a recreation the callback
                    // still holds the previous NavController.
                    LaunchedEffect(state.isDeleted) {
                        if (state.isDeleted) navController.popBackStack()
                    }
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { detailVm.refreshShoeBinding() }
                    StandardShellInset(enabled = !detailFullScreenMap) {
                        ActivityDetailScreen(
                            state = state,
                            onBack = { navController.popBackStack() },
                            onRetryDetail = detailVm::load,
                            onRetryRoute = detailVm::retryRoute,
                            showTopBar = false,
                            isOffline = (syncState?.isOffline == true) || servingCache,
                            lastSyncLabel = syncState?.let { formatSyncTime(it.lastSuccessAtMs) },
                            onRetryShoeBinding = detailVm::retryShoeBinding,
                            onOpenShoePicker = detailVm::loadActiveShoes,
                            onBindShoe = { shoeId, onDone ->
                                detailVm.bindShoe(shoeId) { onDone() }
                            },
                            onClearShoeSaveError = detailVm::clearShoeSaveError,
                            onSaveEdit = { payload, onDone ->
                                detailVm.saveEdit(payload) {
                                    onDone()
                                    dashboardVm.refresh()
                                    activitiesVm.invalidateAndRefresh()
                                    footprintsVm.refresh()
                                    requestSync()
                                }
                            },
                            onClearEditError = detailVm::clearEditError,
                            onConfirmDelete = { onDone ->
                                detailVm.deleteActivity {
                                    onDone()
                                    activitiesVm.onActivityRemoved(activityId)
                                    dashboardVm.refresh()
                                    footprintsVm.refresh()
                                    requestSync()
                                }
                            },
                            onClearDeleteError = detailVm::clearDeleteError,
                            onFullScreenMapChange = { detailFullScreenMap = it },
                            onHasUnsavedChangesChange = { detailHasUnsavedEdit = it },
                            externalEditTrigger = detailEditTrigger,
                            externalDeleteTrigger = detailDeleteTrigger,
                            externalBackRequestTrigger = detailBackRequestTrigger,
                            onEditSavedConsumed = detailVm::consumeEditSaved,
                            onShoeSavedConsumed = detailVm::consumeShoeSaved,
                            onManageShoes = openShoes,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Foreground upload triggers for the signed-in account: on start, when a network appears, after a
 * run is saved, and when the earliest backoff is due. Nothing runs once the app leaves the screen.
 */
@Composable
private fun RecordingUploadEffects(
    support: RecordingSupport,
    accountKey: String,
    onUploadSucceeded: () -> Unit = {},
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val snapshot by support.controller.state.collectAsStateWithLifecycle()
    val queue by support.uploader.state.collectAsStateWithLifecycle()
    val treadmillSnapshot = support.treadmill?.controller?.state?.collectAsStateWithLifecycle()?.value
    val treadmillQueue = support.treadmill?.uploader?.state?.collectAsStateWithLifecycle()?.value
    // Flushes run in the composition's scope, never inside the keyed effects below: a flush changes
    // the queue state those effects are keyed on, and restarting an effect must not cancel the upload
    // it started.
    val flushScope = rememberCoroutineScope()
    val requestFlush: () -> Unit = {
        flushScope.launch {
            val gpxResult = support.uploader.flush(accountKey)
            val treadmillResult = support.treadmill?.uploader?.flush(accountKey)
            if (
                gpxResult == FlushResult.UPLOADED ||
                gpxResult == FlushResult.PARTIAL ||
                treadmillResult == FlushResult.UPLOADED ||
                treadmillResult == FlushResult.PARTIAL
            ) {
                onUploadSucceeded()
            }
        }
    }
    LaunchedEffect(support, accountKey, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // A previous account's unfinished run (its sign-in expired) is parked here, before this
            // account can see the record screen; its GPS and notification stop with it.
            support.controller.bindAccount(accountKey)
            support.uploader.refresh(accountKey)
            support.treadmill?.controller?.bindAccount(accountKey)
            support.treadmill?.uploader?.refresh(accountKey)
            requestFlush()
            support.networkAvailable.collect { requestFlush() }
        }
    }
    val savedKey = (snapshot.lastFinish as? FinishOutcome.Saved)?.item?.idempotencyKey
    LaunchedEffect(savedKey) {
        if (savedKey != null) requestFlush()
    }
    val savedTreadmillKey = treadmillSnapshot?.lastSaved?.idempotencyKey
    LaunchedEffect(savedTreadmillKey) {
        if (savedTreadmillKey != null) requestFlush()
    }
    val nextRetry = listOfNotNull(
        queue.takeIf { it.accountKey == accountKey && !it.flushing }?.nextRetryAtMs,
        treadmillQueue?.takeIf { it.accountKey == accountKey && !it.flushing }?.nextRetryAtMs,
    ).minOrNull()
    LaunchedEffect(nextRetry, lifecycle) {
        if (nextRetry == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay((nextRetry - support.wallClock()).coerceAtLeast(0))
            // Offline, an overdue deadline would re-arm this effect at once on every flush; the
            // network-available event starts the next flush instead.
            if (support.isOnline()) requestFlush()
        }
    }
}

@Composable
private fun HealthOverflowMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onOpenSettings: (() -> Unit)?,
    onOpenExplanation: () -> Unit,
) {
    Box {
        IconButton(
            onClick = { onExpandedChange(true) },
            modifier = Modifier
                .defaultMinSize(minWidth = RunNoteTheme.dimens.touchMin, minHeight = RunNoteTheme.dimens.touchMin)
                .testTag("health_more_button"),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_rn_more_vert),
                contentDescription = "更多操作",
                modifier = Modifier.size(RunNoteTheme.dimens.navigationIconSize),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            if (onOpenSettings != null) {
                DropdownMenuItem(
                    text = { Text(text = "Health Connect 设置", style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        onExpandedChange(false)
                        onOpenSettings()
                    },
                    modifier = Modifier.testTag("health_action_settings"),
                )
            }
            DropdownMenuItem(
                text = { Text(text = "权限说明", style = MaterialTheme.typography.bodyLarge) },
                onClick = {
                    onExpandedChange(false)
                    onOpenExplanation()
                },
                modifier = Modifier.testTag("health_action_explanation"),
            )
        }
    }
}

@Composable
private fun StrengthMenuItem(
    text: String,
    iconRes: Int,
    enabled: Boolean,
    tag: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        danger -> RunNoteTheme.fixed.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    DropdownMenuItem(
        text = { Text(text = text, style = MaterialTheme.typography.bodyLarge, color = tint) },
        leadingIcon = {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(RunNoteTheme.iconSizes.control),
            )
        },
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.testTag(tag),
    )
}
