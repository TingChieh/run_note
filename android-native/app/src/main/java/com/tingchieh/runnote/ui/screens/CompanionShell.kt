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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
private const val EXPANDED_WIDTH_DP = 840

@Composable
fun CompanionShell(
    authState: AuthUiState.Authenticated,
    repository: CompanionRepository,
    onRefreshSession: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val colors = RunNoteTheme.colors
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val isDetailRoute = currentRoute == ROUTE_ACTIVITY_DETAIL
    val useRail = LocalConfiguration.current.screenWidthDp >= EXPANDED_WIDTH_DP

    val sessionKey = "${authState.session.serverUrl}|${authState.session.user.id}"
    val dashboardVm: DashboardViewModel = viewModel(
        key = "dashboard_$sessionKey",
        factory = DashboardViewModel.factory(repository),
    )
    val activitiesVm: ActivitiesViewModel = viewModel(
        key = "activities_$sessionKey",
        factory = ActivitiesViewModel.factory(repository),
    )
    val footprintsVm: FootprintsViewModel = viewModel(
        key = "footprints_$sessionKey",
        factory = FootprintsViewModel.factory(repository),
    )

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

    val navHost: @Composable (Modifier) -> Unit = { contentModifier ->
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
                    onRefresh = dashboardVm::refresh,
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
                    onRefresh = activitiesVm::refresh,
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
                    onRefresh = footprintsVm::refresh,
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
                )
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
            navHost(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Scaffold(
            modifier = modifier
                .fillMaxSize()
                .testTag("companion_shell"),
            containerColor = colors.surfaceBackground,
            contentWindowInsets = if (isDetailRoute) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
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
            navHost(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        }
    }
}
