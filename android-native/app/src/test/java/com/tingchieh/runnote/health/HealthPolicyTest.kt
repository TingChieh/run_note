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
