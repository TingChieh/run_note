package com.tingchieh.runnote.ui.footprints

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityUpdatePayload
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.ShoeBindingData
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.BasemapStyle
import com.tingchieh.runnote.map.BasemapStyleFetcher
import com.tingchieh.runnote.map.LocalBasemapStyleFetcher
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.map.MapViewport
import com.tingchieh.runnote.map.MapViewportMath
import com.tingchieh.runnote.map.TrackGeometry
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.companion.FootprintsViewModel
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.screens.FootprintsScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class FootprintsSheetTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(footprintState())
    private val viewState = FootprintsViewState()
    private var openedActivity: String? = null
    private var retries = 0
    private var refreshes = 0

    private fun setScreen(fontScale: Float = 1f, isOffline: Boolean = false) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
            ) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    Screen(isOffline = isOffline)
                }
            }
        }
        compose.waitForIdle()
    }

    @Composable
    private fun Screen(
        isOffline: Boolean = false,
        initialBasemapStatus: BasemapStatus = BasemapStatus.Ready,
    ) {
        FootprintsScreen(
            state = state,
            onSelectMode = {},
            onSelectAllYears = {},
            onSelectYear = {},
            onPreviousYear = {},
            onNextYear = {},
            onRefresh = { refreshes++ },
            onRetryFootprints = { retries++ },
            onRetryProvinces = {},
            onOpenActivitiesTab = {},
            onActivityClick = { openedActivity = it },
            initialMapBasemapStatus = initialBasemapStatus,
            viewState = viewState,
            isOffline = isOffline,
            lastSyncLabel = "10-20 08:00",
        )
    }

    private fun update(next: FootprintsUiState) {
        state = next
        compose.waitForIdle()
    }

    private fun click(tag: String) {
        compose.onNodeWithTag(tag).performClick()
        compose.waitForIdle()
    }

    /** The summary merges its children for accessibility, so single figures are unmerged nodes. */
    private fun figure(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

    private fun bounds(tag: String): DpRect = compose.onNodeWithTag(tag).getBoundsInRoot()

    private fun assertSheet(expanded: Boolean) {
        compose.onNodeWithTag("footprints_sheet_summary").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, if (expanded) "已展开" else "已收起"),
        )
    }

    private fun camera(): MapViewport = requireNotNull(viewState.camera.viewport) { "camera not positioned" }

    private fun dragMap() {
        compose.onNodeWithTag("footprint_map_canvas_fallback").performTouchInput {
            // Upper part of the map: clear of the sheet in both states and of the controls.
            val y = height * 0.3f
            down(androidx.compose.ui.geometry.Offset(width * 0.6f, y))
            repeat(8) { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.04f, 0f)) }
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun peekShowsCountsAndTimeAndKeepsTheMapAsTheMainArea() {
        setScreen()
        assertSheet(expanded = false)
        figure("footprints_route_count").assertTextEquals("11")
        figure("footprints_province_count").assertTextEquals("3")
        figure("footprints_updated_at").assertIsDisplayed()
        compose.onNodeWithTag("footprint_map_container").assertIsDisplayed()

        val screen = bounds("footprints_screen")
        val map = bounds("footprint_map_container")
        assertEquals("map fills the screen edge to edge", screen.height, map.height)
        assertTrue(
            "peek leaves most of the screen to the map",
            bounds("footprints_sheet").top > screen.height * 0.7f,
        )
    }

    @Test
    fun expandedSheetShowsBasisRoutesProvincesStatusAndNotesAndOpensARoute() {
        setScreen()
        click("footprints_sheet_summary")
        assertSheet(expanded = true)
        assertTrue(viewState.sheetExpanded)
        compose.onNodeWithText("全部 12 条运动记录，地图显示 11 条。").assertIsDisplayed()
        assertTrue(
            "the map stays visible above the expanded sheet",
            bounds("footprints_sheet").top > bounds("footprints_screen").height * 0.4f,
        )
        compose.onNodeWithTag("footprints_route_act-02").performScrollTo().performClick()
        assertEquals("act-02", openedActivity)
        compose.onNodeWithTag("footprints_provinces_list").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("footprints_data_status").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("刷新足迹").performScrollTo().performClick()
        assertEquals(1, refreshes)
        compose.onNodeWithTag("footprints_notes_toggle").performScrollTo().performClick()
        compose.onNodeWithText("不向第三方底图服务发送坐标", substring = true).performScrollTo().assertIsDisplayed()

        click("footprints_sheet_summary")
        assertSheet(expanded = false)
    }

    @Test
    fun modeAndRangeSwitchKeepTheViewportAndFitAllReturnsToTheData() {
        setScreen()
        val fitted = camera()
        click("footprints_zoom_in")
        assertEquals(fitted.zoom + 1.0, camera().zoom, 1e-6)
        dragMap()
        val chosen = camera()
        assertNotEquals(fitted.longitude, chosen.longitude, 1e-9)

        // Mode switch: loading in between, then different geometry.
        update(footprintState(content = FootprintsContentState.Loading, mode = FootprintMode.HEATMAP))
        compose.onNodeWithTag("footprints_loading").assertIsDisplayed()
        assertEquals(chosen, camera())
        update(
            footprintState(
                content = FootprintsContentState.Content(footprintCollection(FootprintMode.HEATMAP)),
                mode = FootprintMode.HEATMAP,
            ),
        )
        assertEquals(chosen, camera())

        // Range switch to a year whose runs are elsewhere.
        update(
            footprintState(
                content = FootprintsContentState.Content(footprintCollection(shift = 5.0)),
                scope = FootprintScope.Year(2025),
            ),
        )
        assertEquals(chosen, camera())

        click("footprints_fit_all")
        assertEquals(126.48, camera().longitude, 0.05)
        click("footprints_zoom_out")
        click("footprints_zoom_in")
        assertEquals(126.48, camera().longitude, 0.05)
    }

    @Test
    fun expandedSheetCoversNeitherTheControlsNorWhatFitAllFrames() {
        val collection = footprintCollection(FootprintMode.HEATMAP, unsupportedSegmentCount = 2)
        state = footprintState(
            content = FootprintsContentState.Content(collection),
            mode = FootprintMode.HEATMAP,
        )
        setScreen()
        val atPeek = camera()
        click("footprints_sheet_summary")
        assertEquals("expanding alone leaves the camera alone", atPeek, camera())

        val sheetTop = bounds("footprints_sheet_summary").top
        listOf("footprints_fit_all", "footprints_zoom_in", "footprints_zoom_out").forEach {
            compose.onNodeWithTag(it).assertIsDisplayed()
            assertTrue("$it stays above the sheet", bounds(it).bottom <= sheetTop)
        }

        click("footprints_fit_all")
        val data = requireNotNull(TrackGeometry.footprintBounds(collection.tracks, collection.heatmapCells))
        val fitted = camera()
        val southEdge = bounds("footprints_screen").height.value / 2 +
            (MapViewportMath.worldY(data.south) - MapViewportMath.worldY(fitted.latitude)) *
            MapViewportMath.worldSizeDp(fitted.zoom)
        assertTrue("data ends at $southEdge dp, sheet starts at $sheetTop", southEdge <= sheetTop.value)
    }

    @Test
    fun sheetNestedScrollDoesNotMoveTheMapAndTheMapStaysOperableWhenExpanded() {
        setScreen()
        val initial = camera()

        // Dragging up on the sheet expands it instead of panning the map.
        compose.onNodeWithTag("footprints_sheet_summary").performTouchInput {
            down(center)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, -60f)) }
            up()
        }
        compose.waitForIdle()
        assertSheet(expanded = true)
        assertEquals(initial, camera())

        // The sheet is not modal: the map still pans and the sheet stays where it is.
        dragMap()
        assertNotEquals(initial.longitude, camera().longitude, 1e-9)
        assertSheet(expanded = true)

        // Dragging down from the top of the scrolled content collapses the sheet.
        val panned = camera()
        compose.onNodeWithTag("footprints_sheet_body").performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertSheet(expanded = false)
        assertEquals(panned, camera())
    }

    @Test
    fun snapshotPendingAndFailureShowOneActionOverTheMap() {
        state = footprintState(content = FootprintsContentState.PendingSnapshot("正在生成全部足迹快照，请稍后点击刷新查看。"))
        setScreen()
        compose.onNodeWithTag("footprints_pending").assertIsDisplayed()
        compose.onNodeWithTag("footprint_map_container").assertIsDisplayed()
        compose.onNodeWithTag("footprints_fit_all").assertDoesNotExist()
        compose.onNodeWithText("刷新查看").performClick()

        update(footprintState(content = FootprintsContentState.Error("全部足迹快照生成失败，可重试或切换单个年份查看。")))
        compose.onNodeWithTag("footprints_error").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        assertEquals(2, retries)
        figure("footprints_route_count").assertTextEquals("—")
    }

    @Test
    fun emptyTracksAndEmptyHeatHaveTheirOwnWording() {
        state = footprintState(content = FootprintsContentState.Content(footprintCollection(empty = true)))
        setScreen()
        compose.onNodeWithText("还没有可显示的足迹").assertIsDisplayed()
        compose.onNodeWithTag("footprints_recent_routes").assertDoesNotExist()

        update(
            footprintState(
                content = FootprintsContentState.Content(
                    footprintCollection(FootprintMode.HEATMAP, empty = true),
                ),
                mode = FootprintMode.HEATMAP,
            ),
        )
        compose.onNodeWithText("还没有可显示的热力").assertIsDisplayed()
        compose.onNodeWithTag("heatmap_legend").assertDoesNotExist()
    }

    @Test
    fun offlineCacheShowsStatisticsOnly() {
        state = footprintState(
            content = FootprintsContentState.Content(footprintCollection().toMetadataOnly()),
        )
        setScreen(isOffline = true)
        compose.onNodeWithTag("footprints_metadata_only").assertIsDisplayed()
        figure("footprints_route_count").assertTextEquals("11")
        compose.onNodeWithTag("footprints_fit_all").assertDoesNotExist()
        click("footprints_sheet_summary")
        compose.onNodeWithText("当前离线，上次同步：10-20 08:00。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("正在显示本机缓存的统计，缓存不含轨迹。").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun polarSkipAndStaleSnapshotAreReported() {
        state = footprintState(
            content = FootprintsContentState.Content(
                collection = footprintCollection(FootprintMode.HEATMAP, unsupportedSegmentCount = 2),
                refreshFailed = true,
            ),
            mode = FootprintMode.HEATMAP,
        )
        setScreen()
        compose.onNodeWithTag("footprints_polar_notice").assertIsDisplayed()
        click("footprints_sheet_summary")
        compose.onNodeWithText("最近一次足迹快照刷新失败，当前展示上一次结果。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("heatmap_legend").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun basemapMenuRequestsOnlyTheChosenPublicStyle() {
        val requested = mutableListOf<BasemapStyle>()
        val fetcher = object : BasemapStyleFetcher {
            override suspend fun fetchStyleJson(style: BasemapStyle): String? {
                requested += style
                return null
            }
        }
        compose.setContent {
            // The native renderer mode runs the basemap request; without GL it falls back locally.
            CompositionLocalProvider(LocalBasemapStyleFetcher provides fetcher) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    Screen(initialBasemapStatus = BasemapStatus.Loading)
                }
            }
        }
        compose.waitForIdle()
        assertEquals(listOf(BasemapStyle.POSITRON), requested)
        compose.onNodeWithTag("basemap_fallback_notice").assertIsDisplayed()
        compose.onNodeWithTag("footprint_map_canvas_fallback").assertIsDisplayed()

        update(
            footprintState(
                content = FootprintsContentState.Content(footprintCollection(FootprintMode.HEATMAP)),
                mode = FootprintMode.HEATMAP,
            ),
        )
        assertEquals("a data switch must not download the style again", 1, requested.size)

        click("footprints_layer_button")
        click("footprints_basemap_liberty")
        assertEquals(listOf(BasemapStyle.POSITRON, BasemapStyle.LIBERTY), requested)

        click("retry_basemap_button")
        assertEquals(BasemapStyle.LIBERTY, requested.last())
        assertEquals(3, requested.size)
    }

    /** CJK labels report one character as their min width, which once squeezed them to the border. */
    private fun assertSegmentLabelsHaveRoom() {
        listOf(
            "footprints_mode_tracks" to "轨迹",
            "footprints_mode_heatmap" to "热力",
            "footprints_scope_all" to "全部",
            "footprints_scope_year" to "按年",
        ).forEach { (tag, label) ->
            val segment = bounds(tag)
            val text = compose.onNodeWithText(label, useUnmergedTree = true).getBoundsInRoot()
            assertTrue(
                "$label $text needs room inside $segment",
                text.left - segment.left >= 8.dp && segment.right - text.right >= 8.dp,
            )
        }
    }

    private fun assertTopControlsDoNotOverlap(extra: List<String> = emptyList()) {
        val tags = listOf(
            "footprints_back",
            "footprints_title",
            "footprints_layer_button",
            "footprints_mode_tracks",
            "footprints_mode_heatmap",
            "footprints_scope_all",
            "footprints_scope_year",
        ) + extra
        assertSegmentLabelsHaveRoom()
        val screen = bounds("footprints_screen")
        val rects = tags.map { it to bounds(it) }
        rects.forEach { (tag, r) ->
            assertTrue("$tag is inside the screen: $r", r.left >= 0.dp && r.right <= screen.right)
        }
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val (a, first) = rects[i]
                val (b, second) = rects[j]
                // Segments of one control share their 1dp border.
                val overlaps = first.left < second.right - 2.dp && second.left < first.right - 2.dp &&
                    first.top < second.bottom - 2.dp && second.top < first.bottom - 2.dp
                assertTrue("$a $first overlaps $b $second", !overlaps)
            }
        }
        assertTrue(
            "controls end above the sheet",
            bounds("footprints_top_controls").bottom < bounds("footprints_sheet").top,
        )
    }

    @Test
    fun topControlsFitAt390dpIncludingTheYearStepper() {
        state = footprintState(scope = FootprintScope.Year(2026))
        setScreen()
        compose.onNodeWithTag("footprints_scope_year").assertIsSelected()
        assertTopControlsDoNotOverlap(listOf("year_prev_button", "year_next_button"))
    }

    @Test
    fun doubleFontWrapsControlsAndKeepsThePeekBelowTheMiddle() {
        state = footprintState(scope = FootprintScope.Year(2026))
        setScreen(fontScale = 2f)
        assertTopControlsDoNotOverlap(listOf("year_prev_button", "year_next_button"))
        figure("footprints_updated_at").assertIsDisplayed()
        assertTrue(bounds("footprints_sheet").top > bounds("footprints_screen").height * 0.5f)
        compose.onNodeWithTag("footprints_zoom_out").assertIsDisplayed()
        assertTrue(bounds("footprints_zoom_out").bottom <= bounds("footprints_sheet").top)
    }

    // --- Shell: route -> detail -> back, and leaving and re-entering the page ---

    @Test
    fun sheetAndViewportSurviveDetailAndReturningFromEitherSourceTab() {
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
        val auth = AuthUiState.Authenticated(session("11111111-1111-4111-8111-111111111111"))
        compose.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    CompanionShell(
                        authState = auth,
                        repository = repository(),
                        onRefreshSession = {},
                        onLogout = {},
                        sessionViewModelStoreOwner = owner,
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("today_footprint_card").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("companion_bottom_nav").assertDoesNotExist()
        compose.onNodeWithTag("shell_top_bar").assertDoesNotExist()

        val sessionKey = "${auth.authSessionEpoch}|${auth.session.serverUrl}|${auth.session.user.id}"
        val vm = ViewModelProvider(owner)["footprints_$sessionKey", FootprintsViewModel::class.java]
        assertNotNull(vm.viewState.camera.viewport)
        click("footprints_zoom_in")
        val chosen = vm.viewState.camera.viewport
        click("footprints_sheet_summary")
        assertSheet(expanded = true)

        compose.onNodeWithTag("footprints_route_act-01").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        click("activity_detail_back_button")
        assertSheet(expanded = true)
        assertEquals(chosen, vm.viewState.camera.viewport)

        // Back returns to Today; Records opens the same arrangement and returns to Records.
        click("footprints_back")
        compose.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        click("nav_tab_activities")
        click("records_footprints_action")
        assertSheet(expanded = true)
        assertEquals(chosen, vm.viewState.camera.viewport)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithTag("activities_screen").assertIsDisplayed()
        compose.onNodeWithTag("nav_tab_activities").assertIsSelected()
    }

    private fun repository(): CompanionRepository = object : CompanionRepository {
        private val activity = ActivityItem(
            id = "act-01",
            title = "晨跑环线",
            notes = "",
            category = "有氧",
            activityDate = "2026-10-13",
            timezone = "Asia/Shanghai",
            startedAt = "2026-10-13T00:00:00Z",
            endedAt = "2026-10-13T00:30:00Z",
            distanceM = 5_100.0,
            elapsedSeconds = 1_800.0,
            avgPaceSecondsPerKm = 352.9,
            temporalQuality = TemporalQuality.COMPLETE,
            metricsVersion = "v2",
            visibility = ActivityVisibility.PRIVATE,
            allowSharedRoute = false,
            hasRoute = false,
            createdAt = "2026-10-13T01:00:00Z",
        )

        override suspend fun getSummary(dateFrom: String?, dateTo: String?) =
            SummaryData(1, 5_100.0, 1, 1_800.0, 1, 0, 1, 5_100.0, 352.9, 0)
        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String) =
            TrendsData(period, dateFrom, dateTo, emptyList())
        override suspend fun getCalendar(year: Int) = CalendarData(year, "distance", emptyList(), 0, 0.0)
        override suspend fun getStreaks() = StreaksData("2026-10-13", 1, 1, 1, 1, emptyList())
        override suspend fun getGoals() = RunningGoalsData(week = 30.0)
        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?) =
            ActivityListData(listOf(activity), 1, limit, offset)
        override suspend fun getActivityCategories() = listOf("有氧")
        override suspend fun getActivityDetail(activityId: String) = activity
        override suspend fun getActivityRoute(activityId: String) = ActivityRouteData(emptyList(), null, null)
        override suspend fun updateActivity(activityId: String, payload: ActivityUpdatePayload) = error("unused")
        override suspend fun deleteActivity(activityId: String) = error("unused")
        override suspend fun getActivityShoe(activityId: String) = ShoeBindingData(null)
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?) = ShoeBindingData(null)
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int) = ShoeListData(emptyList(), 0, limit, offset)
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode) =
            footprintCollection(mode)
        override suspend fun getAllFootprints(mode: FootprintMode) =
            AllFootprintsData(AllFootprintStatus.READY, "2026-10-20T00:00:00Z", false, false, footprintCollection(mode))
        override suspend fun getFootprintProvinces(year: Int?) = footprintProvinces
        override suspend fun getProfile() = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?) = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String) = error("unused")
        override suspend fun deleteAvatar() = error("unused")
        override suspend fun changeUsername(username: String) = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }
}
