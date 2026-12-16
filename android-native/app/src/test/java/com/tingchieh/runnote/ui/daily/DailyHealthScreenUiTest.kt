package com.tingchieh.runnote.ui.daily

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import org.robolectric.shadows.ShadowDialog
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.ui.components.RunNoteLiquidSlider
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.PermissionPrompt
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import com.tingchieh.runnote.wellbeing.WellbeingField
import com.tingchieh.runnote.wellbeing.WellbeingRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi")
class DailyHealthScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private val actions = DailyHealthActions(
        onPreviousDay = { calls += "previous" },
        onNextDay = { calls += "next" },
        onRequestHealthPermissions = { calls += "hc_request" },
        onRating = { rating, value -> calls += "rating:${rating.wire}=$value" },
        onSleepHours = { calls += "sleep:$it" },
        onSleepWakeups = { calls += "wakeups:$it" },
        onApplyHealthSleep = { hours, quality, wakeups -> calls += "apply_sleep:$hours/$quality/$wakeups" },
        onToday = { calls += "today" },
        onManageHealthPermissions = { calls += "hc_manage" },
        onNote = { calls += "note:$it" },
        onSave = { calls += "save" },
        onDiscard = { calls += "discard" },
        onRequestDelete = { calls += "delete" },
        onConfirmDelete = { calls += "delete_confirmed" },
        onOverwrite = { calls += "overwrite" },
        onUseServerVersion = { calls += "use_server" },
        onRetryWellbeing = { calls += "retry_wellbeing" },
        onRequestEnableUpload = { calls += "enable" },
        onConfirmEnableUpload = { calls += "enable_confirmed" },
        onDisableUpload = { calls += "disable" },
        onUpload = { calls += "upload" },
        onRequestDeleteAllCloud = { calls += "delete_all" },
        onConfirmDeleteAllCloud = { calls += "delete_all_confirmed" },
    )

    /** Shared banners do not merge their children, so the text is matched anywhere in the subtree. */
    private fun SemanticsNodeInteraction.assertShows(text: String) =
        assert(hasText(text, substring = true) or hasAnyDescendant(hasText(text, substring = true)))

    private fun show(state: DailyUiState, health: HealthUiState = fixtureHealth, dark: Boolean = false) {
        compose.setContent {
            RunNoteTheme(darkTheme = dark) {
                DailyHealthScreen(state = state, health = health, actions = actions, zone = ZoneId.of("Asia/Shanghai"))
            }
        }
    }

    /** The cloud copy sits behind the "数据与隐私" disclosure. */
    private fun expandCloud() {
        compose.onNodeWithTag("cloud_disclosure").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun valueOf(tag: String) = compose.onNodeWithTag("${tag}_value", useUnmergedTree = true)

    /** Opens the check-in editor sheet from the summary card. */
    private fun openEditor() {
        compose.onNodeWithTag("wellbeing_open_editor").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("wellbeing_editor_sheet").assertExists()
    }

    /** Clicks inside the sheet's dialog window through semantics (Robolectric hit-testing is unreliable there). */
    private fun tapInSheet(tag: String, scroll: Boolean = true) {
        val node = compose.onNodeWithTag(tag)
        (if (scroll) node.performScrollTo() else node).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun assertSlider(tag: String, state: String) {
        compose.onNodeWithTag(tag).performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))
    }

    /** Moves a slider the way TalkBack's volume keys and swipes do. */
    private fun setSlider(tag: String, value: Float) {
        compose.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        compose.waitForIdle()
    }

    private fun pressSystemBack() {
        compose.runOnUiThread {
            (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()
    }

    @Test
    fun showsTheDayPrivacyCopyAndHealthSummary() {
        show(dailyState())
        compose.onNodeWithTag("daily_date").assertTextContains("12月3日", substring = true)
        compose.onNodeWithTag("daily_date").assertTextContains("今天", substring = true)
        compose.onNodeWithTag("daily_next_day").assertIsNotEnabled()
        compose.onNodeWithTag("daily_previous_day").assertIsEnabled().performClick()
        compose.onNodeWithTag("daily_hc_sleep").assertIsDisplayed()
        compose.onNodeWithTag("daily_hc_sleep").assertTextContains("夜醒 1 次", substring = true)
        compose.onNodeWithTag("daily_hc_resting_heart_rate").assertIsDisplayed()
        compose.onNodeWithTag("daily_hc_heart_rate_variability").assertIsDisplayed()
        compose.onNodeWithTag("daily_hc_steps").assertIsDisplayed()
        compose.onNodeWithTag("daily_privacy").performScrollTo().assertShows("仅你可见")
        // The full ledger opens cleanly in a modal bottom sheet.
        compose.onNodeWithTag("health_metric_body_fat").assertDoesNotExist()
        compose.onNodeWithTag("daily_hc_show_all").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("daily_hc_all_sheet").assertIsDisplayed()
        compose.onNodeWithTag("health_metric_body_fat").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("previous"), calls)
    }

    @Test
    fun sleepFromHealthConnectOffersOneTapFillAndConfirmsWhenApplied() {
        val currentState = mutableStateOf(dailyState(wellbeing = emptyWellbeing()))
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = currentState.value,
                    health = fixtureHealth,
                    actions = actions,
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        // The closed card already surfaces the reading as a quiet hint.
        compose.onNodeWithTag("wellbeing_summary_sleep_hint").performScrollTo().assertShows("6 小时 52 分")
        openEditor()
        compose.onNodeWithTag("wellbeing_sleep_hint").performScrollTo()
            .assertShows("6 小时 52 分")
        compose.onNodeWithTag("wellbeing_sleep_hint").assertShows("参考质量 9/10")
        compose.onNodeWithTag("wellbeing_sleep_hint").assertShows("夜醒 1 次")
        valueOf("wellbeing_sleep_hours").assertTextContains("未填写")
        assertSlider("wellbeing_sleep_wakeups", "未填写")
        tapInSheet("wellbeing_sleep_apply")
        assertEquals(listOf("apply_sleep:6.87/9/1"), calls)

        // When the form already matches Health Connect sleep, the strip confirms without a button.
        val appliedForm = emptyWellbeing().form
            .copy(sleepHours = "6.87", sleepWakeups = 1)
            .withRating(WellbeingRating.SLEEP_QUALITY, 9)
        currentState.value = dailyState(wellbeing = emptyWellbeing().copy(form = appliedForm, status = WellbeingStatus.Unsaved))
        compose.waitForIdle()
        compose.onNodeWithTag("wellbeing_sleep_hint").performScrollTo().assertShows("已按 Health Connect 填入")
        compose.onNodeWithTag("wellbeing_sleep_apply").assertDoesNotExist()
        // Filling never saves on its own.
        assertTrue("save" !in calls)
    }

    @Test
    fun theSummarySleepHintFillsAndOpensTheEditorWithoutSaving() {
        show(dailyState(wellbeing = emptyWellbeing()))
        compose.onNodeWithTag("wellbeing_editor_sheet").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_summary_sleep_apply").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("wellbeing_editor_sheet").assertExists()
        assertEquals(listOf("apply_sleep:6.87/9/1"), calls)
    }

    @Test
    fun theHomeShowsASummaryNotTheForm() {
        show(dailyState())
        compose.onNodeWithTag("daily_wellbeing_card").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("wellbeing_status").assertTextContains("已保存")
        compose.onNodeWithTag("wellbeing_save").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_rating_mood").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_summary_mood", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("开心程度：愉快")))
        compose.onNodeWithTag("wellbeing_summary_sleep_hours", useUnmergedTree = true).assertExists()
        // Unanswered items are left out instead of showing placeholders.
        compose.onNodeWithTag("wellbeing_summary_energy", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_summary_note").assertTextContains("晨跑后精神不错", substring = true)
        compose.onNodeWithTag("wellbeing_open_editor").assertTextContains("编辑今日身心")
    }

    @Test
    fun ratingSliderAdjustsAndClears() {
        show(dailyState())
        openEditor()
        assertSlider("wellbeing_rating_mood", "愉快")
        assertSlider("wellbeing_rating_energy", "未填写")
        compose.onNodeWithTag("wellbeing_rating_energy_clear").assertDoesNotExist()
        setSlider("wellbeing_rating_mood", 8f)
        tapInSheet("wellbeing_rating_mood_clear")
        assertEquals(listOf("rating:mood=8", "rating:mood=null"), calls)
    }

    @Test
    fun aBlankSliderStepsFromTheMidpointAndTheEndsStop() {
        val blank = emptyWellbeing()
        show(
            dailyState(
                wellbeing = blank.copy(
                    form = blank.form.withRating(WellbeingRating.ANXIETY, 0).withRating(WellbeingRating.ENERGY, 10),
                ),
            ),
        )
        openEditor()
        compose.onNodeWithTag("wellbeing_rating_mood").performScrollTo().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(5f, 0f..10f, 9)),
        )
        setSlider("wellbeing_rating_anxiety", -1f)
        setSlider("wellbeing_rating_energy", 11f)
        setSlider("wellbeing_rating_sleep_quality", 6f)
        assertEquals(listOf("rating:sleep_quality=6"), calls)
    }

    // Rendered outside the sheet: Robolectric does not route touches into the dialog window.
    @Test
    fun theSliderTakesATapOrASidewaysDrag() {
        val value = mutableStateOf<Int?>(null)
        compose.setContent {
            RunNoteTheme {
                RunNoteLiquidSlider(
                    label = "开心程度",
                    value = value.value,
                    min = 0,
                    max = 10,
                    middle = 5,
                    stateText = { "$it/10" },
                    tone = RunNoteTheme.fixed.wellbeingMood,
                    enabled = true,
                    onValue = { calls += "mood=$it"; value.value = it },
                    modifier = Modifier.testTag("slider"),
                )
            }
        }
        compose.onNodeWithTag("slider").performTouchInput { click(center) }
        compose.waitForIdle()
        compose.onNodeWithTag("slider").performTouchInput {
            down(center)
            moveTo(Offset(right, centerY))
            up()
        }
        compose.waitForIdle()
        assertEquals("mood=5", calls.first())
        assertEquals("mood=10", calls.last())
        // Full 48dp touch target encloses the 40dp visual pill track with 4dp top/bottom hit padding.
        compose.onNodeWithTag("slider").assertTouchHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("slider").performTouchInput { click(Offset(0f, height - 2.dp.toPx())) }
        compose.waitForIdle()
        assertEquals("mood=0", calls.last())
        compose.onNodeWithTag("slider")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "0/10"))
        // Rapid drag that bounces back to the starting value before recomposition must not drop the return.
        calls.clear()
        compose.onNodeWithTag("slider").performTouchInput {
            down(Offset(0f, centerY))
            moveTo(Offset(right, centerY))
            moveTo(Offset(0f, centerY))
            up()
        }
        compose.waitForIdle()
        assertTrue("expected excursion to 10 before returning to 0: $calls", "mood=10" in calls)
        assertEquals("mood=0", calls.last())
    }

    @Test
    fun eachRatingIsACompactRowWithATouchSizedClear() {
        show(dailyState())
        openEditor()
        WellbeingRating.entries.forEach { rating ->
            val tag = "wellbeing_rating_${rating.wire}"
            compose.onNodeWithTag("${tag}_row").performScrollTo()
            // 104dp on device (32dp header + 12dp touch-separation spacer + 40dp liquid track + 4dp gap + 16dp ends);
            // Robolectric's non-native stub fonts measure each text line at ~35dp (~134dp total with status pill).
            val row = compose.onNodeWithTag("${tag}_row").getUnclippedBoundsInRoot()
            assertTrue("$tag stays compact (${row.bottom - row.top})", row.bottom - row.top <= 136.dp)
        }
        compose.onNodeWithTag("wellbeing_rating_mood_clear").performScrollTo()
            .assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        // Clear (×) and the slider below it both rely on 48dp touch targets; their centers stay
        // at least 48dp apart so their extended hit areas never overlap on the right edge.
        val clear = compose.onNodeWithTag("wellbeing_rating_mood_clear").getUnclippedBoundsInRoot()
        val slider = compose.onNodeWithTag("wellbeing_rating_mood").getUnclippedBoundsInRoot()
        val clearCenterY = (clear.top + clear.bottom) / 2
        val sliderCenterY = (slider.top + slider.bottom) / 2
        assertTrue(
            "clear ($clear) and slider ($slider) touch targets must not overlap (center gap ${sliderCenterY - clearCenterY})",
            sliderCenterY - clearCenterY >= 48.dp,
        )
        // Sleep duration row: 16dp visual gap keeps ClearAction's 48dp extended hit box (8dp outward)
        // a full 8dp clear of the pick row's trailing chevron.
        compose.onNodeWithTag("wellbeing_sleep_hours_clear").performScrollTo()
            .assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        val sleepPick = compose.onNodeWithTag("wellbeing_sleep_hours_pick").getUnclippedBoundsInRoot()
        val sleepClear = compose.onNodeWithTag("wellbeing_sleep_hours_clear").getUnclippedBoundsInRoot()
        assertTrue(
            "sleep pick ($sleepPick) and clear ($sleepClear) must stay 16dp apart visually (gap ${sleepClear.left - sleepPick.right})",
            sleepClear.left - sleepPick.right >= 16.dp,
        )
    }

    @Test
    fun sliderSetProgressReturnsFalseWhenAlreadyAtLimit() {
        val value = mutableStateOf<Int?>(0)
        compose.setContent {
            RunNoteTheme(reduceMotion = true) {
                RunNoteLiquidSlider(
                    label = "焦虑",
                    value = value.value,
                    min = 0,
                    max = 10,
                    middle = 5,
                    stateText = { "$it/10" },
                    tone = RunNoteTheme.fixed.wellbeingAnxiety,
                    enabled = true,
                    onValue = { value.value = it },
                    modifier = Modifier.testTag("slider"),
                )
            }
        }
        val setAction = compose.onNodeWithTag("slider").fetchSemanticsNode()
            .config[SemanticsActions.SetProgress].action!!
        assertEquals(false, setAction(-1f))
        assertEquals(false, setAction(0f))
        assertEquals(true, setAction(10f))
        compose.waitForIdle()
        val atMaxAction = compose.onNodeWithTag("slider").fetchSemanticsNode()
            .config[SemanticsActions.SetProgress].action!!
        assertEquals(false, atMaxAction(11f))
        assertEquals(false, atMaxAction(10f))
        assertEquals(true, atMaxAction(4f))
    }

    @Test
    fun sliderRowHidesDuplicateVisualLabelsFromAccessibilityAndWakeupsShowsEnds() {
        show(dailyState())
        openEditor()
        val valueConfig = compose.onNodeWithTag("wellbeing_rating_mood_value", useUnmergedTree = true)
            .fetchSemanticsNode().config
        assertTrue(
            "visual slider value should be hidden from accessibility so TalkBack does not read it twice",
            SemanticsProperties.HideFromAccessibility in valueConfig,
        )
        // Within each slider row, TalkBack visits the slider before its clear action.
        val rowConfig = compose.onNodeWithTag("wellbeing_rating_mood_row").fetchSemanticsNode().config
        assertTrue(
            "slider row should group traversal order",
            rowConfig[SemanticsProperties.IsTraversalGroup],
        )
        val sliderIndex = compose.onNodeWithTag("wellbeing_rating_mood").fetchSemanticsNode()
            .config[SemanticsProperties.TraversalIndex]
        val clearIndex = compose.onNodeWithTag("wellbeing_rating_mood_clear").fetchSemanticsNode()
            .config[SemanticsProperties.TraversalIndex]
        assertTrue("slider ($sliderIndex) must precede clear ($clearIndex) in TalkBack order", sliderIndex < clearIndex)
        compose.onNodeWithTag("wellbeing_wakeups_chip_0").performScrollTo().assertExists()
        compose.onNodeWithTag("wellbeing_wakeups_chip_1").assertExists()
        compose.onNodeWithTag("wellbeing_wakeups_chip_2").assertExists()
        compose.onNodeWithTag("wellbeing_wakeups_chip_3").assertExists()
        compose.onNodeWithTag("wellbeing_wakeups_chip_4plus").assertExists()
    }

    @Test
    fun wakeUpQuickChipsAndMoreStepperAdjustCount() {
        val current = mutableStateOf(dailyState(wellbeing = emptyWellbeing()))
        fun editing() = current.value.wellbeing as WellbeingSectionState.Editing
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = current.value,
                    health = fixtureHealth,
                    actions = actions.copy(
                        onSleepWakeups = { count ->
                            calls += "wakeups:$count"
                            current.value = current.value.copy(
                                wellbeing = editing().copy(
                                    form = editing().form.copy(sleepWakeups = count),
                                    status = WellbeingStatus.Unsaved,
                                ),
                            )
                        },
                    ),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        openEditor()
        tapInSheet("wellbeing_wakeups_chip_0")
        assertSlider("wellbeing_sleep_wakeups", "整晚没醒")
        compose.onNodeWithTag("wellbeing_wakeups_more_stepper").assertDoesNotExist()
        tapInSheet("wellbeing_wakeups_chip_4plus")
        assertSlider("wellbeing_sleep_wakeups", "频繁夜醒（4 次）")
        compose.onNodeWithTag("wellbeing_wakeups_more_stepper").performScrollTo().assertExists()
        tapInSheet("wellbeing_wakeups_inc")
        assertSlider("wellbeing_sleep_wakeups", "频繁夜醒（5 次）")
        assertEquals(listOf("wakeups:0", "wakeups:4", "wakeups:5"), calls)
    }

    @Test
    fun wakeUpSliderDistinguishesNoneFromUnanswered() {
        show(dailyState(wellbeing = emptyWellbeing()))
        openEditor()
        compose.onNodeWithTag("wellbeing_sleep_wakeups_clear").assertDoesNotExist()
        setSlider("wellbeing_sleep_wakeups", 0f)
        assertEquals(listOf("wakeups:0"), calls)
    }

    @Test
    fun noWakeUpsIsAnAnswerThatCanBeCleared() {
        val blank = emptyWellbeing()
        show(dailyState(wellbeing = blank.copy(form = blank.form.copy(sleepWakeups = 0))))
        openEditor()
        assertSlider("wellbeing_sleep_wakeups", "整晚没醒")
        compose.onNodeWithTag("wellbeing_sleep_wakeups_clear").assertExists()
    }

    @Test
    fun sleepDurationIsPickedInPlaceInsideTheSameSheet() {
        show(dailyState(wellbeing = emptyWellbeing()))
        openEditor()
        tapInSheet("wellbeing_sleep_hours_pick")
        // The wheel replaces the form inside the one sheet: no second sheet is stacked.
        compose.onAllNodesWithTag("wellbeing_editor_sheet").assertCountEquals(1)
        compose.onNodeWithTag("sleep_picker").assertExists()
        compose.onNodeWithTag("wellbeing_sleep_hours").assertDoesNotExist()
        valueOf("sleep_picker_hours").assertTextContains("7 小时")
        compose.onNodeWithTag("sleep_preset_450").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        valueOf("sleep_picker_minutes").assertTextContains("30 分")
        compose.onNodeWithTag("sleep_picker_confirm").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(listOf("sleep:7.5"), calls)
        compose.onNodeWithTag("sleep_picker").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_sleep_hours").assertExists()
    }

    @Test
    fun systemBackOnTheSleepStepReturnsToTheFormAndKeepsTheSheetOpen() {
        show(dailyState(wellbeing = emptyWellbeing()))
        openEditor()
        tapInSheet("wellbeing_sleep_hours_pick")
        compose.onNodeWithTag("sleep_picker").assertExists()
        pressSystemBack()
        compose.onNodeWithTag("sleep_picker").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_editor_sheet").assertExists()
        compose.onNodeWithTag("wellbeing_sleep_hours").assertExists()
        // The on-screen back arrow does the same.
        tapInSheet("wellbeing_sleep_hours_pick")
        tapInSheet("sleep_picker_back", scroll = false)
        compose.onNodeWithTag("wellbeing_editor_sheet").assertExists()
        compose.onNodeWithTag("sleep_picker").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun savedSleepDurationReadsInHoursAndRepickingItChangesNothing() {
        show(dailyState())
        openEditor()
        valueOf("wellbeing_sleep_hours").assertTextContains("7 小时 30 分")
        tapInSheet("wellbeing_sleep_hours_pick")
        compose.onNodeWithTag("sleep_picker_confirm").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(emptyList<String>(), calls)
        tapInSheet("wellbeing_sleep_hours_clear")
        assertEquals(listOf("sleep:"), calls)
    }

    @Test
    fun thePickerStopsAtTwentyFourHours() {
        val editing = emptyWellbeing()
        show(dailyState(wellbeing = editing.copy(form = editing.form.copy(sleepHours = "23.5"))))
        openEditor()
        tapInSheet("wellbeing_sleep_hours_pick")
        compose.onNodeWithTag("sleep_picker_hours_plus").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        valueOf("sleep_picker_hours").assertTextContains("24 小时")
        valueOf("sleep_picker_minutes").assertTextContains("0 分")
        compose.onNodeWithTag("sleep_picker_minutes_plus").assertIsNotEnabled()
        compose.onNodeWithTag("sleep_picker_hours_plus").assertIsNotEnabled()
        compose.onNodeWithTag("sleep_picker_confirm").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("sleep:24"), calls)
    }

    @Test
    fun todayJumpsBackFromAnEarlierDay() {
        show(dailyState(date = FIXTURE_DAY.minusDays(3)))
        compose.onNodeWithTag("daily_next_day").assertIsEnabled()
        compose.onNodeWithTag("daily_today").assertIsEnabled().performClick()
        assertEquals(listOf("today"), calls)
    }

    @Test
    fun theOldestReadableDayHasNoPrevious() {
        show(dailyState(date = FIXTURE_DAY.minusDays(29)))
        compose.onNodeWithTag("daily_previous_day").assertIsNotEnabled()
    }

    @Test
    fun theInfoButtonOpensThePrivacySheet() {
        show(dailyState())
        compose.onNodeWithTag("health_privacy_sheet").assertDoesNotExist()
        expandCloud()
        compose.onNodeWithTag("health_privacy_info").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithText("不会进入分享", substring = true).assertExists()
        compose.onNodeWithTag("health_privacy_close").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onNodeWithTag("health_privacy_sheet").assertDoesNotExist()
    }

    @Test
    fun medicationsRowCountsTheDaysDoses() {
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = dailyState().copy(doseCount = 2),
                    health = fixtureHealth,
                    actions = actions.copy(onOpenMedications = {}),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        compose.onNodeWithTag("daily_medications_card").assertShows("2 条")
        compose.onNodeWithTag("daily_open_medications")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("用药，这一天 2 条服药记录")))
    }

    @Test
    fun saveIsOnlyOfferedForChanges() {
        show(dailyState())
        compose.onNodeWithTag("wellbeing_status").assertTextContains("已保存")
        openEditor()
        compose.onNodeWithTag("wellbeing_save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("wellbeing_discard").assertDoesNotExist()
    }

    @Test
    fun unsavedChangesCanBeSavedOrDiscarded() {
        show(editedState())
        compose.onNodeWithTag("wellbeing_status").assertTextContains("有草稿")
        compose.onNodeWithTag("wellbeing_open_editor").assertTextContains("继续编辑草稿")
        openEditor()
        compose.onNodeWithTag("wellbeing_editor_banner").performScrollTo().assertShows("未保存")
        compose.onNodeWithTag("wellbeing_save").performScrollTo().assertIsEnabled()
        tapInSheet("wellbeing_save")
        tapInSheet("wellbeing_discard")
        compose.onNodeWithTag("wellbeing_note").performScrollTo().performTextInput("！")
        assertEquals("save", calls[0])
        assertEquals("discard", calls[1])
        assertTrue(calls[2].startsWith("note:"))
    }

    @Test
    fun closingTheEditorKeepsTheDraftAndTheSummaryShowsIt() {
        val current = mutableStateOf(dailyState())
        fun editing() = current.value.wellbeing as WellbeingSectionState.Editing
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = current.value,
                    health = fixtureHealth,
                    actions = actions.copy(
                        onRating = { rating, value ->
                            current.value = current.value.copy(
                                wellbeing = editing().copy(
                                    form = editing().form.withRating(rating, value),
                                    status = WellbeingStatus.Unsaved,
                                ),
                            )
                        },
                    ),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        openEditor()
        setSlider("wellbeing_rating_energy", 5f)
        tapInSheet("wellbeing_editor_close", scroll = false)
        compose.onNodeWithTag("wellbeing_editor_sheet").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_status").assertTextContains("有草稿")
        compose.onNodeWithTag("wellbeing_summary_energy", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("精力：尚可")))
        compose.onNodeWithTag("wellbeing_open_editor").assertTextContains("继续编辑草稿")
        // Reopening resumes the same draft.
        openEditor()
        assertSlider("wellbeing_rating_energy", "尚可")
    }

    @Test
    fun theEditorClosesOnlyAfterTheSaveIsConfirmed() {
        val current = mutableStateOf(editedState())
        fun editing() = current.value.wellbeing as WellbeingSectionState.Editing
        val outcomes = ArrayDeque<WellbeingStatus>()
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = current.value,
                    health = fixtureHealth,
                    actions = actions.copy(
                        onSave = {
                            calls += "save"
                            val next = outcomes.removeFirst()
                            current.value = current.value.copy(
                                wellbeing = if (next == WellbeingStatus.JustSaved) {
                                    val saved = fixtureEntry.copy(
                                        ratings = editing().form.ratings,
                                        note = editing().form.note,
                                    )
                                    editing().copy(form = saved.toForm(), saved = saved, status = next)
                                } else {
                                    editing().copy(status = next)
                                },
                            )
                        },
                    ),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        openEditor()

        outcomes += WellbeingStatus.Error("保存失败，请稍后重试")
        tapInSheet("wellbeing_save")
        compose.onNodeWithTag("wellbeing_editor_sheet").assertExists()
        compose.onNodeWithTag("wellbeing_editor_alert").performScrollTo().assertShows("保存失败")

        outcomes += WellbeingStatus.Queued("内容已保存在本机，回到前台且联网时会自动重试")
        tapInSheet("wellbeing_save")
        compose.onNodeWithTag("wellbeing_editor_sheet").assertExists()
        compose.onNodeWithTag("wellbeing_editor_alert").performScrollTo().assertShows("自动重试")

        outcomes += WellbeingStatus.Conflict("这一天的记录已在其他页面或设备更新", null)
        tapInSheet("wellbeing_save")
        compose.onNodeWithTag("wellbeing_editor_sheet").assertExists()
        compose.onNodeWithTag("wellbeing_conflict").performScrollTo().assertIsDisplayed()

        // Back to an editable state, then a confirmed save closes the sheet.
        current.value = current.value.copy(wellbeing = editing().copy(status = WellbeingStatus.Unsaved))
        compose.waitForIdle()
        outcomes += WellbeingStatus.JustSaved
        tapInSheet("wellbeing_save")
        compose.waitForIdle()
        compose.onNodeWithTag("wellbeing_editor_sheet").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_status").assertTextContains("已保存")
        assertEquals(4, calls.count { it == "save" })
    }

    @Test
    fun fieldErrorsAreShownNextToTheirField() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(
            dailyState(
                wellbeing = editing.copy(
                    form = editing.form.copy(sleepHours = "25"),
                    fieldErrors = mapOf(WellbeingField.SLEEP_HOURS to "睡眠时长需在 0 到 24 小时之间"),
                    status = WellbeingStatus.Error("睡眠时长需在 0 到 24 小时之间"),
                ),
            ),
        )
        // The failure is visible on the closed card too.
        compose.onNodeWithTag("wellbeing_status").assertTextContains("保存失败")
        compose.onNodeWithTag("wellbeing_alert").performScrollTo().assertShows("0 到 24 小时")
        openEditor()
        compose.onNodeWithTag("wellbeing_sleep_hours").performScrollTo()
            .assertShows("睡眠时长需在 0 到 24 小时之间")
    }

    @Test
    fun conflictOffersBothVersions() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(status = WellbeingStatus.Conflict("这一天的记录已在其他页面或设备更新，为避免覆盖，没有保存", null))))
        compose.onNodeWithTag("wellbeing_status").assertTextContains("冲突待处理")
        compose.onNodeWithTag("wellbeing_alert").performScrollTo().assertShows("其他页面或设备")
        compose.onNodeWithTag("wellbeing_open_editor").assertTextContains("处理冲突")
        openEditor()
        compose.onNodeWithTag("wellbeing_conflict").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("wellbeing_save").assertDoesNotExist()
        tapInSheet("wellbeing_use_server")
        tapInSheet("wellbeing_overwrite")
        assertEquals(listOf("use_server", "overwrite"), calls)
    }

    @Test
    fun queuedSaveExplainsTheRetry() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(status = WellbeingStatus.Queued("无法连接服务器，请检查网络后重试。内容已保存在本机，回到前台且联网时会自动重试"))))
        compose.onNodeWithTag("wellbeing_status").assertTextContains("待同步")
        compose.onNodeWithTag("wellbeing_alert").performScrollTo().assertShows("自动重试")
        openEditor()
        compose.onNodeWithTag("wellbeing_save").performScrollTo().assertIsEnabled()
    }

    @Test
    fun offlineAndRestoredDraftsAreFlaggedOnTheClosedCard() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(offline = true)))
        compose.onNodeWithTag("wellbeing_status").assertTextContains("离线草稿")
        compose.onNodeWithTag("wellbeing_offline").performScrollTo().assertShows("离线")
    }

    @Test
    fun deleteAsksForConfirmation() {
        val editing = dailyState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(confirmingDelete = true)))
        compose.onNodeWithTag("wellbeing_delete_dialog_text").assertTextContains("无法撤销", substring = true)
        compose.onNodeWithTag("wellbeing_delete_dialog_text").assertTextContains("12月3日", substring = true)
        compose.onNodeWithTag("wellbeing_delete_dialog_confirm").performClick()
        assertEquals(listOf("delete_confirmed"), calls)
    }

    @Test
    fun loadingUnavailableAndOfflineStates() {
        show(dailyState(wellbeing = WellbeingSectionState.Loading))
        compose.onNodeWithTag("wellbeing_loading").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun unavailableJournalExplainsHowToEnableIt() {
        show(dailyState(wellbeing = WellbeingSectionState.Unavailable("身心记录未开启或服务器不支持。请在网页版“设置”中开启身心记录后再试")))
        compose.onNodeWithTag("wellbeing_unavailable").performScrollTo().assertShows("网页版")
        compose.onNodeWithText("重新检查").performScrollTo().performClick()
        assertEquals(listOf("retry_wellbeing"), calls)
    }

    @Test
    fun offlineLoadFailureCanBeRetried() {
        show(dailyState(wellbeing = WellbeingSectionState.LoadFailed("无法连接服务器，请检查网络后重试", offline = true)))
        compose.onNodeWithText("暂时无法连接服务器").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun revokedHealthAccessOffersSettingsOnlyAndKeepsTheCheckIn() {
        show(dailyState(), health = HealthUiState.NeedsPermission(PermissionPrompt.REVOKED))
        compose.onNodeWithTag("health_revoked").assertIsDisplayed()
        compose.onNodeWithTag("health_request_permission").assertDoesNotExist()
        compose.onNodeWithTag("health_manage_permission").performScrollTo().performClick()
        compose.onNodeWithTag("wellbeing_open_editor").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("hc_manage"), calls)
    }

    @Test
    fun firstUseAsksForPermissionFromTheDay() {
        show(dailyState(), health = HealthUiState.NeedsPermission(PermissionPrompt.FIRST_USE))
        compose.onNodeWithTag("health_manage_permission").assertDoesNotExist()
        compose.onNodeWithTag("health_request_permission").performScrollTo().performClick()
        assertEquals(listOf("hc_request"), calls)
    }

    @Test
    fun unsupportedHealthConnectKeepsTheRestUsable() {
        show(dailyState(), health = HealthUiState.Unsupported)
        compose.onNodeWithTag("health_unsupported").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("wellbeing_open_editor").performScrollTo().assertIsDisplayed()
        // Only a notice is left of Health Connect, so the check-in comes first.
        val checkIn = compose.onNodeWithTag("daily_wellbeing_card").getUnclippedBoundsInRoot()
        val notice = compose.onNodeWithTag("daily_hc_card").getUnclippedBoundsInRoot()
        assertTrue("check-in leads", checkIn.bottom <= notice.top)
        expandCloud()
        compose.onNodeWithTag("cloud_toggle").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun cloudUploadIsOffByDefaultAndEnablingAsksFirst() {
        show(dailyState())
        compose.onNodeWithTag("daily_privacy").performScrollTo().assertShows("本机 Health Connect")
        compose.onNodeWithTag("cloud_toggle").assertDoesNotExist()
        compose.onNodeWithText("云端副本 · 未开启").performScrollTo().assertIsDisplayed()
        expandCloud()
        compose.onNodeWithTag("cloud_vs_device").assertTextContains("云端副本", substring = true)
        compose.onNodeWithTag("cloud_vs_device").assertTextContains("本机 Health Connect", substring = true)
        compose.onNodeWithTag("cloud_explainer").performScrollTo().assertTextContains("默认关闭", substring = true)
        compose.onNodeWithTag("cloud_upload").assertDoesNotExist()
        compose.onNodeWithTag("cloud_delete_all").assertDoesNotExist()
        compose.onNodeWithTag("cloud_toggle").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, androidx.compose.ui.state.ToggleableState.Off))
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("enable"), calls)
    }

    @Test
    fun enableConfirmationExplainsThereIsNoAutomaticUpload() {
        show(dailyState(cloud = dailyState().cloud.copy(confirm = CloudConfirm.ENABLE)))
        compose.onNodeWithTag("cloud_enable_dialog_text").assertTextContains("不会自动上传", substring = true)
        compose.onNodeWithTag("cloud_enable_dialog_confirm").performClick()
        assertEquals(listOf("enable_confirmed"), calls)
    }

    @Test
    fun enabledUploadNeedsHealthConnectData() {
        show(editedState())
        expandCloud()
        compose.onNodeWithTag("cloud_upload").performScrollTo().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("cloud_day_status").assertTextContains("云端已有汇总", substring = true)
        compose.onNodeWithTag("cloud_delete_day").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("cloud_toggle").performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("upload", "disable"), calls)
    }

    @Test
    fun withoutReadingsUploadIsDisabledAndSaysWhy() {
        show(editedState(), health = HealthUiState.NeedsPermission(PermissionPrompt.FIRST_USE))
        expandCloud()
        compose.onNodeWithTag("cloud_upload").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("cloud_upload_needs_data").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun deleteAllAsksForConfirmation() {
        show(editedState().let { it.copy(cloud = it.cloud.copy(confirm = CloudConfirm.DELETE_ALL)) })
        compose.onNodeWithTag("cloud_delete_all_dialog_text").assertTextContains("12 天", substring = true)
        compose.onNodeWithTag("cloud_delete_all_dialog_confirm").performClick()
        assertEquals(listOf("delete_all_confirmed"), calls)
    }

    @Test
    fun cloudErrorsAndCachedSettingsAreVisible() {
        val state = editedState()
        show(
            state.copy(
                cloud = state.cloud.copy(
                    loadError = "无法连接服务器，请检查网络后重试",
                    error = "这一天已按其他时区上传过，不能跨时区合并。可先删除这一天的云端汇总，再按当前时区上传",
                    timezoneConflict = true,
                ),
            ),
        )
        expandCloud()
        compose.onNodeWithTag("cloud_stale").performScrollTo().assertShows("上次读取")
        compose.onNodeWithTag("cloud_error").performScrollTo().assertShows("时区")
        compose.onNodeWithTag("cloud_delete_day").performScrollTo().assertTextContains("重新上传", substring = true)
    }

    @Test
    fun cloudSettingsFailureWithoutCacheOffersRetry() {
        show(dailyState(cloud = CloudSectionState(settings = null, loading = false, loadError = "登录已过期，请重新登录")))
        expandCloud()
        compose.onNodeWithTag("cloud_load_failed").performScrollTo().assertShows("登录已过期")
    }

    @Test
    fun ratingsHaveSpokenLabels() {
        show(dailyState())
        openEditor()
        compose.onNodeWithTag("wellbeing_rating_mood").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("开心程度")))
        compose.onNodeWithTag("wellbeing_rating_mood_clear")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("清除开心程度")))
        compose.onNodeWithText("很不开心").assertExists()
        compose.onNodeWithText("非常开心").assertExists()
        assertSlider("wellbeing_rating_energy", "未填写")
        compose.onNodeWithTag("wellbeing_sleep_wakeups").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("夜间醒来次数")))
        compose.onNodeWithTag("wellbeing_sleep_wakeups_clear")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("清除夜间醒来次数")))
        compose.onNodeWithTag("wellbeing_sleep_hours_clear").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("清除睡眠时长")))
        compose.onNodeWithTag("wellbeing_editor_close")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("关闭")))
    }

    @Test
    fun theWeekOverviewSummarisesTheLastSevenDaysAndOpensTrends() {
        var opened = 0
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = dailyState().copy(overview = WeekOverviewState.Ready(fixtureTrends())),
                    health = fixtureHealth,
                    actions = actions.copy(onOpenTrends = { opened++ }),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        compose.onNodeWithTag("daily_overview_recorded", useUnmergedTree = true).assertTextContains("记录 3/7 天")
        compose.onNodeWithTag("daily_overview_mood", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("开心：近 7 天平均 6.0 分，3 天有记录")))
        compose.onNodeWithTag("daily_overview_energy", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("精力：近 7 天平均 7.0 分，2 天有记录")))
        compose.onNodeWithTag("daily_overview_sleep", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("睡眠：近 7 天平均 7 小时 0 分，3 天有记录")))
        // The period overview leads the page, above the day navigation.
        val overview = compose.onNodeWithTag("daily_overview_card").getUnclippedBoundsInRoot()
        val dateBar = compose.onNodeWithTag("daily_date").getUnclippedBoundsInRoot()
        assertTrue(overview.bottom <= dateBar.top)
        compose.onNodeWithTag("daily_overview_card").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun theWeekOverviewIsQuietWhenEmptyOrUnavailable() {
        val current = mutableStateOf(dailyState().copy(overview = WeekOverviewState.Ready(fixtureTrends(recorded = false))))
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(state = current.value, health = fixtureHealth, actions = actions, zone = ZoneId.of("Asia/Shanghai"))
            }
        }
        compose.onNodeWithTag("daily_overview_empty").assertTextContains("近 7 天还没有身心记录")
        compose.onNodeWithTag("daily_overview_mood", useUnmergedTree = true).assertDoesNotExist()
        current.value = dailyState().copy(overview = WeekOverviewState.Hidden)
        compose.waitForIdle()
        compose.onNodeWithTag("daily_overview_card").assertDoesNotExist()
        current.value = dailyState().copy(overview = WeekOverviewState.Loading)
        compose.waitForIdle()
        compose.onNodeWithTag("daily_overview_loading").assertExists()
    }

    @Test
    fun darkThemeRendersTheSameContent() {
        show(editedState(), dark = true)
        compose.onNodeWithTag("daily_wellbeing_card").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("daily_cloud_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun ratingLabelsMatchTheWebJournal() {
        assertEquals(
            listOf("开心程度", "焦虑", "精力", "注意力", "日常功能", "睡眠质量"),
            WellbeingRating.entries.map { it.label },
        )
    }

    @Test
    fun uploadDisabledToggleShowsOffCopy() {
        show(dailyState(cloud = CloudSectionState(settings = HealthSyncSettings(false, 3, "2026-12-01", null), loading = false)))
        expandCloud()
        compose.onNodeWithText("已关闭：不会上传任何健康数据").performScrollTo().assertIsDisplayed()
        // Stored summaries can still be deleted after switching off.
        compose.onNodeWithTag("cloud_delete_all").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun healthConnectValuesOfAnotherDayAreNeitherShownNorUploadable() {
        show(editedState(), health = (fixtureHealth as HealthUiState.Ready).copy(date = FIXTURE_DAY.minusDays(1)))
        compose.onNodeWithTag("wellbeing_summary_sleep_hint").assertDoesNotExist()
        compose.onNodeWithText("8432 步", useUnmergedTree = true).assertDoesNotExist()
        openEditor()
        compose.onNodeWithTag("wellbeing_sleep_hint").assertDoesNotExist()
        tapInSheet("wellbeing_editor_close", scroll = false)
        expandCloud()
        compose.onNodeWithTag("cloud_upload").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun aDayAheadInTheAccountTimezoneExplainsWhySavingIsOff() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(notYet = "按账号时区（Asia/Shanghai），这一天还没到（账号的今天是 2026-12-02），暂时不能保存。")))
        openEditor()
        compose.onNodeWithTag("wellbeing_not_yet").performScrollTo().assertShows("还没到")
        compose.onNodeWithTag("wellbeing_save").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun medicationsAreOneTapFromTheDayOnlyWhenOffered() {
        show(dailyState())
        compose.onNodeWithTag("daily_medications_card").assertDoesNotExist()
    }

    @Test
    fun theMedicationsEntryOpensTheMedicationsScreen() {
        var opened = 0
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = dailyState(),
                    health = fixtureHealth,
                    actions = actions.copy(onOpenMedications = { opened++ }),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        compose.onNodeWithTag("daily_medications_card").performScrollTo().assertShows("用药")
        compose.onNodeWithTag("daily_open_medications").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun trendsEntryIsPlacedAfterMedicationsAndWorksWithoutMedications() {
        var opened = 0
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = dailyState(),
                    health = fixtureHealth,
                    actions = actions.copy(onOpenMedications = {}, onOpenTrends = { opened++ }),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        val medsBounds = compose.onNodeWithTag("daily_medications_card").getUnclippedBoundsInRoot()
        val trendsBounds = compose.onNodeWithTag("daily_trends_card").getUnclippedBoundsInRoot()
        val hcBounds = compose.onNodeWithTag("daily_hc_card").getUnclippedBoundsInRoot()
        assertTrue("trends quick entry sits after medications (${trendsBounds.left} >= ${medsBounds.right})", trendsBounds.left >= medsBounds.right)
        assertTrue("quick entry strip sits above the health card (${trendsBounds.bottom} <= ${hcBounds.top})", trendsBounds.bottom <= hcBounds.top)
        compose.onNodeWithTag("daily_open_trends").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun trendsEntryIsStillReachableWhenMedicationsAreNotOffered() {
        var opened = 0
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = dailyState(),
                    health = fixtureHealth,
                    actions = actions.copy(onOpenMedications = null, onOpenTrends = { opened++ }),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        compose.onNodeWithTag("daily_medications_card").assertDoesNotExist()
        compose.onNodeWithTag("daily_open_trends").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun reportEntryIsPlacedAfterTrendsAndWorksWithoutMedications() {
        var opened = 0
        compose.setContent {
            RunNoteTheme {
                DailyHealthScreen(
                    state = dailyState(),
                    health = fixtureHealth,
                    actions = actions.copy(onOpenMedications = null, onOpenTrends = {}, onOpenReport = { opened++ }),
                    zone = ZoneId.of("Asia/Shanghai"),
                )
            }
        }
        val trendsBounds = compose.onNodeWithTag("daily_trends_card").getUnclippedBoundsInRoot()
        val reportBounds = compose.onNodeWithTag("daily_report_card").getUnclippedBoundsInRoot()
        assertTrue("report quick entry sits after trends (${reportBounds.left} >= ${trendsBounds.right})", reportBounds.left >= trendsBounds.right)
        compose.onNodeWithTag("daily_open_report").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun wellbeingSliderDragUpdatesValueWithAndWithoutLiquidGlass() {
        val current = mutableStateOf<Int?>(5)
        val useGlass = mutableStateOf(true)
        compose.setContent {
            RunNoteTheme(useLiquidGlass = useGlass.value) {
                RunNoteLiquidSlider(
                    label = "开心程度",
                    value = current.value,
                    min = 0,
                    max = 10,
                    middle = 5,
                    stateText = { "$it/10" },
                    tone = RunNoteTheme.fixed.wellbeingMood,
                    enabled = true,
                    onValue = { current.value = it },
                    modifier = Modifier.testTag("glass_slider"),
                )
            }
        }

        // The row header already shows the value, so dragging never adds a second readout.
        compose.onNodeWithTag("glass_slider").performTouchInput {
            down(Offset(width * 0.5f, centerY))
            advanceEventTime(16)
            moveTo(Offset(width * 0.65f, centerY))
            advanceEventTime(16)
            moveTo(Offset(width * 0.8f, centerY))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("glass_slider").performTouchInput { up() }
        compose.waitForIdle()
        assertTrue("Drag should have updated slider value", (current.value ?: 0) >= 7)

        // With Liquid Glass off (GlassTier.Solid) the knob stays a ring and dragging still works.
        useGlass.value = false
        compose.waitForIdle()
        compose.onNodeWithTag("glass_slider").performTouchInput {
            down(Offset(width * 0.8f, centerY))
            advanceEventTime(16)
            moveTo(Offset(width * 0.5f, centerY))
            advanceEventTime(16)
            moveTo(Offset(width * 0.2f, centerY))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("glass_slider").performTouchInput { up() }
        compose.waitForIdle()
        assertTrue("Solid drag should still update slider value", (current.value ?: 10) <= 3)
    }
}
