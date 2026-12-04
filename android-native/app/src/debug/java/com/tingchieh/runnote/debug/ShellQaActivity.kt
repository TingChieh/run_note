package com.tingchieh.runnote.debug

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.components.LedgerRow
import com.tingchieh.runnote.ui.components.PerforatedDivider
import com.tingchieh.runnote.ui.components.ReceiptSectionHeader
import com.tingchieh.runnote.ui.components.ReceiptSheetSurface
import com.tingchieh.runnote.ui.components.RunNoteSecondaryButton
import com.tingchieh.runnote.ui.navigation.RunNoteNavDestination
import com.tingchieh.runnote.ui.navigation.RunNotePrimaryFabState
import com.tingchieh.runnote.ui.navigation.RunNoteScaffold
import com.tingchieh.runnote.ui.navigation.RunNoteTopBarConfig
import com.tingchieh.runnote.ui.navigation.runNoteScrollBottomPadding
import com.tingchieh.runnote.ui.theme.RunNoteTheme

private const val ROUTE_HARNESS_IME = "harness_ime"
private const val ROUTE_HARNESS_SECOND = "harness_second"
private const val ROUTE_HARNESS_DETAIL = "harness_detail"

private val QA_TOP_LEVEL_ROUTES = setOf(ROUTE_HARNESS_IME, ROUTE_HARNESS_SECOND)

/**
 * Debug-only QA harness embedding the production [RunNoteScaffold] and [NavHost] so CRQA can
 * verify live in-shell IME inset/bottom-bar behavior, Compact FAB bottom clearance, and
 * predictive-back drag/cancel transitions without touching release code or production screens.
 */
class ShellQaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val darkTheme = isSystemInDarkTheme()
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        lightScrim = AndroidColor.TRANSPARENT,
                        darkScrim = AndroidColor.TRANSPARENT,
                        detectDarkMode = { darkTheme },
                    ),
                    navigationBarStyle = SystemBarStyle.auto(
                        lightScrim = AndroidColor.TRANSPARENT,
                        darkScrim = AndroidColor.TRANSPARENT,
                        detectDarkMode = { darkTheme },
                    ),
                )
                onDispose {}
            }

            RunNoteTheme(darkTheme = darkTheme) {
                ShellQaHarnessRoot()
            }
        }
    }
}

@Composable
internal fun ShellQaHarnessRoot(reduceMotion: Boolean = false) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HARNESS_IME

    val destinations = remember {
        listOf(
            RunNoteNavDestination(
                route = ROUTE_HARNESS_IME,
                label = "输入测试",
                iconRes = R.drawable.ic_rn_home,
                testTag = "qa_tab_ime",
            ),
            RunNoteNavDestination(
                route = ROUTE_HARNESS_SECOND,
                label = "次级页",
                iconRes = R.drawable.ic_rn_calendar_list,
                testTag = "qa_tab_second",
            ),
        )
    }

    var fabClicks by rememberSaveable { mutableIntStateOf(0) }
    val isPushedDetail = currentRoute == ROUTE_HARNESS_DETAIL
    val topBarConfig = when (currentRoute) {
        ROUTE_HARNESS_SECOND -> RunNoteTopBarConfig(title = "Shell QA · 次级页")
        ROUTE_HARNESS_DETAIL -> RunNoteTopBarConfig(
            title = "QA 推送详情",
            onNavigateBack = { navController.popBackStack() },
            navigationBackTag = "qa_detail_back_button",
        )
        else -> RunNoteTopBarConfig(title = "Shell QA · 输入测试")
    }

    val primaryFab = if (isPushedDetail) {
        RunNotePrimaryFabState.Hidden
    } else {
        RunNotePrimaryFabState.StartRun(onClick = { fabClicks++ })
    }

    val tabFadeMs = if (reduceMotion) 0 else RunNoteTheme.motion.destinationFadeMs
    val pushMs = if (reduceMotion) 0 else RunNoteTheme.motion.sharedAxisMs

    RunNoteScaffold(
        destinations = destinations,
        currentRoute = currentRoute,
        onSelectDestination = { dest ->
            navController.navigate(dest.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        },
        topBar = topBarConfig,
        primaryFab = primaryFab,
        showNavigationChrome = !isPushedDetail,
        fullScreenContent = false,
    ) {
        NavHost(
            navController = navController,
            startDestination = ROUTE_HARNESS_IME,
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                val fromTop = initialState.destination.route in QA_TOP_LEVEL_ROUTES
                val toTop = targetState.destination.route in QA_TOP_LEVEL_ROUTES
                when {
                    reduceMotion -> EnterTransition.None
                    fromTop && toTop -> fadeIn(animationSpec = tween(tabFadeMs))
                    else -> slideInHorizontally(animationSpec = tween(pushMs)) { it / 4 } +
                        fadeIn(animationSpec = tween(pushMs))
                }
            },
            exitTransition = {
                val fromTop = initialState.destination.route in QA_TOP_LEVEL_ROUTES
                val toTop = targetState.destination.route in QA_TOP_LEVEL_ROUTES
                when {
                    reduceMotion -> ExitTransition.None
                    fromTop && toTop -> fadeOut(animationSpec = tween(tabFadeMs))
                    else -> slideOutHorizontally(animationSpec = tween(pushMs)) { -it / 4 } +
                        fadeOut(animationSpec = tween(pushMs))
                }
            },
            popEnterTransition = {
                val fromTop = initialState.destination.route in QA_TOP_LEVEL_ROUTES
                val toTop = targetState.destination.route in QA_TOP_LEVEL_ROUTES
                when {
                    reduceMotion -> EnterTransition.None
                    fromTop && toTop -> fadeIn(animationSpec = tween(tabFadeMs))
                    else -> slideInHorizontally(animationSpec = tween(pushMs)) { -it / 4 } +
                        fadeIn(animationSpec = tween(pushMs))
                }
            },
            popExitTransition = {
                val fromTop = initialState.destination.route in QA_TOP_LEVEL_ROUTES
                val toTop = targetState.destination.route in QA_TOP_LEVEL_ROUTES
                when {
                    reduceMotion -> ExitTransition.None
                    fromTop && toTop -> fadeOut(animationSpec = tween(tabFadeMs))
                    else -> slideOutHorizontally(animationSpec = tween(pushMs)) { it / 4 } +
                        fadeOut(animationSpec = tween(pushMs))
                }
            },
        ) {
            composable(ROUTE_HARNESS_IME) {
                HarnessImeRootScreen(
                    fabClicks = fabClicks,
                    onPushDetail = {
                        navController.navigate(ROUTE_HARNESS_DETAIL) { launchSingleTop = true }
                    },
                )
            }
            composable(ROUTE_HARNESS_SECOND) {
                HarnessSecondaryScreen(
                    fabClicks = fabClicks,
                    onPushDetail = {
                        navController.navigate(ROUTE_HARNESS_DETAIL) { launchSingleTop = true }
                    },
                )
            }
            composable(ROUTE_HARNESS_DETAIL) {
                HarnessDetailScreen(
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun HarnessImeRootScreen(
    fabClicks: Int,
    onPushDetail: () -> Unit,
) {
    val colors = RunNoteTheme.colors
    var inputText by rememberSaveable { mutableStateOf("") }
    var bottomActionClicks by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag("qa_ime_root"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
    ) {
        ReceiptSheetSurface(
            title = "B3 Shell QA Harness",
            meta = "DEBUG ONLY · IME & BACK",
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        ) {
            ReceiptSectionHeader(
                eyebrow = "01 · IME INSET CHECK · 软键盘避让",
                title = "Shell 内输入测试",
                showTopRule = false,
            )

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                label = { Text("调试输入栏") },
                placeholder = { Text("点击聚焦弹出软键盘，观察底栏隐藏与内容避让") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qa_ime_input"),
            )

            LedgerRow(label = "当前输入字符数", value = "${inputText.length}")
            LedgerRow(label = "FAB 点击计数", value = "$fabClicks")

            RunNoteSecondaryButton(
                text = "进入推送详情页（测试预测返回）",
                onClick = onPushDetail,
                modifier = Modifier.testTag("qa_push_detail_button"),
            )

            PerforatedDivider()

            ReceiptSectionHeader(
                eyebrow = "02 · SCROLL & FAB CLEARANCE · 滚动与清场",
                title = "长列表滚到底部核验",
                showTopRule = false,
            )

            repeat(8) { index ->
                LedgerRow(
                    label = "校验行 #${index + 1}",
                    value = "可滚动内容保持状态",
                )
            }

            RunNoteSecondaryButton(
                text = "底部确认操作（点击 $bottomActionClicks 次）",
                onClick = { bottomActionClicks++ },
                modifier = Modifier.testTag("qa_bottom_action_button"),
            )
        }
    }
}

@Composable
private fun HarnessSecondaryScreen(
    fabClicks: Int,
    onPushDetail: () -> Unit,
) {
    val colors = RunNoteTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceBackground)
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = runNoteScrollBottomPadding(),
            )
            .testTag("qa_second_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
    ) {
        ReceiptSheetSurface(
            title = "次级顶层标签",
            meta = "TOP-LEVEL DESTINATION · #2",
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        ) {
            Text(
                text = "用于验证顶部栏标题切换、NavigationBar / NavigationRail 选中态保留以及从非首标签进入推送页后的返回栈行为。",
                style = RunNoteTheme.typography.body,
                color = colors.textDefault,
            )
            LedgerRow(label = "FAB 点击计数", value = "$fabClicks")
            RunNoteSecondaryButton(
                text = "从次级页进入详情",
                onClick = onPushDetail,
                modifier = Modifier.testTag("qa_second_push_detail_button"),
            )
        }
    }
}

@Composable
private fun HarnessDetailScreen(
    onBack: () -> Unit,
) {
    val colors = RunNoteTheme.colors
    var detailCounter by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(
                start = RunNoteTheme.layout.appPageMarginPhone,
                top = RunNoteTheme.spacing.space4,
                end = RunNoteTheme.layout.appPageMarginPhone,
                bottom = RunNoteTheme.spacing.space6,
            )
            .testTag("qa_detail_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.spacing.space4),
    ) {
        ReceiptSheetSurface(
            title = "预测返回测试页",
            meta = "PUSHED ROUTE · BACK STACK TOP",
            modifier = Modifier.widthIn(max = RunNoteTheme.layout.mobileTabbarMaxWidth),
        ) {
            Text(
                text = "手势导航下从左/右边缘向内慢滑并停顿可观察前页滑入过渡；滑回边缘松手可取消并留在本页，滑过阈值松手则弹栈返回。",
                style = RunNoteTheme.typography.body,
                color = colors.textDefault,
            )
            LedgerRow(label = "页面本地状态计数", value = "$detailCounter")
            RunNoteSecondaryButton(
                text = "更新本页状态（+1）",
                onClick = { detailCounter++ },
                modifier = Modifier.testTag("qa_detail_increment_button"),
            )
            RunNoteSecondaryButton(
                text = "点击返回上一页",
                onClick = onBack,
                modifier = Modifier.testTag("qa_detail_pop_button"),
            )
        }
    }
}
