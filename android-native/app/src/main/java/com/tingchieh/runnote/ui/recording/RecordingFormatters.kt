package com.tingchieh.runnote.ui.recording

import com.tingchieh.runnote.recording.GpsSignal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** "3.42": kilometres, two decimals, truncated so the number never runs ahead of the track. */
fun formatKm(distanceM: Double): String {
    if (!distanceM.isFinite() || distanceM <= 0) return "0.00"
    val hundredths = (distanceM / 10).toLong()
    return String.format(Locale.ROOT, "%d.%02d", hundredths / 100, hundredths % 100)
}

/** "05:07" under an hour, "1:02:03" after. */
fun formatElapsed(elapsedMs: Long): String {
    val total = (elapsedMs.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", m, s)
    }
}

/** "5'30\"" per km; "—" until there is enough distance to mean anything. */
fun formatPace(elapsedMs: Long, distanceM: Double): String {
    if (distanceM < MIN_PACE_DISTANCE_M || elapsedMs <= 0) return "—"
    val secondsPerKm = (elapsedMs / 1000.0 / (distanceM / 1000.0)).roundToLong()
    if (secondsPerKm <= 0 || secondsPerKm > 3_600) return "—"
    return String.format(Locale.ROOT, "%d'%02d\"", secondsPerKm / 60, secondsPerKm % 60)
}

fun gpsStatusLabel(signal: GpsSignal): String = when (signal) {
    GpsSignal.Unknown -> "GPS 未开启"
    GpsSignal.LocationDisabled -> "定位服务已关闭"
    GpsSignal.Searching -> "正在搜索 GPS"
    is GpsSignal.Fix -> signal.accuracyM?.let { "GPS ±${it.roundToInt()} m" } ?: "GPS 已定位"
    is GpsSignal.Weak -> signal.accuracyM?.let { "GPS 信号弱 ±${it.roundToInt()} m" } ?: "GPS 信号弱"
}

fun formatClock(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    CLOCK.format(Instant.ofEpochMilli(epochMs).atZone(zone))

fun formatDayTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    DAY_TIME.format(Instant.ofEpochMilli(epochMs).atZone(zone))

private const val MIN_PACE_DISTANCE_M = 50.0
private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
private val DAY_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT)
