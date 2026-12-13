package com.tingchieh.runnote.ui.daily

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.tingchieh.runnote.healthsync.HealthSyncSettings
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

    @Test
    fun showsTheDayPrivacyCopyAndHealthSummary() {
        show(dailyState())
        compose.onNodeWithTag("daily_date").assertTextContains("12月3日", substring = true)
        compose.onNodeWithTag("daily_date").assertTextContains("今天", substring = true)
        compose.onNodeWithTag("daily_next_day").assertIsNotEnabled()
        compose.onNodeWithTag("daily_previous_day").assertIsEnabled().performClick()
        compose.onNodeWithTag("daily_privacy").assertTextContains("仅你可见", substring = true)
        compose.onNodeWithTag("daily_hc_sleep").assertIsDisplayed()
        compose.onNodeWithTag("daily_hc_resting_heart_rate").assertIsDisplayed()
        compose.onNodeWithTag("daily_hc_heart_rate_variability").assertIsDisplayed()
        compose.onNodeWithTag("daily_hc_steps").assertIsDisplayed()
        // The full ledger is one tap away.
        compose.onNodeWithTag("health_metric_body_fat").assertDoesNotExist()
        compose.onNodeWithTag("daily_hc_show_all").performScrollTo().performClick()
        compose.onNodeWithTag("health_metric_body_fat").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("previous"), calls)
    }

    @Test
    fun sleepFromHealthConnectIsAHintNotAnAnswer() {
        show(dailyState(wellbeing = emptyWellbeing()))
        compose.onNodeWithTag("wellbeing_sleep_hint").performScrollTo().assertTextContains("不会自动填入", substring = true)
        valueOf("wellbeing_sleep_hours").assertTextContains("未填写")
        valueOf("wellbeing_sleep_wakeups").assertTextContains("未填写")
    }

    @Test
    fun ratingSlidersReportAdjustmentsAndClearing() {
        show(dailyState())
        valueOf("wellbeing_mood").assertTextContains("7 / 10")
        valueOf("wellbeing_energy").assertTextContains("未填写")
        compose.onNodeWithTag("wellbeing_mood_slider").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }
        compose.onNodeWithTag("wellbeing_energy_clear").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("wellbeing_mood_clear").performScrollTo().assertIsEnabled().performClick()
        assertEquals(listOf("rating:mood=4", "rating:mood=null"), calls)
    }

    @Test
    fun anUnansweredSliderCanStillBeSetToZero() {
        show(dailyState(wellbeing = emptyWellbeing()))
        compose.onNodeWithTag("wellbeing_mood_slider").performScrollTo()
            // Within the first step, where the resting thumb already is.
            .performTouchInput { click(Offset(20f, centerY)) }
        compose.waitForIdle()
        assertEquals(listOf("rating:mood=0"), calls)
        calls.clear()
        val spoken = compose.onNodeWithTag("wellbeing_energy_slider").fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
        compose.runOnIdle { spoken.single { it.label == "记为 0 分" }.action() }
        assertEquals(listOf("rating:energy=0"), calls)
    }

    @Test
    fun aTapElsewhereOnTheSliderReportsOnlyThatValue() {
        show(dailyState(wellbeing = emptyWellbeing()))
        compose.onNodeWithTag("wellbeing_mood_slider").performScrollTo().performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals(listOf("rating:mood=5"), calls)
    }

    @Test
    fun wakeUpStepperDistinguishesNoneFromUnanswered() {
        show(dailyState(wellbeing = emptyWellbeing()))
        compose.onNodeWithTag("wellbeing_sleep_wakeups_clear").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("wellbeing_sleep_wakeups_minus").performScrollTo().performClick()
        compose.onNodeWithTag("wellbeing_sleep_wakeups_plus").performScrollTo().performClick()
        assertEquals(listOf("wakeups:0", "wakeups:1"), calls)
    }

    @Test
    fun sleepDurationIsPickedAsHoursAndMinutes() {
        show(dailyState(wellbeing = emptyWellbeing()))
        compose.onNodeWithTag("wellbeing_sleep_hours_pick").performScrollTo().performClick()
        valueOf("sleep_picker_hours").assertTextContains("7 小时")
        repeat(6) { compose.onNodeWithTag("sleep_picker_minutes_plus").performClick() }
        valueOf("sleep_picker_minutes").assertTextContains("30 分")
        compose.onNodeWithTag("sleep_picker_confirm").performClick()
        assertEquals(listOf("sleep:7.5"), calls)
    }

    @Test
    fun savedSleepDurationReadsInHoursAndRepickingItChangesNothing() {
        show(dailyState())
        valueOf("wellbeing_sleep_hours").assertTextContains("7 小时 30 分")
        compose.onNodeWithTag("wellbeing_sleep_hours_pick").performScrollTo().performClick()
        compose.onNodeWithTag("sleep_picker_confirm").performClick()
        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithTag("wellbeing_sleep_hours_clear").performScrollTo().performClick()
        assertEquals(listOf("sleep:"), calls)
    }

    @Test
    fun thePickerStopsAtTwentyFourHours() {
        val editing = emptyWellbeing()
        show(dailyState(wellbeing = editing.copy(form = editing.form.copy(sleepHours = "23.5"))))
        compose.onNodeWithTag("wellbeing_sleep_hours_pick").performScrollTo().performClick()
        compose.onNodeWithTag("sleep_picker_hours_plus").performClick()
        valueOf("sleep_picker_hours").assertTextContains("24 小时")
        valueOf("sleep_picker_minutes").assertTextContains("0 分")
        compose.onNodeWithTag("sleep_picker_minutes_plus").assertIsNotEnabled()
        compose.onNodeWithTag("sleep_picker_hours_plus").assertIsNotEnabled()
        compose.onNodeWithTag("sleep_picker_confirm").performClick()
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
        compose.onNodeWithTag("health_privacy_info").performClick()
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
        compose.onNodeWithText("这一天 2 条服药记录").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun saveIsOnlyOfferedForChanges() {
        show(dailyState())
        compose.onNodeWithTag("wellbeing_save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("wellbeing_status").assertTextContains("已保存到云端")
        compose.onNodeWithTag("wellbeing_discard").assertDoesNotExist()
    }

    @Test
    fun unsavedChangesCanBeSavedOrDiscarded() {
        show(editedState())
        compose.onNodeWithTag("wellbeing_status").performScrollTo().assertShows("未保存")
        compose.onNodeWithTag("wellbeing_save").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("wellbeing_discard").performScrollTo().performClick()
        compose.onNodeWithTag("wellbeing_note").performScrollTo().performTextInput("！")
        assertEquals("save", calls[0])
        assertEquals("discard", calls[1])
        assertTrue(calls[2].startsWith("note:"))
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
        compose.onNodeWithTag("wellbeing_sleep_hours").performScrollTo()
            .assertTextContains("睡眠时长需在 0 到 24 小时之间", substring = true)
    }

    @Test
    fun conflictOffersBothVersions() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(status = WellbeingStatus.Conflict("这一天的记录已在其他页面或设备更新，为避免覆盖，没有保存", null))))
        compose.onNodeWithTag("wellbeing_conflict").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("wellbeing_save").assertDoesNotExist()
        compose.onNodeWithTag("wellbeing_use_server").performScrollTo().performClick()
        compose.onNodeWithTag("wellbeing_overwrite").performScrollTo().performClick()
        assertEquals(listOf("use_server", "overwrite"), calls)
    }

    @Test
    fun queuedSaveExplainsTheRetry() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(status = WellbeingStatus.Queued("无法连接服务器，请检查网络后重试。内容已保存在本机，回到前台且联网时会自动重试"))))
        compose.onNodeWithTag("wellbeing_status").performScrollTo().assertShows("自动重试")
        compose.onNodeWithTag("wellbeing_save").assertIsEnabled()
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
        compose.onNodeWithTag("wellbeing_save").performScrollTo().assertIsDisplayed()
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
        compose.onNodeWithTag("wellbeing_mood").performScrollTo().assertIsDisplayed()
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
        compose.onNodeWithTag("cloud_vs_device").performScrollTo().assertTextContains("云端副本", substring = true)
        compose.onNodeWithTag("cloud_vs_device").assertTextContains("本机 Health Connect", substring = true)
        compose.onNodeWithTag("cloud_toggle").assertDoesNotExist()
        compose.onNodeWithText("云端副本 · 未开启").performScrollTo().assertIsDisplayed()
        expandCloud()
        compose.onNodeWithTag("cloud_explainer").performScrollTo().assertTextContains("默认关闭", substring = true)
        compose.onNodeWithTag("cloud_upload").assertDoesNotExist()
        compose.onNodeWithTag("cloud_delete_all").assertDoesNotExist()
        compose.onNodeWithTag("cloud_toggle").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, androidx.compose.ui.state.ToggleableState.Off))
            .performClick()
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
        compose.onNodeWithTag("cloud_upload").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("cloud_day_status").assertTextContains("云端已有汇总", substring = true)
        compose.onNodeWithTag("cloud_delete_day").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("cloud_toggle").performScrollTo().performClick()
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
        compose.onNodeWithTag("wellbeing_mood_slider").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("开心程度，0 为很不开心，10 为非常开心")))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "7 / 10"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        compose.onNodeWithTag("wellbeing_energy_slider").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "未填写"))
        compose.onNodeWithTag("wellbeing_sleep_wakeups_plus").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("增加夜间醒来")))
        compose.onNodeWithTag("wellbeing_mood_clear").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("清除开心程度")))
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
        compose.onNodeWithTag("wellbeing_sleep_hint").assertDoesNotExist()
        compose.onNodeWithText("8432 步", useUnmergedTree = true).assertDoesNotExist()
        expandCloud()
        compose.onNodeWithTag("cloud_upload").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun aDayAheadInTheAccountTimezoneExplainsWhySavingIsOff() {
        val editing = editedState().wellbeing as WellbeingSectionState.Editing
        show(dailyState(wellbeing = editing.copy(notYet = "按账号时区（Asia/Shanghai），这一天还没到（账号的今天是 2026-12-02），暂时不能保存。")))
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
        assertTrue("trends card (${trendsBounds.top}) sits after medications card (${medsBounds.bottom})", trendsBounds.top >= medsBounds.bottom)
        compose.onNodeWithTag("daily_open_trends").performScrollTo().performClick()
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
        compose.onNodeWithTag("daily_open_trends").performScrollTo().performClick()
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
        assertTrue("report card (${reportBounds.top}) sits after trends card (${trendsBounds.bottom})", reportBounds.top >= trendsBounds.bottom)
        compose.onNodeWithTag("daily_open_report").performScrollTo().performClick()
        assertEquals(1, opened)
    }
}
