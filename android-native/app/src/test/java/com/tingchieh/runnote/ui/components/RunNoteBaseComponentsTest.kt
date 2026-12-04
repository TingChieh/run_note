package com.tingchieh.runnote.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColorSchemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class RunNoteBaseComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun blueDynamicLightScheme() = lightColorScheme(
        primary = Color(0xFF2855B8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9E2FF),
        onPrimaryContainer = Color(0xFF001849),
        secondary = Color(0xFF575E71),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFDCE1FF),
        onSecondaryContainer = Color(0xFF00164F),
        surface = Color(0xFFFAF8FF),
        onSurface = Color(0xFF1A1B21),
        onSurfaceVariant = Color(0xFF44464F),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF4F3FA),
        surfaceContainer = Color(0xFFEEEDF7),
        surfaceContainerHigh = Color(0xFFE8E7EF),
        surfaceContainerHighest = Color(0xFFE2E2EA),
        outline = Color(0xFF757780),
        outlineVariant = Color(0xFFC5C6D0),
        inverseSurface = Color(0xFF2F3036),
        inverseOnSurface = Color(0xFFF1F0F7),
    )

    @Test
    fun actionButtonsAndIconActionsEnforce48dpTouchTargetsAndLoadingState() {
        var clicks = 0
        var iconClicks = 0
        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteButtonEmphasis.entries.forEach { emphasis ->
                        RunNoteButton(
                            text = emphasis.name,
                            onClick = { clicks++ },
                            emphasis = emphasis,
                            modifier = Modifier.testTag("btn_${emphasis.name}"),
                        )
                    }
                    RunNoteButton(
                        text = "提交中",
                        onClick = { clicks++ },
                        loading = true,
                        modifier = Modifier.testTag("btn_loading"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin)) {
                        RunNoteIconAction(
                            iconRes = R.drawable.ic_rn_refresh,
                            contentDescription = "刷新",
                            onClick = { iconClicks++ },
                            modifier = Modifier.testTag("icon_std"),
                        )
                        RunNoteIconAction(
                            iconRes = R.drawable.ic_rn_layers,
                            contentDescription = "图层",
                            onClick = { iconClicks++ },
                            tonal = true,
                            liveRegion = LiveRegionMode.Polite,
                            modifier = Modifier.testTag("icon_tonal"),
                        )
                    }
                }
            }
        }

        RunNoteButtonEmphasis.entries.forEach { emphasis ->
            composeRule.onNodeWithTag("btn_${emphasis.name}")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .performClick()
        }
        assertEquals(RunNoteButtonEmphasis.entries.size, clicks)

        composeRule.onNodeWithTag("btn_loading")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(48.dp)

        composeRule.onNodeWithTag("icon_std")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionEquals("刷新")
            .performClick()

        composeRule.onNodeWithTag("icon_tonal")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .performClick()

        assertEquals(2, iconClicks)
    }

    @Test
    fun textFieldHandlesLabelErrorSemanticsAndImeNextDoneFlow() {
        var first by mutableStateOf("")
        var second by mutableStateOf("")
        var error by mutableStateOf<String?>("请输入有效邮箱")
        var doneSubmitted = false

        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    RunNoteTextField(
                        value = first,
                        onValueChange = { first = it },
                        label = "邮箱",
                        supportingText = "用于登录账号",
                        errorText = error,
                        modifier = Modifier.testTag("field_first"),
                    )
                    RunNoteTextField(
                        value = second,
                        onValueChange = { second = it },
                        label = "密码",
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                        onDone = { doneSubmitted = true },
                        modifier = Modifier.testTag("field_second"),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("field_first")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText("请输入有效邮箱").assertIsDisplayed()

        error = null
        composeRule.waitForIdle()
        composeRule.onNodeWithText("用于登录账号").assertIsDisplayed()

        composeRule.onNodeWithTag("field_first").performClick()
        composeRule.onNodeWithTag("field_first").assertIsFocused()
        composeRule.onNodeWithTag("field_first").performImeAction()
        composeRule.onNodeWithTag("field_second").assertIsFocused()

        composeRule.onNodeWithTag("field_second").performImeAction()
        assertTrue(doneSubmitted)
    }

    @Test
    fun surfacesExposeDistinctTonalHierarchyAndRejectNestedCards() {
        val capturedColors = mutableMapOf<RunNoteSurfaceLevel, Color>()
        composeRule.setContent {
            RunNoteTheme(darkTheme = true, useSystemColor = false) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteSectionHeader(
                        title = "训练概况",
                        actionLabel = "查看全部",
                        onAction = {},
                        modifier = Modifier.testTag("section_header"),
                    )
                    RunNoteSurfaceLevel.entries.forEach { level ->
                        capturedColors[level] = level.containerColor()
                        RunNoteCard(level = level, modifier = Modifier.testTag("card_${level.name}")) {
                            Text(level.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    RunNoteDivider(insetStart = true, modifier = Modifier.testTag("inset_divider"))
                }
            }
        }

        composeRule.onNodeWithText("训练概况")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("查看全部")
            .assertHeightIsAtLeast(48.dp)
        assertEquals(5, capturedColors.values.distinct().size)
        assertEquals(RunNoteBrandScheme.Dark.surfaceContainerLow, capturedColors[RunNoteSurfaceLevel.Low])
        assertEquals(RunNoteBrandScheme.Dark.surfaceContainerHigh, capturedColors[RunNoteSurfaceLevel.High])
    }

    @Test
    fun nestedRunNoteCardThrowsIllegalStateException() {
        try {
            composeRule.setContent {
                RunNoteTheme(darkTheme = false, useSystemColor = false) {
                    RunNoteCard {
                        RunNoteCard {
                            Text("nested")
                        }
                    }
                }
            }
            composeRule.waitForIdle()
            fail("Expected nested RunNoteCard to throw IllegalStateException")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("Nested RunNoteCard"))
        }
    }

    @Test
    fun statesRenderSkeletonDelayEmptyAndErrorWithLiveRegions() {
        var retried = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    RunNoteSkeleton(
                        lineCount = 3,
                        delayMs = RunNoteTheme.motion.skeletonDelayMs,
                        modifier = Modifier.testTag("delayed_skeleton"),
                    )
                    RunNoteEmptyState(
                        title = "暂无记录",
                        description = "完成第一次跑步后将在此展示。",
                        actionLabel = "刷新",
                        onAction = {},
                        modifier = Modifier.testTag("empty_state"),
                    )
                    RunNoteErrorState(
                        title = "加载失败",
                        description = "请检查网络连接后重试。",
                        actionLabel = "重试",
                        onAction = { retried = true },
                        modifier = Modifier.testTag("error_state"),
                    )
                }
            }
        }

        // Before 300ms delay elapses, delayed skeleton stays hidden
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag("delayed_skeleton").assertDoesNotExist()

        // After 300ms delay, static surfaceContainerHigh skeleton renders with Polite liveRegion
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.onNodeWithTag("delayed_skeleton")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))

        composeRule.onNodeWithTag("empty_state")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))

        composeRule.onNodeWithTag("error_state")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))

        composeRule.onNodeWithText("重试").performScrollTo().performClick()
        assertTrue(retried)
    }

    @Test
    fun inlineBannerUsesFixedStatusColorsAndMaterialYouBoundaries() {
        var actionFired = false
        var capturedPrimary: Color? = null
        var capturedFixedError: Color? = null
        var capturedFixedWarning: Color? = null

        composeRule.setContent {
            RunNoteTheme(
                darkTheme = false,
                useSystemColor = true,
                sdkInt = 35,
                dynamicColorSchemeProvider = { blueDynamicLightScheme() },
            ) {
                capturedPrimary = MaterialTheme.colorScheme.primary
                capturedFixedError = RunNoteTheme.fixed.error
                capturedFixedWarning = RunNoteTheme.fixed.warning

                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
                    RunNoteButton(
                        text = "动态主按钮",
                        onClick = {},
                        modifier = Modifier.testTag("dynamic_primary_btn"),
                    )
                    RunNoteInlineBanner(
                        message = "同步失败：网络超时",
                        tone = RunNoteBannerTone.Error,
                        actionLabel = "重试",
                        onAction = { actionFired = true },
                        modifier = Modifier.testTag("banner_error"),
                    )
                    RunNoteInlineBanner(
                        message = "当前展示离线缓存",
                        tone = RunNoteBannerTone.Warning,
                        modifier = Modifier.testTag("banner_warning"),
                    )
                    RunNoteInlineBanner(
                        message = "已保存本机",
                        tone = RunNoteBannerTone.Success,
                        modifier = Modifier.testTag("banner_success"),
                    )
                    RunNoteInlineBanner(
                        message = "只读健康数据",
                        tone = RunNoteBannerTone.Info,
                        modifier = Modifier.testTag("banner_info"),
                    )
                }
            }
        }

        // Dynamic color applies to M3 primary while fixed status colors remain immutable
        assertEquals(Color(0xFF2855B8), capturedPrimary)
        assertEquals(RunNoteFixedColorSchemes.Light.error, capturedFixedError)
        assertEquals(RunNoteFixedColorSchemes.Light.warning, capturedFixedWarning)

        composeRule.onNodeWithTag("banner_error")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        composeRule.onNodeWithTag("banner_warning")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag("banner_success")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeRule.onNodeWithTag("banner_info")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))

        composeRule.onNodeWithText("重试").performClick()
        assertTrue(actionFired)
    }

    @Test
    fun rowsAndDisclosureRespectTouchTargetsTalkBackAndReduceMotion() {
        var rowClicked = false
        var expanded by mutableStateOf(false)

        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false, reduceMotion = true) {
                Column {
                    RunNoteListRow(
                        headline = "外观设置",
                        supportingText = "深色模式与系统取色",
                        leadingIconRes = R.drawable.ic_rn_user,
                        trailingText = "跟随系统",
                        onClick = { rowClicked = true },
                        showDivider = true,
                        modifier = Modifier.testTag("list_row"),
                    )
                    RunNoteKeyValueRow(
                        label = "平均心率",
                        value = CompanionFormatters.MISSING_VALUE,
                        unit = "bpm",
                        modifier = Modifier.testTag("kv_missing"),
                    )
                    RunNoteDisclosure(
                        title = "地图与隐私说明",
                        expanded = expanded,
                        onToggle = { expanded = !expanded },
                        modifier = Modifier.testTag("disclosure"),
                    ) {
                        Text(
                            text = "轨迹仅在本机渲染",
                            modifier = Modifier.testTag("disclosure_body"),
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("list_row")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        assertTrue(rowClicked)

        composeRule.onNodeWithTag("kv_missing")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("平均心率：${CompanionFormatters.MISSING_VALUE_TALKBACK}")

        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已收起"),
        ).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("disclosure_body").assertDoesNotExist()
        composeRule.onNodeWithText("地图与隐私说明").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("disclosure_body").assertIsDisplayed()
        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已展开"),
        ).assertIsDisplayed()
    }

    @Test
    fun filterChipAndSegmentedSelectorExposeSelectionSemanticsAnd48dpTargets() {
        var selectedFilter by mutableStateOf("全部")
        var selectedMode by mutableStateOf("tracks")

        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin)) {
                        RunNoteFilterChip(
                            label = "全部",
                            selected = selectedFilter == "全部",
                            onClick = { selectedFilter = "全部" },
                            modifier = Modifier.testTag("chip_all"),
                        )
                        RunNoteFilterChip(
                            label = "长距离",
                            selected = selectedFilter == "长距离",
                            onClick = { selectedFilter = "长距离" },
                            modifier = Modifier.testTag("chip_long"),
                        )
                    }
                    RunNoteSegmentedSelector(
                        options = listOf(
                            RunNoteSegmentOption("tracks", "轨迹叠加", testTag = "seg_tracks"),
                            RunNoteSegmentOption("heatmap", "运动热力图", testTag = "seg_heatmap"),
                        ),
                        selectedValue = selectedMode,
                        onSelect = { selectedMode = it },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chip_all")
            .assertIsSelected()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("chip_long")
            .assertIsNotSelected()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals("长距离", selectedFilter)
        composeRule.onNodeWithTag("chip_long").assertIsSelected()

        composeRule.onNodeWithTag("seg_tracks")
            .assertIsSelected()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(RunNoteTheme.dimens.buttonHeight)
        composeRule.onNodeWithTag("seg_heatmap")
            .assertIsNotSelected()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(RunNoteTheme.dimens.buttonHeight)
            .performClick()
        assertEquals("heatmap", selectedMode)
        composeRule.onNodeWithTag("seg_heatmap").assertIsSelected()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-mdpi")
    fun componentsRemainReadableAndNonOverlappingAt200PercentFontScaleOn320dpWidth() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                RunNoteTheme(darkTheme = true, useSystemColor = false) {
                    Box(modifier = Modifier.width(320.dp)) {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(RunNoteTheme.dimens.pageMarginCompact),
                            verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                        ) {
                            RunNoteSectionHeader(
                                title = "个人资料设置",
                                compact = true,
                            )
                            RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                                RunNoteTextField(
                                    value = "runner@example.test",
                                    onValueChange = {},
                                    label = "邮箱地址",
                                    supportingText = "支持长说明文字换行显示",
                                    modifier = Modifier.testTag("scaled_field"),
                                )
                                RunNoteKeyValueRow(
                                    label = "年度累计跑步里程",
                                    value = "1,234.5",
                                    unit = "km",
                                    modifier = Modifier.testTag("scaled_kv"),
                                )
                                RunNoteInlineBanner(
                                    message = "网络连接不稳定，稍后重试同步",
                                    tone = RunNoteBannerTone.Warning,
                                    actionLabel = "重试",
                                    onAction = {},
                                    modifier = Modifier.testTag("scaled_banner"),
                                )
                                RunNoteButton(
                                    text = "保存设置",
                                    onClick = {},
                                    fullWidth = true,
                                    modifier = Modifier.testTag("scaled_btn"),
                                )
                            }
                            RunNoteSegmentedSelector(
                                options = listOf(
                                    RunNoteSegmentOption("a", "跟随系统", testTag = "scaled_seg_a"),
                                    RunNoteSegmentOption("b", "浅色", testTag = "scaled_seg_b"),
                                    RunNoteSegmentOption("c", "深色", testTag = "scaled_seg_c"),
                                ),
                                selectedValue = "a",
                                onSelect = {},
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("scaled_field").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("scaled_kv").assertIsDisplayed()
        composeRule.onNodeWithTag("scaled_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scaled_btn").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("scaled_seg_a").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        val kvBounds = composeRule.onNodeWithTag("scaled_kv").getBoundsInRoot()
        val bannerBounds = composeRule.onNodeWithTag("scaled_banner").getBoundsInRoot()
        assertTrue("Key-value row and banner must not overlap", kvBounds.bottom <= bannerBounds.top + 1.dp)
    }

    @Test
    fun darkDynamicModeSupportsClickableCardAndThreeLineListRow() {
        var cardClicked = false
        var dangerClicked = false
        val blueDark = darkColorScheme(
            primary = Color(0xFFB0C6FF),
            onPrimary = Color(0xFF002D6E),
            primaryContainer = Color(0xFF14429C),
            onPrimaryContainer = Color(0xFFD9E2FF),
            secondary = Color(0xFFC0C6DC),
            onSecondary = Color(0xFF2A3042),
            secondaryContainer = Color(0xFF404659),
            onSecondaryContainer = Color(0xFFDCE1FF),
            surface = Color(0xFF121318),
            onSurface = Color(0xFFE3E2E9),
            onSurfaceVariant = Color(0xFFC5C6D0),
            surfaceContainerLowest = Color(0xFF0D0E13),
            surfaceContainerLow = Color(0xFF1A1B21),
            surfaceContainer = Color(0xFF1E1F25),
            surfaceContainerHigh = Color(0xFF292A2F),
            surfaceContainerHighest = Color(0xFF34343A),
            outline = Color(0xFF8F909A),
            outlineVariant = Color(0xFF44464F),
            inverseSurface = Color(0xFFE3E2E9),
            inverseOnSurface = Color(0xFF2F3036),
        )
        var capturedFixedError: Color? = null

        composeRule.setContent {
            RunNoteTheme(
                darkTheme = true,
                useSystemColor = true,
                sdkInt = 35,
                dynamicColorSchemeProvider = { blueDark },
            ) {
                capturedFixedError = RunNoteTheme.fixed.error
                Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                    RunNoteCard(
                        level = RunNoteSurfaceLevel.Standard,
                        bordered = true,
                        onClick = { cardClicked = true },
                        modifier = Modifier.testTag("clickable_card"),
                    ) {
                        RunNoteListRow(
                            headline = "周日长距离",
                            overlineText = "2026-10-18 · 有氧",
                            supportingText = "16.4 km · 1:28:10 · 5'22\"/km",
                            leadingIconRes = R.drawable.ic_rn_route,
                            modifier = Modifier.testTag("three_line_row"),
                        )
                    }
                    RunNoteButton(
                        text = "删除记录",
                        onClick = { dangerClicked = true },
                        emphasis = RunNoteButtonEmphasis.Outlined,
                        danger = true,
                        modifier = Modifier.testTag("danger_outlined_btn"),
                    )
                }
            }
        }

        assertEquals(RunNoteFixedColorSchemes.Dark.error, capturedFixedError)
        composeRule.onNodeWithTag("three_line_row")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(88.dp)
        composeRule.onNodeWithTag("clickable_card")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(cardClicked)

        composeRule.onNodeWithTag("danger_outlined_btn")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(dangerClicked)
    }
}
