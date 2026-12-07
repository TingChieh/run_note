package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.health.SleepDaySummary
import com.tingchieh.runnote.testing.ScreenshotBaselineSupport
import com.tingchieh.runnote.ui.companion.DashboardUiState
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.SevenDayBar
import com.tingchieh.runnote.ui.companion.TodayHealthState
import com.tingchieh.runnote.ui.companion.YearlyTotalSummary
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.navigation.LocalRunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.RunNoteWindowWidthClass
import com.tingchieh.runnote.ui.screens.DashboardScreen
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Synthetic-data screenshots for Slice 2 (Today / 今天):
 * 390dp light/dark, dynamic palettes (blue/orange/monochrome), 320dp + 200% font,
 * 840dp expanded two-column, and states: loading, empty week, partial error, offline,
 * health authorized vs unauthorized.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class Slice2TodayScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: File by lazy {
        File("build/outputs/compose-screenshots/slice2").apply { mkdirs() }
    }

    private val today = LocalDate.of(2026, 12, 7)
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun syntheticActivities(): List<ActivityItem> = listOf(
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
            title = "世纪公园节奏跑",
            category = "节奏",
            activityDate = "2026-12-05",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-05T00:00:00Z",
            endedAt = "2026-12-05T00:36:00Z",
            distanceM = 7_400.0,
            elapsedSeconds = 2_160.0,
            avgPaceSecondsPerKm = 291.9,
            temporalQuality = TemporalQuality.COMPLETE,
            metricsVersion = "v2",
            visibility = ActivityVisibility.PRIVATE,
            allowSharedRoute = false,
            hasRoute = true,
            createdAt = "2026-12-05T01:00:00Z",
        ),
        ActivityItem(
            id = "33333333-3333-4333-8333-333333333333",
            title = "晚间恢复慢跑",
            category = "恢复",
            activityDate = "2026-12-03",
            timezone = "Asia/Shanghai",
            startedAt = "2026-12-03T11:30:00Z",
            endedAt = "2026-12-03T11:58:00Z",
            distanceM = 5_000.0,
            elapsedSeconds = 1_690.0,
            avgPaceSecondsPerKm = 338.0,
            temporalQuality = TemporalQuality.COMPLETE,
            metricsVersion = "v2",
            visibility = ActivityVisibility.PRIVATE,
            allowSharedRoute = false,
            hasRoute = false,
            createdAt = "2026-12-03T12:00:00Z",
        ),
    )

    private fun syntheticBars(): List<SevenDayBar> = listOf(
        SevenDayBar(today.minusDays(6), 0.0, 0, false),
        SevenDayBar(today.minusDays(5), 6_200.0, 1, false),
        SevenDayBar(today.minusDays(4), 5_000.0, 1, false),
        SevenDayBar(today.minusDays(3), 0.0, 0, false),
        SevenDayBar(today.minusDays(2), 7_400.0, 1, false),
        SevenDayBar(today.minusDays(1), 0.0, 0, false),
        SevenDayBar(today, 5_200.0, 1, true),
    )

    private fun syntheticAuthorizedHealth(): TodayHealthState.Ready = TodayHealthState.Ready(
        date = today,
        zone = zone,
        rows = mapOf(
            HealthMetric.SLEEP to HealthRowState.Value(
                HealthReading.Sleep(
                    SleepDaySummary(
                        bedtime = Instant.parse("2026-12-06T15:10:00Z"),
                        wakeTime = Instant.parse("2026-12-06T22:22:00Z"),
                        inBedMinutes = 432,
                        asleepMinutes = 432,
                        stages = null,
                    ),
                ),
            ),
            HealthMetric.RESTING_HEART_RATE to HealthRowState.Value(HealthReading.RestingHeartRate(54)),
            HealthMetric.HEART_RATE_VARIABILITY to HealthRowState.Value(HealthReading.HeartRateVariability(62.4)),
            HealthMetric.STEPS to HealthRowState.Value(HealthReading.Steps(8_432)),
        ),
    )

    private fun fullState(
        health: TodayHealthState = syntheticAuthorizedHealth(),
    ): DashboardUiState = DashboardUiState(
        today = today,
        weekSummary = Loadable.Content(
            SummaryData(
                activityCount = 3,
                distanceM = 17_600.0,
                activityDays = 3,
                durationSumSeconds = 5_530.0,
                knownDurationCount = 3,
                missingDurationCount = 0,
                paceEligibleCount = 3,
                paceEligibleDistanceM = 17_600.0,
                avgPaceSecondsPerKm = 314.2,
                qualityWarningCount = 0,
            ),
        ),
        weeklyGoalKm = Loadable.Content(30.0),
        streaks = Loadable.Content(StreaksData("2026-12-07", 2, 14, 3, 8, emptyList())),
        sevenDayBars = Loadable.Content(syntheticBars()),
        yearlyTotal = Loadable.Content(YearlyTotalSummary(2026, 812_400.0, 132)),
        recentActivities = Loadable.Content(syntheticActivities()),
        footprintProvinces = Loadable.Content(
            ProvinceSummaryData(
                year = 2026,
                total = 34,
                activityCount = 132,
                locatedActivityCount = 110,
                provinces = listOf(
                    ProvinceCountData(310000, "上海市", 95),
                    ProvinceCountData(330000, "浙江省", 10),
                    ProvinceCountData(320000, "江苏省", 5),
                ),
            ),
        ),
        health = health,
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

    private fun renderToday(
        state: DashboardUiState,
        isOffline: Boolean = false,
        lastSyncLabel: String? = null,
    ): @Composable () -> Unit = {
        DashboardScreen(
            state = state,
            onRefresh = {},
            onRetryWeekSummary = {},
            onRetryWeeklyGoal = {},
            onRetryStreaks = {},
            onRetryCalendar = {},
            onRetryRecentActivities = {},
            onRetryFootprintProvinces = {},
            onRetryHealth = {},
            onSelectDayBar = {},
            onActivityClick = {},
            onViewAllActivities = {},
            onStartRun = {},
            onOpenHealth = {},
            onOpenFootprints = {},
            isOffline = isOffline,
            lastSyncLabel = lastSyncLabel,
        )
    }

    @Test fun today390LightHealthAuthorized() =
        capture("today_390_light_health_authorized", dark = false, content = renderToday(fullState()))

    @Test fun today390DarkHealthAuthorized() =
        capture("today_390_dark_health_authorized", dark = true, content = renderToday(fullState()))

    @Test fun today390LightHealthUnauthorized() =
        capture(
            "today_390_light_health_unauthorized",
            dark = false,
            content = renderToday(fullState(health = TodayHealthState.NeedsConnect)),
        )

    @Test fun today390DynamicBlueLight() =
        capture(
            "today_390_dynamic_blue_light",
            dark = false,
            dynamicPalette = "blue",
            content = renderToday(fullState()),
        )

    @Test fun today390DynamicOrangeDark() =
        capture(
            "today_390_dynamic_orange_dark",
            dark = true,
            dynamicPalette = "orange",
            content = renderToday(fullState()),
        )

    @Test fun today390LoadingLight() =
        capture(
            "today_390_loading_light",
            dark = false,
            content = renderToday(DashboardUiState(today = today, health = TodayHealthState.Loading)),
        )

    @Test fun today390EmptyWeekLight() =
        capture(
            "today_390_empty_week_light",
            dark = false,
            content = renderToday(
                DashboardUiState(
                    today = today,
                    weekSummary = Loadable.Content(SummaryData(0, 0.0, 0, null, 0, 0, 0, 0.0, null, 0)),
                    weeklyGoalKm = Loadable.Content(null),
                    streaks = Loadable.Content(StreaksData("2026-12-07", 0, 0, 0, 0, emptyList())),
                    sevenDayBars = Loadable.Content(syntheticBars().map { it.copy(distanceM = 0.0, activityCount = 0) }),
                    yearlyTotal = Loadable.Content(YearlyTotalSummary(2026, 0.0, 0)),
                    recentActivities = Loadable.Content(emptyList()),
                    footprintProvinces = Loadable.Content(ProvinceSummaryData(2026, 34, 0, 0, emptyList())),
                    health = TodayHealthState.NeedsConnect,
                ),
            ),
        )

    @Test fun today390PartialErrorLight() =
        capture(
            "today_390_partial_error_light",
            dark = false,
            content = renderToday(
                fullState().copy(
                    weekSummary = Loadable.Error("网络连接超时"),
                    recentActivities = Loadable.Error("暂时无法加载记录"),
                ),
            ),
        )

    @Test fun today390OfflineDark() =
        capture(
            "today_390_offline_dark",
            dark = true,
            content = renderToday(
                fullState(health = TodayHealthState.NeedsConnect),
                isOffline = true,
                lastSyncLabel = "15 分钟前",
            ),
        )

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi")
    fun today320Fs2Light() =
        capture(
            "today_320_fs2_light",
            dark = false,
            fontScale = 2.0f,
            content = renderToday(fullState()),
        )

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi")
    fun today320Fs2Dark() =
        capture(
            "today_320_fs2_dark",
            dark = true,
            fontScale = 2.0f,
            content = renderToday(fullState()),
        )

    @Test
    @Config(sdk = [35], qualifiers = "w840dp-h900dp-mdpi")
    fun today840ExpandedLight() =
        capture(
            "today_840_expanded_light",
            dark = false,
            widthClass = RunNoteWindowWidthClass.Expanded,
            content = renderToday(fullState()),
        )
}
