package com.tingchieh.runnote.healthsync

import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.health.SleepDaySummary
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToLong

/**
 * One `HealthDailySummaryInput`: only the approved daily aggregate fields, never samples, routes or
 * exercise sessions. Built in memory from readings already on screen, sent once when the owner
 * asks, and not kept anywhere on the device.
 */
data class HealthDailyAggregate(
    val date: LocalDate,
    val timezone: String,
    val steps: Long? = null,
    val distanceM: BigDecimal? = null,
    val activeCaloriesKcal: Long? = null,
    val avgHeartRateBpm: Long? = null,
    val minHeartRateBpm: Long? = null,
    val maxHeartRateBpm: Long? = null,
    val restingHeartRateBpm: Long? = null,
    val sleepMinutes: Long? = null,
    val sleepAwakeMinutes: Long? = null,
    val sleepAwakeInBedMinutes: Long? = null,
    val sleepLightMinutes: Long? = null,
    val sleepDeepMinutes: Long? = null,
    val sleepRemMinutes: Long? = null,
    val hrvRmssdMs: BigDecimal? = null,
    val oxygenSaturationPct: BigDecimal? = null,
    val vo2MaxMlKgMin: BigDecimal? = null,
    val weightKg: BigDecimal? = null,
    val bodyFatPct: BigDecimal? = null,
) {
    /** Wire names in the server's `METRIC_FIELDS` order; absent values are left out, not sent as null. */
    fun fields(): List<Pair<String, Number>> = listOfNotNull(
        steps?.let { "steps" to it },
        distanceM?.let { "distance_m" to it },
        activeCaloriesKcal?.let { "active_calories_kcal" to it },
        avgHeartRateBpm?.let { "avg_heart_rate_bpm" to it },
        minHeartRateBpm?.let { "min_heart_rate_bpm" to it },
        maxHeartRateBpm?.let { "max_heart_rate_bpm" to it },
        restingHeartRateBpm?.let { "resting_heart_rate_bpm" to it },
        sleepMinutes?.let { "sleep_minutes" to it },
        sleepAwakeMinutes?.let { "sleep_awake_minutes" to it },
        sleepAwakeInBedMinutes?.let { "sleep_awake_in_bed_minutes" to it },
        sleepLightMinutes?.let { "sleep_light_minutes" to it },
        sleepDeepMinutes?.let { "sleep_deep_minutes" to it },
        sleepRemMinutes?.let { "sleep_rem_minutes" to it },
        hrvRmssdMs?.let { "hrv_rmssd_ms" to it },
        oxygenSaturationPct?.let { "oxygen_saturation_pct" to it },
        vo2MaxMlKgMin?.let { "vo2_max_ml_kg_min" to it },
        weightKg?.let { "weight_kg" to it },
        bodyFatPct?.let { "body_fat_pct" to it },
    )

    fun toJson(): JsonObject = buildJsonObject {
        put("summary_date", JsonPrimitive(date.toString()))
        put("timezone", JsonPrimitive(timezone))
        fields().forEach { (name, value) -> put(name, JsonPrimitive(value)) }
    }

    companion object {
        private const val DAY_MINUTES = 1_440L

        /**
         * The server stores the day window under an IANA name; a raw offset such as "GMT+08:00" is
         * not one and would be rejected, so such a device zone cannot upload.
         */
        fun uploadTimezone(zone: ZoneId): String? =
            zone.id.takeIf { zone !is ZoneOffset && it in ZoneId.getAvailableZoneIds() }

        /**
         * Same plausibility filters and rounding as the Capacitor client (HealthConnectPolicy), so the
         * two apps store the same numbers for the same day. Null when nothing is left to upload.
         */
        fun from(
            date: LocalDate,
            timezone: String,
            readings: Collection<HealthReading>,
        ): HealthDailyAggregate? {
            var aggregate = HealthDailyAggregate(date = date, timezone = timezone)
            for (reading in readings) {
                aggregate = when (reading) {
                    is HealthReading.Steps -> aggregate.copy(steps = reading.count.takeIf { it in 1 until 1_000_000_000 })
                    is HealthReading.Distance -> aggregate.copy(
                        distanceM = reading.meters.takeIf { it.isFinite() && it > 0 && it < 1e9 }?.let { round(it, 1) },
                    )
                    is HealthReading.ActiveCalories -> aggregate.copy(
                        activeCaloriesKcal = reading.kcal.takeIf { it.isFinite() && it > 0 && it < 1e9 }?.roundToLong(),
                    )
                    is HealthReading.HeartRate -> withHeartRate(aggregate, reading)
                    is HealthReading.RestingHeartRate -> aggregate.copy(
                        restingHeartRateBpm = reading.bpm.takeIf { it in 20L..220L },
                    )
                    is HealthReading.Sleep -> withSleep(aggregate, reading.summary)
                    is HealthReading.HeartRateVariability -> aggregate.copy(
                        hrvRmssdMs = reading.rmssdMs.inRange(1.0, 500.0)?.let { round(it, 2) },
                    )
                    is HealthReading.OxygenSaturation -> aggregate.copy(
                        oxygenSaturationPct = reading.percent.inRange(50.0, 100.0)?.let { round(it, 2) },
                    )
                    is HealthReading.Vo2Max -> aggregate.copy(
                        vo2MaxMlKgMin = reading.mlKgMin.inRange(10.0, 120.0)?.let { round(it, 2) },
                    )
                    is HealthReading.Weight -> aggregate.copy(
                        weightKg = reading.kilograms.inRange(20.0, 300.0)?.let { round(it, 2) },
                    )
                    is HealthReading.BodyFat -> aggregate.copy(
                        bodyFatPct = reading.percent.inRange(1.0, 80.0)?.let { round(it, 2) },
                    )
                    // Session lists are not a daily aggregate field.
                    is HealthReading.Exercise -> aggregate
                }
            }
            return aggregate.takeIf { it.fields().isNotEmpty() }
        }

        private fun withHeartRate(aggregate: HealthDailyAggregate, reading: HealthReading.HeartRate): HealthDailyAggregate {
            val plausible = 20L..260L
            val avg = reading.average.takeIf { it in plausible }
            var min = reading.minimum?.takeIf { it in plausible }
            var max = reading.maximum?.takeIf { it in plausible }
            if (min != null && avg != null && min > avg) min = avg
            if (max != null && avg != null && max < avg) max = avg
            if (min != null && max != null && min > max) {
                min = null
                max = null
            }
            return aggregate.copy(avgHeartRateBpm = avg, minHeartRateBpm = min, maxHeartRateBpm = max)
        }

        private fun withSleep(aggregate: HealthDailyAggregate, sleep: SleepDaySummary): HealthDailyAggregate {
            val stages = sleep.stages
            return aggregate.copy(
                sleepMinutes = sleep.asleepMinutes.takeIf { it > 0 }?.coerceAtMost(DAY_MINUTES),
                sleepAwakeMinutes = stages?.let { (it.awake - it.awakeInBed).coerceIn(0, DAY_MINUTES) },
                sleepAwakeInBedMinutes = stages?.awakeInBed?.coerceIn(0, DAY_MINUTES),
                sleepLightMinutes = stages?.light?.coerceIn(0, DAY_MINUTES),
                sleepDeepMinutes = stages?.deep?.coerceIn(0, DAY_MINUTES),
                sleepRemMinutes = stages?.rem?.coerceIn(0, DAY_MINUTES),
            )
        }

        private fun Double.inRange(min: Double, max: Double): Double? = takeIf { it.isFinite() && it in min..max }

        private fun round(value: Double, places: Int): BigDecimal =
            BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP)
    }
}
