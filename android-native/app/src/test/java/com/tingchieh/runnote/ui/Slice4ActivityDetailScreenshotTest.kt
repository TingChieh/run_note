package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.ShoeBindingData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeRef
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.activity.ActivityEditFormContent
import com.tingchieh.runnote.ui.activity.ActivityEditSupport
import com.tingchieh.runnote.ui.activity.ActivityFullScreenMapOverlay
import com.tingchieh.runnote.ui.activity.ActivityShoePickerContent
import com.tingchieh.runnote.ui.companion.ActiveShoesLoadState
import com.tingchieh.runnote.ui.companion.ActivityDetailUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.RouteLoadState
import com.tingchieh.runnote.ui.companion.ShoeBindingLoadState
import com.tingchieh.runnote.ui.navigation.LocalRunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.RunNoteWindowWidthClass
import com.tingchieh.runnote.ui.screens.ActivityDetailScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream

/**
 * Synthetic-data screenshots for Slice 4 (Activity Detail / 活动详情):
 * 390dp light/dark, dynamic palettes, 320dp + 200% font, 840dp expanded,
 * detail with/without map, fullscreen map, edit sheet, delete confirm, shoe picker, error/offline.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Slice4ActivityDetailScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: File by lazy {
        File("build/outputs/compose-screenshots/slice4").apply { mkdirs() }
    }

    private val actId = "11111111-1111-4111-8111-111111111111"
    private val shoeId1 = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val shoeId2 = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"

    private fun syntheticActivity(hasRoute: Boolean = true) = ActivityItem(
        id = actId,
        title = "滨江清晨有氧跑",
        notes = "沿江逆风段配速略降，整体呼吸平稳。",
        category = "有氧",
        tags = listOf("滨江", "晨跑"),
        activityDate = "2026-12-07",
        timezone = "Asia/Shanghai",
        startedAt = "2026-12-06T23:00:00Z",
        endedAt = "2026-12-06T23:44:00Z",
        distanceM = 8_400.0,
        elapsedSeconds = 2_640.0,
        timerSeconds = 2_590.0,
        caloriesKcal = 510,
        steps = 8_120,
        avgHeartRateBpm = 149,
        maxHeartRateBpm = 167,
        minHeartRateBpm = 119,
        avgCadenceSpm = 176.0,
        avgPaceSecondsPerKm = 308.3,
        temporalQuality = TemporalQuality.COMPLETE,
        qualityWarnings = emptyList(),
        qualityDetails = listOf("有效轨迹点" to "980", "距离来源" to "设备汇总"),
        metricsVersion = "v2",
        visibility = ActivityVisibility.PUBLIC,
        allowSharedRoute = false,
        hasRoute = hasRoute,
        createdAt = "2026-12-07T00:00:00Z",
    )

    private fun syntheticRoute() = ActivityRouteData(
        segments = listOf(
            RouteSegmentData(
                segmentIndex = 0,
                pointCount = 4,
                points = listOf(
                    RoutePoint(121.470, 31.230),
                    RoutePoint(121.478, 31.236),
                    RoutePoint(121.486, 31.233),
                    RoutePoint(121.494, 31.241),
                ),
            ),
        ),
        start = RoutePoint(121.470, 31.230),
        end = RoutePoint(121.494, 31.241),
    )

    private fun syntheticShoes(): List<ShoeItem> = listOf(
        ShoeItem(
            id = shoeId1,
            name = "飞马 41",
            brand = "Nike",
            model = "Pegasus 41",
            initialDistanceM = 0.0,
            replacementDistanceM = 600_000.0,
            activityDistanceM = 248_000.0,
            totalDistanceM = 248_000.0,
            activityCount = 26,
            reminder = null,
            createdAt = "2026-01-01T00:00:00Z",
            updatedAt = "2026-12-07T00:00:00Z",
        ),
        ShoeItem(
            id = shoeId2,
            name = "波士顿 12",
            brand = "Adidas",
            model = "Adizero Boston 12",
            initialDistanceM = 0.0,
            replacementDistanceM = 500_000.0,
            activityDistanceM = 468_000.0,
            totalDistanceM = 468_000.0,
            activityCount = 44,
            reminder = ShoeReminder.NEAR,
            remainingDistanceM = 32_000.0,
            createdAt = "2026-02-01T00:00:00Z",
            updatedAt = "2026-12-07T00:00:00Z",
        ),
    )

    private fun fullState(hasRoute: Boolean = true) = ActivityDetailUiState(
        activityId = actId,
        activity = Loadable.Content(syntheticActivity(hasRoute = hasRoute)),
        route = if (hasRoute) RouteLoadState.Content(syntheticRoute()) else RouteLoadState.NoRoute,
        shoeBinding = ShoeBindingLoadState.Content(
            ShoeBindingData(ShoeRef(shoeId1, "飞马 41", null)),
        ),
        activeShoes = ActiveShoesLoadState.Content(syntheticShoes()),
        categorySuggestions = listOf("有氧", "长距离", "节奏", "恢复"),
    )

    private fun capture(
        name: String,
        dark: Boolean,
        dynamicPalette: String? = null,
        fontScale: Float = 1.0f,
        widthClass: RunNoteWindowWidthClass = RunNoteWindowWidthClass.Compact,
        skipSurfaceLumaCheck: Boolean = false,
        includeActiveDialog: Boolean = false,
        beforeCapture: () -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        val dynamicScheme = dynamicPalette?.let {
            ScreenshotBaselineSupport.loadDynamicFixtureScheme(it, dark)
        }
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val activeDensity = if (fontScale == 1.0f) {
                baseDensity
            } else {
                Density(baseDensity.density, fontScale = fontScale)
            }
            CompositionLocalProvider(
                LocalDensity provides activeDensity,
                LocalRunNoteWindowWidthClass provides widthClass,
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
            ) {
                RunNoteTheme(
                    darkTheme = dark,
                    useSystemColor = dynamicPalette != null,
                    reduceMotion = true,
                    sdkInt = Build.VERSION_CODES.S,
                    dynamicColorSchemeProvider = { dynamicScheme },
                ) {
                    content()
                }
            }
        }
        composeRule.waitForIdle()
        beforeCapture()
        composeRule.waitForIdle()
        var bitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val root = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val width = root.width.coerceAtLeast(1)
            val height = root.height.coerceAtLeast(1)
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
                val canvas = Canvas(bmp)
                root.draw(canvas)
                if (includeActiveDialog) {
                    val dialog = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }
                    val dialogWindow = requireNotNull(dialog?.window) {
                        "Expected an active Dialog window to capture"
                    }
                    val decorView = dialogWindow.decorView
                    assertTrue(
                        "Expected production Dialog decorView to have non-zero size, got ${decorView.width}x${decorView.height}",
                        decorView.width > 0 && decorView.height > 0,
                    )
                    val attrs = dialogWindow.attributes
                    if ((attrs.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0) {
                        val dimAlpha = (attrs.dimAmount.coerceIn(0f, 1f) * 255f).toInt()
                        canvas.drawColor(AndroidColor.argb(dimAlpha, 0, 0, 0))
                    }
                    val dx = ((width - decorView.width) / 2f).coerceAtLeast(0f)
                    val dy = ((height - decorView.height) / 2f).coerceAtLeast(0f)
                    canvas.save()
                    canvas.translate(dx, dy)
                    decorView.draw(canvas)
                    canvas.restore()
                }
            }
        }
        val shot = requireNotNull(bitmap)
        assertTrue(shot.width > 0 && shot.height > 0)
        if (!skipSurfaceLumaCheck) {
            val pixel = shot.getPixel(4, 4)
            val luma = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
            if (dark) {
                assertTrue("$name should be dark, luma=$luma", luma < 95)
            } else {
                assertTrue("$name should be light, luma=$luma", luma > 175)
            }
        }
        val outFile = File(outDir, "$name.png")
        FileOutputStream(outFile).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(outFile.length() > 0)
    }

    @Test
    fun detailWithMapLight390() {
        capture("detail_with_map_390_light", dark = false) {
            ActivityDetailScreen(
                state = fullState(hasRoute = true),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
                initialMapBasemapStatus = BasemapStatus.Failed,
            )
        }
    }

    @Test
    fun detailWithMapDark390() {
        capture("detail_with_map_390_dark", dark = true) {
            ActivityDetailScreen(
                state = fullState(hasRoute = true),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
                initialMapBasemapStatus = BasemapStatus.Failed,
            )
        }
    }

    @Test
    fun detailWithoutMap390Light() {
        capture("detail_no_map_390_light", dark = false) {
            ActivityDetailScreen(
                state = fullState(hasRoute = false),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
            )
        }
    }

    @Test
    fun detailDynamicBlueDark390() {
        capture("detail_390_dynamic_blue_dark", dark = true, dynamicPalette = "blue") {
            ActivityDetailScreen(
                state = fullState(hasRoute = true),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
                initialMapBasemapStatus = BasemapStatus.Failed,
            )
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xxhdpi")
    fun detail320dpFont200Light() {
        capture("detail_320_fs2_light", dark = false, fontScale = 2.0f) {
            ActivityDetailScreen(
                state = fullState(hasRoute = true),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
                initialMapBasemapStatus = BasemapStatus.Failed,
            )
        }
    }

    @Test
    fun detailEditSheetLight390() {
        val activity = syntheticActivity()
        capture("detail_edit_sheet_390_light", dark = false) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Surface(
                    shape = RunNoteTheme.androidShapes.bottomSheetTop,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ActivityEditFormContent(
                        activity = activity,
                        form = ActivityEditSupport.fromActivity(activity),
                        onFormChange = {},
                        categorySuggestions = listOf("有氧", "长距离", "节奏"),
                        isSaving = false,
                        saveError = null,
                        onSubmit = {},
                        onCancel = {},
                    )
                }
            }
        }
    }

    @Test
    fun detailDeleteConfirmDialogLight390() {
        capture(
            name = "detail_delete_dialog_390_light",
            dark = false,
            skipSurfaceLumaCheck = true,
            includeActiveDialog = true,
            beforeCapture = {
                composeRule.onNodeWithTag("activity_detail_more_button").performClick()
                composeRule.onNodeWithTag("activity_detail_action_delete").performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("activity_delete_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("activity_delete_cancel").assertIsDisplayed()
                composeRule.onNodeWithTag("activity_delete_confirm").assertIsDisplayed()
                val cancelHeight = composeRule.onNodeWithTag("activity_delete_cancel").getUnclippedBoundsInRoot().height
                val confirmHeight = composeRule.onNodeWithTag("activity_delete_confirm").getUnclippedBoundsInRoot().height
                assertTrue(
                    "Cancel button must keep ~40dp visual height inside production BasicAlertDialog, got $cancelHeight",
                    cancelHeight >= 39.5.dp,
                )
                assertTrue(
                    "Confirm delete button must keep ~40dp visual height inside production BasicAlertDialog, got $confirmHeight",
                    confirmHeight >= 39.5.dp,
                )
            },
        ) {
            ActivityDetailScreen(
                state = fullState(hasRoute = true),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
                initialMapBasemapStatus = BasemapStatus.Failed,
            )
        }
        // Verify the captured PNG renders the production BasicAlertDialog window over the dimmed detail screen.
        val png = File(outDir, "detail_delete_dialog_390_light.png")
        val decoded = android.graphics.BitmapFactory.decodeFile(png.absolutePath)
        fun lumaOf(pixel: Int): Int =
            (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
        val scrimLuma = lumaOf(decoded.getPixel(4, 4))
        val dialogCenterLuma = lumaOf(decoded.getPixel(decoded.width / 2, decoded.height / 2))
        assertTrue("Expected dimmed scrim around production dialog, scrimLuma=$scrimLuma", scrimLuma in 30..180)
        assertTrue("Expected light production dialog card surface at center, centerLuma=$dialogCenterLuma", dialogCenterLuma > 190)
        var nonUniformPixels = 0
        val centerPixel = decoded.getPixel(decoded.width / 2, decoded.height / 2)
        for (y in decoded.height / 3 until (decoded.height * 2) / 3 step 4) {
            for (x in decoded.width / 6 until (decoded.width * 5) / 6 step 4) {
                if (decoded.getPixel(x, y) != centerPixel) nonUniformPixels++
            }
        }
        assertTrue(
            "Production delete dialog must render visible text and buttons, nonUniformPixels=$nonUniformPixels",
            nonUniformPixels > 400,
        )
        assertDangerButtonPainted("detail_delete_dialog_390_light")
    }

    // Worst case for the action row. The font scale comes from @Config because a Dialog window
    // ignores the LocalDensity override that capture(fontScale = ...) installs.
    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-mdpi", fontScale = 2.0f)
    fun detailDeleteConfirmDialogLongTitle320LargeFont() {
        val longTitle120 = "滨江清晨长距离有氧耐力训练测试".repeat(8)
        val base = fullState(hasRoute = false)
        val activity = (base.activity as Loadable.Content).data.copy(title = longTitle120)
        capture(
            name = "detail_delete_dialog_320_200_long_title",
            dark = false,
            skipSurfaceLumaCheck = true,
            includeActiveDialog = true,
            beforeCapture = {
                composeRule.onNodeWithTag("activity_detail_more_button").performClick()
                composeRule.onNodeWithTag("activity_detail_action_delete").performClick()
                composeRule.waitForIdle()
                listOf("activity_delete_cancel", "activity_delete_confirm").forEach { tag ->
                    composeRule.onNodeWithTag(tag).assertIsDisplayed()
                    val height = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot().height
                    assertTrue("$tag must stay >=48dp tall, got $height", height >= 48.dp)
                }
            },
        ) {
            ActivityDetailScreen(
                state = base.copy(
                    activity = Loadable.Content(activity),
                    deleteError = "删除失败：网络连接超时，请检查网络后重试",
                ),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
            )
        }
        assertDangerButtonPainted("detail_delete_dialog_320_200_long_title")
    }

    /** The filled red 删除 button must be in the captured pixels, not only in the semantics tree. */
    private fun assertDangerButtonPainted(name: String) {
        val shot = android.graphics.BitmapFactory.decodeFile(File(outDir, "$name.png").absolutePath)
        var redPixels = 0
        for (y in 0 until shot.height step 2) {
            for (x in 0 until shot.width step 2) {
                val pixel = shot.getPixel(x, y)
                val red = AndroidColor.red(pixel)
                if (red > 140 && red - AndroidColor.green(pixel) > 90 && red - AndroidColor.blue(pixel) > 90) {
                    redPixels++
                }
            }
        }
        assertTrue("$name must show the filled danger button, redPixels=$redPixels", redPixels > 300)
    }

    @Test
    fun detailShoePickerSheetLight390() {
        capture("detail_shoe_picker_390_light", dark = false) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Surface(
                    shape = RunNoteTheme.androidShapes.bottomSheetTop,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ActivityShoePickerContent(
                        currentShoe = ShoeRef(shoeId1, "飞马 41", null),
                        activeShoes = ActiveShoesLoadState.Content(syntheticShoes()),
                        isSaving = false,
                        saveError = null,
                        onRetryLoadShoes = {},
                        onSelectShoe = {},
                        onUnbindShoe = {},
                        onClose = {},
                    )
                }
            }
        }
    }

    @Test
    fun detailError390Light() {
        capture("detail_error_390_light", dark = false) {
            ActivityDetailScreen(
                state = ActivityDetailUiState(
                    activityId = actId,
                    activity = Loadable.Error("无法连接服务器，请检查网络后重试"),
                ),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
            )
        }
    }

    @Test
    fun detailOffline390Light() {
        capture("detail_offline_390_light", dark = false) {
            ActivityDetailScreen(
                state = fullState(hasRoute = true).copy(
                    route = RouteLoadState.Error("轨迹不做离线缓存，联网后可查看"),
                    shoeBinding = ShoeBindingLoadState.Error("无法连接服务器，请检查网络后重试"),
                ),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
                isOffline = true,
                lastSyncLabel = "12-07 08:30",
            )
        }
    }

    @Test
    fun detailFullScreenMap390Dark() {
        capture("detail_fullscreen_map_390_dark", dark = true, skipSurfaceLumaCheck = true) {
            ActivityFullScreenMapOverlay(
                activityTitle = "滨江清晨有氧跑",
                route = syntheticRoute(),
                initialBasemapStatus = BasemapStatus.Failed,
                onClose = {},
            )
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w840dp-h900dp-mdpi")
    fun detailExpanded840WithEditSidePanelLight() {
        capture(
            "detail_840_expanded_edit_light",
            dark = false,
            widthClass = RunNoteWindowWidthClass.Expanded,
            beforeCapture = {
                composeRule.onNodeWithTag("activity_detail_more_button").performClick()
                composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
            },
        ) {
            ActivityDetailScreen(
                state = fullState(hasRoute = true),
                onBack = {},
                onRetryDetail = {},
                onRetryRoute = {},
                initialMapBasemapStatus = BasemapStatus.Failed,
            )
        }
    }
}
