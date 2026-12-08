package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.activities.ActivitiesMonthFilter
import com.tingchieh.runnote.ui.companion.ActivitiesUiState
import com.tingchieh.runnote.ui.companion.MonthTotalSummary
import com.tingchieh.runnote.ui.navigation.LocalRunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.RunNoteWindowWidthClass
import com.tingchieh.runnote.ui.screens.ActivitiesFilterSheetContent
import com.tingchieh.runnote.ui.screens.ActivitiesScreen
import com.tingchieh.runnote.ui.screens.MonthPickerSheetContent
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.YearMonth

/**
 * Synthetic-data screenshots for Slice 3 (Records / 记录):
 * 390dp light/dark, dynamic palettes (blue/orange/monochrome), 320dp + 200% font,
 * 840dp expanded, and states: loading, empty (all/category/month), error, offline, pagination.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Slice3RecordsScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: File by lazy {
        File("build/outputs/compose-screenshots/slice3").apply { mkdirs() }
    }

    private val refMonth = YearMonth.of(2026, 12)

    private fun syntheticItems(): List<ActivityItem> = listOf(
        ActivityItem(
            id = "11111111-1111-4111-8111-111111111111",
            title = "滨江清晨轻松跑",
            category = "有氧",
            activityDate = "2026-12-07",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-06T23:00:00Z",
            endedAt = "2026-12-06T23:28:00Z",
            distanceM = 5_200.0,
            elapsedSeconds = 1_680.0,
            avgPaceSecondsPerKm = 323.0,
            temporalQuality = TemporalQuality.COMPLETE,
            metricsVersion = "v2",
            visibility = ActivityVisibility.PRIVATE,
            allowSharedRoute = false,
            hasRoute = true,
            createdAt = "2026-12-07T00:00:00Z",
        ),
        ActivityItem(
            id = "22222222-2222-4222-8222-222222222222",
            title = "世纪公园周末长距离拉练",
            category = "长距离",
            activityDate = "2026-12-05",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-04T23:30:00Z",
            endedAt = "2026-12-05T01:02:00Z",
            distanceM = 16_400.0,
            elapsedSeconds = 5_520.0,
            avgPaceSecondsPerKm = 336.6,
            temporalQuality = TemporalQuality.INCOMPLETE,
            qualityWarnings = listOf("TIME_GAP"),
            metricsVersion = "v2",
            visibility = ActivityVisibility.PUBLIC,
            allowSharedRoute = false,
            hasRoute = true,
            createdAt = "2026-12-05T01:10:00Z",
        ),
        ActivityItem(
            id = "33333333-3333-4333-8333-333333333333",
            title = "晚间跑步机恢复慢跑",
            category = "恢复",
            activityDate = "2026-11-28",
            timezone = "Asia/Shanghai",
            startedAt = "2026-11-28T11:30:00Z",
            endedAt = "2026-11-28T12:00:00Z",
            distanceM = 5_000.0,
            elapsedSeconds = 1_800.0,
            avgPaceSecondsPerKm = 360.0,
            temporalQuality = TemporalQuality.COMPLETE,
            metricsVersion = "v2",
            visibility = ActivityVisibility.UNLISTED,
            allowSharedRoute = false,
            hasRoute = false,
            createdAt = "2026-11-28T12:10:00Z",
        ),
    )

    private fun fullState(): ActivitiesUiState = ActivitiesUiState(
        items = syntheticItems(),
        total = 42,
        hasMore = true,
        categories = listOf("有氧", "长距离", "节奏", "恢复"),
        selectedCategory = null,
        selectedMonth = ActivitiesMonthFilter.All,
        referenceMonth = refMonth,
        calendarMonthTotals = mapOf(
            "2026-12" to MonthTotalSummary(count = 6, distanceM = 52_800.0),
        ),
        isInitialLoading = false,
    )

    private fun capture(
        name: String,
        dark: Boolean,
        dynamicPalette: String? = null,
        fontScale: Float = 1.0f,
        widthClass: RunNoteWindowWidthClass = RunNoteWindowWidthClass.Compact,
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
        var bitmap: Bitmap? = null
        composeRule.runOnUiThread {
            val root = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val width = root.width.coerceAtLeast(1)
            val height = root.height.coerceAtLeast(1)
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                root.draw(Canvas(it))
            }
        }
        val shot = requireNotNull(bitmap)
        assertTrue(shot.width > 0 && shot.height > 0)
        val pixel = shot.getPixel(4, 4)
        val luma = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3
        if (dark) {
            assertTrue("$name should be dark, luma=$luma", luma < 90)
        } else {
            assertTrue("$name should be light, luma=$luma", luma > 180)
        }
        val outFile = File(outDir, "$name.png")
        FileOutputStream(outFile).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(outFile.length() > 0)
    }

    private fun renderRecords(
        state: ActivitiesUiState,
        isOffline: Boolean = false,
        lastSyncLabel: String? = null,
    ): @Composable () -> Unit = {
        ActivitiesScreen(
            state = state,
            onRefresh = {},
            onRetry = {},
            onSelectCategory = {},
            onSelectMonth = {},
            onLoadMore = {},
            onActivityClick = {},
            isOffline = isOffline,
            lastSyncLabel = lastSyncLabel,
        )
    }

    @Test fun records390Light() =
        capture("records_390_light", dark = false, content = renderRecords(fullState()))

    @Test fun records390Dark() =
        capture("records_390_dark", dark = true, content = renderRecords(fullState()))

    @Test fun records390DynamicBlueLight() =
        capture(
            "records_390_dynamic_blue_light",
            dark = false,
            dynamicPalette = "blue",
            content = renderRecords(
                fullState().copy(
                    items = syntheticItems().take(2),
                    total = 6,
                    selectedCategory = "有氧",
                    selectedMonth = ActivitiesMonthFilter.CurrentMonth,
                ),
            ),
        )

    @Test fun records390DynamicOrangeDark() =
        capture(
            "records_390_dynamic_orange_dark",
            dark = true,
            dynamicPalette = "orange",
            content = renderRecords(fullState()),
        )

    @Test fun records390LoadingLight() =
        capture(
            "records_390_loading_light",
            dark = false,
            content = renderRecords(
                ActivitiesUiState(
                    isInitialLoading = true,
                    categories = listOf("有氧", "长距离"),
                    referenceMonth = refMonth,
                ),
            ),
        )

    @Test fun records390EmptyAllLight() =
        capture(
            "records_390_empty_all_light",
            dark = false,
            content = renderRecords(
                ActivitiesUiState(
                    isInitialLoading = false,
                    items = emptyList(),
                    total = 0,
                    referenceMonth = refMonth,
                ),
            ),
        )

    @Test fun records390EmptyFilteredLight() =
        capture(
            "records_390_empty_filtered_light",
            dark = false,
            content = renderRecords(
                ActivitiesUiState(
                    isInitialLoading = false,
                    items = emptyList(),
                    total = 0,
                    categories = listOf("有氧", "间歇"),
                    selectedCategory = "间歇",
                    selectedMonth = ActivitiesMonthFilter.LastMonth,
                    referenceMonth = refMonth,
                ),
            ),
        )

    @Test fun records390ErrorLight() =
        capture(
            "records_390_error_light",
            dark = false,
            content = renderRecords(
                ActivitiesUiState(
                    isInitialLoading = false,
                    errorMessage = "无法连接服务器，请检查网络后重试",
                    referenceMonth = refMonth,
                ),
            ),
        )

    @Test fun records390OfflineDark() =
        capture(
            "records_390_offline_dark",
            dark = true,
            content = renderRecords(
                fullState().copy(hasMore = false, total = 3),
                isOffline = true,
                lastSyncLabel = "12 分钟前",
            ),
        )

    @Test fun records390PaginationErrorLight() =
        capture(
            "records_390_pagination_error_light",
            dark = false,
            content = renderRecords(
                fullState().copy(
                    items = syntheticItems().take(2),
                    loadMoreError = "网络连接超时",
                ),
            ),
        )

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi")
    fun records320Fs2Light() =
        capture(
            "records_320_fs2_light",
            dark = false,
            fontScale = 2.0f,
            content = renderRecords(fullState()),
        )

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi")
    fun records320Fs2Dark() =
        capture(
            "records_320_fs2_dark",
            dark = true,
            fontScale = 2.0f,
            content = renderRecords(fullState()),
        )

    @Test
    @Config(sdk = [35], qualifiers = "w840dp-h900dp-mdpi")
    fun records840ExpandedLight() =
        capture(
            "records_840_expanded_light",
            dark = false,
            widthClass = RunNoteWindowWidthClass.Expanded,
            content = renderRecords(fullState()),
        )

    @Test
    fun records390Fs2Light() =
        capture(
            "records_390_fs2_light",
            dark = false,
            fontScale = 2.0f,
            content = renderRecords(fullState()),
        )

    @Test
    fun records390FilterSheetLight() =
        capture("records_390_filter_sheet_light", dark = false) {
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
                    ActivitiesFilterSheetContent(
                        state = fullState().copy(
                            categories = listOf("有氧", "长距离", "节奏", "恢复", "间歇", "马拉松", "越野", "跑道"),
                            selectedCategory = "有氧",
                            selectedMonth = ActivitiesMonthFilter.CurrentMonth,
                        ),
                        onSelectCategory = {},
                        onSelectMonth = {},
                        onOpenMonthPicker = {},
                        onClearFilters = {},
                        onDismiss = {},
                        modifier = Modifier.padding(top = RunNoteTheme.androidSpacing.space4),
                    )
                }
            }
        }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h540dp-xxhdpi")
    fun records360ShortFs2FilterSheetLight() =
        capture("records_360_short_fs2_filter_sheet_light", dark = false, fontScale = 2.0f) {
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
                    ActivitiesFilterSheetContent(
                        state = fullState().copy(
                            categories = (1..12).map { "分类$it" },
                            selectedCategory = "分类3",
                            selectedMonth = ActivitiesMonthFilter.LastMonth,
                        ),
                        onSelectCategory = {},
                        onSelectMonth = {},
                        onOpenMonthPicker = {},
                        onClearFilters = {},
                        onDismiss = {},
                        modifier = Modifier.padding(top = RunNoteTheme.androidSpacing.space4),
                    )
                }
            }
        }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h540dp-xxhdpi")
    fun records360ShortFs2MonthPickerLight() =
        capture("records_360_short_fs2_month_picker_light", dark = false, fontScale = 2.0f) {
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
                    MonthPickerSheetContent(
                        referenceMonth = refMonth,
                        currentSelection = YearMonth.of(2026, 11),
                        hasMonthFilter = true,
                        onPickMonth = {},
                        onClearMonth = {},
                        modifier = Modifier.padding(top = RunNoteTheme.androidSpacing.space4),
                    )
                }
            }
        }
}
