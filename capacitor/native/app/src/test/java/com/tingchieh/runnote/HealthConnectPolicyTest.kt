package com.tingchieh.runnote

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectPolicyTest {

    @Test
    fun onlyAllowsApprovedTwelveReadOnlyPermissionsAndRejectsForbiddenPermissions() {
        val all = HealthConnectPolicy.allReadPermissions()
        assertEquals(12, all.size)
        assertEquals(12, HealthConnectPolicy.SUPPORTED_METRICS.size)
        for (permission in all) {
            assertTrue("Expected read permission: $permission", HealthConnectPolicy.isReadOnlyPermission(permission))
            assertFalse("Write permission forbidden: $permission", permission.contains("WRITE_"))
        }
        val forbidden = listOf(
            "android.permission.health.WRITE_STEPS",
            "android.permission.health.WRITE_HEART_RATE",
            "android.permission.health.WRITE_EXERCISE",
            "android.permission.health.WRITE_SLEEP",
            "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND",
            "android.permission.health.READ_EXERCISE_ROUTE",
            "android.permission.health.READ_EXERCISE_ROUTES",
            "android.permission.health.READ_BLOOD_PRESSURE",
            "android.permission.health.READ_BODY_TEMPERATURE",
            "android.permission.health.READ_BASAL_BODY_TEMPERATURE",
            "android.permission.health.READ_SKIN_TEMPERATURE",
            "android.permission.health.READ_NUTRITION",
            "",
            null
        )
        for (perm in forbidden) {
            assertFalse("Forbidden permission must be rejected: $perm", HealthConnectPolicy.isReadOnlyPermission(perm))
        }
    }

    @Test
    fun manifestDeclaresZeroWriteOrForbiddenHealthPermissionsAndExactTwelveReadSet() {
        val manifest = File("src/main/AndroidManifest.xml")
        assertTrue("Manifest file must exist in module root", manifest.exists())
        val xml = String(Files.readAllBytes(manifest.toPath()), StandardCharsets.UTF_8)
        assertFalse(
            "AndroidManifest must not declare any Health Connect WRITE permission",
            xml.contains("android.permission.health.WRITE_")
        )
        assertFalse(
            "AndroidManifest must not request background health reads",
            xml.contains("READ_HEALTH_DATA_IN_BACKGROUND")
        )
        assertFalse(
            "AndroidManifest must not request exercise routes",
            xml.contains("READ_EXERCISE_ROUTE")
        )
        assertFalse(
            "AndroidManifest must not request blood pressure",
            xml.contains("READ_BLOOD_PRESSURE")
        )
        assertFalse(
            "AndroidManifest must not request temperature permissions",
            xml.contains("TEMPERATURE")
        )
        val declaredHealthPerms = Regex("""android\.permission\.health\.[A-Z0-9_]+""")
            .findAll(xml)
            .map { it.value }
            .toSet()
        assertEquals(HealthConnectPolicy.allReadPermissions(), declaredHealthPerms)
    }

    @Test
    fun classifiesAvailabilityAcrossSupportedUpdateRequiredAndUnsupported() {
        val available = HealthConnectPolicy.classifyAvailability(HealthConnectClient.SDK_AVAILABLE)
        assertTrue(available.available)
        assertEquals("available", available.status)
        assertNull(available.reason)

        val updateRequired =
            HealthConnectPolicy.classifyAvailability(HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED)
        assertFalse(updateRequired.available)
        assertEquals("provider_update_required", updateRequired.status)
        assertNotNull(updateRequired.reason)

        val unsupported = HealthConnectPolicy.classifyAvailability(HealthConnectClient.SDK_UNAVAILABLE)
        assertFalse(unsupported.available)
        assertEquals("unsupported", unsupported.status)
        assertNotNull(unsupported.reason)
    }

    @Test
    fun evaluatesGrantedPartialAndDeniedPermissionStates() {
        val requested = listOf("steps", "heart_rate", "vo2_max", "unknown_metric")
        assertEquals(listOf("steps", "heart_rate", "vo2_max"), HealthConnectPolicy.resolveRequestedMetrics(requested))

        val allThree = hashSetOf(
            HealthConnectPolicy.permissionForMetric("steps")!!,
            HealthConnectPolicy.permissionForMetric("heart_rate")!!,
            HealthConnectPolicy.permissionForMetric("vo2_max")!!
        )
        val full = HealthConnectPolicy.evaluatePermissions(requested, allThree)
        assertEquals("granted", full.status)
        assertEquals(listOf("steps", "heart_rate", "vo2_max"), full.granted)
        assertTrue(full.denied.isEmpty())

        val onlySteps = setOf(HealthConnectPolicy.permissionForMetric("steps")!!)
        val partial = HealthConnectPolicy.evaluatePermissions(requested, onlySteps)
        assertEquals("partial", partial.status)
        assertEquals(listOf("steps"), partial.granted)
        assertEquals(listOf("heart_rate", "vo2_max"), partial.denied)

        val none = HealthConnectPolicy.evaluatePermissions(
            requested,
            setOf("android.permission.health.WRITE_STEPS", "android.permission.health.READ_BLOOD_PRESSURE")
        )
        assertEquals("denied", none.status)
        assertTrue(none.granted.isEmpty())
        assertEquals(listOf("steps", "heart_rate", "vo2_max"), none.denied)
    }

    @Test
    fun clampsWindowToThirtyDaysAndRejectsInvertedRange() {
        val now = Instant.parse("2026-11-23T12:00:00Z")
        val defaultWindow = HealthConnectPolicy.resolveWindow(null, null, now)
        assertEquals(Instant.parse("2026-11-16T12:00:00Z"), defaultWindow.start)
        assertEquals(now, defaultWindow.end)

        val clamped = HealthConnectPolicy.resolveWindow(
            "2026-01-01T00:00:00Z",
            "2026-12-01T00:00:00Z",
            now
        )
        assertEquals(now, clamped.end)
        assertEquals(Instant.parse("2026-10-24T12:00:00Z"), clamped.start)

        var rejected = false
        try {
            HealthConnectPolicy.resolveWindow("2026-11-23T12:00:00Z", "2026-11-20T00:00:00Z", now)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("Inverted range must be rejected", rejected)
    }

    @Test
    fun parsesSleepStagesEfficiencyAndPartialUnstagedSessions() {
        val bedtime = Instant.parse("2026-11-22T15:00:00Z") // 23:00 Asia/Shanghai
        val wake = Instant.parse("2026-11-22T23:00:00Z") // 07:00 Asia/Shanghai (480 min in bed)
        val staged = HealthConnectPolicy.summarizeSleepSession(
            HealthConnectPolicy.SleepSessionInput(
                startTime = bedtime,
                endTime = wake,
                stages = listOf(
                    // Starts before bedtime -> must be clamped to bedtime (15 min awake in bed)
                    HealthConnectPolicy.SleepStageInput(
                        bedtime.minusSeconds(600),
                        bedtime.plusSeconds(900),
                        SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED
                    ),
                    // 210 min light
                    HealthConnectPolicy.SleepStageInput(
                        bedtime.plusSeconds(900),
                        bedtime.plusSeconds(900 + 210 * 60L),
                        SleepSessionRecord.STAGE_TYPE_LIGHT
                    ),
                    // 120 min deep
                    HealthConnectPolicy.SleepStageInput(
                        bedtime.plusSeconds(900 + 210 * 60L),
                        bedtime.plusSeconds(900 + 330 * 60L),
                        SleepSessionRecord.STAGE_TYPE_DEEP
                    ),
                    // 105 min REM
                    HealthConnectPolicy.SleepStageInput(
                        bedtime.plusSeconds(900 + 330 * 60L),
                        bedtime.plusSeconds(900 + 435 * 60L),
                        SleepSessionRecord.STAGE_TYPE_REM
                    ),
                    // 30 min awake (extended past wake -> clamped to wake)
                    HealthConnectPolicy.SleepStageInput(
                        bedtime.plusSeconds(900 + 435 * 60L),
                        wake.plusSeconds(300),
                        SleepSessionRecord.STAGE_TYPE_AWAKE
                    )
                )
            )
        )
        assertNotNull(staged)
        assertEquals(bedtime.toString(), staged!!.bedtimeIso)
        assertEquals(wake.toString(), staged.wakeTimeIso)
        assertEquals(480, staged.inBedMinutes)
        assertEquals(435, staged.totalSleepMinutes)
        assertEquals(90.6, staged.efficiencyPct!!, 0.01)
        assertTrue(staged.hasStages)
        assertEquals(30, staged.stages.awakeMinutes)
        assertEquals(15, staged.stages.awakeInBedMinutes)
        assertEquals(210, staged.stages.lightMinutes)
        assertEquals(120, staged.stages.deepMinutes)
        assertEquals(105, staged.stages.remMinutes)

        // Session with no stage records -> partial state: total duration present, efficiency null
        val unstaged = HealthConnectPolicy.summarizeSleepSession(
            HealthConnectPolicy.SleepSessionInput(
                startTime = bedtime,
                endTime = wake,
                stages = emptyList()
            )
        )
        assertNotNull(unstaged)
        assertFalse(unstaged!!.hasStages)
        assertEquals(480, unstaged.totalSleepMinutes)
        assertNull(unstaged.efficiencyPct)
    }

    @Test
    fun aggregatesExpandedMetricsAndFiltersOutliers() {
        val empty = HealthConnectPolicy.aggregateSummary(
            0L, 0.0, 0.0, emptyList(), emptyList(), emptyList()
        )
        assertFalse(empty.hasAnyData)
        assertNull(empty.steps)
        assertNull(empty.heartRate)
        assertNull(empty.hrvRmssdMs)

        val t1 = Instant.parse("2026-11-21T08:00:00Z")
        val t2 = Instant.parse("2026-11-22T08:00:00Z")
        val summary = HealthConnectPolicy.aggregateSummary(
            steps = 12450L,
            distanceMeters = 8423.46,
            activeCaloriesKcal = 512.7,
            heartRateSamplesBpm = listOf(140L, 152L, 160L, 999L),
            restingHeartRateSamplesBpm = listOf(54L, 56L),
            sleepDurationsSeconds = listOf(25200L, 1800L),
            hrvSamplesMs = listOf(48.2, 52.4, 9999.0),
            oxygenSaturationSamplesPct = listOf(97.5, 98.5, 12.0),
            vo2MaxSamples = listOf(
                HealthConnectPolicy.TimestampedValue(t1, 49.0),
                HealthConnectPolicy.TimestampedValue(t2, 51.4)
            ),
            weightSamplesKg = listOf(
                HealthConnectPolicy.TimestampedValue(t1, 68.5),
                HealthConnectPolicy.TimestampedValue(t2, 67.8)
            ),
            bodyFatSamplesPct = listOf(
                HealthConnectPolicy.TimestampedValue(t1, 15.6),
                HealthConnectPolicy.TimestampedValue(t2, 15.1)
            ),
            exerciseSessionsCount = 3
        )
        assertTrue(summary.hasAnyData)
        assertEquals(12450L, summary.steps)
        assertEquals(8423.5, summary.distanceMeters)
        assertEquals(513, summary.activeCaloriesKcal)
        assertEquals(151, summary.heartRate!!.avgBpm)
        assertEquals(55, summary.restingHeartRateBpm)
        assertEquals(450, summary.sleepMinutes)
        assertEquals(50.3, summary.hrvRmssdMs!!, 0.01)
        assertEquals(98.0, summary.oxygenSaturationPct!!, 0.01)
        assertEquals(51.4, summary.vo2MaxMlKgMin!!, 0.01)
        assertEquals(67.8, summary.weightKg!!, 0.01)
        assertEquals(15.1, summary.bodyFatPct!!, 0.01)
        assertEquals(3, summary.exerciseSessionsCount)
    }

    @Test
    fun buildsDailyAggregatesRespectingTimezoneDayBoundariesAndSleepWakeDate() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val d1 = LocalDate.of(2026, 11, 22)
        val d2 = LocalDate.of(2026, 11, 23)
        // Bedtime 2026-11-22 23:30+08:00 (15:30Z) -> Wake 2026-11-23 07:00+08:00 (23:00Z on Nov 22)
        // Must be bucketed to 2026-11-23 in Asia/Shanghai!
        val overnightSleep = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T15:30:00Z"),
            endTime = Instant.parse("2026-11-22T23:00:00Z"),
            stages = listOf(
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T15:30:00Z"),
                    Instant.parse("2026-11-22T19:30:00Z"),
                    SleepSessionRecord.STAGE_TYPE_LIGHT
                ),
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T19:30:00Z"),
                    Instant.parse("2026-11-22T21:30:00Z"),
                    SleepSessionRecord.STAGE_TYPE_DEEP
                ),
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T21:30:00Z"),
                    Instant.parse("2026-11-22T22:45:00Z"),
                    SleepSessionRecord.STAGE_TYPE_REM
                ),
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T22:45:00Z"),
                    Instant.parse("2026-11-22T23:00:00Z"),
                    SleepSessionRecord.STAGE_TYPE_AWAKE
                )
            )
        )

        val daily = HealthConnectPolicy.buildDailyAggregates(
            dates = listOf(d1, d2),
            zoneId = shanghai,
            baseTotalsByDate = mapOf(
                d1 to HealthConnectPolicy.DailyBaseTotals(steps = 8200L, distanceMeters = 5200.4),
                d2 to HealthConnectPolicy.DailyBaseTotals(
                    steps = 11000L,
                    activeCaloriesKcal = 610.2,
                    avgHeartRateBpm = 148L,
                    minHeartRateBpm = 56L,
                    maxHeartRateBpm = 178L
                )
            ),
            restingHrRecords = listOf(
                HealthConnectPolicy.TimestampedValue(Instant.parse("2026-11-22T23:10:00Z"), 52.0) // Nov 23 07:10+08
            ),
            sleepSessions = listOf(overnightSleep),
            hrvRecords = listOf(
                HealthConnectPolicy.TimestampedValue(Instant.parse("2026-11-22T23:15:00Z"), 54.6)
            ),
            spo2Records = listOf(
                HealthConnectPolicy.TimestampedValue(Instant.parse("2026-11-22T23:15:00Z"), 98.2)
            ),
            vo2MaxRecords = emptyList(),
            weightRecords = listOf(
                HealthConnectPolicy.TimestampedValue(Instant.parse("2026-11-22T01:00:00Z"), 68.1) // Nov 22 09:00+08
            ),
            bodyFatRecords = emptyList()
        )

        assertEquals(2, daily.size)
        val day1 = daily[0]
        assertEquals("2026-11-22", day1.date)
        assertEquals("Asia/Shanghai", day1.timezone)
        assertEquals(8200L, day1.steps)
        assertEquals(68.1, day1.weightKg!!, 0.01)
        assertNull(day1.sleepMinutes)

        val day2 = daily[1]
        assertEquals("2026-11-23", day2.date)
        assertEquals(11000L, day2.steps)
        assertEquals(435, day2.sleepMinutes)
        assertEquals(15, day2.sleepAwakeMinutes)
        assertEquals(0, day2.sleepAwakeInBedMinutes)
        assertEquals(240, day2.sleepLightMinutes)
        assertEquals(120, day2.sleepDeepMinutes)
        assertEquals(75, day2.sleepRemMinutes)
        assertEquals(52, day2.restingHeartRateBpm)
        assertEquals(54.6, day2.hrvRmssdMs!!, 0.01)
        assertEquals(98.2, day2.oxygenSaturationPct!!, 0.01)
    }

    @Test
    fun deduplicatesOverlappingSleepSessionsWhilePreservingDisjointNaps() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val day = LocalDate.of(2026, 11, 23)
        // Source A: staged 8h night (23:00+08 -> 07:00+08, asleep 435m)
        val stagedNight = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T15:00:00Z"),
            endTime = Instant.parse("2026-11-22T23:00:00Z"),
            stages = listOf(
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T15:00:00Z"),
                    Instant.parse("2026-11-22T19:00:00Z"),
                    SleepSessionRecord.STAGE_TYPE_LIGHT
                ),
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T19:00:00Z"),
                    Instant.parse("2026-11-22T21:00:00Z"),
                    SleepSessionRecord.STAGE_TYPE_DEEP
                ),
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T21:00:00Z"),
                    Instant.parse("2026-11-22T22:15:00Z"),
                    SleepSessionRecord.STAGE_TYPE_REM
                ),
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T22:15:00Z"),
                    Instant.parse("2026-11-22T23:00:00Z"),
                    SleepSessionRecord.STAGE_TYPE_AWAKE
                )
            ),
            sourcePackage = "com.mi.health"
        )
        // Source B: overlapping stageless copy of the same night (even slightly longer span)
        val duplicateUnstagedNight = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T14:55:00Z"),
            endTime = Instant.parse("2026-11-22T23:05:00Z"),
            stages = emptyList(),
            sourcePackage = "com.google.android.apps.fitness"
        )
        // Separate non-overlapping afternoon nap (13:00+08 -> 13:30+08, 30m)
        val afternoonNap = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-23T05:00:00Z"),
            endTime = Instant.parse("2026-11-23T05:30:00Z"),
            stages = emptyList(),
            sourcePackage = "com.mi.health"
        )

        val daily = HealthConnectPolicy.buildDailyAggregates(
            dates = listOf(day),
            zoneId = shanghai,
            baseTotalsByDate = emptyMap(),
            restingHrRecords = emptyList(),
            sleepSessions = listOf(duplicateUnstagedNight, stagedNight, afternoonNap),
            hrvRecords = emptyList(),
            spo2Records = emptyList(),
            vo2MaxRecords = emptyList(),
            weightRecords = emptyList(),
            bodyFatRecords = emptyList()
        )
        assertEquals(1, daily.size)
        // 435m from staged night + 30m from disjoint nap = 465m (duplicate 490m copy ignored)
        assertEquals(465, daily[0].sleepMinutes)
        assertEquals(45, daily[0].sleepAwakeMinutes)
        assertEquals(240, daily[0].sleepLightMinutes)
        assertEquals(120, daily[0].sleepDeepMinutes)
        assertEquals(75, daily[0].sleepRemMinutes)

        // Two overlapping stageless 8h copies -> single 480m session (not 960m)
        val copy1 = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T15:00:00Z"),
            endTime = Instant.parse("2026-11-22T23:00:00Z"),
            stages = emptyList()
        )
        val copy2 = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T15:02:00Z"),
            endTime = Instant.parse("2026-11-22T22:58:00Z"),
            stages = emptyList()
        )
        val summary = HealthConnectPolicy.aggregateSummary(
            steps = null,
            distanceMeters = null,
            activeCaloriesKcal = null,
            heartRateSamplesBpm = null,
            restingHeartRateSamplesBpm = null,
            sleepDurationsSeconds = null,
            sleepSessionInputs = listOf(copy1, copy2)
        )
        assertEquals(480, summary.sleepMinutes)
        assertEquals(1, summary.sleepSessions.size)
    }

    @Test
    fun preservesUniqueTailSegmentOnMinorSleepOverlapAndRespectsCrossMidnightAttribution() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val dayPrev = LocalDate.of(2026, 11, 22)
        val dayWake = LocalDate.of(2026, 11, 23)

        // 1) Both stageless: 8h overnight sleep + 61m follow-up overlapping by 1 minute.
        //    8h stays intact [15:00Z, 23:00Z], 61m trims to unique 60m tail [23:00Z, 00:00Z].
        val mainSleep = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T15:00:00Z"),
            endTime = Instant.parse("2026-11-22T23:00:00Z"),
            stages = emptyList(),
            sourcePackage = "com.mi.health"
        )
        val minorOverlapUnstaged = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T22:59:00Z"),
            endTime = Instant.parse("2026-11-23T00:00:00Z"),
            stages = emptyList(),
            sourcePackage = "com.mi.health"
        )

        val dedupedUnstaged = HealthConnectPolicy.deduplicateSleepSessions(
            listOf(mainSleep, minorOverlapUnstaged)
        )
        assertEquals(2, dedupedUnstaged.size)
        val trimmedTail = dedupedUnstaged.first { it.endTime == Instant.parse("2026-11-23T00:00:00Z") }
        assertEquals(Instant.parse("2026-11-22T23:00:00Z"), trimmedTail.startTime)

        val dailyUnstaged = HealthConnectPolicy.buildDailyAggregates(
            dates = listOf(dayPrev, dayWake),
            zoneId = shanghai,
            baseTotalsByDate = emptyMap(),
            restingHrRecords = emptyList(),
            sleepSessions = listOf(mainSleep, minorOverlapUnstaged),
            hrvRecords = emptyList(),
            spo2Records = emptyList(),
            vo2MaxRecords = emptyList(),
            weightRecords = emptyList(),
            bodyFatRecords = emptyList()
        )
        // Both sessions wake on 2026-11-23 in Asia/Shanghai; total = 480 + 60 = 540m (not 480, not 541)
        assertEquals(1, dailyUnstaged.size)
        assertEquals("2026-11-23", dailyUnstaged[0].date)
        assertEquals(540, dailyUnstaged[0].sleepMinutes)

        // 2) Staged 8h overnight + staged 61m tail overlapping by 1m -> tail stages clamped to [23:00Z, 00:00Z].
        val stagedMain = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T15:00:00Z"),
            endTime = Instant.parse("2026-11-22T23:00:00Z"),
            stages = listOf(
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T15:00:00Z"),
                    Instant.parse("2026-11-22T23:00:00Z"),
                    SleepSessionRecord.STAGE_TYPE_DEEP
                )
            ),
            sourcePackage = "com.mi.health"
        )
        val minorOverlapStaged = HealthConnectPolicy.SleepSessionInput(
            startTime = Instant.parse("2026-11-22T22:59:00Z"),
            endTime = Instant.parse("2026-11-23T00:00:00Z"),
            stages = listOf(
                HealthConnectPolicy.SleepStageInput(
                    Instant.parse("2026-11-22T22:59:00Z"),
                    Instant.parse("2026-11-23T00:00:00Z"),
                    SleepSessionRecord.STAGE_TYPE_LIGHT
                )
            ),
            sourcePackage = "com.mi.health"
        )
        val dedupedStaged = HealthConnectPolicy.deduplicateSleepSessions(
            listOf(stagedMain, minorOverlapStaged)
        )
        assertEquals(2, dedupedStaged.size)
        val stagedTail = dedupedStaged.first { it.endTime == Instant.parse("2026-11-23T00:00:00Z") }
        assertEquals(Instant.parse("2026-11-22T23:00:00Z"), stagedTail.startTime)
        assertEquals(Instant.parse("2026-11-22T23:00:00Z"), stagedTail.stages[0].startTime)

        val dailyStaged = HealthConnectPolicy.buildDailyAggregates(
            dates = listOf(dayPrev, dayWake),
            zoneId = shanghai,
            baseTotalsByDate = emptyMap(),
            restingHrRecords = emptyList(),
            sleepSessions = listOf(stagedMain, minorOverlapStaged),
            hrvRecords = emptyList(),
            spo2Records = emptyList(),
            vo2MaxRecords = emptyList(),
            weightRecords = emptyList(),
            bodyFatRecords = emptyList()
        )
        assertEquals(1, dailyStaged.size)
        assertEquals(540, dailyStaged[0].sleepMinutes)
        assertEquals(480, dailyStaged[0].sleepDeepMinutes)
        assertEquals(60, dailyStaged[0].sleepLightMinutes)
    }

    @Suppress("UNCHECKED_CAST")
    private fun AggregateRequest.inspectDataOriginFilter(): Set<DataOrigin> {
        val field = javaClass.getDeclaredField("dataOriginFilter")
        field.isAccessible = true
        return field.get(this) as Set<DataOrigin>
    }

    @Suppress("UNCHECKED_CAST")
    private fun AggregateRequest.inspectMetrics(): Set<AggregateMetric<*>> {
        val field = javaClass.getDeclaredField("metrics")
        field.isAccessible = true
        return field.get(this) as Set<AggregateMetric<*>>
    }

    @Test
    fun scopesExerciseSessionAggregationStrictlyToSessionDataOriginAndPreservesMissingMetrics() = runBlocking {
        val tStart = Instant.parse("2026-11-22T23:00:00Z")
        val tEnd = Instant.parse("2026-11-22T23:30:00Z")
        val miOrigin = "com.mi.health"
        val fitOrigin = "com.google.android.apps.fitness"

        // Two overlapping exercise sessions from different sources in the exact same time window.
        val sessions = listOf(
            HealthConnectPolicy.ExerciseSessionSourceInput(
                startTime = tStart,
                endTime = tEnd,
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
                title = "Mi Fitness Run",
                dataOriginPackage = miOrigin
            ),
            HealthConnectPolicy.ExerciseSessionSourceInput(
                startTime = tStart.plusSeconds(60),
                endTime = tEnd.plusSeconds(60),
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
                title = "Google Fit Run",
                dataOriginPackage = fitOrigin
            )
        )

        val seenRequests = mutableListOf<AggregateRequest>()
        val grantedAll = setOf("exercise_sessions", "distance", "active_calories", "steps", "heart_rate")

        // Source-keyed mock provider: each origin has distinct steps/HR/distance/calories.
        val providerByOrigin: suspend (AggregateRequest) -> HealthConnectPolicy.RawIntervalAggregate = { req ->
            seenRequests.add(req)
            val origins = req.inspectDataOriginFilter().map { it.packageName }.toSet()
            when (origins) {
                setOf(miOrigin) -> HealthConnectPolicy.RawIntervalAggregate(
                    distanceMeters = 5120.0,
                    activeCaloriesKcal = 340.0,
                    steps = 5100L,
                    avgHeartRateBpm = 152L,
                    maxHeartRateBpm = 176L
                )
                setOf(fitOrigin) -> HealthConnectPolicy.RawIntervalAggregate(
                    distanceMeters = 6400.0,
                    activeCaloriesKcal = 420.0,
                    steps = 8900L,
                    avgHeartRateBpm = 118L,
                    maxHeartRateBpm = 134L
                )
                else -> HealthConnectPolicy.RawIntervalAggregate(
                    distanceMeters = 11520.0,
                    activeCaloriesKcal = 760.0,
                    steps = 14000L,
                    avgHeartRateBpm = 135L,
                    maxHeartRateBpm = 176L
                )
            }
        }

        val resolved = HealthConnectPolicy.resolveExerciseSessionCandidates(
            sessions = sessions,
            grantedSet = grantedAll,
            aggregateProvider = providerByOrigin
        )
        assertEquals(2, resolved.size)
        assertEquals(2, seenRequests.size)
        // Every session request MUST filter strictly to that single session's DataOrigin.
        assertEquals(setOf(DataOrigin(fitOrigin)), seenRequests[0].inspectDataOriginFilter())
        assertEquals(setOf(DataOrigin(miOrigin)), seenRequests[1].inspectDataOriginFilter())

        val miCandidate = resolved.first { it.title == "Mi Fitness Run" }
        val fitCandidate = resolved.first { it.title == "Google Fit Run" }
        assertEquals(5100L, miCandidate.metrics.steps)
        assertEquals(152, miCandidate.metrics.avgHeartRateBpm)
        assertEquals(176, miCandidate.metrics.maxHeartRateBpm)
        assertEquals(5120.0, miCandidate.metrics.distanceMeters)

        assertEquals(8900L, fitCandidate.metrics.steps)
        assertEquals(118, fitCandidate.metrics.avgHeartRateBpm)
        assertEquals(134, fitCandidate.metrics.maxHeartRateBpm)
        assertEquals(6400.0, fitCandidate.metrics.distanceMeters)

        // When selected source lacks heart rate samples while the overlapping source has HR,
        // the selected candidate MUST keep HR null rather than pulling from the other source.
        val missingHrResolved = HealthConnectPolicy.resolveExerciseSessionCandidates(
            sessions = listOf(sessions[0]),
            grantedSet = grantedAll
        ) { req ->
            assertEquals(setOf(DataOrigin(miOrigin)), req.inspectDataOriginFilter())
            HealthConnectPolicy.RawIntervalAggregate(
                distanceMeters = 5120.0,
                activeCaloriesKcal = 340.0,
                steps = 5100L,
                avgHeartRateBpm = null,
                maxHeartRateBpm = null
            )
        }
        assertEquals(1, missingHrResolved.size)
        assertEquals(5100L, missingHrResolved[0].metrics.steps)
        assertNull(missingHrResolved[0].metrics.avgHeartRateBpm)
        assertNull(missingHrResolved[0].metrics.maxHeartRateBpm)

        // When heart_rate permission is NOT granted, HR aggregate metrics are excluded from request.
        val partialGrants = setOf("exercise_sessions", "steps")
        val partialRequests = mutableListOf<AggregateRequest>()
        val partialResolved = HealthConnectPolicy.resolveExerciseSessionCandidates(
            sessions = listOf(sessions[0]),
            grantedSet = partialGrants
        ) { req ->
            partialRequests.add(req)
            HealthConnectPolicy.RawIntervalAggregate(
                steps = 5100L,
                avgHeartRateBpm = 152L,
                maxHeartRateBpm = 176L
            )
        }
        val partialMetrics = partialRequests[0].inspectMetrics()
        assertEquals(setOf(StepsRecord.COUNT_TOTAL), partialMetrics)
        assertFalse(HeartRateRecord.BPM_AVG in partialMetrics)
        assertFalse(DistanceRecord.DISTANCE_TOTAL in partialMetrics)
        assertFalse(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL in partialMetrics)
        assertEquals(5100L, partialResolved[0].metrics.steps)
        assertNull(partialResolved[0].metrics.avgHeartRateBpm)
        assertNull(partialResolved[0].metrics.maxHeartRateBpm)

        // Explicit cross-source window fallback uses empty dataOriginFilter (never mixed into sessions).
        val fallbackReq = HealthConnectPolicy.buildActivityAggregateRequest(
            range = TimeRangeFilter.between(tStart, tEnd),
            grantedSet = grantedAll,
            dataOriginPackage = null
        )
        assertNotNull(fallbackReq)
        assertTrue(fallbackReq!!.inspectDataOriginFilter().isEmpty())
    }

    @Test
    fun classifiesExerciseTypesForRunningAlignment() {
        assertEquals("running", HealthConnectPolicy.classifyExerciseType(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING))
        assertEquals(
            "running_treadmill",
            HealthConnectPolicy.classifyExerciseType(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL)
        )
        assertEquals("walking", HealthConnectPolicy.classifyExerciseType(ExerciseSessionRecord.EXERCISE_TYPE_WALKING))
        assertEquals("hiking", HealthConnectPolicy.classifyExerciseType(ExerciseSessionRecord.EXERCISE_TYPE_HIKING))
        assertEquals("excluded", HealthConnectPolicy.classifyExerciseType(ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL))
    }

    @Test
    fun paginatesRecordTokensAndGuardsAgainstCapsAndCycles() {
        val full = HealthConnectPolicy.collectPagesBlocking<Long>(10) { token ->
            when (token) {
                null -> HealthConnectPolicy.RecordPage(listOf(140L, 145L), "tok-2")
                "tok-2" -> HealthConnectPolicy.RecordPage(listOf(150L, 155L), "tok-3")
                else -> HealthConnectPolicy.RecordPage(listOf(160L), null)
            }
        }
        assertFalse(full.truncated)
        assertEquals(3, full.pagesFetched)
        assertEquals(listOf(140L, 145L, 150L, 155L, 160L), full.records)

        val capped = HealthConnectPolicy.collectPagesBlocking<Long>(2) { token ->
            if (token == null) {
                HealthConnectPolicy.RecordPage(listOf(101L), "tok-2")
            } else {
                HealthConnectPolicy.RecordPage(listOf(102L), "tok-3")
            }
        }
        assertTrue(capped.truncated)
        assertEquals(2, capped.pagesFetched)
        assertEquals(listOf(101L, 102L), capped.records)

        val cyclic = HealthConnectPolicy.collectPagesBlocking<Long>(10) {
            HealthConnectPolicy.RecordPage(listOf(120L), "loop-tok")
        }
        assertTrue(cyclic.truncated)
        assertEquals(2, cyclic.pagesFetched)
        assertEquals(listOf(120L, 120L), cyclic.records)
    }
}
