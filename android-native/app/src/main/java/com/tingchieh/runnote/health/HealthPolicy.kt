package com.tingchieh.runnote.health

import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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
        val stages = summaries.mapNotNull { it.stages }
        return SleepDaySummary(
            bedtime = parts.minOf { it.start },
            wakeTime = parts.maxOf { it.end },
            inBedMinutes = summaries.sumOf { it.inBedMinutes },
            asleepMinutes = summaries.sumOf { it.asleepMinutes },
            stages = if (stages.isEmpty()) {
                null
            } else {
                SleepStageMinutes(
                    awake = stages.sumOf { it.awake },
                    light = stages.sumOf { it.light },
                    deep = stages.sumOf { it.deep },
                    rem = stages.sumOf { it.rem },
                    awakeInBed = stages.sumOf { it.awakeInBed },
                )
            },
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

        return SleepDaySummary(
            bedtime = session.start,
            wakeTime = session.end,
            inBedMinutes = minutes(spanSeconds),
            asleepMinutes = minutes(asleep),
            stages = if (detailed) {
                SleepStageMinutes(minutes(awake), minutes(light), minutes(deep), minutes(rem), minutes(awakeInBed))
            } else {
                null
            },
        )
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
}
