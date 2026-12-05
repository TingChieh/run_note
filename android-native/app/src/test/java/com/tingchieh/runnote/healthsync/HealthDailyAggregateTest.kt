package com.tingchieh.runnote.healthsync

import com.tingchieh.runnote.health.ExerciseEntry
import com.tingchieh.runnote.health.ExerciseKind
import com.tingchieh.runnote.health.HealthPolicy
import com.tingchieh.runnote.health.HealthReading
import com.tingchieh.runnote.health.SleepDaySummary
import com.tingchieh.runnote.health.SleepSessionInput
import com.tingchieh.runnote.health.SleepStageInput
import com.tingchieh.runnote.health.SleepStageMinutes
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class HealthDailyAggregateTest {

    private val day = LocalDate.parse("2026-12-03")

    private val sleep = HealthReading.Sleep(
        SleepDaySummary(
            bedtime = Instant.parse("2026-12-02T15:10:00Z"),
            wakeTime = Instant.parse("2026-12-02T22:40:00Z"),
            inBedMinutes = 450,
            asleepMinutes = 412,
            stages = SleepStageMinutes(awake = 38, light = 210, deep = 92, rem = 110, awakeInBed = 8),
        ),
    )

    @Test
    fun mapsEverySupportedReadingToTheServerFieldNames() {
        val aggregate = HealthDailyAggregate.from(
            day,
            "Asia/Shanghai",
            listOf(
                HealthReading.Steps(8_432),
                HealthReading.Distance(6_123.456),
                HealthReading.ActiveCalories(312.6),
                HealthReading.HeartRate(72, 51, 158),
                HealthReading.RestingHeartRate(54),
                sleep,
                HealthReading.HeartRateVariability(48.456),
                HealthReading.OxygenSaturation(97.125),
                HealthReading.Vo2Max(49.994),
                HealthReading.Weight(64.255),
                HealthReading.BodyFat(18.4),
                HealthReading.Exercise(listOf(ExerciseEntry(ExerciseKind.RUNNING, 40))),
            ),
        )!!

        val json = aggregate.toJson()
        assertEquals(
            listOf(
                "summary_date", "timezone", "steps", "distance_m", "active_calories_kcal",
                "avg_heart_rate_bpm", "min_heart_rate_bpm", "max_heart_rate_bpm", "resting_heart_rate_bpm",
                "sleep_minutes", "sleep_awake_minutes", "sleep_awake_in_bed_minutes", "sleep_light_minutes",
                "sleep_deep_minutes", "sleep_rem_minutes", "hrv_rmssd_ms", "oxygen_saturation_pct",
                "vo2_max_ml_kg_min", "weight_kg", "body_fat_pct",
            ),
            json.keys.toList(),
        )
        assertEquals(JsonPrimitive("2026-12-03"), json["summary_date"])
        assertEquals("8432", json.num("steps"))
        assertEquals("6123.5", json.num("distance_m"))
        assertEquals("313", json.num("active_calories_kcal"))
        assertEquals("72", json.num("avg_heart_rate_bpm"))
        assertEquals("51", json.num("min_heart_rate_bpm"))
        assertEquals("158", json.num("max_heart_rate_bpm"))
        assertEquals("54", json.num("resting_heart_rate_bpm"))
        assertEquals("412", json.num("sleep_minutes"))
        // "awake" counts every awake stage; the in-bed part is its own field, so it is not counted twice.
        assertEquals("30", json.num("sleep_awake_minutes"))
        assertEquals("8", json.num("sleep_awake_in_bed_minutes"))
        assertEquals("210", json.num("sleep_light_minutes"))
        assertEquals("92", json.num("sleep_deep_minutes"))
        assertEquals("110", json.num("sleep_rem_minutes"))
        assertEquals("48.46", json.num("hrv_rmssd_ms"))
        assertEquals("97.13", json.num("oxygen_saturation_pct"))
        assertEquals("49.99", json.num("vo2_max_ml_kg_min"))
        assertEquals("64.26", json.num("weight_kg"))
        assertEquals("18.40", json.num("body_fat_pct"))
    }

    private fun kotlinx.serialization.json.JsonObject.num(key: String): String {
        val primitive = this[key] as JsonPrimitive
        check(!primitive.isString) { "$key must be a JSON number" }
        return primitive.content
    }

    @Test
    fun implausibleValuesAreDroppedLikeTheCapacitorClient() {
        val aggregate = HealthDailyAggregate.from(
            day,
            "UTC",
            listOf(
                HealthReading.Steps(0),
                HealthReading.Distance(Double.NaN),
                HealthReading.HeartRate(300, 10, 400),
                HealthReading.RestingHeartRate(230),
                HealthReading.OxygenSaturation(40.0),
                HealthReading.Weight(500.0),
                HealthReading.BodyFat(0.5),
                HealthReading.Vo2Max(5.0),
                HealthReading.HeartRateVariability(800.0),
            ),
        )
        assertNull("nothing plausible left, nothing to upload", aggregate)
    }

    @Test
    fun heartRateOrderIsRepairedOrDroppedSoTheServerAcceptsIt() {
        val clamped = HealthDailyAggregate.from(day, "UTC", listOf(HealthReading.HeartRate(70, 80, 60)))!!
        assertEquals(70L, clamped.minHeartRateBpm)
        assertEquals(70L, clamped.maxHeartRateBpm)
        val noRange = HealthDailyAggregate.from(day, "UTC", listOf(HealthReading.HeartRate(70, null, null)))!!
        assertEquals(listOf("avg_heart_rate_bpm" to 70L), noRange.fields())
    }

    @Test
    fun sleepWithoutStagesSendsOnlyTheDuration() {
        val plain = HealthReading.Sleep(sleep.summary.copy(stages = null))
        val aggregate = HealthDailyAggregate.from(day, "UTC", listOf(plain))!!
        assertEquals(listOf("sleep_minutes" to 412L), aggregate.fields())
    }

    @Test
    fun onlyIanaZonesCanUpload() {
        assertEquals("Asia/Shanghai", HealthDailyAggregate.uploadTimezone(ZoneId.of("Asia/Shanghai")))
        assertEquals("UTC", HealthDailyAggregate.uploadTimezone(ZoneId.of("UTC")))
        assertNull(HealthDailyAggregate.uploadTimezone(ZoneOffset.ofHours(8)))
        assertNull(HealthDailyAggregate.uploadTimezone(ZoneId.of("GMT+08:00")))
    }

    @Test
    fun awakeInBedIsTrackedSeparatelyBySleepPolicy() {
        val start = Instant.parse("2026-12-02T15:00:00Z")
        val session = SleepSessionInput(
            start = start,
            end = start.plusSeconds(8 * 3600),
            stages = listOf(
                SleepStageInput(start, start.plusSeconds(600), androidx.health.connect.client.records.SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED),
                SleepStageInput(start.plusSeconds(600), start.plusSeconds(900), androidx.health.connect.client.records.SleepSessionRecord.STAGE_TYPE_AWAKE),
                SleepStageInput(start.plusSeconds(900), start.plusSeconds(8 * 3600), androidx.health.connect.client.records.SleepSessionRecord.STAGE_TYPE_LIGHT),
            ),
        )
        val stages = HealthPolicy.summarizeSleep(session).stages!!
        assertEquals(15L, stages.awake)
        assertEquals(10L, stages.awakeInBed)
    }
}
