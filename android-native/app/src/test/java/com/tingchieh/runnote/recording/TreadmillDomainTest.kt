package com.tingchieh.runnote.recording

import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class TreadmillDomainTest {

    @Test
    fun stateMachineIntegratesPiecewiseSpeedAndHandlesPauseResume() {
        var session = TreadmillStateMachine.start(
            sessionId = "s1",
            accountKey = "acc-a",
            timezone = "Asia/Shanghai",
            nowWallMs = 1_000_000L,
            nowElapsedMs = 10_000L,
            initialSpeedKmh = 6.0, // 100 m/min
            initialInclinePct = 1.0,
        )
        // Run 6 minutes at 6.0 km/h -> 600 m
        session = TreadmillStateMachine.updateSpeed(session, 12.0, 1_360_000L, 370_000L)
        assertEquals(360_000L, session.accumulatedActiveMs)
        assertEquals(600.0, session.accumulatedEstimatedDistanceM, 0.01)

        // Run 3 minutes at 12.0 km/h -> +600 m = 1200 m
        assertEquals(540_000L, session.elapsedMs(550_000L))
        assertEquals(1200.0, session.estimatedDistanceM(550_000L)!!, 0.01)

        // Pause for 2 minutes (must not accumulate)
        session = TreadmillStateMachine.pause(session, 1_540_000L, 550_000L)
        assertEquals(TreadmillPhase.PAUSED, session.phase)
        assertEquals(540_000L, session.elapsedMs(670_000L))
        assertEquals(1200.0, session.estimatedDistanceM(670_000L)!!, 0.01)

        // Resume for 1 minute at 12.0 km/h -> +200 m = 1400 m
        session = TreadmillStateMachine.resume(session, 1_660_000L, 670_000L)
        assertEquals(600_000L, session.elapsedMs(730_000L))
        assertEquals(1400.0, session.estimatedDistanceM(730_000L)!!, 0.01)
    }

    @Test
    fun withoutSpeedEstimatedDistanceRemainsNull() {
        val session = TreadmillStateMachine.start(
            sessionId = "s2",
            accountKey = "acc-a",
            timezone = "Asia/Shanghai",
            nowWallMs = 1_000L,
            nowElapsedMs = 100L,
        )
        assertNull(session.estimatedDistanceM(60_100L))
    }

    @Test
    fun recoverFoldsNormalBackgroundGapAndParksLongGap() {
        val started = TreadmillStateMachine.start(
            sessionId = "s3",
            accountKey = "acc-a",
            timezone = "Asia/Shanghai",
            nowWallMs = 10_000L,
            nowElapsedMs = 500L,
            initialSpeedKmh = 9.0, // 150 m/min
        )
        val seamless = TreadmillStateMachine.recover(started, nowWallMs = 10_000L + 600_000L, nowElapsedMs = 50L)
        assertEquals(TreadmillPhase.RECORDING, seamless.phase)
        assertEquals(600_000L, seamless.accumulatedActiveMs)
        assertEquals(1500.0, seamless.accumulatedEstimatedDistanceM, 0.01)

        val parked = TreadmillStateMachine.recover(
            started,
            nowWallMs = 10_000L + TreadmillStateMachine.MAX_SEAMLESS_RECOVERY_MS + 10_000L,
            nowElapsedMs = 99L,
        )
        assertEquals(TreadmillPhase.RECOVERED, parked.phase)
        assertEquals(0L, parked.accumulatedActiveMs)
    }

    @Test
    fun fileStorePersistsAtomicallyAndIsolatesAccounts() {
        val dir = kotlin.io.path.createTempDirectory("treadmill-store-test").toFile()
        try {
            val file = File(dir, "state.json")
            val store = FileTreadmillStore(file)
            val sA = TreadmillStateMachine.start("sa", "acc-a", "Asia/Shanghai", 1000L, 100L, 10.0, 1.5)
            store.saveSession(sA)
            store.savePrefs("acc-a", TreadmillPrefs(lastSpeedKmh = 10.0, lastInclinePct = 1.5, lastShoeId = "shoe-1"))
            val draft = ManualActivityDraft(
                idempotencyKey = UUID.randomUUID().toString(),
                accountKey = "acc-a",
                timezone = "Asia/Shanghai",
                distanceM = 5000.0,
                timerSeconds = 1800.0,
                activityDate = "2026-12-15",
            )
            store.upsertQueueItem(TreadmillUploadItem(draft.idempotencyKey, "acc-a", draft, UploadStatus.UPLOADING, createdAtMs = 1L, updatedAtMs = 1L))

            val reopened = FileTreadmillStore(file)
            assertNotNull(reopened.loadSession("acc-a"))
            assertNull(reopened.loadSession("acc-b"))
            assertEquals("shoe-1", reopened.loadPrefs("acc-a").lastShoeId)
            reopened.resetInterruptedUploads()
            assertEquals(UploadStatus.PENDING, reopened.queue("acc-a").single().status)
            assertTrue(reopened.queue("acc-b").isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun uploadApiSerializesPayloadAndMapsErrors() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val api = OkHttpTreadmillUploadApi()
            val key = UUID.randomUUID().toString()
            val ownerId = UUID.randomUUID().toString()
            val createdId = UUID.randomUUID().toString()
            val draft = ManualActivityDraft(
                idempotencyKey = key,
                accountKey = "acc-a",
                timezone = "Asia/Shanghai",
                title = "午后跑步机",
                distanceM = 5240.0,
                timerSeconds = 1694.0,
                elapsedSeconds = 1710.0,
                activityDate = "2026-12-15",
                category = "跑步机",
                inclinePct = 1.0,
            )
            server.enqueue(
                MockResponse().setResponseCode(201).setBody(
                    """{"data":{"id":"$createdId","distance_m":"5240.000","timer_seconds":"1694.000"},"error":null,"meta":{"request_id":"r1"}}""",
                ),
            )
            val result = api.createManualActivity(server.url("/").toString(), "tok", ownerId, draft)
            assertEquals(createdId, result.activityId)
            assertEquals(5240.0, result.distanceM!!, 0.001)
            assertEquals(1694.0, result.elapsedSeconds!!, 0.001)
            assertFalse(result.replayed)

            val recorded = server.takeRequest()
            assertEquals("/api/v1/activities", recorded.path)
            assertEquals("Bearer tok", recorded.getHeader("Authorization"))
            assertEquals(key, recorded.getHeader("Idempotency-Key"))
            val body = api.buildBody(draft, ownerId)
            assertEquals(ownerId, body["expected_owner_id"]!!.jsonPrimitive.content)
            assertEquals("treadmill", body["mode"]!!.jsonPrimitive.content)

            val err405 = api.mapError(405, null, null) as RecordingUploadException.Rejected
            assertEquals("SERVER_UNSUPPORTED", err405.code)
        } finally {
            server.shutdown()
        }
    }
}
