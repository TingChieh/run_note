package com.tingchieh.runnote.ui.components

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.testing.PixelComparisonConfig
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Deterministic 160dpi (`mdpi`) cropped screenshot baseline matrix for B4 Material 3 base
 * components across:
 * - Component families: buttons, fields, surfaces, states (loading/empty/error), banners, rows, filters
 * - Light and dark themes
 * - Brand scheme + dynamic-color fixtures (`blue`, `purple`, `orange`, `monochrome`, `invalidLowContrast`)
 * - Font scale 1.0 (390dp, 768dp, 1440dp) and 2.0 (320dp & 390dp with long labels)
 * - Enabled, disabled, selected, loading, empty, error, collapsed/expanded states
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class B4ComponentsBaselineTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private enum class ComponentGroup(val slug: String) {
        BUTTONS("buttons"),
        FIELDS("fields"),
        SURFACES("surfaces"),
        STATES("states"),
        BANNERS("banners"),
        ROWS("rows"),
        FILTERS("filters"),
    }

    private data class ComponentCase(
        val fileName: String,
        val group: ComponentGroup,
        val widthDp: Int,
        val darkTheme: Boolean,
        val dynamicPalette: String? = null,
        val fontScale: Float = 1.0f,
        val longLabels: Boolean = false,
    )

    @Composable
    private fun RenderComponentCase(case: ComponentCase) {
        val baseDensity = LocalDensity.current
        val dynamicScheme = case.dynamicPalette?.let { palette ->
            ScreenshotBaselineSupport.loadDynamicFixtureScheme(palette, case.darkTheme)
        }
        CompositionLocalProvider(
            LocalDensity provides Density(density = baseDensity.density, fontScale = case.fontScale),
        ) {
            RunNoteTheme(
                darkTheme = case.darkTheme,
                useSystemColor = case.dynamicPalette != null,
                reduceMotion = true,
                sdkInt = Build.VERSION_CODES.S,
                dynamicColorSchemeProvider = { dynamicScheme },
            ) {
                Box(
                    modifier = Modifier
                        .width(case.widthDp.dp)
                        .background(MaterialTheme.colorScheme.background)
                        .testTag("baseline_crop_root")
                        .padding(RunNoteTheme.androidSpacing.space4),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("panel_${case.fileName}"),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        when (case.group) {
                            ComponentGroup.BUTTONS -> ButtonsPanel(longLabels = case.longLabels)
                            ComponentGroup.FIELDS -> FieldsPanel(longLabels = case.longLabels)
                            ComponentGroup.SURFACES -> SurfacesPanel(longLabels = case.longLabels)
                            ComponentGroup.STATES -> StatesPanel(longLabels = case.longLabels)
                            ComponentGroup.BANNERS -> BannersPanel(longLabels = case.longLabels)
                            ComponentGroup.ROWS -> RowsPanel(longLabels = case.longLabels)
                            ComponentGroup.FILTERS -> FiltersPanel(longLabels = case.longLabels)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ButtonsPanel(longLabels: Boolean) {
        if (longLabels) {
            RunNoteButton(
                text = "保存并应用当前设备外观偏好设置",
                onClick = {},
                emphasis = RunNoteButtonEmphasis.Filled,
                fullWidth = true,
            )
            RunNoteButton(
                text = "删除本地离线缓存记录（不可恢复）",
                onClick = {},
                emphasis = RunNoteButtonEmphasis.Outlined,
                danger = true,
                fullWidth = true,
            )
            RunNoteButton(
                text = "正在上传轨迹数据…",
                onClick = {},
                emphasis = RunNoteButtonEmphasis.Tonal,
                loading = true,
                fullWidth = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin)) {
                RunNoteIconAction(iconRes = R.drawable.ic_rn_refresh, contentDescription = "刷新", onClick = {})
                RunNoteIconAction(iconRes = R.drawable.ic_rn_layers, contentDescription = "图层", onClick = {}, tonal = true)
                RunNoteIconAction(iconRes = R.drawable.ic_rn_refresh, contentDescription = "禁用", onClick = {}, enabled = false)
            }
            return
        }

        Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteButton(text = "开始", onClick = {}, emphasis = RunNoteButtonEmphasis.Filled)
            RunNoteButton(text = "次要", onClick = {}, emphasis = RunNoteButtonEmphasis.Tonal)
            RunNoteButton(text = "边框", onClick = {}, emphasis = RunNoteButtonEmphasis.Outlined)
            RunNoteButton(text = "文字", onClick = {}, emphasis = RunNoteButtonEmphasis.Text)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteButton(
                text = "开跑",
                onClick = {},
                emphasis = RunNoteButtonEmphasis.Filled,
                leadingIconRes = R.drawable.ic_rn_play,
            )
            RunNoteButton(text = "提交中", onClick = {}, loading = true)
            RunNoteButton(text = "禁用", onClick = {}, enabled = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2)) {
            RunNoteButton(text = "删除", onClick = {}, danger = true)
            RunNoteButton(text = "移除", onClick = {}, emphasis = RunNoteButtonEmphasis.Outlined, danger = true)
            RunNoteButton(text = "禁用", onClick = {}, emphasis = RunNoteButtonEmphasis.Outlined, enabled = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin)) {
            RunNoteIconAction(iconRes = R.drawable.ic_rn_refresh, contentDescription = "刷新", onClick = {})
            RunNoteIconAction(iconRes = R.drawable.ic_rn_layers, contentDescription = "图层", onClick = {}, tonal = true)
            RunNoteIconAction(iconRes = R.drawable.ic_rn_refresh, contentDescription = "禁用", onClick = {}, enabled = false)
        }
    }

    @Composable
    private fun FieldsPanel(longLabels: Boolean) {
        if (longLabels) {
            RunNoteTextField(
                value = "runner.long.account@example.test",
                onValueChange = {},
                label = "账号登录邮箱地址",
                supportingText = "仅用于本机鉴权校验，不会上传至公开主页",
            )
            RunNoteTextField(
                value = "http://bad.local",
                onValueChange = {},
                label = "服务端访问地址",
                errorText = "请填写带 HTTPS 协议的完整域名地址",
            )
            RunNoteTextField(
                value = "已锁定本机配置",
                onValueChange = {},
                label = "当前同步状态",
                enabled = false,
            )
            return
        }

        RunNoteTextField(
            value = "",
            onValueChange = {},
            label = "邮箱",
            placeholder = "runner@example.test",
            supportingText = "用于登录 RunNote 账号",
        )
        RunNoteTextField(
            value = "河畔晨跑 10 km",
            onValueChange = {},
            label = "训练名称",
        )
        RunNoteTextField(
            value = "invalid@",
            onValueChange = {},
            label = "服务器地址",
            errorText = "请输入有效的 HTTPS 地址",
        )
        RunNoteTextField(
            value = "只读设备配置",
            onValueChange = {},
            label = "设备标识",
            supportingText = "不可更改",
            enabled = false,
        )
    }

    @Composable
    private fun SurfacesPanel(longLabels: Boolean) {
        if (longLabels) {
            RunNoteSectionHeader(
                title = "长标题训练统计与恢复概况",
                actionLabel = "查看",
                onAction = {},
            )
            RunNoteCard(level = RunNoteSurfaceLevel.Standard, bordered = true) {
                Text(
                    text = "外层卡片容器 · 200% 字体缩放下自动换行且无截断",
                    style = MaterialTheme.typography.bodyMedium,
                )
                RunNoteCard(level = RunNoteSurfaceLevel.High) {
                    Text(
                        text = "嵌套高阶表面卡片（1dp 边框隔离）",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            RunNoteDivider(insetStart = false)
            return
        }

        RunNoteSectionHeader(
            title = "训练概况",
            actionLabel = "查看全部",
            onAction = {},
        )
        RunNoteSectionHeader(
            title = "外观与偏好",
            compact = true,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            listOf(RunNoteSurfaceLevel.Lowest, RunNoteSurfaceLevel.Low, RunNoteSurfaceLevel.Standard).forEach { lvl ->
                RunNoteCard(
                    level = lvl,
                    bordered = lvl == RunNoteSurfaceLevel.Lowest,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = lvl.name, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
        ) {
            listOf(RunNoteSurfaceLevel.High, RunNoteSurfaceLevel.Highest).forEach { lvl ->
                RunNoteCard(
                    level = lvl,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = lvl.name, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        RunNoteCard(level = RunNoteSurfaceLevel.Low, onClick = {}) {
            Text(text = "可点击卡片", style = MaterialTheme.typography.titleSmall)
            RunNoteCard(level = RunNoteSurfaceLevel.High) {
                Text(text = "内层嵌套卡片", style = MaterialTheme.typography.bodyMedium)
            }
        }
        RunNoteDivider(insetStart = false)
        RunNoteDivider(insetStart = true)
    }

    @Composable
    private fun StatesPanel(longLabels: Boolean) {
        if (longLabels) {
            RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                RunNoteSkeleton(lineCount = 2)
            }
            RunNoteEmptyState(
                title = "暂无符合条件的跑步记录",
                description = "当前筛选条件下未找到同步记录，可清除筛选后刷新。",
                actionLabel = "清除筛选并刷新",
                onAction = {},
            )
            RunNoteErrorState(
                title = "同步服务暂时不可用",
                description = "服务器返回超时错误，本机缓存仍可离线浏览。",
                actionLabel = "重新加载",
                onAction = {},
            )
            return
        }

        RunNoteCard(level = RunNoteSurfaceLevel.Low) {
            RunNoteSkeleton(lineCount = 3)
        }
        RunNoteEmptyState(
            title = "暂无跑步记录",
            description = "完成第一次跑步后将在此展示。",
            actionLabel = "刷新",
            onAction = {},
        )
        RunNoteErrorState(
            title = "加载失败",
            description = "请检查网络连接后重试。",
            actionLabel = "重试",
            onAction = {},
        )
    }

    @Composable
    private fun BannersPanel(longLabels: Boolean) {
        if (longLabels) {
            RunNoteInlineBanner(
                message = "同步失败：服务端拒绝凭据或请求超时，请重新登录后再试。",
                tone = RunNoteBannerTone.Error,
                actionLabel = "重新同步",
                onAction = {},
            )
            RunNoteInlineBanner(
                message = "当前处于离线缓存模式，展示的数据可能并非最新状态。",
                tone = RunNoteBannerTone.Warning,
            )
            RunNoteInlineBanner(
                message = "健康数据仅在本机只读展示，不会上传或进入分享海报。",
                tone = RunNoteBannerTone.Info,
            )
            return
        }

        RunNoteInlineBanner(
            message = "同步失败：网络超时",
            tone = RunNoteBannerTone.Error,
            actionLabel = "重试",
            onAction = {},
        )
        RunNoteInlineBanner(
            message = "当前展示离线缓存",
            tone = RunNoteBannerTone.Warning,
        )
        RunNoteInlineBanner(
            message = "已保存本机记录",
            tone = RunNoteBannerTone.Success,
        )
        RunNoteInlineBanner(
            message = "健康数据仅本机只读",
            tone = RunNoteBannerTone.Info,
            actionLabel = "详情",
            onAction = {},
        )
    }

    @Composable
    private fun RowsPanel(longLabels: Boolean) {
        if (longLabels) {
            RunNoteCard(level = RunNoteSurfaceLevel.Low) {
                RunNoteListRow(
                    headline = "城市滨江半程马拉松节奏跑训练",
                    overlineText = "2026-10-18 · 节奏跑",
                    supportingText = "21.10 km · 1:42:35 · 4'52\"/km",
                    leadingIconRes = R.drawable.ic_rn_route,
                    showDivider = true,
                )
                RunNoteKeyValueRow(
                    label = "年度累计有效跑步总里程",
                    value = "1,234.5",
                    unit = "km",
                )
                RunNoteKeyValueRow(
                    label = "平均心率指标",
                    value = CompanionFormatters.MISSING_VALUE,
                    unit = "bpm",
                )
                RunNoteDisclosure(
                    title = "隐私与数据边界详细说明",
                    expanded = true,
                    onToggle = {},
                ) {
                    Text(
                        text = "健康与位置明细仅保留在本机，不会进入分享图。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            return
        }

        RunNoteCard(level = RunNoteSurfaceLevel.Low) {
            RunNoteListRow(
                headline = "单行列表项",
                showDivider = true,
            )
            RunNoteListRow(
                headline = "外观设置",
                supportingText = "深色模式与系统取色",
                leadingIconRes = R.drawable.ic_rn_user,
                trailingText = "跟随系统",
                onClick = {},
                showDivider = true,
            )
            RunNoteListRow(
                headline = "周日长距离",
                overlineText = "2026-10-18 · 有氧",
                supportingText = "16.4 km · 1:28:10 · 5'22\"/km",
                leadingIconRes = R.drawable.ic_rn_route,
            )
            RunNoteKeyValueRow(
                label = "年度累计里程",
                value = "1,234.5",
                unit = "km",
            )
            RunNoteKeyValueRow(
                label = "平均心率",
                value = CompanionFormatters.MISSING_VALUE,
                unit = "bpm",
            )
            RunNoteDisclosure(
                title = "已收起说明",
                expanded = false,
                onToggle = {},
            ) {
                Text("隐藏内容")
            }
            RunNoteDisclosure(
                title = "地图与隐私说明",
                expanded = true,
                onToggle = {},
            ) {
                Text(
                    text = "轨迹仅在本机渲染",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    @Composable
    private fun FiltersPanel(longLabels: Boolean) {
        if (longLabels) {
            Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin)) {
                RunNoteFilterChip(label = "全部记录", selected = true, onClick = {})
                RunNoteFilterChip(label = "长距离", selected = false, onClick = {})
            }
            RunNoteSegmentedSelector(
                options = listOf(
                    RunNoteSegmentOption("system", "跟随系统外观"),
                    RunNoteSegmentOption("light", "浅色模式"),
                    RunNoteSegmentOption("dark", "深色模式"),
                ),
                selectedValue = "system",
                onSelect = {},
                enabled = true,
            )
            RunNoteSegmentedSelector(
                options = listOf(
                    RunNoteSegmentOption("system", "跟随系统外观"),
                    RunNoteSegmentOption("light", "浅色模式"),
                ),
                selectedValue = "light",
                onSelect = {},
                enabled = false,
            )
            return
        }

        Row(horizontalArrangement = Arrangement.spacedBy(RunNoteTheme.dimens.touchGapMin)) {
            RunNoteFilterChip(label = "全部", selected = true, onClick = {})
            RunNoteFilterChip(label = "有氧", selected = false, onClick = {})
            RunNoteFilterChip(label = "间歇", selected = true, onClick = {}, enabled = false)
            RunNoteFilterChip(label = "禁用", selected = false, onClick = {}, enabled = false)
        }
        RunNoteSegmentedSelector(
            options = listOf(
                RunNoteSegmentOption("tracks", "轨迹叠加"),
                RunNoteSegmentOption("heatmap", "热力图"),
                RunNoteSegmentOption("provinces", "省份"),
            ),
            selectedValue = "tracks",
            onSelect = {},
            enabled = true,
        )
        RunNoteSegmentedSelector(
            options = listOf(
                RunNoteSegmentOption("system", "跟随系统"),
                RunNoteSegmentOption("light", "浅色"),
                RunNoteSegmentOption("dark", "深色"),
            ),
            selectedValue = "light",
            onSelect = {},
            enabled = false,
        )
    }

    private fun captureComponentCases(
        cases: List<ComponentCase>,
        verifyBaseline: Boolean,
        onCaptured: (ComponentCase, android.graphics.Bitmap) -> Unit = { _, _ -> },
    ) {
        if (verifyBaseline && !ScreenshotBaselineSupport.isUpdateMode()) {
            ScreenshotBaselineSupport.verifyDirectoryManifest("components", EXPECTED_BASELINE_PATHS)
        }
        // Freeze monotonic clock and mount each case from an empty root with an identical initial
        // frame before advancing 400ms so InfiniteTransition (CircularProgressIndicator) and
        // RunNoteSkeleton render the exact same animation phase regardless of list position.
        composeRule.mainClock.autoAdvance = false
        var warmup by mutableStateOf(true)
        var activeCase by mutableStateOf<ComponentCase?>(null)
        composeRule.setContent {
            if (warmup) {
                // Mount and dispose a minimal root node so the first real case enters the exact
                // same Recomposer / FrameClock lifecycle as subsequent cases.
                Box(Modifier.width(1.dp))
            } else {
                activeCase?.let { current ->
                    key(current) {
                        RenderComponentCase(current)
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.runOnUiThread { warmup = false }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        cases.forEach { case ->
            composeRule.runOnUiThread { activeCase = case }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(400)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("panel_${case.fileName}").assertIsDisplayed()
            val bitmap = ScreenshotBaselineSupport.captureComposeBitmap(
                composeRule,
                cropTag = "baseline_crop_root",
            )
            try {
                if (verifyBaseline) {
                    ScreenshotBaselineSupport.assertMatchesBaseline("components/${case.fileName}.png", bitmap)
                }
                onCaptured(case, bitmap)
            } finally {
                bitmap.recycle()
                composeRule.runOnUiThread { activeCase = null }
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
            }
        }
    }

    private fun runComponentCases(cases: List<ComponentCase>) =
        captureComponentCases(cases, verifyBaseline = true)

    @Test
    @Config(qualifiers = "w390dp-h1024dp-mdpi")
    fun spinnerAndSkeletonFramesAreIndependentOfCaseOrder() {
        val sampleCases = listOf(
            PHONE_390_CASES.first { it.fileName == "buttons_390_brand_light" },
            PHONE_390_CASES.first { it.fileName == "fields_390_brand_light" },
            PHONE_390_CASES.first { it.fileName == "states_390_brand_light" },
        )
        val forwardPass = mutableMapOf<String, android.graphics.Bitmap>()
        val reversedPass = mutableMapOf<String, android.graphics.Bitmap>()
        var captureIndex = 0
        try {
            // Capture [buttons, fields, states] followed by [states, fields, buttons] in a single
            // composition host so position 0 vs position 5 (and 2 vs 3) must yield identical pixels.
            captureComponentCases(sampleCases + sampleCases.reversed(), verifyBaseline = false) { case, bmp ->
                val target = if (captureIndex < sampleCases.size) forwardPass else reversedPass
                target[case.fileName] = bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                captureIndex++
            }
            val strictConfig = PixelComparisonConfig(
                maxChannelDelta = 0,
                maxDiffPixelFraction = 0.0,
                maxTileDiffPixels = 0,
            )
            sampleCases.forEach { case ->
                val forwardBmp = forwardPass.getValue(case.fileName)
                val reversedBmp = reversedPass.getValue(case.fileName)
                val pairDiff = ScreenshotBaselineSupport.compareBitmaps(forwardBmp, reversedBmp, strictConfig)
                assertEquals(
                    "Order changed captured pixels for ${case.fileName}",
                    0,
                    pairDiff.diffPixels,
                )
                ScreenshotBaselineSupport.assertMatchesBaseline("components/${case.fileName}.png", forwardBmp)
                ScreenshotBaselineSupport.assertMatchesBaseline("components/${case.fileName}.png", reversedBmp)
            }
            assertEquals(sampleCases.size, reversedPass.size)
        } finally {
            forwardPass.values.forEach { it.recycle() }
            reversedPass.values.forEach { it.recycle() }
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h1024dp-mdpi")
    fun phone390BrandAndDynamicMatrix() = runComponentCases(PHONE_390_CASES)

    @Test
    @Config(qualifiers = "w320dp-h1400dp-mdpi")
    fun narrow320FontScale2LongLabelsMatrix() = runComponentCases(NARROW_320_FS2_CASES)

    @Test
    @Config(qualifiers = "w768dp-h1024dp-mdpi")
    fun tablet768ResponsiveComponentsMatrix() = runComponentCases(TABLET_768_CASES)

    @Test
    @Config(qualifiers = "w1440dp-h900dp-mdpi")
    fun expanded1440ResponsiveComponentsMatrix() = runComponentCases(EXPANDED_1440_CASES)

    @Test
    fun componentBaselineManifestMatchesDirectoryExactly() {
        if (!ScreenshotBaselineSupport.isUpdateMode()) {
            ScreenshotBaselineSupport.verifyDirectoryManifest("components", EXPECTED_BASELINE_PATHS)
        }
    }

    companion object {
        private val PHONE_390_CASES = buildList {
            // Brand Light & Dark across all 7 component groups
            ComponentGroup.entries.forEach { group ->
                add(ComponentCase("${group.slug}_390_brand_light", group, 390, darkTheme = false))
                add(ComponentCase("${group.slug}_390_brand_dark", group, 390, darkTheme = true))
            }
            // Dynamic Blue Light & Dark across all 7 component groups
            ComponentGroup.entries.forEach { group ->
                add(ComponentCase("${group.slug}_390_dynamic_blue_light", group, 390, darkTheme = false, dynamicPalette = "blue"))
                add(ComponentCase("${group.slug}_390_dynamic_blue_dark", group, 390, darkTheme = true, dynamicPalette = "blue"))
            }
            // Additional deterministic dynamic fixtures: purple, orange, monochrome, invalidLowContrast fallback
            listOf(ComponentGroup.BUTTONS, ComponentGroup.SURFACES, ComponentGroup.FILTERS).forEach { group ->
                add(ComponentCase("${group.slug}_390_dynamic_purple_light", group, 390, darkTheme = false, dynamicPalette = "purple"))
            }
            listOf(ComponentGroup.BUTTONS, ComponentGroup.STATES, ComponentGroup.BANNERS).forEach { group ->
                add(ComponentCase("${group.slug}_390_dynamic_orange_dark", group, 390, darkTheme = true, dynamicPalette = "orange"))
            }
            listOf(ComponentGroup.BUTTONS, ComponentGroup.ROWS, ComponentGroup.FILTERS).forEach { group ->
                add(ComponentCase("${group.slug}_390_dynamic_monochrome_light", group, 390, darkTheme = false, dynamicPalette = "monochrome"))
                add(ComponentCase("${group.slug}_390_dynamic_monochrome_dark", group, 390, darkTheme = true, dynamicPalette = "monochrome"))
            }
            listOf(ComponentGroup.BUTTONS, ComponentGroup.BANNERS).forEach { group ->
                add(ComponentCase("${group.slug}_390_dynamic_invalid_fallback_light", group, 390, darkTheme = false, dynamicPalette = "invalidLowContrast"))
            }
            // Font scale 2.0 on 390dp phone with dynamic blue
            add(
                ComponentCase(
                    "buttons_390_fs2_dynamic_blue_light",
                    ComponentGroup.BUTTONS,
                    390,
                    darkTheme = false,
                    dynamicPalette = "blue",
                    fontScale = 2.0f,
                    longLabels = true,
                ),
            )
            add(
                ComponentCase(
                    "filters_390_fs2_dynamic_blue_light",
                    ComponentGroup.FILTERS,
                    390,
                    darkTheme = false,
                    dynamicPalette = "blue",
                    fontScale = 2.0f,
                    longLabels = true,
                ),
            )
        }

        private val NARROW_320_FS2_CASES = buildList {
            ComponentGroup.entries.forEach { group ->
                add(
                    ComponentCase(
                        fileName = "${group.slug}_320_fs2_brand_light",
                        group = group,
                        widthDp = 320,
                        darkTheme = false,
                        fontScale = 2.0f,
                        longLabels = true,
                    ),
                )
            }
            listOf(ComponentGroup.BANNERS, ComponentGroup.ROWS, ComponentGroup.FILTERS).forEach { group ->
                add(
                    ComponentCase(
                        fileName = "${group.slug}_320_fs2_brand_dark",
                        group = group,
                        widthDp = 320,
                        darkTheme = true,
                        fontScale = 2.0f,
                        longLabels = true,
                    ),
                )
            }
        }

        private val TABLET_768_CASES = listOf(
            ComponentCase("filters_768_brand_light", ComponentGroup.FILTERS, 768, darkTheme = false),
            ComponentCase("rows_768_brand_dark", ComponentGroup.ROWS, 768, darkTheme = true),
        )

        private val EXPANDED_1440_CASES = listOf(
            ComponentCase("surfaces_1440_brand_light", ComponentGroup.SURFACES, 1440, darkTheme = false),
            ComponentCase("banners_1440_brand_dark", ComponentGroup.BANNERS, 1440, darkTheme = true),
        )

        val EXPECTED_BASELINE_PATHS: Set<String> = (
            PHONE_390_CASES +
                NARROW_320_FS2_CASES +
                TABLET_768_CASES +
                EXPANDED_1440_CASES
            ).mapTo(linkedSetOf()) { "components/${it.fileName}.png" }
    }
}
