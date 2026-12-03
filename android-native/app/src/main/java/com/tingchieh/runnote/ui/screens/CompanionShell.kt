package com.tingchieh.runnote.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.ui.companion.OfflineSupport
import com.tingchieh.runnote.ui.companion.SyncViewModel
import com.tingchieh.runnote.ui.components.OfflineSyncBanner
import com.tingchieh.runnote.ui.components.formatSyncTime
import com.tingchieh.runnote.ui.health.HealthRoute
import com.tingchieh.runnote.cache.accountKeyOf
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.ui.recording.RecordRoute
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.recording.activeSessionFor
import com.tingchieh.runnote.ui.recording.formatKm
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.ui.companion.ActivitiesViewModel
import com.tingchieh.runnote.ui.companion.ActivityDetailViewModel
import com.tingchieh.runnote.ui.companion.DashboardViewModel
import com.tingchieh.runnote.ui.companion.FootprintsViewModel
import com.tingchieh.runnote.ui.theme.RunNoteTheme

enum class CompanionTab(
    val route: String,
    val label: String,
    @DrawableRes val iconRes: Int,
    val testTag: String,
) {
    Dashboard("dashboard", "今天", R.drawable.ic_rn_home, "nav_tab_dashboard"),
    Activities("activities", "记录", R.drawable.ic_rn_calendar_list, "nav_tab_activities"),
    Footprints("footprints", "足迹", R.drawable.ic_rn_map, "nav_tab_footprints"),
    Account("account", "我的", R.drawable.ic_rn_user, "nav_tab_account"),
}

private const val ROUTE_ACTIVITY_DETAIL = "activity/{activityId}"
private const val ARG_ACTIVITY_ID = "activityId"
private const val ROUTE_HEALTH = "health"
private const val ROUTE_RECORD = "record"
private const val EXPANDED_WIDTH_DP = 840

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
) {
    val colors = RunNoteTheme.colors
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // Pushed screens own the whole window: no bottom bar or rail.
    val isDetailRoute = currentRoute == ROUTE_ACTIVITY_DETAIL || currentRoute == ROUTE_HEALTH ||
        currentRoute == ROUTE_RECORD
    val useRail = LocalConfiguration.current.screenWidthDp >= EXPANDED_WIDTH_DP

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

    val sessionKey = "${authState.authSessionEpoch}|${authState.session.serverUrl}|${authState.session.user.id}"
    val dashboardVm: DashboardViewModel = viewModel(
        viewModelStoreOwner = activeStoreOwner,
        key = "dashboard_$sessionKey",
        factory = DashboardViewModel.factory(repository),
    )
    val activitiesVm: ActivitiesViewModel = viewModel(
        viewModelStoreOwner = activeStoreOwner,
        key = "activities_$sessionKey",
        factory = ActivitiesViewModel.factory(repository),
    )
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

    val navigateToTab: (CompanionTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openActivityDetail: (String) -> Unit = { activityId ->
        navController.navigate("activity/$activityId") {
            launchSingleTop = true
        }
    }

    val openHealth: (() -> Unit)? = healthDataSource?.let {
        { navController.navigate(ROUTE_HEALTH) { launchSingleTop = true } }
    }

    val accountKey = remember(authState.session.serverUrl, authState.session.user.id) { accountKeyOf(authState.session) }
    val openRecord: (() -> Unit)? = recordingSupport?.let {
        { navController.navigate(ROUTE_RECORD) { launchSingleTop = true } }
    }
    val recordingSnapshot = recordingSupport?.controller?.state?.collectAsStateWithLifecycle()?.value
    val activeRecording = recordingSnapshot?.let { activeSessionFor(it, accountKey) }
    val uploadQueue = recordingSupport?.uploader?.state?.collectAsStateWithLifecycle()?.value
        ?.takeIf { it.accountKey == accountKey }
    if (recordingSupport != null) {
        RecordingUploadEffects(recordingSupport, accountKey)
        LaunchedEffect(openRecordingRequest) {
            if (openRecordingRequest > 0) openRecord?.invoke()
        }
    }

    val navHost: @Composable (Modifier) -> Unit = { contentModifier ->
        // Provide the session-scoped ViewModelStoreOwner to NavHost so NavControllerViewModel and
        // per-destination back-stack entries (including ActivityDetailViewModel) are also cleared
        // immediately when authentication ends instead of leaking into MainActivity's store.
        CompositionLocalProvider(LocalViewModelStoreOwner provides activeStoreOwner) {
            NavHost(
                navController = navController,
                startDestination = CompanionTab.Dashboard.route,
                modifier = contentModifier,
            ) {
                composable(CompanionTab.Dashboard.route) {
                    val state by dashboardVm.uiState.collectAsStateWithLifecycle()
                    DashboardScreen(
                        state = state,
                        onPreviousYear = dashboardVm::previousYear,
                        onNextYear = dashboardVm::nextYear,
                        onRefresh = {
                            dashboardVm.refresh()
                            requestSync()
                        },
                        onOpenHealth = openHealth,
                        onRetryYearSummary = dashboardVm::retryYearSummary,
                        onRetryAllTimeSummary = dashboardVm::retryAllTimeSummary,
                        onRetryTrends = dashboardVm::retryMonthlyTrends,
                        onRetryRecentActivities = dashboardVm::retryRecentActivities,
                        onActivityClick = openActivityDetail,
                        onViewAllActivities = { navigateToTab(CompanionTab.Activities) },
                    )
                }

                composable(CompanionTab.Activities.route) {
                    val state by activitiesVm.uiState.collectAsStateWithLifecycle()
                    ActivitiesScreen(
                        state = state,
                        onRefresh = {
                            activitiesVm.refresh()
                            requestSync()
                        },
                        onRetry = activitiesVm::loadInitial,
                        onSelectCategory = activitiesVm::selectCategory,
                        onLoadMore = activitiesVm::loadMore,
                        onActivityClick = openActivityDetail,
                    )
                }

                composable(CompanionTab.Footprints.route) {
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
                        onOpenActivitiesTab = { navigateToTab(CompanionTab.Activities) },
                        onActivityClick = openActivityDetail,
                    )
                }

                composable(CompanionTab.Account.route) {
                    AccountScreen(
                        state = authState,
                        onRefreshSession = onRefreshSession,
                        onLogout = onLogout,
                        lastSyncLabel = syncState?.let { formatSyncTime(it.lastSuccessAtMs) },
                        onOpenHealth = openHealth,
                        recordingInProgress = activeRecording != null,
                        pendingUploadCount = uploadQueue?.waitingCount,
                    )
                }

                if (recordingSupport != null) {
                    composable(ROUTE_RECORD) {
                        RecordRoute(
                            support = recordingSupport,
                            accountKey = accountKey,
                            timezone = authState.session.user.timezone,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }

                if (healthDataSource != null) {
                    composable(ROUTE_HEALTH) {
                        HealthRoute(source = healthDataSource, onBack = { navController.popBackStack() })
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
                    ActivityDetailScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onRetryDetail = detailVm::load,
                        onRetryRoute = detailVm::retryRoute,
                    )
                }
            }
        }
    }

    val banner: @Composable () -> Unit = {
        if (activeRecording != null && openRecord != null) {
            RecordingReturnStrip(
                text = buildString {
                    append(if (activeRecording.phase == RecordingPhase.RECORDING) "● 记录中" else "‖ 记录已暂停")
                    append(" · ${formatKm(activeRecording.distanceM)} km · 返回")
                },
                onClick = openRecord,
            )
        }
        if (syncState != null) {
            OfflineSyncBanner(state = syncState, servingCache = servingCache, onRetry = requestSync)
        }
    }

    if (useRail) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .background(colors.surfaceBackground)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .testTag("companion_shell"),
        ) {
            if (!isDetailRoute) {
                NavigationRail(
                    containerColor = colors.surfaceDefault,
                    modifier = Modifier.testTag("companion_nav_rail"),
                ) {
                    if (openRecord != null) {
                        NavigationRailItem(
                            selected = false,
                            onClick = openRecord,
                            icon = { RecordNavIcon() },
                            label = { Text(text = "开跑", style = RunNoteTheme.typography.caption) },
                            colors = NavigationRailItemDefaults.colors(
                                unselectedTextColor = colors.textDefault,
                                indicatorColor = colors.navActive,
                            ),
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = RunNoteTheme.touchTargets.tabbarItem,
                                    minHeight = RunNoteTheme.touchTargets.tabbarItem,
                                )
                                .testTag("nav_record"),
                        )
                    }
                    CompanionTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTab(tab) },
                            icon = {
                                Icon(
                                    painter = painterResource(id = tab.iconRes),
                                    contentDescription = null,
                                    modifier = Modifier.size(RunNoteTheme.iconSizes.tabbar),
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    style = if (selected) {
                                        RunNoteTheme.typography.labelSemibold
                                    } else {
                                        RunNoteTheme.typography.caption
                                    },
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = colors.navOnActive,
                                selectedTextColor = colors.navOnActive,
                                indicatorColor = colors.navActive,
                                unselectedIconColor = colors.textMuted,
                                unselectedTextColor = colors.textMuted,
                            ),
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = RunNoteTheme.touchTargets.tabbarItem,
                                    minHeight = RunNoteTheme.touchTargets.tabbarItem,
                                )
                                .testTag(tab.testTag),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(RunNoteTheme.borders.hairline)
                        .fillMaxHeight()
                        .background(colors.borderDefault),
                )
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!isDetailRoute) banner()
                navHost(Modifier.weight(1f).fillMaxWidth())
            }
        }
    } else {
        Scaffold(
            modifier = modifier
                .fillMaxSize()
                .testTag("companion_shell"),
            containerColor = colors.surfaceBackground,
            contentWindowInsets = if (currentRoute == ROUTE_ACTIVITY_DETAIL || currentRoute == ROUTE_RECORD) {
                WindowInsets(0, 0, 0, 0)
            } else {
                WindowInsets.safeDrawing
            },
            bottomBar = {
                if (!isDetailRoute) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(RunNoteTheme.borders.hairline)
                                .background(colors.borderDefault),
                        )
                        NavigationBar(
                            containerColor = colors.surfaceDefault,
                            tonalElevation = RunNoteTheme.elevation.level0,
                            modifier = Modifier.testTag("companion_bottom_nav"),
                        ) {
                            CompanionTab.entries.forEach { tab ->
                                if (tab == CompanionTab.Footprints && openRecord != null) {
                                    RecordNavBarItem(onClick = openRecord)
                                }
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab) },
                                    icon = {
                                        Icon(
                                            painter = painterResource(id = tab.iconRes),
                                            contentDescription = null,
                                            modifier = Modifier.size(RunNoteTheme.iconSizes.tabbar),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = if (selected) {
                                                RunNoteTheme.typography.labelSemibold
                                            } else {
                                                RunNoteTheme.typography.caption
                                            },
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = colors.navOnActive,
                                        selectedTextColor = colors.navOnActive,
                                        indicatorColor = colors.navActive,
                                        unselectedIconColor = colors.textMuted,
                                        unselectedTextColor = colors.textMuted,
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(
                                            minWidth = RunNoteTheme.touchTargets.tabbarItem,
                                            minHeight = RunNoteTheme.touchTargets.tabbarItem,
                                        )
                                        .testTag(tab.testTag),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (!isDetailRoute) banner()
                navHost(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

/** The centre "开跑" action: a link into the recording flow, never a selected tab. */
@Composable
private fun RowScope.RecordNavBarItem(onClick: () -> Unit) {
    val colors = RunNoteTheme.colors
    NavigationBarItem(
        selected = false,
        onClick = onClick,
        icon = { RecordNavIcon() },
        label = { Text(text = "开跑", style = RunNoteTheme.typography.caption) },
        colors = NavigationBarItemDefaults.colors(
            unselectedTextColor = colors.textDefault,
            indicatorColor = colors.navActive,
        ),
        modifier = Modifier
            .defaultMinSize(
                minWidth = RunNoteTheme.touchTargets.tabbarItem,
                minHeight = RunNoteTheme.touchTargets.tabbarItem,
            )
            .testTag("nav_record"),
    )
}

@Composable
private fun RecordNavIcon() {
    val colors = RunNoteTheme.colors
    Box(
        modifier = Modifier
            .size(RunNoteTheme.spacing.space8)
            .clip(CircleShape)
            .background(colors.brandPrimary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_rn_play),
            contentDescription = null,
            tint = colors.brandOnPrimary,
            modifier = Modifier.size(RunNoteTheme.iconSizes.tabbar),
        )
    }
}

/** Shown above the content on every tab while this account has a run in progress. */
@Composable
private fun RecordingReturnStrip(text: String, onClick: () -> Unit) {
    val colors = RunNoteTheme.colors
    Text(
        text = text,
        style = RunNoteTheme.typography.labelSemibold,
        color = colors.surfaceRecording,
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.textRecording)
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .defaultMinSize(minHeight = RunNoteTheme.touchTargets.minAndroid)
            .padding(horizontal = RunNoteTheme.layout.appPageMarginPhone, vertical = RunNoteTheme.spacing.space3)
            .testTag("recording_return_strip"),
    )
}

/**
 * Foreground upload triggers for the signed-in account: on start, when a network appears, after a
 * run is saved, and when the earliest backoff is due. Nothing runs once the app leaves the screen.
 */
@Composable
private fun RecordingUploadEffects(support: RecordingSupport, accountKey: String) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val snapshot by support.controller.state.collectAsStateWithLifecycle()
    val queue by support.uploader.state.collectAsStateWithLifecycle()
    // Flushes run in the composition's scope, never inside the keyed effects below: a flush changes
    // the queue state those effects are keyed on, and restarting an effect must not cancel the upload
    // it started.
    val flushScope = rememberCoroutineScope()
    val requestFlush: () -> Unit = { flushScope.launch { support.uploader.flush(accountKey) } }
    LaunchedEffect(support, accountKey, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // A previous account's unfinished run (its sign-in expired) is parked here, before this
            // account can see the record screen; its GPS and notification stop with it.
            support.controller.bindAccount(accountKey)
            support.uploader.refresh(accountKey)
            requestFlush()
            support.networkAvailable.collect { requestFlush() }
        }
    }
    val savedKey = (snapshot.lastFinish as? FinishOutcome.Saved)?.item?.idempotencyKey
    LaunchedEffect(savedKey) {
        if (savedKey != null) requestFlush()
    }
    val nextRetry = queue.takeIf { it.accountKey == accountKey && !it.flushing }?.nextRetryAtMs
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
