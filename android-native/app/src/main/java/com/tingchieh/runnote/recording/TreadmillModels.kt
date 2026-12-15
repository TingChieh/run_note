package com.tingchieh.runnote.recording

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Serializable
enum class TreadmillPhase {
    RECORDING,
    PAUSED,
    RECOVERED,
}

@Serializable
data class TreadmillPrefs(
    val lastSpeedKmh: Double? = null,
    val lastInclinePct: Double? = null,
    val lastShoeId: String? = null,
)

/**
 * Durable state for an active indoor treadmill timer session.
 *
 * Uses monotonic elapsed time while alive and persisted wall-clock anchor across process deaths
 * so switching apps, locking the screen, or OS reclamation keeps elapsed duration accurate
 * without requiring GPS or a foreground location service.
 */
@Serializable
data class TreadmillSession(
    val sessionId: String,
    val accountKey: String,
    val timezone: String,
    val phase: TreadmillPhase,
    val startedAtWallMs: Long,
    val accumulatedActiveMs: Long,
    val activeSinceWallMs: Long?,
    val activeSinceElapsedMs: Long?,
    val lastHeartbeatWallMs: Long,
    val currentSpeedKmh: Double? = null,
    val currentInclinePct: Double? = null,
    val accumulatedEstimatedDistanceM: Double = 0.0,
    val hasEstimatedDistance: Boolean = false,
) {
    fun elapsedMs(nowElapsedMs: Long): Long {
        val open = if (phase == TreadmillPhase.RECORDING && activeSinceElapsedMs != null) {
            (nowElapsedMs - activeSinceElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }
        return accumulatedActiveMs + open
    }

    /**
     * Piecewise-integrated distance preview in metres when the user has selected a treadmill speed.
     * Returns null if no speed was ever set, so no distance is fabricated.
     */
    fun estimatedDistanceM(nowElapsedMs: Long): Double? {
        val speed = currentSpeedKmh
        val openDeltaM = if (phase == TreadmillPhase.RECORDING && activeSinceElapsedMs != null && speed != null && speed > 0.0) {
            val openMs = (nowElapsedMs - activeSinceElapsedMs).coerceAtLeast(0L)
            (speed * 1000.0 / 3_600_000.0) * openMs
        } else {
            0.0
        }
        if (!hasEstimatedDistance && openDeltaM <= 0.0 && speed == null) return null
        return (accumulatedEstimatedDistanceM + openDeltaM).coerceAtLeast(0.0)
    }

    val isActive: Boolean
        get() = phase == TreadmillPhase.RECORDING || phase == TreadmillPhase.PAUSED || phase == TreadmillPhase.RECOVERED
}

/** Pure transitions for [TreadmillSession]. */
object TreadmillStateMachine {
    /** Beyond 6 hours without a live process we park as RECOVERED at the last heartbeat. */
    const val MAX_SEAMLESS_RECOVERY_MS = 6L * 3_600_000L

    fun start(
        sessionId: String,
        accountKey: String,
        timezone: String,
        nowWallMs: Long,
        nowElapsedMs: Long,
        initialSpeedKmh: Double? = null,
        initialInclinePct: Double? = null,
    ): TreadmillSession {
        val speed = initialSpeedKmh?.let { TreadmillMath.clampSpeedKmh(it) }
        val incline = initialInclinePct?.let { TreadmillMath.clampInclinePct(it) }
        return TreadmillSession(
            sessionId = sessionId,
            accountKey = accountKey,
            timezone = timezone,
            phase = TreadmillPhase.RECORDING,
            startedAtWallMs = nowWallMs,
            accumulatedActiveMs = 0L,
            activeSinceWallMs = nowWallMs,
            activeSinceElapsedMs = nowElapsedMs,
            lastHeartbeatWallMs = nowWallMs,
            currentSpeedKmh = speed,
            currentInclinePct = incline,
            accumulatedEstimatedDistanceM = 0.0,
            hasEstimatedDistance = speed != null,
        )
    }

    fun pause(session: TreadmillSession, nowWallMs: Long, nowElapsedMs: Long): TreadmillSession {
        if (session.phase != TreadmillPhase.RECORDING) return session
        return session.closeInterval(nowWallMs, nowElapsedMs).copy(phase = TreadmillPhase.PAUSED)
    }

    fun resume(session: TreadmillSession, nowWallMs: Long, nowElapsedMs: Long): TreadmillSession {
        if (session.phase != TreadmillPhase.PAUSED && session.phase != TreadmillPhase.RECOVERED) return session
        return session.copy(
            phase = TreadmillPhase.RECORDING,
            activeSinceWallMs = nowWallMs,
            activeSinceElapsedMs = nowElapsedMs,
            lastHeartbeatWallMs = maxOf(session.lastHeartbeatWallMs, nowWallMs),
        )
    }

    fun updateSpeed(
        session: TreadmillSession,
        speedKmh: Double?,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ): TreadmillSession {
        val nextSpeed = speedKmh?.let { TreadmillMath.clampSpeedKmh(it) }
        if (session.phase != TreadmillPhase.RECORDING) {
            return session.copy(
                currentSpeedKmh = nextSpeed,
                hasEstimatedDistance = session.hasEstimatedDistance || nextSpeed != null,
            )
        }
        val closed = session.closeInterval(nowWallMs, nowElapsedMs)
        return closed.copy(
            phase = TreadmillPhase.RECORDING,
            activeSinceWallMs = nowWallMs,
            activeSinceElapsedMs = nowElapsedMs,
            currentSpeedKmh = nextSpeed,
            hasEstimatedDistance = closed.hasEstimatedDistance || nextSpeed != null,
        )
    }

    fun updateIncline(session: TreadmillSession, inclinePct: Double?): TreadmillSession =
        session.copy(currentInclinePct = inclinePct?.let { TreadmillMath.clampInclinePct(it) })

    fun heartbeat(session: TreadmillSession, nowWallMs: Long, nowElapsedMs: Long): TreadmillSession {
        if (session.phase != TreadmillPhase.RECORDING) return session
        val closed = session.closeInterval(nowWallMs, nowElapsedMs)
        return closed.copy(
            phase = TreadmillPhase.RECORDING,
            activeSinceWallMs = nowWallMs,
            activeSinceElapsedMs = nowElapsedMs,
        )
    }

    /**
     * Reconciles a session loaded from disk after process death or reboot.
     *
     * Because indoor timing does not drop GPS fixes when backgrounded, normal background durations
     * (0..6 h) fold seamlessly into elapsed time and re-anchor to the new monotonic clock.
     */
    fun recover(session: TreadmillSession, nowWallMs: Long, nowElapsedMs: Long): TreadmillSession {
        if (session.phase != TreadmillPhase.RECORDING) {
            return session.copy(activeSinceWallMs = null, activeSinceElapsedMs = null)
        }
        val sinceWall = session.activeSinceWallMs ?: session.lastHeartbeatWallMs
        val wallDelta = nowWallMs - sinceWall
        if (wallDelta in 0L..MAX_SEAMLESS_RECOVERY_MS) {
            val deltaM = integrateDistanceM(session.currentSpeedKmh, wallDelta)
            return session.copy(
                accumulatedActiveMs = session.accumulatedActiveMs + wallDelta,
                accumulatedEstimatedDistanceM = session.accumulatedEstimatedDistanceM + deltaM,
                hasEstimatedDistance = session.hasEstimatedDistance || deltaM > 0.0,
                activeSinceWallMs = nowWallMs,
                activeSinceElapsedMs = nowElapsedMs,
                lastHeartbeatWallMs = maxOf(session.lastHeartbeatWallMs, nowWallMs),
            )
        }
        val safeDelta = (session.lastHeartbeatWallMs - sinceWall).coerceAtLeast(0L)
        val deltaM = integrateDistanceM(session.currentSpeedKmh, safeDelta)
        return session.copy(
            phase = TreadmillPhase.RECOVERED,
            accumulatedActiveMs = session.accumulatedActiveMs + safeDelta,
            accumulatedEstimatedDistanceM = session.accumulatedEstimatedDistanceM + deltaM,
            hasEstimatedDistance = session.hasEstimatedDistance || deltaM > 0.0,
            activeSinceWallMs = null,
            activeSinceElapsedMs = null,
        )
    }

    private fun TreadmillSession.closeInterval(nowWallMs: Long, nowElapsedMs: Long): TreadmillSession {
        val openMs = when {
            activeSinceElapsedMs != null -> nowElapsedMs - activeSinceElapsedMs
            activeSinceWallMs != null -> nowWallMs - activeSinceWallMs
            else -> 0L
        }.coerceAtLeast(0L)
        val deltaM = integrateDistanceM(currentSpeedKmh, openMs)
        return copy(
            accumulatedActiveMs = accumulatedActiveMs + openMs,
            accumulatedEstimatedDistanceM = accumulatedEstimatedDistanceM + deltaM,
            hasEstimatedDistance = hasEstimatedDistance || deltaM > 0.0,
            activeSinceWallMs = null,
            activeSinceElapsedMs = null,
            lastHeartbeatWallMs = maxOf(lastHeartbeatWallMs, nowWallMs),
        )
    }

    private fun integrateDistanceM(speedKmh: Double?, durationMs: Long): Double {
        if (speedKmh == null || speedKmh <= 0.0 || durationMs <= 0L) return 0.0
        return (speedKmh * 1000.0 / 3_600_000.0) * durationMs
    }
}

@Serializable
data class ManualActivityDraft(
    val idempotencyKey: String,
    val accountKey: String,
    val timezone: String,
    val title: String? = null,
    val distanceM: Double,
    val timerSeconds: Double,
    val elapsedSeconds: Double? = null,
    val activityDate: String,
    val startedAtIso: String? = null,
    val endedAtIso: String? = null,
    val category: String = DEFAULT_TREADMILL_CATEGORY,
    val notes: String = "",
    val tags: List<String> = emptyList(),
    val shoeId: String? = null,
    val caloriesKcal: Int? = null,
    val steps: Int? = null,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    val mode: String = MODE_TREADMILL,
    val recordingMethod: String = METHOD_QUICK_LOG,
    val inclinePct: Double? = null,
    val avgSpeedKmhHint: Double? = null,
) {
    companion object {
        const val MODE_TREADMILL = "treadmill"
        const val MODE_MANUAL = "manual"
        const val METHOD_TIMER = "timer"
        const val METHOD_QUICK_LOG = "quick_log"
        const val DEFAULT_TREADMILL_CATEGORY = "跑步机"
    }
}

@Serializable
data class TreadmillUploadItem(
    val idempotencyKey: String,
    val accountKey: String,
    val draft: ManualActivityDraft,
    val status: UploadStatus = UploadStatus.PENDING,
    val attemptCount: Int = 0,
    val nextRetryAtMs: Long? = null,
    val lastError: String? = null,
    val permanentError: Boolean = false,
    val uploadedActivityId: String? = null,
    val serverDistanceM: Double? = null,
    val serverElapsedS: Double? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

data class TreadmillReviewSeed(
    val sessionId: String? = null,
    val recordingMethod: String,
    val startedAtWallMs: Long?,
    val endedAtWallMs: Long?,
    val timerSeconds: Int,
    val elapsedSeconds: Int,
    val initialDistanceKm: Double?,
    val inclinePct: Double?,
    val shoeId: String?,
    val speedKmhHint: Double?,
    val wasEstimated: Boolean,
)

object TreadmillMath {
    const val MIN_SPEED_KMH = 1.0
    const val MAX_SPEED_KMH = 25.0
    const val SLIDER_SPEED_MIN = 3.0
    const val SLIDER_SPEED_MAX = 20.0
    const val MIN_INCLINE_PCT = -10.0
    const val MAX_INCLINE_PCT = 40.0
    const val SLIDER_INCLINE_MIN = 0.0
    const val SLIDER_INCLINE_MAX = 15.0
    const val MAX_DISTANCE_KM = 200.0
    const val MIN_DISTANCE_KM = 0.01

    fun clampSpeedKmh(value: Double): Double =
        ((value * 2.0).roundToInt() / 2.0).coerceIn(MIN_SPEED_KMH, MAX_SPEED_KMH)

    fun clampInclinePct(value: Double): Double =
        ((value * 2.0).roundToInt() / 2.0).coerceIn(MIN_INCLINE_PCT, MAX_INCLINE_PCT)

    fun roundDistanceKm(km: Double): Double =
        ((km * 100.0).roundToLong() / 100.0).coerceIn(MIN_DISTANCE_KM, MAX_DISTANCE_KM)

    fun formatSpeedKmh(speedKmh: Double?): String =
        if (speedKmh == null || !speedKmh.isFinite() || speedKmh <= 0.0) {
            "—"
        } else {
            String.format(Locale.ROOT, "%.1f", speedKmh)
        }

    fun formatInclinePct(inclinePct: Double?): String =
        if (inclinePct == null || !inclinePct.isFinite()) {
            "0.0%"
        } else {
            String.format(Locale.ROOT, "%.1f%%", inclinePct)
        }

    fun paceFromSpeedKmh(speedKmh: Double?): String {
        if (speedKmh == null || !speedKmh.isFinite() || speedKmh <= 0.5) return "—"
        val secondsPerKm = (3600.0 / speedKmh).roundToLong()
        if (secondsPerKm <= 0L || secondsPerKm > 3600L) return "—"
        return String.format(Locale.ROOT, "%d'%02d\"/km", secondsPerKm / 60, secondsPerKm % 60)
    }

    fun speedKmhFromMetrics(distanceM: Double, durationSeconds: Double): Double? {
        if (!distanceM.isFinite() || !durationSeconds.isFinite() || distanceM <= 0.0 || durationSeconds <= 0.0) return null
        val speed = (distanceM / 1000.0) / (durationSeconds / 3600.0)
        return speed.takeIf { it.isFinite() && it > 0.0 && it < 100.0 }
    }

    fun defaultTreadmillTitle(localHour: Int): String = when (localHour) {
        in 5..10 -> "晨间跑步机"
        in 11..13 -> "午间跑步机"
        in 14..17 -> "午后跑步机"
        in 18..21 -> "晚间跑步机"
        else -> "夜间跑步机"
    }
}
