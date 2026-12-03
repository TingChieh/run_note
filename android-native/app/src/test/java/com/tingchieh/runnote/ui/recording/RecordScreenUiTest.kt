package com.tingchieh.runnote.ui.recording

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tingchieh.runnote.recording.FinishOutcome
import com.tingchieh.runnote.recording.GpsSignal
import com.tingchieh.runnote.recording.InterruptReason
import com.tingchieh.runnote.recording.LocationAccess
import com.tingchieh.runnote.recording.RecordingPhase
import com.tingchieh.runnote.recording.RecordingSession
import com.tingchieh.runnote.recording.RecordingSnapshot
import com.tingchieh.runnote.recording.RecordingStateMachine
import com.tingchieh.runnote.recording.TrackPoint
import com.tingchieh.runnote.recording.UploadItem
import com.tingchieh.runnote.recording.UploadQueueState
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

const val NOW_WALL = 1_796_000_000_000L
private const val ACCOUNT = "acct-a"

fun readiness(
    access: LocationAccess = LocationAccess.GRANTED,
    locationEnabled: Boolean = true,
    notifications: Boolean = true,
    batterySaver: Boolean = false,
) = RecordingReadiness(access, locationEnabled, notifications, batterySaver)

fun syntheticSession(phase: RecordingPhase, distanceM: Double = 3_420.0, recoveredAt: Long? = null): RecordingSession {
    val base = RecordingStateMachine.start("00000001-0000-4000-8000-000000000000", ACCOUNT, "Asia/Shanghai", NOW_WALL - 1_230_000, 0)
    val point = TrackPoint(411, 0, 31.25, 121.47, NOW_WALL - 2_000, 5f, null)
    return base.copy(
        phase = phase,
        distanceM = distanceM,
        pointCount = 412,
        lastPoint = point,
        accumulatedActiveMs = if (phase == RecordingPhase.RECORDING) 0 else 1_230_000,
        activeSinceElapsedMs = if (phase == RecordingPhase.RECORDING) 0 else null,
        activeSinceWallMs = if (phase == RecordingPhase.RECORDING) NOW_WALL - 1_230_000 else null,
        recoveredAtWallMs = recoveredAt,
    )
}

fun syntheticItem(
    status: UploadStatus,
    error: String? = null,
    permanent: Boolean = false,
    retryAt: Long? = null,
    key: String = "00000001-0000-4000-8000-000000000000",
) = UploadItem(
    idempotencyKey = key, accountKey = ACCOUNT, timezone = "Asia/Shanghai",
    startedAtMs = NOW_WALL - 2_000_000, endedAtMs = NOW_WALL - 100_000, activeMs = 1_830_000,
    previewDistanceM = 5_018.0, pointCount = 1_812, segmentCount = 2, status = status,
    attemptCount = if (status == UploadStatus.FAILED) 2 else 0, nextRetryAtMs = retryAt,
    lastError = error, permanentError = permanent,
    uploadedActivityId = if (status == UploadStatus.UPLOADED) "22222222-2222-4222-8222-222222222222" else null,
    serverDistanceM = if (status == UploadStatus.UPLOADED) 5_012.4 else null,
    serverElapsedS = if (status == UploadStatus.UPLOADED) 1_830.0 else null,
    createdAtMs = NOW_WALL - 100_000, updatedAtMs = NOW_WALL - 50_000,
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
class RecordScreenUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun show(state: RecordUiState, nowElapsed: Long = 1_230_000) {
        compose.setContent {
            RunNoteTheme(darkTheme = false) {
                RecordScreen(
                    state = state,
                    nowElapsedMs = nowElapsed,
                    nowWallMs = NOW_WALL,
                    zone = zone,
                    actions = RecordActions(
                        onBack = { calls += "back" },
                        onRequestPermission = { calls += "request" },
                        onOpenAppSettings = { calls += "app-settings" },
                        onOpenLocationSettings = { calls += "location-settings" },
                        onStart = { calls += "start" },
                        onPause = { calls += "pause" },
                        onResume = { calls += "resume" },
                        onFinish = { calls += "finish" },
                        onDiscard = { calls += "discard" },
                        onDone = { calls += "done" },
                        onRetryUpload = { calls += "retry:$it" },
                        onDeleteUpload = { calls += "delete:$it" },
                    ),
                )
            }
        }
    }

    private fun preRun(r: RecordingReadiness, gps: GpsSignal = GpsSignal.Searching, online: Boolean = true, queue: List<UploadItem> = emptyList()) =
        RecordUiState(RecordScreenState.PreRun(r, gps), online = online, queue = queue)

    private fun active(session: RecordingSession, r: RecordingReadiness = readiness(), gps: GpsSignal = GpsSignal.Fix(6f, 500), online: Boolean = true) =
        RecordUiState(RecordScreenState.Active(session, r, gps), online = online)

    @Test
    fun firstUseExplainsAndRequestsPreciseLocation() {
        show(preRun(readiness(access = LocationAccess.NOT_REQUESTED)))
        compose.onNodeWithTag("record_permission_notice").assertIsDisplayed()
        compose.onNodeWithText("需要精确位置").assertIsDisplayed()
        compose.onNodeWithTag("record_gps_headline").assertTextContains("未授权")
        compose.onNodeWithTag("record_request_permission").performClick()
        assertEquals(listOf("request"), calls)
    }

    @Test
    fun permanentDenialAndApproximateOnlyLeadToAppSettings() {
        show(preRun(readiness(access = LocationAccess.DENIED_PERMANENTLY)))
        compose.onNodeWithText("位置权限已被拒绝").assertIsDisplayed()
        compose.onNodeWithTag("record_open_app_settings").performClick()
        assertEquals(listOf("app-settings"), calls)
    }

    @Test
    fun approximateLocationIsCalledOut() {
        show(preRun(readiness(access = LocationAccess.APPROXIMATE_CAN_ASK)))
        compose.onNodeWithText("只有大致位置").assertIsDisplayed()
        compose.onNodeWithTag("record_request_permission").assertIsDisplayed()
    }

    @Test
    fun locationServicesOffOffersTheSystemSwitch() {
        show(preRun(readiness(locationEnabled = false), gps = GpsSignal.LocationDisabled))
        compose.onNodeWithTag("record_location_disabled").assertIsDisplayed()
        compose.onNodeWithTag("record_gps_headline").assertTextContains("已关闭")
        compose.onNodeWithTag("record_open_location_settings").performClick()
        assertEquals(listOf("location-settings"), calls)
    }

    @Test
    fun searchingForGpsStillAllowsStartingAndWarnsAboutNotificationsAndBatterySaver() {
        show(preRun(readiness(notifications = false, batterySaver = true), online = false))
        compose.onNodeWithTag("record_gps_headline").assertTextContains("搜索中")
        compose.onNodeWithTag("record_network_row").assertTextContains("离线 · 联网后自动上传", substring = true)
        compose.onNodeWithTag("record_notifications_denied").assertIsDisplayed()
        compose.onNodeWithTag("record_battery_saver").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("record_start").assertIsEnabled().performClick()
        assertEquals(listOf("start"), calls)
    }

    @Test
    fun aGpsFixShowsItsAccuracy() {
        show(preRun(readiness(), gps = GpsSignal.Fix(6f, 300)))
        compose.onNodeWithTag("record_gps_headline").assertTextContains("±6 m")
        compose.onNodeWithText("GPS 已就绪").assertIsDisplayed()
    }

    @Test
    fun recordingShowsLiveFiguresAndOnlyAPauseButton() {
        show(active(syntheticSession(RecordingPhase.RECORDING), online = false), nowElapsed = 1_230_000)
        compose.onNodeWithTag("record_status_line").assertTextContains("● 记录中 · GPS ±6 m · 离线")
        compose.onNodeWithTag("record_distance").assertTextContains("3.42")
        compose.onNodeWithTag("record_elapsed").assertTextContains("20:30")
        compose.onNodeWithTag("record_pace").assertTextContains("6'00\"")
        compose.onNodeWithTag("record_pause").performClick()
        assertEquals(listOf("pause"), calls)
        compose.onNodeWithTag("record_finish").assertDoesNotExist()
        compose.onNodeWithTag("record_resume").assertDoesNotExist()
    }

    @Test
    fun aStorageFailureWhileRecordingIsShown() {
        show(active(syntheticSession(RecordingPhase.RECORDING)).copy(error = "无法写入本机存储，请检查存储空间"))
        compose.onNodeWithTag("record_storage_error").assertTextContains("新的轨迹点暂时没有保存", substring = true)
        compose.onNodeWithTag("record_pause").assertIsDisplayed()
    }

    @Test
    fun pausedOffersResumeAndAGuardedFinish() {
        show(active(syntheticSession(RecordingPhase.PAUSED)))
        compose.onNodeWithTag("record_status_line").assertTextContains("‖ 已暂停")
        compose.onNodeWithTag("record_elapsed").assertTextContains("20:30")
        compose.onNodeWithTag("record_resume").performClick()
        // A tap on finish asks first; nothing is finished yet.
        compose.onNodeWithTag("record_finish").performClick()
        assertEquals(listOf("resume"), calls)
        compose.onNodeWithText("结束并保存？").assertIsDisplayed()
        compose.onNodeWithTag("record_finish_confirm").performClick()
        assertEquals(listOf("resume", "finish"), calls)
    }

    @Test
    fun discardingAsksForConfirmation() {
        show(active(syntheticSession(RecordingPhase.PAUSED)))
        compose.onNodeWithTag("record_discard").performClick()
        compose.onNodeWithText("已记录的 412 个轨迹点会从本机删除，无法恢复。").assertIsDisplayed()
        compose.onNodeWithTag("record_discard_confirm").performClick()
        assertEquals(listOf("discard"), calls)
    }

    @Test
    fun aRecoveredSessionSaysWhatWasKeptAndCanResume() {
        show(active(syntheticSession(RecordingPhase.RECOVERED, recoveredAt = NOW_WALL - 60_000)))
        compose.onNodeWithTag("record_status_line").assertTextContains("‖ 记录已恢复")
        compose.onNodeWithTag("record_recovered_notice").assertTextContains("已保留 412 个轨迹点和 20:30 用时", substring = true)
        compose.onNodeWithTag("record_resume").performClick()
        assertEquals(listOf("resume"), calls)
    }

    @Test
    fun aRunParkedForAnotherAccountSaysWhyWhenItsAccountReturns() {
        val parked = syntheticSession(RecordingPhase.RECOVERED, recoveredAt = NOW_WALL - 60_000)
            .copy(interruptReason = InterruptReason.ACCOUNT_SWITCH)
        show(active(parked))
        compose.onNodeWithTag("record_recovered_notice")
            .assertTextContains("因登录失效、本机登录了其他账号而暂停保存", substring = true)
            .assertTextContains("已保留 412 个轨迹点和 20:30 用时", substring = true)
        compose.onNodeWithTag("record_resume").performClick()
        compose.onNodeWithTag("record_finish").assertIsDisplayed()
        assertEquals(listOf("resume"), calls)
    }

    @Test
    fun aRunResumedAfterAnAccountSwitchSaysTheGapHasNoTrack() {
        val resumed = syntheticSession(RecordingPhase.RECORDING, recoveredAt = NOW_WALL - 60_000)
            .copy(interruptReason = InterruptReason.ACCOUNT_SWITCH)
        show(active(resumed))
        compose.onNodeWithTag("record_auto_resumed_notice").assertTextContains("记录曾因切换账号暂停，已继续记录；暂停期间没有轨迹。")
    }

    @Test
    fun atTheSegmentLimitTheRunCanOnlyBeFinished() {
        val last = RecordingStateMachine.MAX_SEGMENTS - 1
        val base = syntheticSession(RecordingPhase.PAUSED)
        val atLimit = base.copy(segment = last, lastPoint = base.lastPoint!!.copy(segment = last))
        show(active(atLimit))
        compose.onNodeWithTag("record_segment_limit").assertTextContains("暂停次数已达上限（1000 段）", substring = true)
        compose.onNodeWithTag("record_resume").assertDoesNotExist()
        compose.onNodeWithTag("record_finish").assertIsDisplayed().performClick()
        compose.onNodeWithTag("record_finish_confirm").performClick()
        assertEquals(listOf("finish"), calls)
    }

    @Test
    fun aRecoveredRunAtTheSegmentLimitDoesNotPromiseANewSegment() {
        val last = RecordingStateMachine.MAX_SEGMENTS - 1
        val base = syntheticSession(RecordingPhase.RECOVERED, recoveredAt = NOW_WALL - 60_000)
        show(active(base.copy(segment = last, lastPoint = base.lastPoint!!.copy(segment = last))))
        compose.onNodeWithTag("record_recovered_notice").assertTextContains("已保留 412 个轨迹点", substring = true)
        compose.onNodeWithText("继续会从当前位置开始新的一段。", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("record_resume").assertDoesNotExist()
        compose.onNodeWithTag("record_segment_limit").assertIsDisplayed()
    }

    @Test
    fun aRunResumedAfterAnInterruptionSaysTheGapHasNoTrack() {
        show(active(syntheticSession(RecordingPhase.RECORDING, recoveredAt = NOW_WALL - 60_000)))
        compose.onNodeWithTag("record_auto_resumed_notice").assertTextContains("记录曾被系统中断，已继续记录；中断期间没有轨迹。")
        compose.onNodeWithTag("record_pause").assertIsDisplayed()
    }

    @Test
    fun resumingWithoutPermissionAsksForItFirst() {
        show(active(syntheticSession(RecordingPhase.RECOVERED, recoveredAt = NOW_WALL), r = readiness(access = LocationAccess.DENIED_CAN_ASK)))
        compose.onNodeWithTag("record_resume").assertDoesNotExist()
        compose.onNodeWithTag("record_request_permission").performClick()
        assertEquals(listOf("request"), calls)
    }

    @Test
    fun finishingShowsSaving() {
        show(active(syntheticSession(RecordingPhase.FINISHING)))
        compose.onNodeWithTag("record_saving").assertIsDisplayed()
    }

    @Test
    fun aFailedSaveExplainsAndOffersRetry() {
        val state = active(syntheticSession(RecordingPhase.FINISHING)).copy(error = "无法写入本机存储，请检查存储空间")
        show(state)
        compose.onNodeWithTag("record_saving").assertDoesNotExist()
        compose.onNodeWithTag("record_save_failed").assertTextContains("轨迹仍保存在本机", substring = true)
        compose.onNodeWithTag("record_save_retry").performClick()
        assertEquals(listOf("finish"), calls)
    }

    @Test
    fun savedOfflineIsPendingWithAnHonestNote() {
        val item = syntheticItem(UploadStatus.PENDING)
        show(RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = false, queue = listOf(item)))
        compose.onNodeWithTag("record_saved_distance").assertTextContains("5.01")
        compose.onNodeWithTag("record_saved_upload_status").assertTextContains("已保存在本机，联网后自动上传")
        compose.onNodeWithText("本机数字只是预览，距离、用时与配速以服务端计算为准。").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("record_done").performClick()
        assertEquals(listOf("done"), calls)
    }

    @Test
    fun anUploadErrorShowsTheReasonAndRetry() {
        val item = syntheticItem(UploadStatus.FAILED, error = "服务器暂时无法处理（HTTP 503），稍后自动重试", retryAt = NOW_WALL + 45_000)
        show(RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = true))
        compose.onNodeWithTag("record_saved_upload_status").assertTextContains("HTTP 503", substring = true)
        compose.onNodeWithTag("record_saved_upload_status").assertTextContains("自动重试", substring = true)
        compose.onNodeWithTag("record_saved_retry").performScrollTo().performClick()
        assertEquals(listOf("retry:${item.idempotencyKey}"), calls)
    }

    @Test
    fun anUnreachableServerReadsOnceWithItsRetryTime() {
        val retryAt = NOW_WALL + 45_000
        val item = syntheticItem(UploadStatus.FAILED, error = "无法连接服务器", retryAt = retryAt)
        assertEquals(
            "无法连接服务器 · ${formatClock(retryAt, zone)} 自动重试",
            uploadStatusText(item, online = true, nowWallMs = NOW_WALL, zone = zone).first,
        )
        assertEquals("无法连接服务器 · 联网后自动重试", uploadStatusText(item, online = false, nowWallMs = NOW_WALL, zone = zone).first)
        assertEquals("无法连接服务器 · 即将重试", uploadStatusText(item, online = true, nowWallMs = retryAt, zone = zone).first)
    }

    @Test
    fun uploadedShowsServerFigures() {
        val item = syntheticItem(UploadStatus.UPLOADED)
        show(RecordUiState(RecordScreenState.Finished(FinishOutcome.Saved(item), item), online = true))
        compose.onNodeWithTag("record_saved_upload_status").assertTextContains("已上传到 RunNote")
        compose.onNodeWithText("服务端距离").assertIsDisplayed()
        compose.onNodeWithText("5.01 km").assertIsDisplayed()
    }

    @Test
    fun notEnoughPointsSavesNothing() {
        show(RecordUiState(RecordScreenState.Finished(FinishOutcome.NotEnoughPoints, null), online = true))
        compose.onNodeWithTag("record_not_saved").assertIsDisplayed()
    }

    @Test
    fun theQueueListsPendingFailedAndUploadedWithActions() {
        val failed = syntheticItem(UploadStatus.FAILED, error = "GPX 不含有效轨迹点", permanent = true, key = "00000002-0000-4000-8000-000000000000")
        val pending = syntheticItem(UploadStatus.PENDING, key = "00000003-0000-4000-8000-000000000000")
        val uploaded = syntheticItem(UploadStatus.UPLOADED, key = "00000004-0000-4000-8000-000000000000")
        show(preRun(readiness(), online = true, queue = listOf(failed, pending, uploaded)))
        compose.onNodeWithTag("record_queue_status_${failed.idempotencyKey}").performScrollTo().assertTextContains("上传失败：GPX 不含有效轨迹点")
        compose.onNodeWithTag("record_queue_status_${pending.idempotencyKey}").performScrollTo().assertTextContains("等待上传")
        compose.onNodeWithTag("record_queue_status_${uploaded.idempotencyKey}").performScrollTo().assertTextContains("已上传到 RunNote")
        compose.onNodeWithTag("record_queue_retry_${failed.idempotencyKey}").performScrollTo().performClick()
        compose.onNodeWithTag("record_queue_delete_${pending.idempotencyKey}").performScrollTo().performClick()
        compose.onNodeWithText("删除这条本机记录？").assertIsDisplayed()
        compose.onNodeWithTag("record_dialog_confirm").performClick()
        compose.onNodeWithTag("record_queue_retry_${uploaded.idempotencyKey}").assertDoesNotExist()
        assertEquals(listOf("retry:${failed.idempotencyKey}", "delete:${pending.idempotencyKey}"), calls)
    }

    @Test
    fun aForeignSessionIsNeverShown() {
        show(RecordUiState(RecordScreenState.ForeignSession, online = true))
        compose.onNodeWithTag("record_foreign_session").assertIsDisplayed()
        compose.onNodeWithTag("record_distance").assertDoesNotExist()
    }

    @Test
    fun stateMappingIsolatesAccountsAndCoversEveryPhase() {
        val r = readiness()
        val mine = syntheticSession(RecordingPhase.RECORDING)
        val theirs = mine.copy(accountKey = "acct-b")
        val myItem = syntheticItem(UploadStatus.PENDING)
        val theirItem = myItem.copy(idempotencyKey = "00000009-0000-4000-8000-000000000000", accountKey = "acct-b")
        val queue = UploadQueueState(ACCOUNT, listOf(myItem, theirItem))

        assertEquals(RecordScreenState.Loading, recordUiStateOf(RecordingSnapshot(), queue, ACCOUNT, r, GpsSignal.Unknown, true).screen)
        assertTrue(recordUiStateOf(RecordingSnapshot(loaded = true), queue, ACCOUNT, r, GpsSignal.Unknown, true).screen is RecordScreenState.PreRun)
        assertTrue(recordUiStateOf(RecordingSnapshot(true, mine), queue, ACCOUNT, r, GpsSignal.Unknown, true).screen is RecordScreenState.Active)
        assertEquals(
            RecordScreenState.ForeignSession,
            recordUiStateOf(RecordingSnapshot(true, theirs), queue, ACCOUNT, r, GpsSignal.Unknown, true).screen,
        )
        val mapped = recordUiStateOf(RecordingSnapshot(loaded = true), queue, ACCOUNT, r, GpsSignal.Unknown, true)
        assertEquals(listOf(myItem.idempotencyKey), mapped.queue.map { it.idempotencyKey })
        assertTrue(
            "a queue published for another account is not shown",
            recordUiStateOf(RecordingSnapshot(loaded = true), queue.copy(accountKey = "acct-b"), ACCOUNT, r, GpsSignal.Unknown, true).queue.isEmpty(),
        )
        val finished = recordUiStateOf(RecordingSnapshot(true, null, FinishOutcome.Saved(myItem)), queue, ACCOUNT, r, GpsSignal.Unknown, true)
        assertTrue(finished.screen is RecordScreenState.Finished)
        val foreignFinish = recordUiStateOf(RecordingSnapshot(true, null, FinishOutcome.Saved(theirItem)), queue, ACCOUNT, r, GpsSignal.Unknown, true)
        assertTrue(foreignFinish.screen is RecordScreenState.PreRun)

        assertNull(activeSessionFor(RecordingSnapshot(true, theirs), ACCOUNT))
        assertEquals(mine, activeSessionFor(RecordingSnapshot(true, mine), ACCOUNT))
    }

    @Test
    fun formattersAreStable() {
        assertEquals("0.00", formatKm(0.0))
        assertEquals("3.41", formatKm(3_419.9))
        assertEquals("42.19", formatKm(42_195.0))
        assertEquals("00:00", formatElapsed(-5))
        assertEquals("20:30", formatElapsed(1_230_999))
        assertEquals("1:02:03", formatElapsed(3_723_000))
        assertEquals("—", formatPace(60_000, 40.0))
        assertEquals("6'00\"", formatPace(1_800_000, 5_000.0))
        assertEquals("GPS ±6 m", gpsStatusLabel(GpsSignal.Fix(6.4f, 0)))
        assertEquals("GPS 信号弱 ±80 m", gpsStatusLabel(GpsSignal.Weak(80f)))
        assertEquals("正在搜索 GPS", gpsStatusLabel(GpsSignal.Searching))
    }
}
