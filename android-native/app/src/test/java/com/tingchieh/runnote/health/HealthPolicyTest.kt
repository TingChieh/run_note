package com.tingchieh.runnote.health

import androidx.health.connect.client.records.SleepSessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class HealthPolicyTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private fun at(local: String): Instant = java.time.LocalDateTime.parse(local).atZone(zone).toInstant()

    @Test
    fun dayWindowIsClippedToNow() {
        val now = at("2026-12-03T10:00:00")
        val today = HealthPolicy.dayWindow(LocalDate.parse("2026-12-03"), zone, now)
        assertEquals(at("2026-12-03T00:00:00"), today.start)
        assertEquals(now, today.end)
        val yesterday = HealthPolicy.dayWindow(LocalDate.parse("2026-12-02"), zone, now)
        assertEquals(at("2026-12-03T00:00:00"), yesterday.end)
    }

    @Test
    fun sleepBelongsToTheDayItEndsAndStagesAreSummed() {
        val night = SleepSessionInput(
            start = at("2026-12-02T23:00:00"),
            end = at("2026-12-03T07:00:00"),
            stages = listOf(
                SleepStageInput(at("2026-12-02T23:00:00"), at("2026-12-03T01:00:00"), SleepSessionRecord.STAGE_TYPE_LIGHT),
                SleepStageInput(at("2026-12-03T01:00:00"), at("2026-12-03T03:00:00"), SleepSessionRecord.STAGE_TYPE_DEEP),
                SleepStageInput(at("2026-12-03T03:00:00"), at("2026-12-03T04:00:00"), SleepSessionRecord.STAGE_TYPE_AWAKE),
                SleepStageInput(at("2026-12-03T04:00:00"), at("2026-12-03T07:00:00"), SleepSessionRecord.STAGE_TYPE_REM),
            ),
        )
        assertNull(HealthPolicy.sleepForDay(listOf(night), LocalDate.parse("2026-12-02"), zone))
        val summary = HealthPolicy.sleepForDay(listOf(night), LocalDate.parse("2026-12-03"), zone)!!
        assertEquals(480, summary.inBedMinutes)
        assertEquals(420, summary.asleepMinutes)
        assertEquals(SleepStageMinutes(awake = 60, light = 120, deep = 120, rem = 180), summary.stages)
        assertEquals(1, summary.nightWakeups)
        assertNotNull(summary.estimatedQuality)
    }

    @Test
    fun midSleepWakeupsExcludePreSleepAndMorningAwakeAndMergeConsecutiveSegments() {
        val night = SleepSessionInput(
            start = at("2026-12-02T23:00:00"),
            end = at("2026-12-03T07:00:00"),
            stages = listOf(
                // Pre-sleep latency: must not count as a mid-sleep wakeup.
                SleepStageInput(at("2026-12-02T23:00:00"), at("2026-12-02T23:20:00"), SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED),
                SleepStageInput(at("2026-12-02T23:20:00"), at("2026-12-03T01:00:00"), SleepSessionRecord.STAGE_TYPE_LIGHT),
                // Micro-glitch (30s): ignored.
                SleepStageInput(at("2026-12-03T01:00:00"), at("2026-12-03T01:00:30"), SleepSessionRecord.STAGE_TYPE_AWAKE),
                SleepStageInput(at("2026-12-03T01:00:30"), at("2026-12-03T02:30:00"), SleepSessionRecord.STAGE_TYPE_DEEP),
                // Wakeup #1: single 5-minute awake block.
                SleepStageInput(at("2026-12-03T02:30:00"), at("2026-12-03T02:35:00"), SleepSessionRecord.STAGE_TYPE_AWAKE),
                SleepStageInput(at("2026-12-03T02:35:00"), at("2026-12-03T04:10:00"), SleepSessionRecord.STAGE_TYPE_LIGHT),
                // Wakeup #2: bathroom trip (awake in bed -> out of bed -> awake in bed) merges into 1 episode.
                SleepStageInput(at("2026-12-03T04:10:00"), at("2026-12-03T04:12:00"), SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED),
                SleepStageInput(at("2026-12-03T04:12:00"), at("2026-12-03T04:16:00"), SleepSessionRecord.STAGE_TYPE_OUT_OF_BED),
                SleepStageInput(at("2026-12-03T04:16:00"), at("2026-12-03T04:18:00"), SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED),
                SleepStageInput(at("2026-12-03T04:18:00"), at("2026-12-03T06:40:00"), SleepSessionRecord.STAGE_TYPE_REM),
                // Morning wake-up: must not count as a mid-sleep wakeup.
                SleepStageInput(at("2026-12-03T06:40:00"), at("2026-12-03T07:00:00"), SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED),
            ),
        )
        assertEquals(2, HealthPolicy.countMidSleepWakeups(night))

        val uninterrupted = SleepSessionInput(
            start = at("2026-12-02T23:00:00"),
            end = at("2026-12-03T07:00:00"),
            stages = listOf(
                SleepStageInput(at("2026-12-02T23:00:00"), at("2026-12-03T03:00:00"), SleepSessionRecord.STAGE_TYPE_DEEP),
                SleepStageInput(at("2026-12-03T03:00:00"), at("2026-12-03T07:00:00"), SleepSessionRecord.STAGE_TYPE_REM),
            ),
        )
        assertEquals(0, HealthPolicy.countMidSleepWakeups(uninterrupted))

        val noStages = SleepSessionInput(at("2026-12-02T23:00:00"), at("2026-12-03T07:00:00"))
        assertNull(HealthPolicy.countMidSleepWakeups(noStages))
    }

    @Test
    fun estimatedSleepQualityReflectsDurationEfficiencyStagesAndWakeups() {
        val restful = HealthPolicy.estimateSleepQuality(
            inBedMinutes = 490,
            asleepMinutes = 475,
            stages = SleepStageMinutes(awake = 15, light = 245, deep = 115, rem = 115),
            nightWakeups = 0,
        )!!
        val average = HealthPolicy.estimateSleepQuality(
            inBedMinutes = 420,
            asleepMinutes = 360,
            stages = SleepStageMinutes(awake = 60, light = 250, deep = 55, rem = 55),
            nightWakeups = 2,
        )!!
        val fragmented = HealthPolicy.estimateSleepQuality(
            inBedMinutes = 330,
            asleepMinutes = 210,
            stages = SleepStageMinutes(awake = 120, light = 180, deep = 15, rem = 15),
            nightWakeups = 4,
        )!!
        assertEquals(10, restful)
        assertEquals(7, average)
        assertEquals(3, fragmented)
        assertNotNull(HealthPolicy.estimateSleepQuality(480, 450, stages = null, nightWakeups = null))
        assertNull(HealthPolicy.estimateSleepQuality(480, 0, stages = null, nightWakeups = null))
    }

    @Test
    fun sameNightFromTwoAppsIsCountedOnce() {
        val watch = SleepSessionInput(at("2026-12-02T23:00:00"), at("2026-12-03T07:00:00"), source = "watch.app")
        val phone = SleepSessionInput(at("2026-12-02T23:10:00"), at("2026-12-03T06:50:00"), source = "phone.app")
        val summary = HealthPolicy.sleepForDay(listOf(watch, phone), LocalDate.parse("2026-12-03"), zone)!!
        assertEquals(480, summary.inBedMinutes)
        assertNull("no stage detail recorded", summary.stages)
    }

    @Test
    fun napAndBoundaryTailSurvive() {
        val night = SleepSessionInput(at("2026-12-02T23:00:00"), at("2026-12-03T07:00:00"), source = "a")
        val tail = SleepSessionInput(at("2026-12-03T06:59:00"), at("2026-12-03T08:00:00"), source = "a")
        val nap = SleepSessionInput(at("2026-12-03T13:00:00"), at("2026-12-03T13:30:00"), source = "b")
        val summary = HealthPolicy.sleepForDay(listOf(night, tail, nap), LocalDate.parse("2026-12-03"), zone)
        assertNotNull(summary)
        assertEquals(480 + 60 + 30, summary!!.inBedMinutes)
        assertEquals(at("2026-12-03T13:30:00"), summary.wakeTime)
    }

    @Test
    fun stagesOutsideTheSessionAreClipped() {
        val session = SleepSessionInput(
            start = at("2026-12-03T00:00:00"),
            end = at("2026-12-03T01:00:00"),
            stages = listOf(
                SleepStageInput(at("2026-12-02T23:00:00"), at("2026-12-03T02:00:00"), SleepSessionRecord.STAGE_TYPE_DEEP),
            ),
        )
        val summary = HealthPolicy.summarizeSleep(session)
        assertEquals(60, summary.asleepMinutes)
        assertEquals(60, summary.stages!!.deep)
    }
}
