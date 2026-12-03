package com.tingchieh.runnote.recording

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lock-screen privacy: distance, time and GPS state never appear in the public form. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingNotificationsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = 1_796_000_000_000L

    private fun session(phase: RecordingPhase, segment: Int = 0) =
        RecordingStateMachine.start("00000001-0000-4000-8000-000000000000", "acct-a", "Asia/Shanghai", now - 754_000, 0).copy(
            phase = phase,
            distanceM = 3_420.0,
            pointCount = 412,
            segment = segment,
            lastPoint = TrackPoint(411, segment, 31.25, 121.47, now - 2_000, 5f, null),
            accumulatedActiveMs = 754_000,
            activeSinceElapsedMs = null,
            activeSinceWallMs = null,
        )

    private fun Notification.allText(): String = buildString {
        for (key in extras.keySet()) {
            @Suppress("DEPRECATION")
            val value = extras.get(key)
            if (value is CharSequence || value is Array<*>) append(key).append('=').append(value.toString()).append('\n')
        }
        tickerText?.let { append(it) }
    }

    @Test
    fun theChannelIsPrivateOnTheLockScreen() {
        RecordingNotifications.ensureChannel(context)
        val channel = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(RecordingNotifications.CHANNEL_ID)
        assertEquals(Notification.VISIBILITY_PRIVATE, channel.lockscreenVisibility)
    }

    @Test
    fun everyStateIsPrivateWithARedactedPublicVersion() {
        val cases = listOf(
            null,
            session(RecordingPhase.RECORDING),
            session(RecordingPhase.PAUSED),
            session(RecordingPhase.RECOVERED),
        )
        for (session in cases) {
            val full = RecordingNotifications.build(context, session, GpsSignal.Fix(6f, 300), now, 10_000)
            assertEquals("${session?.phase}", Notification.VISIBILITY_PRIVATE, full.visibility)

            assertNotNull("${session?.phase} has a public version", full.publicVersion)
            val public = full.publicVersion
            assertEquals(Notification.VISIBILITY_PUBLIC, public.visibility)
            assertEquals(RecordingNotifications.PUBLIC_TITLE, public.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertNull("no detail line", public.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertNull("no sub text", public.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
            assertNull("no big text", public.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
            assertFalse("no chronometer", public.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertFalse("no time", public.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
            assertTrue("no actions", public.actions.isNullOrEmpty())
            assertNull("nothing nested", public.publicVersion)

            val text = public.allText()
            assertFalse("no distance: $text", text.contains("km") || text.contains("3.42"))
            assertFalse("no GPS state: $text", text.contains("GPS") || text.contains("±"))
            assertFalse("no time: $text", text.contains("12:34") || text.contains("用时"))
            assertFalse("no account: $text", text.contains("acct"))
            val visible = listOf(
                Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT,
                Notification.EXTRA_INFO_TEXT, Notification.EXTRA_SUMMARY_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT_LINES,
            ).filter { public.extras.containsKey(it) && public.extras.getCharSequence(it) != null }
            assertEquals("only the fixed title is shown", listOf(Notification.EXTRA_TITLE), visible)
        }
    }

    @Test
    fun thePrivateFormStillCarriesTheDetailsForAnUnlockedDevice() {
        val recording = RecordingNotifications.build(context, session(RecordingPhase.RECORDING), GpsSignal.Fix(6f, 300), now, 10_000)
        assertTrue(recording.extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("3.42 km"))
        assertTrue(recording.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals("暂停", recording.actions.single().title.toString())

        val paused = RecordingNotifications.build(context, session(RecordingPhase.PAUSED), GpsSignal.Unknown, now, 10_000)
        assertTrue(paused.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("12:34"))
        assertEquals("继续", paused.actions.single().title.toString())
    }

    @Test
    fun aParkedRunOffersNoResume() {
        val parked = RecordingStateMachine.park(session(RecordingPhase.PAUSED), now, 10_000)
        assertTrue(parked.isParked)
        val notification = RecordingNotifications.build(context, parked, GpsSignal.Unknown, now, 10_000)
        assertTrue(notification.actions.isNullOrEmpty())
    }

    @Test
    fun atTheSegmentLimitThePausedNotificationOffersNoResume() {
        val limit = session(RecordingPhase.PAUSED, segment = RecordingStateMachine.MAX_SEGMENTS - 1)
        assertTrue(limit.segmentLimitReached)
        val paused = RecordingNotifications.build(context, limit, GpsSignal.Unknown, now, 10_000)
        assertTrue(paused.actions.isNullOrEmpty())
    }
}
