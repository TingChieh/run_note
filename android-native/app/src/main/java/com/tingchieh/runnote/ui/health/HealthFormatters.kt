package com.tingchieh.runnote.ui.health

import com.tingchieh.runnote.data.CompanionFormatters
import com.tingchieh.runnote.health.HealthReading
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One headline value plus optional supporting ledger lines for a reading. */
data class HealthText(val value: String, val details: List<Pair<String, String>> = emptyList())

private val DATE_LABEL = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)

fun healthDateLabel(date: LocalDate, today: LocalDate): String {
    val base = DATE_LABEL.format(date)
    return when (date) {
        today -> "$base · 今天"
        today.minusDays(1) -> "$base · 昨天"
        else -> base
    }
}

fun formatReading(reading: HealthReading, zone: ZoneId): HealthText = when (reading) {
    is HealthReading.Steps -> HealthText("${reading.count} 步")
    is HealthReading.Distance -> HealthText(CompanionFormatters.formatDistanceKm(reading.meters))
    is HealthReading.ActiveCalories -> HealthText(decimal(reading.kcal, 0) + " kcal")
    is HealthReading.HeartRate -> HealthText(
        "平均 ${reading.average} bpm",
        buildList {
            if (reading.minimum != null && reading.maximum != null) {
                add("范围" to "${reading.minimum}–${reading.maximum} bpm")
            }
        },
    )
    is HealthReading.RestingHeartRate -> HealthText("${reading.bpm} bpm")
    is HealthReading.Sleep -> {
        val sleep = reading.summary
        HealthText(
            duration(sleep.asleepMinutes),
            buildList {
                add("入睡–醒来" to "${clockTime(sleep.bedtime, zone)}–${clockTime(sleep.wakeTime, zone)}")
                add("卧床" to duration(sleep.inBedMinutes))
                sleep.nightWakeups?.let { add("夜醒" to "$it 次") }
                sleep.stages?.let {
                    add("深睡 / REM" to "${duration(it.deep)} / ${duration(it.rem)}")
                    add("浅睡 / 清醒" to "${duration(it.light)} / ${duration(it.awake)}")
                }
            },
        )
    }
    is HealthReading.Exercise -> HealthText(
        "${reading.sessions.size} 条",
        reading.sessions.map { it.kind.label to duration(it.minutes) },
    )
    is HealthReading.HeartRateVariability -> HealthText(decimal(reading.rmssdMs, 1) + " ms")
    is HealthReading.OxygenSaturation -> HealthText(decimal(reading.percent, 1) + " %")
    is HealthReading.Vo2Max -> HealthText(decimal(reading.mlKgMin, 1) + " ml/kg/min")
    is HealthReading.Weight -> HealthText(decimal(reading.kilograms, 1) + " kg")
    is HealthReading.BodyFat -> HealthText(decimal(reading.percent, 1) + " %")
}

private fun decimal(value: Double, places: Int): String = String.format(Locale.US, "%.${places}f", value)

private fun duration(minutes: Long): String =
    if (minutes >= 60) "${minutes / 60} 小时 ${minutes % 60} 分" else "$minutes 分"

private fun clockTime(instant: Instant, zone: ZoneId): String =
    DateTimeFormatter.ofPattern("HH:mm", Locale.US).format(instant.atZone(zone))
