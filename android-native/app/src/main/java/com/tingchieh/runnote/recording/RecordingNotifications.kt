package com.tingchieh.runnote.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.tingchieh.runnote.MainActivity
import com.tingchieh.runnote.R
import com.tingchieh.runnote.ui.recording.formatElapsed
import com.tingchieh.runnote.ui.recording.formatKm
import com.tingchieh.runnote.ui.recording.gpsStatusLabel

/**
 * The persistent foreground-service notification: what is being recorded, and pause/resume.
 *
 * Distance, time and GPS state are private: on a secure lock screen the system shows only
 * [publicVersion], which says that RunNote is recording and nothing else (no distance, time,
 * route or account).
 */
object RecordingNotifications {
    const val CHANNEL_ID = "recording"
    const val NOTIFICATION_ID = 4101

    /** The only text a locked screen may show. */
    const val PUBLIC_TITLE = "RunNote 跑步记录中"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, "运动记录", NotificationManager.IMPORTANCE_LOW).apply {
            description = "记录跑步时显示用时、距离和 GPS 状态"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    fun build(
        context: Context,
        session: RecordingSession?,
        gps: GpsSignal,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_rn_route)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
        if (session == null) {
            return builder.setContentTitle("RunNote 运动记录").setContentText("正在准备…").build()
        }
        val elapsed = session.elapsedMs(nowElapsedMs)
        val distance = formatKm(session.distanceM)
        return when (session.phase) {
            RecordingPhase.RECORDING -> builder
                .setContentTitle("记录中 · $distance km")
                .setContentText(gpsStatusLabel(gps))
                .setUsesChronometer(true)
                .setShowWhen(true)
                .setWhen(nowWallMs - elapsed)
                .addAction(0, "暂停", serviceAction(context, RecordingService.ACTION_PAUSE))
                .build()
            else -> builder
                .setContentTitle("已暂停 · $distance km")
                .setContentText("用时 ${formatElapsed(elapsed)}")
                .setShowWhen(false)
                .apply {
                    // At the segment limit the run can only be finished, which happens in the app; a
                    // parked run waits for its own account to sign in.
                    if (!session.segmentLimitReached && !session.isParked) addAction(0, "继续", serviceAction(context, RecordingService.ACTION_RESUME))
                }
                .build()
        }
    }

    /** The redacted lock-screen form: a fixed title, no figures, no chronometer, no actions. */
    fun publicVersion(context: Context): Notification = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_rn_route)
        .setContentTitle(PUBLIC_TITLE)
        .setCategory(NotificationCompat.CATEGORY_WORKOUT)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setShowWhen(false)
        .setOngoing(true)
        .setSilent(true)
        .build()

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_RECORDING)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun serviceAction(context: Context, action: String): PendingIntent = PendingIntent.getService(
        context,
        action.hashCode(),
        Intent(context, RecordingService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
