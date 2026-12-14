package com.tingchieh.runnote.ui.navigation

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendBucket
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.health.HealthAvailability
import com.tingchieh.runnote.health.HealthDataSource
import com.tingchieh.runnote.health.HealthDayWindow
import com.tingchieh.runnote.health.HealthMetric
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.recording.DeviceLocationStatus
import com.tingchieh.runnote.recording.FakeClock
import com.tingchieh.runnote.recording.FlushGate
import com.tingchieh.runnote.recording.RecordingController
import com.tingchieh.runnote.recording.RecordingStore
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.recording.RecordingUploadResult
import com.tingchieh.runnote.recording.RecordingUploadSource
import com.tingchieh.runnote.recording.RecordingUploader
import com.tingchieh.runnote.recording.inMemoryRecordingDb
import com.tingchieh.runnote.recording.inMemoryRecordingStateDb
import com.tingchieh.runnote.recording.sessionIds
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.recording.RecordingSupport
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Deterministic Compose native-graphics shell screenshots across Compact (390x844),
 * Medium (768x1024), and Expanded (1440x900) widths in light and dark themes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ShellScreenshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val screenshotOutDir: File by lazy {
        File("build/outputs/compose-screenshots").apply { mkdirs() }
    }

    private fun syntheticActivity() = ActivityItem(
        id = "11111111-1111-4111-8111-111111111111",
        title = "河畔晨跑",
        notes = "合成示例路线",
        category = "有氧",
        activityDate = "2026-10-13",
        timezone = "Asia/Shanghai",
        startedAt = "2026-10-13T00:00:00Z",
        endedAt = "2026-10-13T00:30:00Z",
        distanceM = 5_100.0,
        elapsedSeconds = 1_800.0,
        avgHeartRateBpm = 148,
        avgPaceSecondsPerKm = 352.9,
        temporalQuality = TemporalQuality.COMPLETE,
        metricsVersion = "v2",
        visibility = ActivityVisibility.PRIVATE,
        allowSharedRoute = false,
        hasRoute = true,
        createdAt = "2026-10-13T01:00:00Z",
    )

    private fun syntheticRepository(): CompanionRepository = object : CompanionRepository {
        override suspend fun getSummary(dateFrom: String?, dateTo: String?) = SummaryData(
            activityCount = 2,
            distanceM = 10_200.0,
            activityDays = 2,
            durationSumSeconds = 1_800.0,
            knownDurationCount = 1,
            missingDurationCount = 1,
            paceEligibleCount = 1,
            paceEligibleDistanceM = 5_100.0,
            avgPaceSecondsPerKm = 352.9,
            qualityWarningCount = 1,
        )

        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String) = TrendsData(
            period = period,
            dateFrom = dateFrom,
            dateTo = dateTo,
            buckets = (1..12).map { m ->
                TrendBucket(
                    bucketStart = "2026-%02d-01".format(Locale.ROOT, m),
                    bucketEnd = "2026-%02d-28".format(Locale.ROOT, m),
                    isPartial = m == 10,
                    activityCount = if (m in 8..10) 1 else 0,
                    distanceM = if (m in 8..10) 5_100.0 * (m - 7) else 0.0,
                    activityDays = if (m in 8..10) 1 else 0,
                    durationSumSeconds = if (m == 10) 1_800.0 else null,
                    knownDurationCount = if (m == 10) 1 else 0,
                    missingDurationCount = 0,
                    paceEligibleCount = 1,
                    paceEligibleDistanceM = 5_100.0,
                    avgPaceSecondsPerKm = 352.9,
                    qualityWarningCount = 0,
                )
            },
        )

        override suspend fun getCalendar(year: Int) = com.tingchieh.runnote.data.CalendarData(
            year = year,
            metric = "distance",
            days = emptyList(),
            activityCount = 12,
            distanceM = 84_200.0,
        )

        override suspend fun getStreaks() = com.tingchieh.runnote.data.StreaksData(
            today = "2026-10-13",
            currentDays = 2,
            longestDays = 5,
            currentWeeks = 3,
            longestWeeks = 5,
            week = emptyList(),
        )

        override suspend fun getGoals() = com.tingchieh.runnote.data.RunningGoalsData(week = 30.0)

        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?) =
            ActivityListData(listOf(syntheticActivity()), 1, limit, offset)

        override suspend fun getActivityCategories() = listOf("有氧")
        override suspend fun getActivityDetail(activityId: String) = syntheticActivity()
        override suspend fun getActivityRoute(activityId: String) = ActivityRouteData(
            segments = listOf(RouteSegmentData(0, 2, listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24)))),
            start = RoutePoint(121.47, 31.23),
            end = RoutePoint(121.48, 31.24),
        )
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload) = error("unused")
        override suspend fun deleteActivity(activityId: String) = error("unused")
        override suspend fun getActivityShoe(activityId: String) = com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?) = com.tingchieh.runnote.data.ShoeBindingData(null)
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int) = com.tingchieh.runnote.data.ShoeListData(emptyList(), 0, limit, offset)
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode) =
            FootprintCollectionData(mode, "全部年份", null, null, 1, 1, 0, 100, "EPSG:3857", "x", 1, emptyList(), emptyList())
        override suspend fun getAllFootprints(mode: FootprintMode) =
            AllFootprintsData(AllFootprintStatus.READY, "2026-10-20T00:00:00Z", false, false, getFootprints("", "", mode))
        override suspend fun getFootprintProvinces(year: Int?) = ProvinceSummaryData(year, 34, 1, 1, emptyList())
        override suspend fun getProfile() = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?) = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String) = error("unused")
        override suspend fun deleteAvatar() = error("unused")
        override suspend fun changeUsername(username: String) = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }

    private fun syntheticRecordingSupport(): RecordingSupport {
        val store = RecordingStore(inMemoryRecordingDb(), inMemoryRecordingStateDb())
        val clock = FakeClock()
        val controller = RecordingController(store, clock, Dispatchers.Unconfined, sessionIds(), "test")
        val uploader = RecordingUploader(
            store,
            object : RecordingUploadSource {
                override suspend fun uploadRecording(accountKey: String, request: RecordingUploadRequest): RecordingUploadResult =
                    error("unused")
            },
            isOnline = { true },
            clock = { clock.wall },
            io = Dispatchers.Unconfined,
            gate = FlushGate(),
        )
        val device = object : DeviceLocationStatus {
            override fun hasFineLocation() = true
            override fun hasCoarseLocation() = true
            override fun hasNotificationPermission() = true
            override fun isLocationEnabled() = true
            override fun gpsLimitedByBatterySaver() = false
        }
        return RecordingSupport(controller, uploader, device, isOnline = { true })
    }

    private fun syntheticHealthSource(): HealthDataSource = object : HealthDataSource {
        override fun availability() = HealthAvailability.UNSUPPORTED
        override suspend fun grantedPermissions() = emptySet<String>()
        override suspend fun read(metric: HealthMetric, window: HealthDayWindow): HealthReading? = null
    }

    private fun captureShell(
        name: String,
        darkTheme: Boolean,
        expectRail: Boolean,
        healthAvailable: Boolean = true,
        fontScale: Float = 1.0f,
        expectNavChrome: Boolean = true,
        expectStartRunFab: Boolean = expectNavChrome,
        expectRecordingPill: Boolean = false,
        topBarTag: String = "shell_top_bar",
        afterMount: () -> Unit = {},
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val activeDensity = if (fontScale == 1.0f) {
                baseDensity
            } else {
                Density(density = baseDensity.density, fontScale = fontScale)
            }
            CompositionLocalProvider(
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
                LocalDensity provides activeDensity,
            ) {
                RunNoteTheme(darkTheme = darkTheme, useSystemColor = false, reduceMotion = true) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111")),
                        repository = syntheticRepository(),
                        onRefreshSession = {},
                        onLogout = {},
                        healthDataSource = if (healthAvailable) syntheticHealthSource() else null,
                        recordingSupport = syntheticRecordingSupport(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        afterMount()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(topBarTag).assertIsDisplayed()
        if (expectRecordingPill) {
            composeRule.onNodeWithTag("recording_return_strip").assertIsDisplayed()
        } else if (expectStartRunFab) {
            composeRule.onNodeWithTag("nav_record").assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag("nav_record").assertDoesNotExist()
        }
        if (!expectNavChrome) {
            composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
            composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
        } else if (expectRail) {
            composeRule.onNodeWithTag("companion_nav_rail").assertIsDisplayed()
            composeRule.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        } else {
            composeRule.onNodeWithTag("companion_bottom_nav").assertIsDisplayed()
            composeRule.onNodeWithTag("companion_nav_rail").assertDoesNotExist()
        }

        var captured: Bitmap? = null
        composeRule.runOnUiThread {
            val contentRoot = composeRule.activity.findViewById<ViewGroup>(android.R.id.content)
            val width = contentRoot.width.coerceAtLeast(1)
            val height = contentRoot.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            contentRoot.draw(Canvas(bmp))
            captured = bmp
        }
        val bitmap = requireNotNull(captured) { "Failed to render $name" }
        assertTrue(bitmap.width > 0 && bitmap.height > 0)

        val cornerPixel = bitmap.getPixel(4, 4)
        val luma = (((cornerPixel shr 16) and 0xFF) + ((cornerPixel shr 8) and 0xFF) + (cornerPixel and 0xFF)) / 3
        if (darkTheme) {
            assertTrue("Expected dark background in $name, got luma=$luma", luma < 90)
        } else {
            assertTrue("Expected light background in $name, got luma=$luma", luma > 180)
        }

        val outFile = File(screenshotOutDir, "$name.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        assertTrue("Saved screenshot $outFile must exist", outFile.length() > 0)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun compactLightScreenshot() = captureShell("shell_compact_390x844_light", darkTheme = false, expectRail = false)

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun compactDarkScreenshot() = captureShell("shell_compact_390x844_dark", darkTheme = true, expectRail = false)

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun compactHealthTabLightScreenshot() = captureShell(
        name = "shell_compact_390x844_health_tab_light",
        darkTheme = false,
        expectRail = false,
        expectStartRunFab = false,
        afterMount = {
            composeRule.onNodeWithTag("nav_tab_health").performClick()
        },
    )

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun compactHealthTabDarkScreenshot() = captureShell(
        name = "shell_compact_390x844_health_tab_dark",
        darkTheme = true,
        expectRail = false,
        expectStartRunFab = false,
        afterMount = {
            composeRule.onNodeWithTag("nav_tab_health").performClick()
        },
    )

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun compactFootprintsPushedRecordingLightScreenshot() = captureShell(
        name = "shell_compact_390x844_footprints_pushed_recording_light",
        darkTheme = false,
        expectRail = false,
        expectNavChrome = false,
        expectRecordingPill = true,
        topBarTag = "footprints_top_controls",
        afterMount = {
            composeRule.onNodeWithTag("nav_record").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("record_start").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("record_back").performClick()
            composeRule.waitForIdle()
            repeat(3) {
                composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
                composeRule.waitForIdle()
            }
            composeRule.onNodeWithTag("today_footprint_card").performClick()
        },
    )

    @Test
    @Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
    fun compactThreeTabsHealthUnavailableLightScreenshot() = captureShell(
        name = "shell_compact_390x844_three_tabs_no_health_light",
        darkTheme = false,
        expectRail = false,
        healthAvailable = false,
    )

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xxhdpi")
    fun compact320FontScale200LightScreenshot() = captureShell(
        name = "shell_compact_320x720_fs2_light",
        darkTheme = false,
        expectRail = false,
        fontScale = 2.0f,
    )

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h1024dp-mdpi")
    fun mediumLightScreenshot() = captureShell("shell_medium_768x1024_light", darkTheme = false, expectRail = true)

    @Test
    @Config(sdk = [35], qualifiers = "w768dp-h1024dp-mdpi")
    fun mediumDarkScreenshot() = captureShell("shell_medium_768x1024_dark", darkTheme = true, expectRail = true)

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun expandedLightScreenshot() = captureShell("shell_expanded_1440x900_light", darkTheme = false, expectRail = true)

    @Test
    @Config(sdk = [35], qualifiers = "w1440dp-h900dp-mdpi")
    fun expandedDarkScreenshot() = captureShell("shell_expanded_1440x900_dark", darkTheme = true, expectRail = true)
}
