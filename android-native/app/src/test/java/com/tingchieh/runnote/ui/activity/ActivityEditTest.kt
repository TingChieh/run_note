package com.tingchieh.runnote.ui.activity

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityUpdatePayload
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.Avatar
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CalendarDayData
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceCountData
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RouteSegmentData
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.ShoeBindingData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeRef
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TemporalQuality
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.data.UserProfile
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.ui.companion.ActiveShoesLoadState
import com.tingchieh.runnote.ui.companion.ActivityDetailUiState
import com.tingchieh.runnote.ui.companion.ActivityDetailViewModel
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.companion.RouteLoadState
import com.tingchieh.runnote.ui.companion.ShoeBindingLoadState
import com.tingchieh.runnote.ui.navigation.LocalRunNoteWindowWidthClass
import com.tingchieh.runnote.ui.navigation.RunNoteWindowWidthClass
import com.tingchieh.runnote.ui.screens.ActivityDetailScreen
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ActivityEditTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val actId1 = "11111111-1111-4111-8111-111111111111"
    private val actId2 = "22222222-2222-4222-8222-222222222222"
    private val shoeId1 = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val shoeId2 = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"

    private fun sampleActivity(
        id: String = actId1,
        title: String = "河畔晨跑",
        category: String = "有氧",
        notes: String = "清晨微风",
        tags: List<String> = listOf("晨跑"),
        visibility: ActivityVisibility = ActivityVisibility.PRIVATE,
        hasRoute: Boolean = true,
    ) = ActivityItem(
        id = id,
        title = title,
        notes = notes,
        category = category,
        tags = tags,
        activityDate = "2026-12-07",
        timezone = "Asia/Shanghai",
        startedAt = "2026-12-06T23:00:00Z",
        endedAt = "2026-12-06T23:30:00Z",
        distanceM = 5_200.0,
        elapsedSeconds = 1_800.0,
        timerSeconds = 1_760.0,
        caloriesKcal = 330,
        steps = 5_000,
        avgHeartRateBpm = 148,
        maxHeartRateBpm = 165,
        minHeartRateBpm = 118,
        avgCadenceSpm = 174.0,
        avgPaceSecondsPerKm = 338.5,
        temporalQuality = TemporalQuality.COMPLETE,
        metricsVersion = "v2",
        visibility = visibility,
        allowSharedRoute = false,
        hasRoute = hasRoute,
        createdAt = "2026-12-07T00:00:00Z",
    )

    private fun sampleShoes(): List<ShoeItem> = listOf(
        ShoeItem(
            id = shoeId1,
            name = "飞马 41",
            brand = "Nike",
            model = "Pegasus 41",
            initialDistanceM = 0.0,
            replacementDistanceM = 600_000.0,
            activityDistanceM = 240_000.0,
            totalDistanceM = 240_000.0,
            activityCount = 24,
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
            activityDistanceM = 460_000.0,
            totalDistanceM = 460_000.0,
            activityCount = 46,
            reminder = ShoeReminder.NEAR,
            remainingDistanceM = 40_000.0,
            createdAt = "2026-02-01T00:00:00Z",
            updatedAt = "2026-12-07T00:00:00Z",
        ),
    )

    private fun sampleSession() = StoredAuthSession(
        serverUrl = "https://run.example.test",
        accessToken = "tok-1",
        accessExpiresAt = "2026-12-30T00:00:00Z",
        refreshToken = "ref-1",
        refreshExpiresAt = "2027-03-30T00:00:00Z",
        user = MobileUser(
            id = "99999999-9999-4999-8999-999999999999",
            email = "runner@example.test",
            username = "runner1",
            displayName = "测试跑者",
            timezone = "Asia/Shanghai",
        ),
    )

    // --- Pure validation & patch unit tests ---

    @Test
    fun editSupportValidatesLimitsParsesTagsAndBuildsMinimalPatch() {
        val original = sampleActivity()
        val unchanged = ActivityEditSupport.fromActivity(original)
        assertFalse(ActivityEditSupport.hasUnsavedChanges(original, unchanged))
        assertTrue(ActivityEditSupport.buildPatch(original, unchanged).isEmpty)

        // Blank title rejected
        val blankTitle = ActivityEditSupport.validate(unchanged.copy(title = "   "))
        assertFalse(blankTitle.isValid)
        assertEquals("请输入活动标题", blankTitle.titleError)

        // Overlong title, category, notes, tags rejected
        val overlong = ActivityEditSupport.validate(
            ActivityEditFormState(
                title = "a".repeat(121),
                category = "c".repeat(31),
                notes = "n".repeat(5001),
                tagsInput = (1..11).joinToString(",") { "t$it" },
                visibility = ActivityVisibility.PRIVATE,
            ),
        )
        assertFalse(overlong.isValid)
        assertTrue(overlong.titleError != null)
        assertTrue(overlong.categoryError != null)
        assertTrue(overlong.notesError != null)
        assertTrue(overlong.tagsError != null)

        // Tag separator normalization + deduplication
        assertEquals(
            listOf("夜跑", "公园", "轻松"),
            ActivityEditSupport.parseTags(" 夜跑，公园, 夜跑、轻松 "),
        )

        // Minimal PATCH includes only modified fields
        val edited = unchanged.copy(title = "  新标题  ", visibility = ActivityVisibility.PUBLIC)
        assertTrue(ActivityEditSupport.hasUnsavedChanges(original, edited))
        val patch = ActivityEditSupport.buildPatch(original, edited)
        assertEquals("新标题", patch.title)
        assertEquals(ActivityVisibility.PUBLIC, patch.visibility)
        assertNull(patch.category)
        assertNull(patch.notes)
        assertNull(patch.tags)
    }

    @Test
    fun editSupportCountsSupplementaryUnicodeByCodePoints() {
        val runnerEmoji = "\uD83C\uDFC3" // 🏃 = 1 codepoint, 2 UTF-16 code units
        val atLimit = ActivityEditFormState(
            title = runnerEmoji.repeat(ActivityEditSupport.MAX_TITLE_LENGTH),
            category = runnerEmoji.repeat(ActivityEditSupport.MAX_CATEGORY_LENGTH),
            notes = runnerEmoji.repeat(ActivityEditSupport.MAX_NOTES_LENGTH),
            tagsInput = runnerEmoji.repeat(ActivityEditSupport.MAX_TAG_LENGTH),
            visibility = ActivityVisibility.PRIVATE,
        )
        assertEquals(240, atLimit.title.length)
        assertEquals(120, ActivityEditSupport.codePointLength(atLimit.title))
        assertTrue(ActivityEditSupport.validate(atLimit).isValid)

        assertFalse(ActivityEditSupport.validate(atLimit.copy(title = runnerEmoji.repeat(121))).isValid)
        assertFalse(ActivityEditSupport.validate(atLimit.copy(category = runnerEmoji.repeat(31))).isValid)
        assertFalse(ActivityEditSupport.validate(atLimit.copy(notes = runnerEmoji.repeat(5001))).isValid)
        assertFalse(ActivityEditSupport.validate(atLimit.copy(tagsInput = runnerEmoji.repeat(31))).isValid)
    }

    // --- State restoration tests (P2-1 & P3-6) ---

    @Test
    fun editDraftAndUnsavedGuardSurviveStateRestorationWithoutGhostState() {
        val restorationTester = StateRestorationTester(composeRule)
        var backCalls = 0
        val uiState = ActivityDetailUiState(
            activityId = actId1,
            activity = Loadable.Content(sampleActivity(hasRoute = false)),
            route = RouteLoadState.NoRoute,
            shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
            categorySuggestions = listOf("有氧", "节奏"),
        )

        restorationTester.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = { backCalls++ },
                        onRetryDetail = {},
                        onRetryRoute = {},
                    )
                }
            }
        }

        // Open Edit and modify all fields (including supplementary emoji to check codepoint counter)
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("\uD83C\uDFC3\uD83C\uDFC3")
        composeRule.onNodeWithText("2/120").assertExists()
        composeRule.onNodeWithTag("activity_edit_category_input").performTextReplacement("比赛")
        composeRule.onNodeWithTag("activity_edit_visibility_public")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_tags_input")
            .performScrollTo()
            .performTextReplacement("马拉松，PB")
        composeRule.onNodeWithTag("activity_edit_notes_input")
            .performScrollTo()
            .performTextReplacement("配速稳定")

        // Emulate Activity recreation / rotation
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        // Editor stays open and ALL modified draft fields survive restoration
        composeRule.onNodeWithTag("activity_edit_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_edit_title_input").assertTextContains("\uD83C\uDFC3\uD83C\uDFC3")
        composeRule.onNodeWithTag("activity_edit_category_input").assertTextContains("比赛")
        composeRule.onNodeWithTag("activity_edit_category_chip_比赛").assertIsSelected()
        composeRule.onNodeWithTag("activity_edit_tags_input").assertTextContains("马拉松，PB")
        composeRule.onNodeWithTag("activity_edit_notes_input").assertTextContains("配速稳定")

        // Attempting to leave after restoration still prompts "放弃修改？"
        composeRule.onNodeWithTag("activity_edit_cancel_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("放弃修改？").assertIsDisplayed()

        // Confirm discard closes editor cleanly and next back reaches onBack (no ghost interception)
        composeRule.onNodeWithTag("activity_edit_discard_confirm")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        assertEquals(1, backCalls)
    }

    @Test
    fun manageShoesEntryIsReachableFromTheRowAndTheEmptyPicker() {
        var manageCalls = 0
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivityDetailScreen(
                    state = ActivityDetailUiState(
                        activityId = actId1,
                        activity = Loadable.Content(sampleActivity(hasRoute = false)),
                        route = RouteLoadState.NoRoute,
                        shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
                        activeShoes = ActiveShoesLoadState.Content(emptyList()),
                    ),
                    onBack = {},
                    onRetryDetail = {},
                    onRetryRoute = {},
                    onManageShoes = { manageCalls++ },
                )
            }
        }

        composeRule.onNodeWithTag("activity_detail_manage_shoes").performScrollTo().performClick()
        assertEquals(1, manageCalls)

        composeRule.onNodeWithTag("activity_detail_shoe_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("shoe_picker_manage_shoes")
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(2, manageCalls)
        composeRule.onNodeWithTag("activity_shoe_picker_sheet").assertDoesNotExist()
    }

    @Test
    fun shoeSaveRetryAffordanceSurvivesStateRestoration() {
        val restorationTester = StateRestorationTester(composeRule)
        val shoes = sampleShoes()
        var failBind = true
        var uiState by mutableStateOf(
            ActivityDetailUiState(
                activityId = actId1,
                activity = Loadable.Content(sampleActivity(hasRoute = false)),
                route = RouteLoadState.NoRoute,
                shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
                activeShoes = ActiveShoesLoadState.Content(shoes),
            ),
        )

        restorationTester.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                        onBindShoe = { shoeId, onDone ->
                            if (failBind) {
                                uiState = uiState.copy(shoeSaveError = "网络超时")
                            } else {
                                val ref = shoeId?.let { id ->
                                    shoes.firstOrNull { it.id == id }?.let { ShoeRef(it.id, it.name, it.retiredOn) }
                                }
                                uiState = uiState.copy(
                                    shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(ref)),
                                    shoeSaveError = null,
                                )
                                onDone()
                            }
                        },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("activity_detail_shoe_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("shoe_picker_item_$shoeId1")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("shoe_picker_save_error").assertIsDisplayed()

        // Recreate while error is visible -> retry button survives and retries the same shoe
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shoe_picker_save_error").assertIsDisplayed()
        failBind = false
        composeRule.onNodeWithText("重试").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_shoe_picker_sheet").assertDoesNotExist()
        composeRule.onNodeWithText("飞马 41", useUnmergedTree = true).assertExists()
    }

    // --- Stable ModalBottomSheet SheetState test (P2-3) ---

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun bottomSheetStatesDoNotResetWhenUnsavedChangesOrSavingToggles() {
        var isSaving by mutableStateOf(false)
        var hasUnsaved by mutableStateOf(false)
        var dismissRequests = 0
        val observedEditStates = mutableListOf<SheetState>()
        val observedShoeStates = mutableListOf<SheetState>()

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                val editSheetState = rememberStableEditSheetState(
                    isSaving = isSaving,
                    hasUnsavedChanges = hasUnsaved,
                    onRequestDismiss = { dismissRequests++ },
                )
                val shoeSheetState = rememberStableShoePickerSheetState(
                    isSaving = isSaving,
                )
                observedEditStates += editSheetState
                observedShoeStates += shoeSheetState
            }
        }
        composeRule.waitForIdle()
        val initialEditState = observedEditStates.last()
        val initialShoeState = observedShoeStates.last()

        // First keystroke flips hasUnsaved: SheetState instance MUST remain identical
        hasUnsaved = true
        composeRule.waitForIdle()
        assertSame(initialEditState, observedEditStates.last())
        assertSame(initialShoeState, observedShoeStates.last())

        // Entering saving state: SheetState instance MUST remain identical
        isSaving = true
        composeRule.waitForIdle()
        assertSame(initialEditState, observedEditStates.last())
        assertSame(initialShoeState, observedShoeStates.last())

        // Leaving saving state: still same instance
        isSaving = false
        composeRule.waitForIdle()
        assertSame(initialEditState, observedEditStates.last())
        assertSame(initialShoeState, observedShoeStates.last())
    }

    // --- Unsaved-leave tests for system Back, CompanionShell top back, and Expanded side panel (P3-2 & P3-3) ---

    @Test
    fun systemBackOnCompactEditSheetPromptsUnsavedDiscard() {
        val uiState = ActivityDetailUiState(
            activityId = actId1,
            activity = Loadable.Content(sampleActivity(hasRoute = false)),
            route = RouteLoadState.NoRoute,
            shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("系统返回草稿")
        composeRule.waitForIdle()

        val dispatchTopBack: () -> Unit = {
            composeRule.runOnUiThread {
                val activeDialog = org.robolectric.shadows.ShadowDialog.getShownDialogs()
                    .lastOrNull { it.isShowing }
                val dispatcher = (activeDialog as? androidx.activity.ComponentDialog)?.onBackPressedDispatcher
                    ?: composeRule.activity.onBackPressedDispatcher
                dispatcher.onBackPressed()
            }
            composeRule.waitForIdle()
        }

        // System Back delivered to the focused ModalBottomSheet dialog triggers "放弃修改？"
        dispatchTopBack()
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("放弃修改？").assertIsDisplayed()

        // Continue editing keeps sheet visible and preserves draft
        composeRule.onNodeWithTag("activity_edit_discard_cancel")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_edit_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_edit_title_input").assertTextContains("系统返回草稿")

        // System Back again -> Discard closes edit sheet cleanly
        dispatchTopBack()
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_edit_discard_confirm")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_sheet").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w840dp-h900dp-mdpi")
    fun expandedSidePanelPromptsUnsavedDiscardOnShellTopBackAndSystemBackAndIgnoresDuplicateOpenEdit() {
        val repo = MutableFakeRepository(
            mutableListOf(sampleActivity(id = actId1, title = "河畔晨跑", hasRoute = false)),
        )
        val fixedClock = Clock.fixed(Instant.parse("2026-12-07T08:00:00Z"), ZoneId.of("Asia/Shanghai"))

        composeRule.setContent {
            CompositionLocalProvider(
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
                LocalRunNoteWindowWidthClass provides RunNoteWindowWidthClass.Expanded,
            ) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = repo,
                        onRefreshSession = {},
                        onLogout = {},
                        dashboardClock = fixedClock,
                    )
                }
            }
        }

        // Open Records -> Detail -> Expanded Edit side panel
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("activity_row_$actId1").performClick()
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
        composeRule.onNodeWithTag("activity_edit_panel").assertIsDisplayed()

        // Edit title in side panel
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("宽屏草稿")

        // P3-3: Selecting More -> 编辑 while draft is open must NOT overwrite draft
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
        composeRule.onNodeWithText("宽屏草稿").assertExists()

        // Shell TopAppBar back prompts "放弃修改？" without popping detail
        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_edit_discard_cancel").performClick()
        composeRule.onNodeWithTag("activity_edit_panel").assertIsDisplayed()
        composeRule.onNodeWithText("宽屏草稿").assertExists()

        // System Back in Expanded side panel also prompts "放弃修改？"
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_edit_discard_confirm").performClick()
        composeRule.onNodeWithTag("activity_edit_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()

        // Next TopAppBar back pops cleanly to Records
        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
    }

    // --- Round 2 P2-1: Delete dialog buttons must never collapse at 320x640dp / landscape 200% ---
    // The font scale must come from @Config: a Dialog window reads density from its own resources,
    // so a LocalDensity override around the dialog never reaches its content.

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-mdpi", fontScale = 2.0f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun deleteDialogKeepsButtonsClickableAt320dp200PercentWith120CharTitle() {
        assertDeleteDialogButtonsUsable(errorMessage = null)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h640dp-mdpi", fontScale = 2.0f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun deleteDialogKeepsButtonsClickableAt320dp200PercentWith120CharTitleAndError() {
        assertDeleteDialogButtonsUsable(errorMessage = "删除失败：网络连接超时，请检查网络后重试")
    }

    @Test
    @Config(sdk = [35], qualifiers = "w844dp-h390dp-land-mdpi", fontScale = 2.0f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun deleteDialogKeepsButtonsClickableInLandscape200PercentWithLongTitleAndError() {
        assertDeleteDialogButtonsUsable(errorMessage = "删除失败：网络连接超时，请检查网络后重试")
    }

    private fun assertDeleteDialogButtonsUsable(errorMessage: String?) {
        val longTitle120 = "滨江清晨长距离有氧耐力训练测试".repeat(8)
        assertEquals(120, ActivityEditSupport.codePointLength(longTitle120))
        assertEquals(2.0f, composeRule.activity.resources.configuration.fontScale, 0f)
        var cancelClicks = 0
        var confirmClicks = 0

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ActivityDeleteConfirmDialog(
                    activityTitle = longTitle120,
                    isDeleting = false,
                    errorMessage = errorMessage,
                    onConfirmDelete = { confirmClicks++ },
                    onDismiss = { cancelClicks++ },
                )
            }
        }

        listOf("activity_delete_cancel", "activity_delete_confirm").forEach { tag ->
            val button = composeRule.onNodeWithTag(tag)
            button.assertIsDisplayed()
            val height = button.getUnclippedBoundsInRoot().height
            assertTrue("$tag must stay >=48dp tall, got $height", height >= 48.dp)
            button.performClick()
        }
        composeRule.waitForIdle()
        assertEquals(1, cancelClicks)
        assertEquals(1, confirmClicks)
    }

    // --- Round 2 P3-1, P3-2, P3-3: Recreation during in-flight delete/edit & restored draft on Error ---

    @Test
    fun rotationDuringInFlightDeletePopsDetailAndLeavesRecords() {
        val deleteGate = CompletableDeferred<Unit>()
        val repo = MutableFakeRepository(
            mutableListOf(
                sampleActivity(id = actId1, title = "待删晨跑", hasRoute = false),
                sampleActivity(id = actId2, title = "保留夜跑", hasRoute = false),
            ),
            deleteGate = deleteGate,
        )
        val fixedClock = Clock.fixed(Instant.parse("2026-12-07T08:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val retainedStore = ViewModelStore()
        val retainedOwner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = retainedStore
        }
        val restorationTester = StateRestorationTester(composeRule)

        try {
            restorationTester.setContent {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides retainedOwner,
                    LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
                ) {
                    RunNoteTheme(darkTheme = false) {
                        CompanionShell(
                            authState = AuthUiState.Authenticated(session = sampleSession()),
                            repository = repo,
                            onRefreshSession = {},
                            onLogout = {},
                            sessionViewModelStoreOwner = retainedOwner,
                            dashboardClock = fixedClock,
                        )
                    }
                }
            }

            composeRule.onNodeWithTag("nav_tab_activities").performClick()
            composeRule.onNodeWithTag("activity_row_$actId1").performClick()
            composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()

            // Start in-flight delete
            composeRule.onNodeWithTag("activity_detail_more_button").performClick()
            composeRule.onNodeWithTag("activity_detail_action_delete").performClick()
            composeRule.onNodeWithTag("activity_delete_confirm")
                .performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()

            // Rotate / recreate composition while delete is still in flight (ViewModelStore survives)
            restorationTester.emulateSavedInstanceStateRestore()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()

            // Server delete finishes after rotation -> new NavController must pop detail back to Records
            deleteGate.complete(Unit)
            composeRule.waitForIdle()
            assertTrue(
                "Expected deleteActivity to have completed; deleteCalls=${repo.deleteCalls.get()}, remaining=${repo.activities.map { it.id }}",
                repo.activities.none { it.id == actId1 },
            )

            composeRule.onNodeWithTag("activity_detail_screen").assertDoesNotExist()
            composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("activity_row_$actId1").assertDoesNotExist()
            composeRule.onNodeWithTag("activity_row_$actId2").assertIsDisplayed()
        } finally {
            retainedStore.clear()
        }
    }

    @Test
    fun rotationDuringInFlightEditSaveClosesEditorInNewComposition() {
        val updateGate = CompletableDeferred<Unit>()
        val repo = MutableFakeRepository(
            mutableListOf(sampleActivity(id = actId1, title = "旋转前标题", hasRoute = false)),
            updateGate = updateGate,
        )
        val fixedClock = Clock.fixed(Instant.parse("2026-12-07T08:00:00Z"), ZoneId.of("Asia/Shanghai"))
        val retainedStore = ViewModelStore()
        val retainedOwner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = retainedStore
        }
        val restorationTester = StateRestorationTester(composeRule)

        try {
            restorationTester.setContent {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides retainedOwner,
                    LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
                ) {
                    RunNoteTheme(darkTheme = false) {
                        CompanionShell(
                            authState = AuthUiState.Authenticated(session = sampleSession()),
                            repository = repo,
                            onRefreshSession = {},
                            onLogout = {},
                            sessionViewModelStoreOwner = retainedOwner,
                            dashboardClock = fixedClock,
                        )
                    }
                }
            }

            composeRule.onNodeWithTag("nav_tab_activities").performClick()
            composeRule.onNodeWithTag("activity_row_$actId1").performClick()
            composeRule.onNodeWithTag("activity_detail_more_button").performClick()
            composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
            composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("旋转保存标题")
            composeRule.onNodeWithTag("activity_edit_save_button")
                .performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()

            // Rotate / recreate while edit save is in flight
            restorationTester.emulateSavedInstanceStateRestore()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("activity_edit_sheet").assertIsDisplayed()

            // Save completes after rotation -> editor closes cleanly in the new composition
            updateGate.complete(Unit)
            composeRule.waitForIdle()
            assertEquals("旋转保存标题", repo.activities.first().title)

            composeRule.onNodeWithTag("activity_edit_sheet").assertDoesNotExist()
            composeRule.onNodeWithTag("activity_detail_title").assertTextEquals("旋转保存标题")
        } finally {
            retainedStore.clear()
        }
    }

    @Test
    fun editSaveStillClosesEditorAfterProcessDeathFollowingAnEarlierSave() {
        val repo = MutableFakeRepository(
            mutableListOf(sampleActivity(id = actId1, title = "原始标题", hasRoute = false)),
        )
        val fixedClock = Clock.fixed(Instant.parse("2026-12-07T08:00:00Z"), ZoneId.of("Asia/Shanghai"))
        var store = ViewModelStore()
        var killProcess = false
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore get() = store
        }
        val restorationTester = StateRestorationTester(composeRule)

        try {
            restorationTester.setContent {
                // Disposal runs after instance state is saved and before it is restored, which is
                // where a dead process loses its ViewModels.
                DisposableEffect(Unit) {
                    onDispose {
                        if (killProcess) {
                            killProcess = false
                            store = ViewModelStore()
                        }
                    }
                }
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides owner,
                    LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
                ) {
                    RunNoteTheme(darkTheme = false) {
                        CompanionShell(
                            authState = AuthUiState.Authenticated(session = sampleSession()),
                            repository = repo,
                            onRefreshSession = {},
                            onLogout = {},
                            sessionViewModelStoreOwner = owner,
                            dashboardClock = fixedClock,
                        )
                    }
                }
            }
            fun editTitleAndSave(title: String) {
                composeRule.onNodeWithTag("activity_detail_more_button").performClick()
                composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
                composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement(title)
                composeRule.onNodeWithTag("activity_edit_save_button")
                    .performSemanticsAction(SemanticsActions.OnClick)
                composeRule.waitForIdle()
            }

            composeRule.onNodeWithTag("nav_tab_activities").performClick()
            composeRule.onNodeWithTag("activity_row_$actId1").performClick()
            editTitleAndSave("第一次保存")
            composeRule.onNodeWithTag("activity_edit_sheet").assertDoesNotExist()

            // Process death: saved instance state survives, every ViewModel is new.
            composeRule.onNodeWithTag("activity_detail_more_button").performClick()
            composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
            composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("未保存草稿")
            val deadStore = store
            killProcess = true
            restorationTester.emulateSavedInstanceStateRestore()
            composeRule.waitForIdle()
            assertTrue("ViewModels must be new after process death", store !== deadStore)

            composeRule.onNodeWithTag("activity_edit_title_input").assertTextContains("未保存草稿")
            composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("第二次保存")
            composeRule.onNodeWithTag("activity_edit_save_button")
                .performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
            assertEquals("第二次保存", repo.activities.first().title)
            composeRule.onNodeWithTag("activity_edit_sheet").assertDoesNotExist()
        } finally {
            store.clear()
        }
    }

    @Test
    fun restoredEditDraftWhileDetailIsErrorPromptsBeforeDiscarding() {
        val restorationTester = StateRestorationTester(composeRule)
        var uiState by mutableStateOf(
            ActivityDetailUiState(
                activityId = actId1,
                activity = Loadable.Content(sampleActivity(hasRoute = false)),
                route = RouteLoadState.NoRoute,
                shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
            ),
        )
        var backCalls = 0

        restorationTester.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = { backCalls++ },
                        onRetryDetail = {},
                        onRetryRoute = {},
                    )
                }
            }
        }

        // Open edit and enter draft
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("进程重建草稿")

        // Simulate process death where detail reload fails (Loadable.Error) while editForm is restored
        uiState = uiState.copy(activity = Loadable.Error("网络连接失败"))
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_detail_error").assertIsDisplayed()

        // Back must NOT silently discard the restored draft; it must prompt "放弃修改？"
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        assertEquals(0, backCalls)

        // Continuing keeps the restored draft so retrying detail brings the editor back with edits intact
        composeRule.onNodeWithTag("activity_edit_discard_cancel")
            .performSemanticsAction(SemanticsActions.OnClick)
        uiState = uiState.copy(activity = Loadable.Content(sampleActivity(hasRoute = false)))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_edit_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_edit_title_input").assertTextContains("进程重建草稿")

        // In Error state again, confirming discard clears the draft and allows subsequent Back to leave
        uiState = uiState.copy(activity = Loadable.Error("网络连接失败"))
        composeRule.waitForIdle()
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_edit_discard_confirm")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        assertEquals(1, backCalls)
    }

    // --- ViewModel mutation & duplicate-submit tests ---

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun detailViewModelBlocksDuplicateEditDeleteAndShoeSubmits() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val editGate = CompletableDeferred<ActivityItem>()
            val deleteGate = CompletableDeferred<Unit>()
            val shoeGate = CompletableDeferred<ShoeBindingData>()
            val editCalls = AtomicInteger(0)
            val deleteCalls = AtomicInteger(0)
            val shoeCalls = AtomicInteger(0)
            val baseActivity = sampleActivity(hasRoute = false)

            val repo = object : MutableFakeRepository(mutableListOf(baseActivity)) {
                override suspend fun updateActivity(activityId: String, payload: ActivityUpdatePayload): ActivityItem {
                    editCalls.incrementAndGet()
                    return editGate.await()
                }

                override suspend fun deleteActivity(activityId: String) {
                    deleteCalls.incrementAndGet()
                    deleteGate.await()
                }

                override suspend fun bindActivityShoe(activityId: String, shoeId: String?): ShoeBindingData {
                    shoeCalls.incrementAndGet()
                    return shoeGate.await()
                }
            }

            val vm = ActivityDetailViewModel(actId1, repo)
            advanceUntilIdle()

            // Duplicate edit submit blocked while in flight
            vm.saveEdit(ActivityUpdatePayload(title = "更新"))
            vm.saveEdit(ActivityUpdatePayload(title = "重复提交"))
            runCurrent()
            assertEquals(1, editCalls.get())
            assertTrue(vm.uiState.value.isSavingEdit)
            editGate.complete(baseActivity.copy(title = "更新"))
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isSavingEdit)
            assertEquals("更新", (vm.uiState.value.activity as Loadable.Content).data.title)

            // Duplicate shoe bind blocked while in flight
            vm.bindShoe(shoeId1)
            vm.bindShoe(shoeId2)
            runCurrent()
            assertEquals(1, shoeCalls.get())
            assertTrue(vm.uiState.value.isSavingShoe)
            shoeGate.complete(ShoeBindingData(ShoeRef(shoeId1, "飞马 41")))
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isSavingShoe)
            assertEquals("飞马 41", (vm.uiState.value.shoeBinding as ShoeBindingLoadState.Content).binding.shoe?.name)

            // Duplicate delete blocked while in flight
            var deletedCallback = 0
            vm.deleteActivity { deletedCallback++ }
            vm.deleteActivity { deletedCallback++ }
            runCurrent()
            assertEquals(1, deleteCalls.get())
            assertTrue(vm.uiState.value.isDeleting)
            deleteGate.complete(Unit)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isDeleting)
            assertEquals(1, deletedCallback)
        } finally {
            Dispatchers.resetMain()
        }
    }

    // --- UI tests: Edit sheet, unsaved leave confirm, failure keeping form, success ---

    @Test
    fun editSheetShowsUnsavedConfirmOnDiscardAndKeepsFormOnSaveFailure() {
        var uiState by mutableStateOf(
            ActivityDetailUiState(
                activityId = actId1,
                activity = Loadable.Content(sampleActivity(hasRoute = false)),
                route = RouteLoadState.NoRoute,
                shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
                categorySuggestions = listOf("有氧", "节奏"),
            ),
        )
        var failNextSave = true
        var lastSubmittedPatch: ActivityUpdatePayload? = null

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                        onSaveEdit = { patch, onDone ->
                            lastSubmittedPatch = patch
                            if (failNextSave) {
                                uiState = uiState.copy(editError = "网络保存失败，请重试")
                            } else {
                                val current = (uiState.activity as Loadable.Content).data
                                uiState = uiState.copy(
                                    activity = Loadable.Content(
                                        current.copy(
                                            title = patch.title ?: current.title,
                                            category = patch.category ?: current.category,
                                            notes = patch.notes ?: current.notes,
                                            visibility = patch.visibility ?: current.visibility,
                                        ),
                                    ),
                                    editError = null,
                                )
                                onDone()
                            }
                        },
                        onClearEditError = { uiState = uiState.copy(editError = null) },
                    )
                }
            }
        }

        // Open More -> 编辑
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
        composeRule.onNodeWithTag("activity_edit_title_input").assertIsDisplayed()

        // Modify title & category chip
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("滨江节奏跑")
        composeRule.onNodeWithTag("activity_edit_category_chip_节奏")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)

        // Attempt to leave with unsaved changes -> "放弃修改？" confirmation appears
        composeRule.onNodeWithTag("activity_edit_cancel_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("放弃修改？").assertIsDisplayed()

        // "继续编辑" preserves form values
        composeRule.onNodeWithTag("activity_edit_discard_cancel")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_discard_dialog").assertDoesNotExist()
        composeRule.onNodeWithText("滨江节奏跑").assertExists()

        // Save fails -> keeps form open + displays inline error
        composeRule.onNodeWithTag("activity_edit_save_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_error").assertIsDisplayed()
        composeRule.onNodeWithText("网络保存失败，请重试").assertIsDisplayed()
        composeRule.onNodeWithText("滨江节奏跑").assertExists()

        // Retry save succeeds -> closes sheet and updates detail screen
        failNextSave = false
        composeRule.onNodeWithTag("activity_edit_save_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_edit_sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_detail_title").assertIsDisplayed().assertTextEquals("滨江节奏跑")
        composeRule.onNodeWithTag("activity_detail_top_bar_title").assertTextEquals("滨江节奏跑")
        assertEquals("滨江节奏跑", lastSubmittedPatch?.title)
        assertEquals("节奏", lastSubmittedPatch?.category)
    }

    @Test
    fun editSheetRejectsBlankTitleAndBlocksButtonsWhileSaving() {
        var uiState by mutableStateOf(
            ActivityDetailUiState(
                activityId = actId1,
                activity = Loadable.Content(sampleActivity(hasRoute = false)),
                route = RouteLoadState.NoRoute,
                shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
            ),
        )
        var saveCalled = false

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                        onSaveEdit = { _, _ ->
                            saveCalled = true
                            uiState = uiState.copy(isSavingEdit = true)
                        },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()

        // Blank title shows validation error without calling onSaveEdit
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("   ")
        composeRule.onNodeWithTag("activity_edit_save_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("请输入活动标题").assertExists()
        assertFalse(saveCalled)

        // Valid edit enters saving state and disables submit button
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("有效标题")
        composeRule.onNodeWithTag("activity_edit_save_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(saveCalled)
        composeRule.onNodeWithTag("activity_edit_save_button").assertIsNotEnabled()
    }

    // --- UI tests: Delete confirm, cancel, error, and end-to-end Shell refresh ---

    @Test
    fun deleteDialogShowsTitleAndIrreversibleWarningAndHandlesCancelAndFailure() {
        var uiState by mutableStateOf(
            ActivityDetailUiState(
                activityId = actId1,
                activity = Loadable.Content(sampleActivity(hasRoute = false)),
                route = RouteLoadState.NoRoute,
                shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
            ),
        )
        var deleteAttempts = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                        onConfirmDelete = {
                            deleteAttempts++
                            uiState = uiState.copy(deleteError = "删除失败，服务器繁忙")
                        },
                        onClearDeleteError = { uiState = uiState.copy(deleteError = null) },
                    )
                }
            }
        }

        // Open More -> 删除
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_delete").performClick()
        composeRule.onNodeWithTag("activity_delete_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("确定要删除「河畔晨跑」吗？此操作无法撤销。").assertIsDisplayed()

        // Cancel dismisses dialog and stays on detail page
        composeRule.onNodeWithTag("activity_delete_cancel").performClick()
        composeRule.onNodeWithTag("activity_delete_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_detail_content").assertIsDisplayed()

        // Confirm failure keeps page and displays inline error
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_delete").performClick()
        composeRule.onNodeWithTag("activity_delete_confirm").performClick()
        assertEquals(1, deleteAttempts)
        composeRule.onNodeWithTag("activity_delete_error").assertIsDisplayed()
        composeRule.onNodeWithText("删除失败，服务器繁忙").assertIsDisplayed()
    }

    // --- UI tests: Shoe binding, unbinding, error retry, and no dead Shoes link ---

    @Test
    fun shoePickerBindsUnbindsHandlesErrorAndOmitsDeadManageLink() {
        val shoes = sampleShoes()
        var uiState by mutableStateOf(
            ActivityDetailUiState(
                activityId = actId1,
                activity = Loadable.Content(sampleActivity(hasRoute = false)),
                route = RouteLoadState.NoRoute,
                shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(null)),
                activeShoes = ActiveShoesLoadState.Content(shoes),
            ),
        )
        var failBind = true

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    ActivityDetailScreen(
                        state = uiState,
                        onBack = {},
                        onRetryDetail = {},
                        onRetryRoute = {},
                        onOpenShoePicker = {},
                        onBindShoe = { shoeId, onDone ->
                            if (failBind) {
                                uiState = uiState.copy(shoeSaveError = "跑鞋绑定失败，请重试")
                            } else {
                                val bound = shoeId?.let { id ->
                                    shoes.firstOrNull { it.id == id }?.let { ShoeRef(it.id, it.name, it.retiredOn) }
                                }
                                uiState = uiState.copy(
                                    shoeBinding = ShoeBindingLoadState.Content(ShoeBindingData(bound)),
                                    shoeSaveError = null,
                                )
                                onDone()
                            }
                        },
                        onClearShoeSaveError = { uiState = uiState.copy(shoeSaveError = null) },
                    )
                }
            }
        }

        // Unbound displays "绑定跑鞋" and NEVER shows dead "管理跑鞋" link
        composeRule.onNodeWithTag("activity_detail_shoe_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("绑定跑鞋", useUnmergedTree = true).assertExists()
        assertEquals(0, composeRule.onAllNodesWithText("管理跑鞋", substring = true).fetchSemanticsNodes().size)

        // Open picker -> attempt bind -> failure shows retryable inline error
        composeRule.onNodeWithTag("activity_detail_shoe_row").performClick()
        composeRule.onNodeWithTag("activity_shoe_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("shoe_picker_item_$shoeId1")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("shoe_picker_save_error").assertIsDisplayed()
        composeRule.onNodeWithText("跑鞋绑定失败，请重试").assertIsDisplayed()

        // Retry succeeds -> updates shoe row to "飞马 41"
        failBind = false
        composeRule.onNodeWithText("重试")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_shoe_picker_sheet").assertDoesNotExist()
        composeRule.onNodeWithText("飞马 41", useUnmergedTree = true).assertExists()

        // Reopen picker -> unbind -> restores "绑定跑鞋"
        composeRule.onNodeWithTag("activity_detail_shoe_row").performClick()
        composeRule.onNodeWithTag("shoe_picker_unbind_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("activity_shoe_picker_sheet").assertDoesNotExist()
        composeRule.onNodeWithText("绑定跑鞋", useUnmergedTree = true).assertExists()
    }

    // --- End-to-end Shell tests: Edit & Delete refresh Today, Records, and Footprints ---

    @Test
    fun shellEditAndDeleteRefreshTodayRecordsAndFootprintsWithoutStaleState() {
        val repo = MutableFakeRepository(
            mutableListOf(
                sampleActivity(id = actId1, title = "河畔晨跑", category = "节奏", hasRoute = false),
                sampleActivity(id = actId2, title = "公园夜跑", category = "有氧", hasRoute = false),
            ),
        )
        val fixedClock = Clock.fixed(Instant.parse("2026-12-07T08:00:00Z"), ZoneId.of("Asia/Shanghai"))

        composeRule.setContent {
            CompositionLocalProvider(LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback) {
                RunNoteTheme(darkTheme = false) {
                    CompanionShell(
                        authState = AuthUiState.Authenticated(session = sampleSession()),
                        repository = repo,
                        onRefreshSession = {},
                        onLogout = {},
                        dashboardClock = fixedClock,
                    )
                }
            }
        }

        // Navigate to Records -> open actId1 detail
        composeRule.onNodeWithTag("nav_tab_activities").performClick()
        composeRule.onNodeWithTag("activity_row_$actId1").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("shell_top_bar_title").assertIsDisplayed()

        val summaryBeforeEdit = repo.summaryCalls.get()
        val footprintsBeforeEdit = repo.footprintProvincesCalls.get()

        // Edit title via shell More menu -> save -> TopAppBar updates, Records/Today/Footprints refresh
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_edit").performClick()
        composeRule.onNodeWithTag("activity_edit_title_input").performTextReplacement("更新后晨跑")
        composeRule.onNodeWithTag("activity_edit_save_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("activity_detail_title").assertTextEquals("更新后晨跑")
        composeRule.onNodeWithTag("shell_top_bar_title").assertTextEquals("更新后晨跑")
        assertTrue("Today summary should refresh after edit", repo.summaryCalls.get() > summaryBeforeEdit)
        assertTrue("Footprints should refresh after edit", repo.footprintProvincesCalls.get() > footprintsBeforeEdit)

        // Back to Records -> updated title is shown
        composeRule.onNodeWithTag("activity_detail_back_button").performClick()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithText("更新后晨跑", useUnmergedTree = true).assertExists()

        // Re-open detail -> Delete -> returns to Records, row removed, no residual detail
        composeRule.onNodeWithTag("activity_row_$actId1").performClick()
        composeRule.onNodeWithTag("activity_detail_screen").assertIsDisplayed()
        val summaryBeforeDelete = repo.summaryCalls.get()
        composeRule.onNodeWithTag("activity_detail_more_button").performClick()
        composeRule.onNodeWithTag("activity_detail_action_delete").performClick()
        composeRule.onNodeWithTag("activity_delete_confirm").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("activity_detail_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("activities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_row_$actId1").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_row_$actId2").assertIsDisplayed()
        // P3-5: deleting the last activity in category "节奏" removes its stale filter choice
        composeRule.onNodeWithTag("records_filter_action").performClick()
        composeRule.onNodeWithTag("filter_sheet_category_节奏").assertDoesNotExist()
        composeRule.onNodeWithTag("filter_sheet_category_有氧").assertExists()
        composeRule.onNodeWithTag("filter_sheet_done").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue("Today summary should refresh after delete", repo.summaryCalls.get() > summaryBeforeDelete)
    }

    private open class MutableFakeRepository(
        val activities: MutableList<ActivityItem>,
        private val updateGate: CompletableDeferred<Unit>? = null,
        private val deleteGate: CompletableDeferred<Unit>? = null,
    ) : CompanionRepository {
        val summaryCalls = AtomicInteger(0)
        val footprintProvincesCalls = AtomicInteger(0)
        val deleteCalls = AtomicInteger(0)
        var currentShoe: ShoeRef? = null

        override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
            summaryCalls.incrementAndGet()
            return SummaryData(
                activityCount = activities.size,
                distanceM = activities.sumOf { it.distanceM },
                activityDays = activities.size,
                durationSumSeconds = activities.sumOf { it.elapsedSeconds ?: 0.0 },
                knownDurationCount = activities.size,
                missingDurationCount = 0,
                paceEligibleCount = activities.size,
                paceEligibleDistanceM = activities.sumOf { it.distanceM },
                avgPaceSecondsPerKm = 340.0,
                qualityWarningCount = 0,
            )
        }

        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData =
            TrendsData(period, dateFrom, dateTo, emptyList())

        override suspend fun getCalendar(year: Int): CalendarData = CalendarData(
            year = year,
            metric = "distance",
            days = activities.map {
                CalendarDayData(it.activityDate, 1, it.distanceM, it.elapsedSeconds, 1, 0)
            },
            activityCount = activities.size,
            distanceM = activities.sumOf { it.distanceM },
        )

        override suspend fun getStreaks(): StreaksData =
            StreaksData("2026-12-07", 1, 3, 2, 4, emptyList())

        override suspend fun getGoals(): RunningGoalsData = RunningGoalsData(week = 30.0)

        override suspend fun getActivities(
            limit: Int,
            offset: Int,
            category: String?,
            activityMonth: String?,
        ): ActivityListData {
            val filtered = activities.filter { category == null || it.category == category }
            return ActivityListData(filtered.drop(offset).take(limit), filtered.size, limit, offset)
        }

        override suspend fun getActivityCategories(): List<String> =
            activities.map { it.category }.filter { it.isNotBlank() }.distinct()

        override suspend fun getActivityDetail(activityId: String): ActivityItem =
            activities.firstOrNull { it.id == activityId } ?: throw CompanionApiException.NotFound()

        override suspend fun getActivityRoute(activityId: String): ActivityRouteData = ActivityRouteData(
            segments = listOf(RouteSegmentData(0, 2, listOf(RoutePoint(121.47, 31.23), RoutePoint(121.48, 31.24)))),
            start = RoutePoint(121.47, 31.23),
            end = RoutePoint(121.48, 31.24),
        )

        override suspend fun updateActivity(activityId: String, payload: ActivityUpdatePayload): ActivityItem {
            updateGate?.await()
            val idx = activities.indexOfFirst { it.id == activityId }
            if (idx < 0) throw CompanionApiException.NotFound()
            val cur = activities[idx]
            val updated = cur.copy(
                title = payload.title ?: cur.title,
                notes = payload.notes ?: cur.notes,
                category = payload.category ?: cur.category,
                tags = payload.tags ?: cur.tags,
                visibility = payload.visibility ?: cur.visibility,
            )
            activities[idx] = updated
            return updated
        }

        override suspend fun deleteActivity(activityId: String) {
            deleteCalls.incrementAndGet()
            deleteGate?.await()
            activities.removeAll { it.id == activityId }
        }

        override suspend fun getActivityShoe(activityId: String): ShoeBindingData = ShoeBindingData(currentShoe)

        override suspend fun bindActivityShoe(activityId: String, shoeId: String?): ShoeBindingData {
            currentShoe = shoeId?.let { ShoeRef(it, "飞马 41", null) }
            return ShoeBindingData(currentShoe)
        }

        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
        override suspend fun getActiveShoes(limit: Int, offset: Int): ShoeListData =
            ShoeListData(emptyList(), 0, limit, offset)

        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
            FootprintCollectionData(mode, "2026", dateFrom, dateTo, activities.size, activities.size, 0, 100, "EPSG:3857", "x", 1, emptyList(), emptyList())

        override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData =
            AllFootprintsData(AllFootprintStatus.READY, "2026-12-07T00:00:00Z", false, false, getFootprints("2026-01-01", "2027-01-01", mode))

        override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData {
            footprintProvincesCalls.incrementAndGet()
            return ProvinceSummaryData(year, 34, activities.size, activities.size, listOf(ProvinceCountData(310000, "上海市", activities.size)))
        }

        override suspend fun getProfile(): UserProfile = error("unused")
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?): UserProfile = error("unused")
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar = error("unused")
        override suspend fun deleteAvatar(): Avatar = error("unused")
        override suspend fun changeUsername(username: String): UserProfile = error("unused")
        override suspend fun changePassword(current: String, new: String) = error("unused")
    }
}
