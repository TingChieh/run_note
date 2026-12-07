package com.tingchieh.runnote.ui.navigation

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets as AndroidXInsets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.tingchieh.runnote.R
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.components.RunNoteBannerTone
import com.tingchieh.runnote.ui.components.RunNoteCard
import com.tingchieh.runnote.ui.components.RunNoteInlineBanner
import com.tingchieh.runnote.ui.components.RunNoteKeyValueRow
import com.tingchieh.runnote.ui.components.RunNoteSurfaceLevel
import com.tingchieh.runnote.ui.screens.CompanionTab
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Deterministic 160dpi (`mdpi`) screenshot baseline matrix for the B3 adaptive navigation shell
 * ([RunNoteScaffold]) covering:
 * - Compact 390x844, Compact short 390x720, Medium 768x1024, and Expanded 1440x900
 * - Light and dark themes
 * - Brand scheme + dynamic-color fixtures (`blue`, `purple`, `orange`, `monochrome`, `invalidLowContrast`)
 * - Selected navigation states, StartRun FAB vs fixed-yellow RecordingInProgress pill
 * - TopBar actions, pushed route back chrome, and system bar / cutout WindowInsets
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class B3ShellBaselineTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private data class ShellCase(
        val fileName: String,
        val darkTheme: Boolean,
        val dynamicPalette: String? = null,
        val selectedTab: CompanionTab = CompanionTab.Dashboard,
        val recordingInProgress: Boolean = false,
        val showOfflineAction: Boolean = false,
        val pushedDetailRoute: Boolean = false,
        val pushedFootprintsRoute: Boolean = false,
        val healthAvailable: Boolean = true,
        val fontScale: Float = 1.0f,
        val expectRail: Boolean,
    )

    private fun destinationsFor(healthAvailable: Boolean): List<RunNoteNavDestination> =
        CompanionTab.entries
            .filter { healthAvailable || it != CompanionTab.Health }
            .map { tab ->
                RunNoteNavDestination(
                    route = tab.route,
                    label = tab.label,
                    iconRes = tab.iconRes,
                    testTag = tab.testTag,
                )
            }

    @Composable
    private fun RenderShellCase(case: ShellCase) {
        val dynamicScheme = case.dynamicPalette?.let { palette ->
            ScreenshotBaselineSupport.loadDynamicFixtureScheme(palette, case.darkTheme)
        }
        val baseDensity = LocalDensity.current
        val activeDensity = if (case.fontScale == 1.0f) {
            baseDensity
        } else {
            Density(density = baseDensity.density, fontScale = case.fontScale)
        }
        CompositionLocalProvider(LocalDensity provides activeDensity) {
            RunNoteTheme(
                darkTheme = case.darkTheme,
                useSystemColor = case.dynamicPalette != null,
                reduceMotion = true,
                sdkInt = Build.VERSION_CODES.S,
                dynamicColorSchemeProvider = { dynamicScheme },
            ) {
                val fixed = RunNoteTheme.fixed
                val isPushed = case.pushedDetailRoute || case.pushedFootprintsRoute
                val supportsStartRunFab = !isPushed &&
                    (case.selectedTab == CompanionTab.Dashboard || case.selectedTab == CompanionTab.Activities)
                val primaryFab = when {
                    case.pushedDetailRoute -> RunNotePrimaryFabState.Hidden
                    case.recordingInProgress && (!isPushed || case.pushedFootprintsRoute) -> RunNotePrimaryFabState.RecordingInProgress(
                        text = "● 记录中 · 3.42 km · 返回",
                        railShortText = "● 记录中\n3.42 km",
                        onClick = {},
                    )
                    supportsStartRunFab -> RunNotePrimaryFabState.StartRun(onClick = {})
                    else -> RunNotePrimaryFabState.Hidden
                }
                val topBarActions = when {
                    case.pushedDetailRoute -> emptyList()
                    case.showOfflineAction -> listOf(
                        RunNoteTopBarAction(
                            iconRes = R.drawable.ic_rn_cloud_off,
                            contentDescription = "离线模式",
                            testTag = "shell_sync_action",
                            onClick = {},
                            tint = fixed.warning,
                        ),
                    )
                    else -> buildList {
                        if (!isPushed && case.selectedTab == CompanionTab.Activities) {
                            add(
                                RunNoteTopBarAction(
                                    iconRes = R.drawable.ic_rn_map,
                                    contentDescription = "足迹地图",
                                    testTag = "records_footprints_action",
                                    onClick = {},
                                ),
                            )
                        }
                        if (case.pushedFootprintsRoute || case.selectedTab == CompanionTab.Dashboard || case.selectedTab == CompanionTab.Activities) {
                            add(
                                RunNoteTopBarAction(
                                    iconRes = R.drawable.ic_rn_refresh,
                                    contentDescription = "刷新",
                                    testTag = "shell_refresh_action",
                                    onClick = {},
                                ),
                            )
                        }
                    }
                }
                val topBar = when {
                    case.pushedDetailRoute -> RunNoteTopBarConfig(
                        title = "活动详情",
                        navigationBackTag = "activity_detail_back_button",
                        onNavigateBack = {},
                    )
                    case.pushedFootprintsRoute -> RunNoteTopBarConfig(
                        title = "足迹",
                        navigationBackTag = "footprints_back",
                        onNavigateBack = {},
                        actions = topBarActions,
                    )
                    else -> RunNoteTopBarConfig(
                        title = case.selectedTab.label,
                        actions = topBarActions,
                    )
                }

                RunNoteScaffold(
                    destinations = destinationsFor(case.healthAvailable),
                    currentRoute = if (case.pushedFootprintsRoute) "footprints" else case.selectedTab.route,
                    onSelectDestination = {},
                    topBar = topBar,
                    primaryFab = primaryFab,
                    showNavigationChrome = !isPushed,
                    fullScreenContent = false,
                ) {
                    val widthClass = LocalRunNoteWindowWidthClass.current
                    val compactFabVisible = LocalRunNoteCompactFabVisible.current
                    val horizontalPad = if (widthClass == RunNoteWindowWidthClass.Compact) {
                        RunNoteTheme.dimens.pageMarginCompact
                    } else {
                        RunNoteTheme.dimens.pageMarginMedium
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                horizontal = horizontalPad,
                                vertical = RunNoteTheme.androidSpacing.space4,
                            )
                            .testTag("shell_baseline_body"),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        RunNoteCard(
                            level = RunNoteSurfaceLevel.Low,
                            modifier = Modifier.testTag("shell_panel_${case.fileName}"),
                        ) {
                            Text(
                                text = when {
                                    case.pushedDetailRoute -> "推送页面内容区域"
                                    case.pushedFootprintsRoute -> "推送足迹页面内容区域"
                                    else -> "壳层布局基线 · ${case.selectedTab.label}"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            RunNoteKeyValueRow(
                                label = "窗口分级",
                                value = widthClass.name,
                            )
                            RunNoteKeyValueRow(
                                label = "配色方案",
                                value = case.dynamicPalette?.let { "dynamic:$it" } ?: "brand",
                            )
                            RunNoteKeyValueRow(
                                label = "Compact FAB 可见",
                                value = compactFabVisible.toString(),
                            )
                        }
                        if (case.recordingInProgress) {
                            RunNoteInlineBanner(
                                message = "记录中胶囊保持固定票据黄，不随壁纸动态变色",
                                tone = RunNoteBannerTone.Info,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun runCases(cases: List<ShellCase>) {
        if (!ScreenshotBaselineSupport.isUpdateMode()) {
            ScreenshotBaselineSupport.verifyDirectoryManifest("shell", EXPECTED_BASELINE_PATHS)
        }
        var activeCase by mutableStateOf(cases.first())
        composeRule.setContent {
            key(activeCase) {
                RenderShellCase(activeCase)
            }
        }
        cases.forEach { case ->
            composeRule.runOnIdle { activeCase = case }
            composeRule.waitForIdle()
            assertShellAssertions(case)
            val bitmap = ScreenshotBaselineSupport.captureComposeBitmap(composeRule)
            try {
                ScreenshotBaselineSupport.assertMatchesBaseline("shell/${case.fileName}.png", bitmap)
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun assertShellAssertions(case: ShellCase) {
        composeRule.onNodeWithTag("shell_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("shell_baseline_body").assertIsDisplayed()
        composeRule.onNodeWithTag("shell_panel_${case.fileName}").assertIsDisplayed()
        if (case.pushedDetailRoute) {
            composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
            composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
            composeRule.onNodeWithTag("activity_detail_back_button").assertIsDisplayed()
            return
        }
        if (case.pushedFootprintsRoute) {
            composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
            composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
            composeRule.onNodeWithTag("footprints_back").assertIsDisplayed()
            if (case.recordingInProgress) {
                composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
            } else {
                composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
            }
            return
        }
        composeRule.onNodeWithTag(case.selectedTab.testTag).assertIsSelected()
        if (!case.healthAvailable) {
            composeRule.onNodeWithTag("nav_tab_health").assertDoesNotExist()
        }
        if (case.expectRail) {
            composeRule.onNodeWithTag("companion_nav_rail").assertIsDisplayed()
            composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        } else {
            composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
            composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
        }
        if (case.recordingInProgress) {
            composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
        } else if (case.selectedTab == CompanionTab.Dashboard || case.selectedTab == CompanionTab.Activities) {
            composeRule.onNodeWithTag("nav_record").assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-mdpi")
    fun compact390x844Matrix() = runCases(COMPACT_390X844_CASES)

    @Test
    @Config(qualifiers = "w390dp-h720dp-mdpi")
    fun compact390x720AdditionalShellSize() = runCases(COMPACT_390X720_CASES)

    @Test
    @Config(qualifiers = "w320dp-h720dp-mdpi")
    fun compact320x720FontScale200Matrix() = runCases(COMPACT_320X720_FS2_CASES)

    @Test
    @Config(qualifiers = "w768dp-h1024dp-mdpi")
    fun medium768x1024Matrix() = runCases(MEDIUM_768X1024_CASES)

    @Test
    @Config(qualifiers = "w1440dp-h900dp-mdpi")
    fun expanded1440x900Matrix() = runCases(EXPANDED_1440X900_CASES)

    private fun dispatchSystemInsets(
        statusBarTop: Dp = 24.dp,
        navBarBottom: Dp = 48.dp,
        displayCutoutLeft: Dp = 0.dp,
    ) {
        composeRule.runOnUiThread {
            val contentView = composeRule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            val rootView = contentView.getChildAt(0) ?: contentView
            val statusPx = with(composeRule.density) { statusBarTop.roundToPx() }
            val navPx = with(composeRule.density) { navBarBottom.roundToPx() }
            val cutoutLeftPx = with(composeRule.density) { displayCutoutLeft.roundToPx() }
            val builder = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), AndroidXInsets.of(0, statusPx, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), AndroidXInsets.of(0, 0, 0, navPx))
            if (cutoutLeftPx > 0) {
                builder.setInsets(WindowInsetsCompat.Type.displayCutout(), AndroidXInsets.of(cutoutLeftPx, 0, 0, 0))
            }
            ViewCompat.dispatchApplyWindowInsets(rootView, builder.build())
        }
        composeRule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-mdpi")
    fun compact390x844SystemInsetsAndPushedRoute() {
        if (!ScreenshotBaselineSupport.isUpdateMode()) {
            ScreenshotBaselineSupport.verifyDirectoryManifest("shell", EXPECTED_BASELINE_PATHS)
        }
        val topLevelCase = COMPACT_INSET_CASES[0]
        val pushedCase = COMPACT_INSET_CASES[1]
        var activeCase by mutableStateOf(topLevelCase)
        composeRule.setContent {
            key(activeCase) {
                RenderShellCase(activeCase)
            }
        }
        dispatchSystemInsets(statusBarTop = 24.dp, navBarBottom = 48.dp)
        assertShellAssertions(topLevelCase)
        val topBarBounds = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
        assertTrue("TopAppBar should absorb 24dp status bar inset", topBarBounds.bottom >= 80.dp)
        val lightBmp = ScreenshotBaselineSupport.captureComposeBitmap(composeRule)
        try {
            ScreenshotBaselineSupport.assertMatchesBaseline("shell/${topLevelCase.fileName}.png", lightBmp)
        } finally {
            lightBmp.recycle()
        }

        composeRule.runOnIdle { activeCase = pushedCase }
        composeRule.waitForIdle()
        // Re-dispatch WindowInsets after key(activeCase) remounts the Compose tree under Robolectric.
        dispatchSystemInsets(statusBarTop = 24.dp, navBarBottom = 48.dp)
        assertShellAssertions(pushedCase)
        val pushedTopBarBounds = composeRule.onNodeWithTag("shell_top_bar").getBoundsInRoot()
        assertTrue("Pushed TopAppBar should absorb 24dp status bar inset", pushedTopBarBounds.bottom >= 80.dp)
        val pushedBmp = ScreenshotBaselineSupport.captureComposeBitmap(composeRule)
        try {
            ScreenshotBaselineSupport.assertMatchesBaseline("shell/${pushedCase.fileName}.png", pushedBmp)
        } finally {
            pushedBmp.recycle()
        }
    }

    @Test
    @Config(qualifiers = "w768dp-h1024dp-mdpi")
    fun medium768x1024SystemInsetsWithRail() {
        if (!ScreenshotBaselineSupport.isUpdateMode()) {
            ScreenshotBaselineSupport.verifyDirectoryManifest("shell", EXPECTED_BASELINE_PATHS)
        }
        val case = MEDIUM_INSET_CASE
        composeRule.setContent {
            RenderShellCase(case)
        }
        dispatchSystemInsets(statusBarTop = 24.dp, navBarBottom = 24.dp, displayCutoutLeft = 16.dp)
        assertShellAssertions(case)
        val bmp = ScreenshotBaselineSupport.captureComposeBitmap(composeRule)
        try {
            ScreenshotBaselineSupport.assertMatchesBaseline("shell/${case.fileName}.png", bmp)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun shellBaselineManifestMatchesDirectoryExactly() {
        if (!ScreenshotBaselineSupport.isUpdateMode()) {
            ScreenshotBaselineSupport.verifyDirectoryManifest("shell", EXPECTED_BASELINE_PATHS)
        }
    }

    companion object {
        private val COMPACT_390X844_CASES = listOf(
            ShellCase("shell_390x844_brand_light", darkTheme = false, expectRail = false),
            ShellCase("shell_390x844_brand_dark", darkTheme = true, expectRail = false),
            ShellCase("shell_390x844_dynamic_blue_light", darkTheme = false, dynamicPalette = "blue", expectRail = false),
            ShellCase(
                "shell_390x844_dynamic_blue_dark",
                darkTheme = true,
                dynamicPalette = "blue",
                selectedTab = CompanionTab.Activities,
                expectRail = false,
            ),
            ShellCase(
                "shell_390x844_dynamic_monochrome_light_recording",
                darkTheme = false,
                dynamicPalette = "monochrome",
                selectedTab = CompanionTab.Activities,
                recordingInProgress = true,
                showOfflineAction = true,
                expectRail = false,
            ),
            ShellCase(
                "shell_390x844_dynamic_invalid_fallback_light",
                darkTheme = false,
                dynamicPalette = "invalidLowContrast",
                expectRail = false,
            ),
            ShellCase(
                "shell_390x844_brand_light_health_tab",
                darkTheme = false,
                selectedTab = CompanionTab.Health,
                expectRail = false,
            ),
            ShellCase(
                "shell_390x844_brand_dark_health_tab",
                darkTheme = true,
                selectedTab = CompanionTab.Health,
                expectRail = false,
            ),
            ShellCase(
                "shell_390x844_brand_light_footprints_pushed_recording",
                darkTheme = false,
                pushedFootprintsRoute = true,
                recordingInProgress = true,
                expectRail = false,
            ),
            ShellCase(
                "shell_390x844_brand_light_three_tabs_no_health",
                darkTheme = false,
                healthAvailable = false,
                expectRail = false,
            ),
        )

        private val COMPACT_390X720_CASES = listOf(
            ShellCase(
                "shell_390x720_brand_light",
                darkTheme = false,
                selectedTab = CompanionTab.Health,
                expectRail = false,
            ),
            ShellCase(
                "shell_390x720_brand_dark",
                darkTheme = true,
                selectedTab = CompanionTab.Account,
                recordingInProgress = true,
                expectRail = false,
            ),
        )

        private val COMPACT_320X720_FS2_CASES = listOf(
            ShellCase(
                "shell_320x720_fs2_brand_light",
                darkTheme = false,
                selectedTab = CompanionTab.Dashboard,
                fontScale = 2.0f,
                expectRail = false,
            ),
            ShellCase(
                "shell_320x720_fs2_brand_dark_three_tabs",
                darkTheme = true,
                selectedTab = CompanionTab.Dashboard,
                healthAvailable = false,
                fontScale = 2.0f,
                expectRail = false,
            ),
        )

        private val MEDIUM_768X1024_CASES = listOf(
            ShellCase("shell_768x1024_brand_light", darkTheme = false, expectRail = true),
            ShellCase("shell_768x1024_brand_dark", darkTheme = true, expectRail = true),
            ShellCase(
                "shell_768x1024_dynamic_purple_light",
                darkTheme = false,
                dynamicPalette = "purple",
                selectedTab = CompanionTab.Activities,
                expectRail = true,
            ),
            ShellCase(
                "shell_768x1024_dynamic_monochrome_dark_recording",
                darkTheme = true,
                dynamicPalette = "monochrome",
                selectedTab = CompanionTab.Health,
                recordingInProgress = true,
                expectRail = true,
            ),
        )

        private val EXPANDED_1440X900_CASES = listOf(
            ShellCase("shell_1440x900_brand_light", darkTheme = false, expectRail = true),
            ShellCase("shell_1440x900_brand_dark", darkTheme = true, expectRail = true),
            ShellCase(
                "shell_1440x900_dynamic_orange_dark",
                darkTheme = true,
                dynamicPalette = "orange",
                selectedTab = CompanionTab.Account,
                expectRail = true,
            ),
            ShellCase(
                "shell_1440x900_dynamic_blue_light_recording",
                darkTheme = false,
                dynamicPalette = "blue",
                selectedTab = CompanionTab.Activities,
                recordingInProgress = true,
                expectRail = true,
            ),
        )

        private val COMPACT_INSET_CASES = listOf(
            ShellCase("shell_390x844_brand_light_insets", darkTheme = false, expectRail = false),
            ShellCase(
                "shell_390x844_brand_dark_pushed_insets",
                darkTheme = true,
                pushedDetailRoute = true,
                expectRail = false,
            ),
        )

        private val MEDIUM_INSET_CASE = ShellCase(
            "shell_768x1024_brand_light_insets",
            darkTheme = false,
            expectRail = true,
        )

        val EXPECTED_BASELINE_PATHS: Set<String> = (
            COMPACT_390X844_CASES +
                COMPACT_390X720_CASES +
                COMPACT_320X720_FS2_CASES +
                MEDIUM_768X1024_CASES +
                EXPANDED_1440X900_CASES +
                COMPACT_INSET_CASES +
                MEDIUM_INSET_CASE
            ).mapTo(linkedSetOf()) { "shell/${it.fileName}.png" }
    }
}
