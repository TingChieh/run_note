package com.tingchieh.runnote.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import com.tingchieh.runnote.R
import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteBrandScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColorSchemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class RunNoteBaseComponentsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun colorsMatch(a: Color, b: Color, tolerance: Float = 0.04f): Boolean =
        abs(a.red - b.red) <= tolerance &&
            abs(a.green - b.green) <= tolerance &&
            abs(a.blue - b.blue) <= tolerance

    private fun captureRootView(): View =
        composeRule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    private fun captureViewBitmap(hostView: View): Bitmap {
        var captured: Bitmap? = null
        composeRule.runOnUiThread {
            val width = hostView.width.coerceAtLeast(1)
            val height = hostView.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            hostView.draw(Canvas(bmp))
            captured = bmp
        }
        return requireNotNull(captured) { "Failed to draw hostView into bitmap" }
    }

    private fun assertTouchTargetAtLeast48dp(
        node: SemanticsNodeInteraction,
        label: String,
        density: Float,
    ) {
        val touchBounds = node.fetchSemanticsNode().touchBoundsInRoot
        val touchWidthDp = (touchBounds.right - touchBounds.left) / density
        val touchHeightDp = (touchBounds.bottom - touchBounds.top) / density
        assertTrue("$label touch width expected >= 48dp, got $touchWidthDp", touchWidthDp >= 48f - 0.5f)
        assertTrue("$label touch height expected >= 48dp, got $touchHeightDp", touchHeightDp >= 48f - 0.5f)
    }

    private fun assertVisibleHeightDp(
        node: SemanticsNodeInteraction,
        expectedDp: Float,
        label: String,
        toleranceDp: Float = 1.5f,
    ) {
        val bounds = node.getBoundsInRoot()
        val heightDp = (bounds.bottom - bounds.top).value
        assertTrue(
            "Visible height of $label should match ${expectedDp}dp, got ${heightDp}dp",
            abs(heightDp - expectedDp) <= toleranceDp,
        )
    }

    private fun hasRenderedColor(
        node: SemanticsNodeInteraction,
        expectedColor: Color,
        hostView: View = captureRootView(),
        tolerance: Float = 0.04f,
    ): Boolean {
        val bmp = captureViewBitmap(hostView)
        val rect = node.fetchSemanticsNode().boundsInRoot
        val left = rect.left.toInt().coerceIn(0, bmp.width - 1)
        val top = rect.top.toInt().coerceIn(0, bmp.height - 1)
        val right = rect.right.toInt().coerceIn(left + 1, bmp.width)
        val bottom = rect.bottom.toInt().coerceIn(top + 1, bmp.height)
        for (y in top until bottom) {
            for (x in left until right) {
                val c = Color(bmp.getPixel(x, y))
                if (c.alpha >= 0.9f && colorsMatch(c, expectedColor, tolerance)) {
                    return true
                }
            }
        }
        return false
    }

    private fun assertRenderedColorPresent(
        node: SemanticsNodeInteraction,
        expectedColor: Color,
        label: String,
        hostView: View = captureRootView(),
        tolerance: Float = 0.04f,
    ) {
        assertTrue(
            "Expected rendered pixel matching $expectedColor in $label",
            hasRenderedColor(node, expectedColor, hostView, tolerance),
        )
    }

    private fun assertRenderedColorAbsent(
        node: SemanticsNodeInteraction,
        forbiddenColor: Color,
        label: String,
        hostView: View = captureRootView(),
        tolerance: Float = 0.02f,
    ) {
        assertTrue(
            "Did not expect rendered pixel matching $forbiddenColor in $label",
            !hasRenderedColor(node, forbiddenColor, hostView, tolerance),
        )
    }

    private fun pixelDifferenceFraction(
        first: SemanticsNodeInteraction,
        second: SemanticsNodeInteraction,
        hostView: View = captureRootView(),
    ): Float {
        val bmp = captureViewBitmap(hostView)
        val r1 = first.fetchSemanticsNode().boundsInRoot
        val r2 = second.fetchSemanticsNode().boundsInRoot
        val width = minOf((r1.right - r1.left).toInt(), (r2.right - r2.left).toInt())
        val height = minOf((r1.bottom - r1.top).toInt(), (r2.bottom - r2.top).toInt())
        assertTrue("Expected positive shared pixel bounds, got ${width}x$height", width > 0 && height > 0)
        val l1 = r1.left.toInt().coerceIn(0, bmp.width - width)
        val t1 = r1.top.toInt().coerceIn(0, bmp.height - height)
        val l2 = r2.left.toInt().coerceIn(0, bmp.width - width)
        val t2 = r2.top.toInt().coerceIn(0, bmp.height - height)
        var diffs = 0
        val total = width * height
        for (dy in 0 until height) {
            for (dx in 0 until width) {
                if (bmp.getPixel(l1 + dx, t1 + dy) != bmp.getPixel(l2 + dx, t2 + dy)) {
                    diffs++
                }
            }
        }
        return diffs.toFloat() / total.toFloat()
    }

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
    fun actionButtonsAndIconActionsKeepTokenVisibleHeightsAnd48dpTouchTargets() {
        var clicks = 0
        var iconClicks = 0
        val testBg = RunNoteBrandScheme.Light.background
        var capturedDensity = 0f
        composeRule.setContent {
            capturedDensity = LocalDensity.current.density
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Box(modifier = Modifier.background(testBg)) {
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
        }

        RunNoteButtonEmphasis.entries.forEach { emphasis ->
            val node = composeRule.onNodeWithTag("btn_${emphasis.name}")
                .assertIsDisplayed()
            assertTouchTargetAtLeast48dp(node, "btn_${emphasis.name}", capturedDensity)
            assertVisibleHeightDp(node, RunNoteTheme.dimens.buttonHeight.value, "btn_${emphasis.name}")
            node.performClick()
        }
        assertEquals(RunNoteButtonEmphasis.entries.size, clicks)
        assertRenderedColorPresent(composeRule.onNodeWithTag("btn_Filled"), RunNoteBrandScheme.Light.primary, "btn_Filled")
        assertRenderedColorPresent(composeRule.onNodeWithTag("btn_Tonal"), RunNoteBrandScheme.Light.secondaryContainer, "btn_Tonal")

        val loadingNode = composeRule.onNodeWithTag("btn_loading")
            .assertIsDisplayed()
            .assertIsNotEnabled()
        assertTouchTargetAtLeast48dp(loadingNode, "btn_loading", capturedDensity)
        assertVisibleHeightDp(loadingNode, RunNoteTheme.dimens.buttonHeight.value, "btn_loading")

        val stdIconNode = composeRule.onNodeWithTag("icon_std")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("刷新")
        assertTouchTargetAtLeast48dp(stdIconNode, "icon_std", capturedDensity)
        assertVisibleHeightDp(stdIconNode, RunNoteTheme.dimens.buttonHeight.value, "icon_std")
        stdIconNode.performClick()

        val tonalIconNode = composeRule.onNodeWithTag("icon_tonal")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        assertTouchTargetAtLeast48dp(tonalIconNode, "icon_tonal", capturedDensity)
        assertVisibleHeightDp(tonalIconNode, RunNoteTheme.dimens.buttonHeight.value, "icon_tonal")
        assertRenderedColorPresent(tonalIconNode, RunNoteBrandScheme.Light.secondaryContainer, "icon_tonal")
        tonalIconNode.performClick()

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
    fun surfacesExposeDistinctTonalHierarchyAndSoftNestedCards() {
        val capturedColors = mutableMapOf<RunNoteSurfaceLevel, Color>()
        var nestedClicked = false
        var innerDepthInSameWindow = -1
        var capturedDensity = 0f
        composeRule.setContent {
            capturedDensity = LocalDensity.current.density
            RunNoteTheme(darkTheme = true, useSystemColor = false) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space2),
                ) {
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
                    RunNoteCard(
                        level = RunNoteSurfaceLevel.Low,
                        modifier = Modifier.testTag("outer_card"),
                    ) {
                        Text("外层卡片")
                        RunNoteCard(
                            level = RunNoteSurfaceLevel.High,
                            onClick = { nestedClicked = true },
                            modifier = Modifier.testTag("nested_card"),
                        ) {
                            innerDepthInSameWindow = LocalRunNoteCardDepth.current
                            Text("内层嵌套卡片")
                        }
                    }
                    RunNoteDivider(insetStart = true, modifier = Modifier.testTag("inset_divider"))
                }
            }
        }

        composeRule.onNodeWithText("训练概况")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val headerAction = composeRule.onNodeWithText("查看全部")
        assertTouchTargetAtLeast48dp(headerAction, "header_action", capturedDensity)
        assertVisibleHeightDp(headerAction, RunNoteTheme.dimens.buttonHeight.value, "header_action")
        assertEquals(5, capturedColors.values.distinct().size)
        RunNoteSurfaceLevel.entries.forEach { level ->
            val cardNode = composeRule.onNodeWithTag("card_${level.name}").performScrollTo()
            assertRenderedColorPresent(cardNode, capturedColors.getValue(level), "card_${level.name}")
        }

        composeRule.onNodeWithTag("nested_card").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(nestedClicked)
        assertEquals(2, innerDepthInSameWindow)
    }

    @Test
    fun defaultRunNoteCardUsesCrispSurfaceInLightAndDarkAndHairlineBorder() {
        var dark by mutableStateOf(false)
        composeRule.setContent {
            RunNoteTheme(darkTheme = dark, useSystemColor = false) {
                Column(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(RunNoteTheme.androidSpacing.space4),
                ) {
                    RunNoteCard(modifier = Modifier.testTag("default_card")) {
                        Box(modifier = Modifier.padding(RunNoteTheme.androidSpacing.space12))
                    }
                }
            }
        }

        fun samplePixel(xFraction: Float, yOffsetPx: Int?): Color {
            val bmp = captureViewBitmap(captureRootView())
            val rect = composeRule.onNodeWithTag("default_card").fetchSemanticsNode().boundsInRoot
            val x = (rect.left + rect.width * xFraction).toInt()
            val y = if (yOffsetPx == null) rect.center.y.toInt() else rect.top.toInt() + yOffsetPx
            return Color(bmp.getPixel(x, y))
        }

        for (isDark in listOf(false, true)) {
            dark = isDark
            composeRule.waitForIdle()
            val brand = RunNoteBrandScheme.colorScheme(darkTheme = isDark)
            val expectedFace = if (isDark) brand.surfaceContainer else brand.surfaceContainerLowest
            val face = samplePixel(0.5f, null)
            assertTrue(
                "default card face (dark=$isDark) expected $expectedFace but was $face",
                colorsMatch(face, expectedFace, tolerance = 0.01f),
            )
            assertTrue(
                "default card face must differ from the page surface (dark=$isDark)",
                !colorsMatch(face, brand.surface, tolerance = 0.01f),
            )
            val edge = samplePixel(0.5f, 1)
            assertTrue(
                "default card hairline (dark=$isDark) expected ${brand.outlineVariant} but was $edge",
                colorsMatch(edge, brand.outlineVariant, tolerance = 0.03f),
            )
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun dialogBottomSheetAndMenuInsideRunNoteCardResetCardContext() {
        var showDialog by mutableStateOf(true)
        var showSheet by mutableStateOf(false)
        var showMenu by mutableStateOf(false)
        var dialogInnerDepth = -1
        var sheetInnerDepth = -1
        var menuInnerDepth = -1
        var cardViewMatchesDialogView: Boolean? = null
        var cardViewMatchesSheetView: Boolean? = null
        var cardViewMatchesMenuView: Boolean? = null
        var dialogView: View? = null
        var sheetView: View? = null
        var menuView: View? = null

        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                RunNoteCard(modifier = Modifier.testTag("host_card")) {
                    val cardHostView = LocalRunNoteCardHostView.current
                    Text("宿主卡片")
                    if (showDialog) {
                        AlertDialog(
                            onDismissRequest = { showDialog = false },
                            confirmButton = {},
                            text = {
                                val currentView = LocalView.current
                                dialogView = currentView
                                cardViewMatchesDialogView = (cardHostView === currentView)
                                RunNoteCard(
                                    level = RunNoteSurfaceLevel.Standard,
                                    modifier = Modifier.testTag("dialog_card"),
                                ) {
                                    dialogInnerDepth = LocalRunNoteCardDepth.current
                                    Text("对话框卡片内容")
                                }
                            },
                        )
                    }
                    if (showSheet) {
                        ModalBottomSheet(
                            onDismissRequest = { showSheet = false },
                            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        ) {
                            val currentView = LocalView.current
                            sheetView = currentView
                            cardViewMatchesSheetView = (cardHostView === currentView)
                            RunNoteCard(
                                level = RunNoteSurfaceLevel.High,
                                modifier = Modifier.testTag("sheet_card"),
                            ) {
                                sheetInnerDepth = LocalRunNoteCardDepth.current
                                Text("底栏卡片内容")
                            }
                        }
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                    ) {
                        val currentView = LocalView.current
                        menuView = currentView
                        cardViewMatchesMenuView = (cardHostView === currentView)
                        RunNoteCard(
                            level = RunNoteSurfaceLevel.Low,
                            modifier = Modifier.testTag("menu_card"),
                        ) {
                            menuInnerDepth = LocalRunNoteCardDepth.current
                            Text("菜单卡片内容")
                        }
                    }
                }
            }
        }

        val dialogCard = composeRule.onNodeWithTag("dialog_card").assertIsDisplayed()
        assertEquals(false, cardViewMatchesDialogView)
        assertEquals(1, dialogInnerDepth)
        assertRenderedColorPresent(
            dialogCard,
            RunNoteBrandScheme.Light.surfaceContainer,
            "dialog_card",
            hostView = requireNotNull(dialogView),
        )

        showDialog = false
        showSheet = true
        composeRule.waitForIdle()
        val sheetCard = composeRule.onNodeWithTag("sheet_card").assertIsDisplayed()
        assertEquals(false, cardViewMatchesSheetView)
        assertEquals(1, sheetInnerDepth)
        assertRenderedColorPresent(
            sheetCard,
            RunNoteBrandScheme.Light.surfaceContainerHigh,
            "sheet_card",
            hostView = requireNotNull(sheetView),
        )

        showSheet = false
        showMenu = true
        composeRule.waitForIdle()
        val menuCard = composeRule.onNodeWithTag("menu_card").assertIsDisplayed()
        assertEquals(false, cardViewMatchesMenuView)
        assertEquals(1, menuInnerDepth)
        assertRenderedColorPresent(
            menuCard,
            RunNoteBrandScheme.Light.surfaceContainerLow,
            "menu_card",
            hostView = requireNotNull(menuView),
        )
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
        val skeletonNode = composeRule.onNodeWithTag("delayed_skeleton")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        assertRenderedColorPresent(skeletonNode, RunNoteBrandScheme.Light.surfaceContainerHigh, "delayed_skeleton")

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

        assertRenderedColorPresent(
            composeRule.onNodeWithTag("dynamic_primary_btn"),
            Color(0xFF2855B8),
            "dynamic_primary_btn",
        )
        assertRenderedColorPresent(
            composeRule.onNodeWithTag("banner_error")
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive)),
            RunNoteFixedColorSchemes.Light.errorContainer,
            "banner_error",
        )
        assertRenderedColorPresent(
            composeRule.onNodeWithTag("banner_warning")
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)),
            RunNoteFixedColorSchemes.Light.warningContainer,
            "banner_warning",
        )
        assertRenderedColorPresent(
            composeRule.onNodeWithTag("banner_success")
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)),
            RunNoteFixedColorSchemes.Light.successContainer,
            "banner_success",
        )
        assertRenderedColorPresent(
            composeRule.onNodeWithTag("banner_info")
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)),
            blueDynamicLightScheme().surfaceContainerHigh,
            "banner_info",
        )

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
    fun filterChipAndSegmentedSelectorKeepTokenHeightsAnd48dpTargets() {
        var selectedFilter by mutableStateOf("全部")
        var selectedMode by mutableStateOf("tracks")
        val testBg = RunNoteBrandScheme.Light.background
        var capturedDensity = 0f

        composeRule.setContent {
            capturedDensity = LocalDensity.current.density
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Box(modifier = Modifier.background(testBg)) {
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
        }

        val chipAll = composeRule.onNodeWithTag("chip_all")
            .assertIsSelected()
        assertTouchTargetAtLeast48dp(chipAll, "chip_all", capturedDensity)
        assertVisibleHeightDp(chipAll, FilterChipDefaults.Height.value, "chip_all")
        assertRenderedColorPresent(chipAll, RunNoteBrandScheme.Light.secondaryContainer, "chip_all_selected")

        val chipLong = composeRule.onNodeWithTag("chip_long")
            .assertIsNotSelected()
        assertTouchTargetAtLeast48dp(chipLong, "chip_long", capturedDensity)
        assertVisibleHeightDp(chipLong, FilterChipDefaults.Height.value, "chip_long")
        assertRenderedColorPresent(chipLong, RunNoteBrandScheme.Light.surfaceContainerLow, "chip_long_unselected")

        chipLong.performClick()
        assertEquals("长距离", selectedFilter)
        composeRule.onNodeWithTag("chip_long").assertIsSelected()
        assertRenderedColorPresent(composeRule.onNodeWithTag("chip_long"), RunNoteBrandScheme.Light.secondaryContainer, "chip_long_selected")

        val segTracks = composeRule.onNodeWithTag("seg_tracks")
            .assertIsSelected()
        assertTouchTargetAtLeast48dp(segTracks, "seg_tracks", capturedDensity)
        assertVisibleHeightDp(segTracks, RunNoteTheme.dimens.buttonHeight.value, "seg_tracks")
        val segHeatmap = composeRule.onNodeWithTag("seg_heatmap")
            .assertIsNotSelected()
        assertTouchTargetAtLeast48dp(segHeatmap, "seg_heatmap", capturedDensity)
        assertVisibleHeightDp(segHeatmap, RunNoteTheme.dimens.buttonHeight.value, "seg_heatmap")
        segHeatmap.performClick()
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

        val valueLayouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("1,234.5", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                action(valueLayouts)
            }
        assertEquals(1, valueLayouts.size)
        assertEquals(
            RunNoteTheme.androidTypography.METRIC_MAX_FONT_SCALE,
            valueLayouts.single().layoutInput.density.fontScale,
            0.01f,
        )

        val unitLayouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("km", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                action(unitLayouts)
            }
        assertEquals(1, unitLayouts.size)
        assertEquals(2.0f, unitLayouts.single().layoutInput.density.fontScale, 0.01f)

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
            .also { assertRenderedColorPresent(it, Color(0xFF1E1F25), "clickable_card_dark_dynamic") }
            .performClick()
        assertTrue(cardClicked)

        val dangerBtn = composeRule.onNodeWithTag("danger_outlined_btn")
            .assertIsDisplayed()
            .also {
                assertVisibleHeightDp(it, RunNoteTheme.dimens.buttonHeight.value, "danger_outlined_btn")
                assertRenderedColorPresent(it, RunNoteFixedColorSchemes.Dark.error, "danger_outlined_btn_dark")
            }
        dangerBtn.performClick()
        assertTrue(dangerClicked)
    }

    private fun assertNoTextOverflow(
        node: SemanticsNodeInteraction,
        label: String,
        expectedMaxLines: Int? = null,
    ) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
            action(layouts)
        }
        assertTrue("Expected TextLayoutResult for $label", layouts.isNotEmpty())
        layouts.forEach { layout ->
            assertTrue("$label should have at least 1 line", layout.lineCount >= 1)
            expectedMaxLines?.let { maxLines ->
                assertTrue(
                    "$label expected <= $maxLines line(s), got ${layout.lineCount}",
                    layout.lineCount <= maxLines,
                )
            }
            assertTrue(
                "$label exceeded maxLines: didExceedMaxLines=${layout.multiParagraph.didExceedMaxLines}",
                !layout.multiParagraph.didExceedMaxLines,
            )
            assertTrue("$label overflowed height (didOverflowHeight=true)", !layout.didOverflowHeight)
            for (line in 0 until layout.lineCount) {
                assertTrue("$label line $line was ellipsized", !layout.isLineEllipsized(line))
                val lineRight = layout.getLineRight(line)
                assertTrue(
                    "$label line $line right=$lineRight exceeded box width=${layout.size.width}",
                    lineRight <= layout.size.width + 0.5f,
                )
                assertTrue(
                    "$label line $line right=$lineRight exceeded maxWidth=${layout.layoutInput.constraints.maxWidth}",
                    lineRight <= layout.layoutInput.constraints.maxWidth + 0.5f,
                )
            }
            val intrinsicOverflow = layout.multiParagraph.maxIntrinsicWidth > layout.layoutInput.constraints.maxWidth + 0.5f
            if (layout.didOverflowWidth) {
                // Compose BasicText with minWidth=0 shrinks size.width to intrinsic width while
                // keeping MultiParagraph.width at constraints.maxWidth, making didOverflowWidth
                // return true even when no character clips or overflows maxWidth. Fail on any real overflow.
                assertTrue(
                    "$label overflowed width: size=${layout.size} constraints=${layout.layoutInput.constraints} " +
                        "maxIntrinsic=${layout.multiParagraph.maxIntrinsicWidth} mpWidth=${layout.multiParagraph.width}",
                    !intrinsicOverflow && layout.size.width + 0.5f >= layout.multiParagraph.maxIntrinsicWidth,
                )
            }
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-mdpi")
    fun segmentedSelectorAt320dpAnd200PercentFontAvoidsOverflowAndAlignsEvenly() {
        var selectedTheme by mutableStateOf("system")
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                RunNoteTheme(darkTheme = false, useSystemColor = false) {
                    Box(
                        modifier = Modifier
                            .width(320.dp)
                            .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact),
                    ) {
                        RunNoteSegmentedSelector(
                            options = listOf(
                                RunNoteSegmentOption("system", "跟随系统", testTag = "p2_seg_system"),
                                RunNoteSegmentOption("light", "浅色", testTag = "p2_seg_light"),
                                RunNoteSegmentOption("dark", "深色", testTag = "p2_seg_dark"),
                            ),
                            selectedValue = selectedTheme,
                            onSelect = { selectedTheme = it },
                        )
                    }
                }
            }
        }

        val tags = listOf("p2_seg_system", "p2_seg_light", "p2_seg_dark")
        val bounds = tags.map { tag ->
            composeRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .also { assertNoTextOverflow(it, tag) }
                .getBoundsInRoot()
        }

        // All three segments fill the 288dp content width with identical left/right and equal heights
        bounds.forEachIndexed { idx, rect ->
            val width = rect.right - rect.left
            assertTrue("Segment $idx expected 288dp width, got $width", abs(width.value - 288f) <= 1f)
            assertTrue("Segment $idx left mismatch: ${rect.left}", abs(rect.left.value - bounds.first().left.value) <= 1f)
            assertTrue("Segment $idx right mismatch: ${rect.right}", abs(rect.right.value - bounds.first().right.value) <= 1f)
            val height = rect.bottom - rect.top
            val firstHeight = bounds.first().bottom - bounds.first().top
            assertTrue("Segment $idx height $height differs from first $firstHeight", abs(height.value - firstHeight.value) <= 1f)
            if (idx > 0) {
                val gap = rect.top - bounds[idx - 1].bottom
                assertTrue("Segment $idx vertical gap $gap should be ~8dp", abs(gap.value - 8f) <= 1f)
            }
        }

        // Selection click works cleanly in vertical fallback
        composeRule.onNodeWithTag("p2_seg_light").performClick()
        assertEquals("light", selectedTheme)
        composeRule.onNodeWithTag("p2_seg_light").assertIsSelected()
        assertNoTextOverflow(composeRule.onNodeWithTag("p2_seg_light"), "p2_seg_light_selected")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-mdpi")
    fun segmentedSelectorFallbackDistinguishesSelectedUnselectedEnabledDisabledStates() {
        var enabledSelected by mutableStateOf("system")
        var disabledSelected by mutableStateOf("system")
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                RunNoteTheme(darkTheme = false, useSystemColor = false) {
                    Column(
                        modifier = Modifier
                            .width(320.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact),
                        verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3),
                    ) {
                        RunNoteSegmentedSelector(
                            options = listOf(
                                RunNoteSegmentOption("system", "跟随系统", testTag = "en_seg_system"),
                                RunNoteSegmentOption("light", "浅色", testTag = "en_seg_light"),
                                RunNoteSegmentOption("dark", "深色", testTag = "en_seg_dark"),
                            ),
                            selectedValue = enabledSelected,
                            onSelect = { enabledSelected = it },
                            enabled = true,
                        )
                        RunNoteSegmentedSelector(
                            options = listOf(
                                RunNoteSegmentOption("system", "跟随系统", testTag = "dis_seg_system"),
                                RunNoteSegmentOption("light", "浅色", testTag = "dis_seg_light"),
                                RunNoteSegmentOption("dark", "深色", testTag = "dis_seg_dark"),
                            ),
                            selectedValue = disabledSelected,
                            onSelect = { disabledSelected = it },
                            enabled = false,
                        )
                    }
                }
            }
        }

        val enabledSystem = composeRule.onNodeWithTag("en_seg_system")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        val enabledLight = composeRule.onNodeWithTag("en_seg_light")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertIsNotSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))

        val disabledSystem = composeRule.onNodeWithTag("dis_seg_system")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        val disabledLight = composeRule.onNodeWithTag("dis_seg_light")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertIsNotSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))

        // Rendered interior fill and top border cleanly distinguish all 4 (selected/unselected x enabled/disabled) states
        val rootBmp = captureViewBitmap(captureRootView())
        fun sampleTopBorderColor(node: SemanticsNodeInteraction): Color {
            val r = node.fetchSemanticsNode().boundsInRoot
            val cx = ((r.left + r.right) / 2f).toInt().coerceIn(0, rootBmp.width - 1)
            val y = r.top.toInt().coerceIn(0, rootBmp.height - 1)
            return Color(rootBmp.getPixel(cx, y))
        }
        fun sampleInteriorFillColor(node: SemanticsNodeInteraction): Color {
            val r = node.fetchSemanticsNode().boundsInRoot
            val x = (r.left + 6f).toInt().coerceIn(0, rootBmp.width - 1)
            val y = ((r.top + r.bottom) / 2f).toInt().coerceIn(0, rootBmp.height - 1)
            return Color(rootBmp.getPixel(x, y))
        }

        assertTrue(colorsMatch(sampleInteriorFillColor(enabledSystem), RunNoteBrandScheme.Light.secondaryContainer, 0.02f))
        assertTrue(colorsMatch(sampleTopBorderColor(enabledSystem), RunNoteBrandScheme.Light.outline, 0.02f))
        assertTrue(colorsMatch(sampleInteriorFillColor(enabledLight), RunNoteBrandScheme.Light.surfaceContainerLowest, 0.02f))
        assertTrue(colorsMatch(sampleTopBorderColor(enabledLight), RunNoteBrandScheme.Light.outline, 0.02f))

        assertTrue(colorsMatch(sampleInteriorFillColor(disabledSystem), RunNoteBrandScheme.Light.surfaceContainerHigh, 0.02f))
        assertTrue(colorsMatch(sampleTopBorderColor(disabledSystem), RunNoteBrandScheme.Light.outlineVariant, 0.02f))
        assertRenderedColorAbsent(disabledSystem, RunNoteBrandScheme.Light.secondaryContainer, "dis_seg_system_no_active_fill")

        assertTrue(colorsMatch(sampleInteriorFillColor(disabledLight), RunNoteBrandScheme.Light.surface, 0.02f))
        assertTrue(colorsMatch(sampleTopBorderColor(disabledLight), RunNoteBrandScheme.Light.outlineVariant, 0.02f))
        assertRenderedColorAbsent(disabledLight, RunNoteBrandScheme.Light.surfaceContainerLowest, "dis_seg_light_no_enabled_fill")

        val selectedDiff = pixelDifferenceFraction(enabledSystem, disabledSystem)
        val unselectedDiff = pixelDifferenceFraction(enabledLight, disabledLight)
        assertTrue("Selected enabled vs disabled must differ visually (got $selectedDiff)", selectedDiff > 0.50f)
        assertTrue("Unselected enabled vs disabled must differ visually (got $unselectedDiff)", unselectedDiff > 0.50f)

        // Disabled option ignores clicks
        disabledLight.performClick()
        assertEquals("system", disabledSelected)
        disabledSystem.assertIsSelected()
        disabledLight.assertIsNotSelected()
    }

    @Test
    fun segmentedSelectorNormalSizeStaysSingleRowWithEqualAlignmentAndNoOverflow() {
        var selectedTheme by mutableStateOf("system")
        composeRule.setContent {
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Box(
                    modifier = Modifier
                        .width(390.dp)
                        .padding(horizontal = RunNoteTheme.dimens.pageMarginCompact),
                ) {
                    RunNoteSegmentedSelector(
                        options = listOf(
                            RunNoteSegmentOption("system", "跟随系统", testTag = "norm_seg_system"),
                            RunNoteSegmentOption("light", "浅色", testTag = "norm_seg_light"),
                            RunNoteSegmentOption("dark", "深色", testTag = "norm_seg_dark"),
                        ),
                        selectedValue = selectedTheme,
                        onSelect = { selectedTheme = it },
                    )
                }
            }
        }

        val tags = listOf("norm_seg_system", "norm_seg_light", "norm_seg_dark")
        val bounds = tags.map { tag ->
            composeRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .also { assertNoTextOverflow(it, tag, expectedMaxLines = 1) }
                .getBoundsInRoot()
        }

        // Single horizontal row: identical top & bottom and left-to-right order
        for (i in bounds.indices) {
            assertTrue("Segment $i top mismatch", abs(bounds[i].top.value - bounds[0].top.value) <= 1f)
            assertTrue("Segment $i bottom mismatch", abs(bounds[i].bottom.value - bounds[0].bottom.value) <= 1f)
            if (i > 0) {
                assertTrue("Segment $i should sit right of ${i - 1}", bounds[i].left >= bounds[i - 1].right - 2.dp)
            }
        }

        composeRule.onNodeWithTag("norm_seg_dark").performClick()
        assertEquals("dark", selectedTheme)
        composeRule.onNodeWithTag("norm_seg_dark").assertIsSelected()
        assertNoTextOverflow(composeRule.onNodeWithTag("norm_seg_dark"), "norm_seg_dark_selected", expectedMaxLines = 1)
    }

    @Test
    fun listRowAppliesCallerModifierToRootInWeightedRowAndAlignsDivider() {
        var rowClicked = false
        var iconClicked = false
        val testBg = RunNoteBrandScheme.Light.background
        var capturedDensity = 0f
        composeRule.setContent {
            capturedDensity = LocalDensity.current.density
            RunNoteTheme(darkTheme = false, useSystemColor = false) {
                Box(modifier = Modifier.background(testBg)) {
                    Column(verticalArrangement = Arrangement.spacedBy(RunNoteTheme.androidSpacing.space3)) {
                        Row(modifier = Modifier.width(320.dp)) {
                            RunNoteListRow(
                                headline = "跑步记录列表项",
                                supportingText = "包含分隔线与权重修饰符",
                                onClick = { rowClicked = true },
                                showDivider = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("weighted_list_row"),
                            )
                            RunNoteIconAction(
                                iconRes = R.drawable.ic_rn_refresh,
                                contentDescription = "刷新条目",
                                onClick = { iconClicked = true },
                                modifier = Modifier.testTag("neighbor_icon_action"),
                            )
                        }
                        RunNoteListRow(
                            headline = "固定宽度条目",
                            showDivider = true,
                            modifier = Modifier
                                .width(200.dp)
                                .testTag("fixed_width_list_row"),
                        )
                        RunNoteListRow(
                            headline = "固定宽度条目",
                            showDivider = false,
                            modifier = Modifier
                                .width(200.dp)
                                .testTag("fixed_width_no_divider_row"),
                        )
                        RunNoteListRow(
                            headline = "带图标对齐标题",
                            leadingIconRes = R.drawable.ic_rn_route,
                            showDivider = true,
                            modifier = Modifier
                                .width(320.dp)
                                .testTag("leading_inset_row"),
                        )
                    }
                }
            }
        }

        val weightedBounds = composeRule.onNodeWithTag("weighted_list_row")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(72.dp)
            .getBoundsInRoot()
        val neighborNode = composeRule.onNodeWithTag("neighbor_icon_action")
            .assertIsDisplayed()
        assertTouchTargetAtLeast48dp(neighborNode, "neighbor_icon_action", capturedDensity)
        assertVisibleHeightDp(neighborNode, RunNoteTheme.dimens.buttonHeight.value, "neighbor_icon_action")
        val neighborBounds = neighborNode.getBoundsInRoot()

        val weightedWidth = weightedBounds.right - weightedBounds.left
        val neighborWidth = neighborBounds.right - neighborBounds.left
        assertTrue("40dp neighbor visible width expected (got $neighborWidth)", abs(neighborWidth.value - RunNoteTheme.dimens.buttonHeight.value) <= 1f)
        assertTrue("Weighted row should receive remaining ~272dp (got $weightedWidth)", abs(weightedWidth.value - 272f) <= 1f)
        assertTrue("Weighted row must not overlap neighbor", weightedBounds.right <= neighborBounds.left + 1.dp)

        val fixedBounds = composeRule.onNodeWithTag("fixed_width_list_row").getBoundsInRoot()
        val fixedWidth = fixedBounds.right - fixedBounds.left
        val fixedHeight = fixedBounds.bottom - fixedBounds.top
        val noDividerBounds = composeRule.onNodeWithTag("fixed_width_no_divider_row").getBoundsInRoot()
        val noDividerWidth = noDividerBounds.right - noDividerBounds.left
        val noDividerHeight = noDividerBounds.bottom - noDividerBounds.top
        assertTrue("Fixed width row expected 200dp, got $fixedWidth", abs(fixedWidth.value - 200f) <= 1f)
        assertTrue("No-divider row expected 200dp, got $noDividerWidth", abs(noDividerWidth.value - 200f) <= 1f)
        assertTrue(
            "Divider row height ($fixedHeight) should exceed no-divider height ($noDividerHeight) by ~1dp",
            abs((fixedHeight - noDividerHeight).value - 1f) <= 0.5f,
        )

        composeRule.onNodeWithTag("weighted_list_row").performClick()
        composeRule.onNodeWithTag("neighbor_icon_action").performClick()
        assertTrue(rowClicked)
        assertTrue(iconClicked)

        // Verify 72dp inset divider starts cleanly at headline text start (space4 + avatarVisualSize + space4)
        val leadingRowNode = composeRule.onNodeWithTag("leading_inset_row").assertIsDisplayed()
        val leadingHeadlineLeft = composeRule.onNodeWithText("带图标对齐标题", useUnmergedTree = true)
            .getBoundsInRoot()
            .left
        assertTrue(
            "Leading ListItem headline should start at ~72dp (got $leadingHeadlineLeft)",
            abs(leadingHeadlineLeft.value - 72f) <= 2f,
        )
        val rootBmp = captureViewBitmap(captureRootView())
        val rowRect = leadingRowNode.fetchSemanticsNode().boundsInRoot
        val rowLeft = rowRect.left.toInt().coerceIn(0, rootBmp.width - 1)
        val rowRight = rowRect.right.toInt().coerceIn(rowLeft + 1, rootBmp.width)
        val rowBottom = rowRect.bottom.toInt().coerceIn(1, rootBmp.height)
        val bottomScanStartY = (rowBottom - (2f * capturedDensity).toInt()).coerceAtLeast(rowRect.top.toInt())
        var dividerStartX = rowRight
        for (y in bottomScanStartY until rowBottom) {
            for (x in rowLeft until rowRight) {
                val c = Color(rootBmp.getPixel(x, y))
                if (c.alpha > 0.05f && !colorsMatch(c, testBg, tolerance = 0.02f)) {
                    if (x < dividerStartX) dividerStartX = x
                    break
                }
            }
        }
        val dividerStartDp = (dividerStartX - rowLeft) / capturedDensity
        assertTrue(
            "Inset divider start ($dividerStartDp dp) should align with headline text start ($leadingHeadlineLeft)",
            abs(dividerStartDp - leadingHeadlineLeft.value) <= 2f,
        )
    }
}
