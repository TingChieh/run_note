package com.tingchieh.runnote.health

import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Pure rules for day windows and sleep, following docs/108. */
object HealthPolicy {

    /** Without the history permission Health Connect only exposes roughly the last 30 days. */
    const val HISTORY_DAYS = 29L

    fun dayWindow(date: LocalDate, zone: ZoneId, now: Instant): HealthDayWindow {
        val start = date.atStartOfDay(zone).toInstant()
        val nextDay = date.plusDays(1).atStartOfDay(zone).toInstant()
        return HealthDayWindow(date, zone, start, minOf(nextDay, now))
    }

    /**
     * Sleep belongs to the local date it ended on. Overlapping sessions (typically one night synced
     * from two apps) are reduced to non-overlapping intervals so nothing is counted twice, while
     * naps and unique remainders survive.
     */
    fun sleepForDay(sessions: List<SleepSessionInput>, date: LocalDate, zone: ZoneId): SleepDaySummary? {
        val parts = deduplicateSleep(sessions)
            .filter { it.end.atZone(zone).toLocalDate() == date }
        if (parts.isEmpty()) return null
        val summaries = parts.map(::summarizeSleep)
        val stageList = summaries.mapNotNull { it.stages }
        val inBedMinutes = summaries.sumOf { it.inBedMinutes }
        val asleepMinutes = summaries.sumOf { it.asleepMinutes }
        val mergedStages = if (stageList.isEmpty()) {
            null
        } else {
            SleepStageMinutes(
                awake = stageList.sumOf { it.awake },
                light = stageList.sumOf { it.light },
                deep = stageList.sumOf { it.deep },
                rem = stageList.sumOf { it.rem },
                awakeInBed = stageList.sumOf { it.awakeInBed },
            )
        }
        val wakeupCounts = summaries.mapNotNull { it.nightWakeups }
        val nightWakeups = if (wakeupCounts.isEmpty()) null else wakeupCounts.sum()
        return SleepDaySummary(
            bedtime = parts.minOf { it.start },
            wakeTime = parts.maxOf { it.end },
            inBedMinutes = inBedMinutes,
            asleepMinutes = asleepMinutes,
            stages = mergedStages,
            nightWakeups = nightWakeups,
            estimatedQuality = estimateSleepQuality(inBedMinutes, asleepMinutes, mergedStages, nightWakeups),
        )
    }

    fun summarizeSleep(session: SleepSessionInput): SleepDaySummary {
        val spanSeconds = seconds(session.start, session.end)
        val byStage = HashMap<Int, Long>()
        for (stage in session.stages) {
            val clipped = seconds(maxOf(stage.start, session.start), minOf(stage.end, session.end))
            if (clipped > 0) byStage.merge(stage.stage, clipped, Long::plus)
        }
        fun of(vararg types: Int) = types.sumOf { byStage[it] ?: 0L }

        val awakeInBed = of(SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED)
        val awake = of(SleepSessionRecord.STAGE_TYPE_AWAKE) + awakeInBed
        val outOfBed = of(SleepSessionRecord.STAGE_TYPE_OUT_OF_BED)
        val light = of(SleepSessionRecord.STAGE_TYPE_LIGHT)
        val deep = of(SleepSessionRecord.STAGE_TYPE_DEEP)
        val rem = of(SleepSessionRecord.STAGE_TYPE_REM)
        val asleepStaged = light + deep + rem + of(SleepSessionRecord.STAGE_TYPE_SLEEPING)
        val detailed = awake + light + deep + rem > 0
        val asleep = when {
            asleepStaged > 0 -> asleepStaged
            detailed -> spanSeconds - awake - outOfBed
            else -> spanSeconds
        }.coerceIn(0, spanSeconds)

        val inBedMinutes = minutes(spanSeconds)
        val asleepMinutes = minutes(asleep)
        val stages = if (detailed) {
            SleepStageMinutes(minutes(awake), minutes(light), minutes(deep), minutes(rem), minutes(awakeInBed))
        } else {
            null
        }
        val nightWakeups = countMidSleepWakeups(session)

        return SleepDaySummary(
            bedtime = session.start,
            wakeTime = session.end,
            inBedMinutes = inBedMinutes,
            asleepMinutes = asleepMinutes,
            stages = stages,
            nightWakeups = nightWakeups,
            estimatedQuality = estimateSleepQuality(inBedMinutes, asleepMinutes, stages, nightWakeups),
        )
    }

    /**
     * Counts mid-sleep awakening episodes from stage timelines: only awake/out-of-bed segments
     * bounded between the first and last asleep stages count (excluding falling-asleep latency and
     * morning wake-up). Consecutive awake segments within [WAKEUP_MERGE_GAP_SECONDS] merge into a
     * single awakening, and micro-glitches under [MIN_WAKEUP_SECONDS] are ignored.
     */
    fun countMidSleepWakeups(session: SleepSessionInput): Int? {
        val clipped = session.stages.mapNotNull { stage ->
            val from = maxOf(stage.start, session.start)
            val to = minOf(stage.end, session.end)
            if (to.isAfter(from)) SleepStageInput(from, to, stage.stage) else null
        }.sortedWith(compareBy<SleepStageInput> { it.start }.thenBy { it.end })

        val asleepStages = clipped.filter { it.stage in ASLEEP_STAGES }
        if (asleepStages.isEmpty()) return null
        val firstAsleep = asleepStages.minOf { it.start }
        val lastAsleep = asleepStages.maxOf { it.end }

        val midAwake = clipped.filter {
            it.stage in AWAKE_STAGES && !it.start.isBefore(firstAsleep) && !it.end.isAfter(lastAsleep)
        }
        if (midAwake.isEmpty()) return 0

        val merged = mutableListOf<Pair<Instant, Instant>>()
        for (segment in midAwake) {
            val prev = merged.lastOrNull()
            if (prev != null && Duration.between(prev.second, segment.start).seconds <= WAKEUP_MERGE_GAP_SECONDS) {
                merged[merged.lastIndex] = prev.first to maxOf(prev.second, segment.end)
            } else {
                merged += segment.start to segment.end
            }
        }
        return merged.count { (from, to) -> seconds(from, to) >= MIN_WAKEUP_SECONDS }
    }

    /**
     * Estimates a 0–10 reference sleep quality score from asleep duration, sleep efficiency,
     * deep/REM proportion (when staged), and mid-sleep wakeups (when staged). Null when asleep or
     * in-bed duration is non-positive.
     */
    fun estimateSleepQuality(
        inBedMinutes: Long,
        asleepMinutes: Long,
        stages: SleepStageMinutes?,
        nightWakeups: Int?,
    ): Int? {
        if (asleepMinutes <= 0 || inBedMinutes <= 0) return null
        val durationScore = durationQuality(asleepMinutes.toDouble())
        val efficiency = (asleepMinutes.toDouble() / inBedMinutes.toDouble()).coerceIn(0.0, 1.0)
        val efficiencyScore = interpolate(
            efficiency,
            doubleArrayOf(0.55, 0.75, 0.85, 0.90, 0.95),
            doubleArrayOf(0.10, 0.48, 0.72, 0.86, 1.00),
        )
        val stagedAsleep = stages?.let { it.light + it.deep + it.rem } ?: 0L
        val stageScore = if (stages != null && stagedAsleep > 0L) {
            val restorative = (stages.deep + stages.rem).toDouble() / stagedAsleep.toDouble()
            interpolate(
                restorative,
                doubleArrayOf(0.0, 0.15, 0.25, 0.35, 0.45),
                doubleArrayOf(0.10, 0.30, 0.55, 0.80, 1.00),
            )
        } else {
            null
        }
        val wakeupScore = nightWakeups?.let { w ->
            when {
                w <= 0 -> 1.00
                w == 1 -> 0.80
                w == 2 -> 0.60
                w == 3 -> 0.42
                w == 4 -> 0.26
                else -> 0.12
            }
        }
        val combined = when {
            stageScore != null && wakeupScore != null ->
                0.40 * durationScore + 0.25 * efficiencyScore + 0.20 * stageScore + 0.15 * wakeupScore
            stageScore != null ->
                0.45 * durationScore + 0.30 * efficiencyScore + 0.25 * stageScore
            wakeupScore != null ->
                0.50 * durationScore + 0.30 * efficiencyScore + 0.20 * wakeupScore
            else ->
                0.65 * durationScore + 0.35 * efficiencyScore
        }
        return (combined * 10.0).roundToInt().coerceIn(0, 10)
    }

    private fun durationQuality(asleepMinutes: Double): Double = when {
        asleepMinutes <= 540.0 -> interpolate(
            asleepMinutes,
            doubleArrayOf(0.0, 180.0, 300.0, 360.0, 420.0, 450.0),
            doubleArrayOf(0.00, 0.15, 0.45, 0.68, 0.88, 1.00),
        )
        else -> interpolate(
            asleepMinutes,
            doubleArrayOf(540.0, 600.0, 720.0),
            doubleArrayOf(1.00, 0.90, 0.72),
        )
    }

    private fun interpolate(value: Double, xs: DoubleArray, ys: DoubleArray): Double {
        if (value <= xs.first()) return ys.first()
        if (value >= xs.last()) return ys.last()
        for (i in 0 until xs.lastIndex) {
            if (value <= xs[i + 1]) {
                val ratio = (value - xs[i]) / (xs[i + 1] - xs[i])
                return ys[i] + ratio * (ys[i + 1] - ys[i])
            }
        }
        return ys.last()
    }

    fun deduplicateSleep(sessions: List<SleepSessionInput>): List<SleepSessionInput> {
        val ordered = sessions
            .filter { it.end.isAfter(it.start) }
            .sortedWith(
                compareByDescending<SleepSessionInput> { it.stages.isNotEmpty() }
                    .thenByDescending { seconds(it.start, it.end) }
                    .thenByDescending { it.end }
                    .thenBy { it.start }
                    .thenBy { it.source.orEmpty() },
            )
        val kept = mutableListOf<SleepSessionInput>()
        for (candidate in ordered) {
            val overlapping = kept.filter {
                candidate.start.isBefore(it.end) && it.start.isBefore(candidate.end)
            }
            if (overlapping.isEmpty()) {
                kept += candidate
                continue
            }
            val span = seconds(candidate.start, candidate.end)
            val remainders = subtract(candidate.start, candidate.end, overlapping)
            val covered = span - remainders.sumOf { (from, to) -> seconds(from, to) }
            val crossSourceDuplicate = overlapping.any { existing ->
                if (candidate.source == null || existing.source == null) return@any false
                if (candidate.source == existing.source) return@any false
                val existingSpan = seconds(existing.start, existing.end)
                val shared = seconds(maxOf(candidate.start, existing.start), minOf(candidate.end, existing.end))
                shared >= minOf(span, existingSpan) * DUPLICATE_RATIO && span <= existingSpan * SIMILAR_SPAN
            }
            if (covered >= span * DUPLICATE_RATIO || crossSourceDuplicate) continue
            remainders
                .filter { (from, to) -> seconds(from, to) >= MIN_REMAINDER_SECONDS }
                .forEach { (from, to) -> kept += candidate.copy(start = from, end = to) }
        }
        return kept.sortedByDescending { it.end }
    }

    private fun subtract(
        start: Instant,
        end: Instant,
        blocked: List<SleepSessionInput>,
    ): List<Pair<Instant, Instant>> {
        var remaining = listOf(start to end)
        for (block in blocked) {
            remaining = remaining.flatMap { (from, to) ->
                if (!from.isBefore(block.end) || !block.start.isBefore(to)) {
                    listOf(from to to)
                } else {
                    buildList {
                        if (from.isBefore(block.start)) add(from to block.start)
                        if (block.end.isBefore(to)) add(block.end to to)
                    }
                }
            }
        }
        return remaining
    }

    private fun seconds(from: Instant, to: Instant): Long = Duration.between(from, to).seconds.coerceAtLeast(0)

    private fun minutes(seconds: Long): Long = (seconds + 30) / 60

    private const val DUPLICATE_RATIO = 0.5
    private const val SIMILAR_SPAN = 1.25
    private const val MIN_REMAINDER_SECONDS = 60L
    private const val WAKEUP_MERGE_GAP_SECONDS = 60L
    private const val MIN_WAKEUP_SECONDS = 60L

    private val ASLEEP_STAGES = setOf(
        SleepSessionRecord.STAGE_TYPE_LIGHT,
        SleepSessionRecord.STAGE_TYPE_DEEP,
        SleepSessionRecord.STAGE_TYPE_REM,
        SleepSessionRecord.STAGE_TYPE_SLEEPING,
    )

    private val AWAKE_STAGES = setOf(
        SleepSessionRecord.STAGE_TYPE_AWAKE,
        SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
    )
}
