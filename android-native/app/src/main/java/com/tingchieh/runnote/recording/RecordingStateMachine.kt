package com.tingchieh.runnote.recording

/**
 * Pure transitions of [RecordingSession]. A call that does not apply to the current phase returns
 * the session unchanged, so a double tap or a stale notification action is harmless.
 */
object RecordingStateMachine {
    /** The server's GPX parser limits (backend/app/modules/gpx/parser.py). */
    const val MAX_POINTS = 50_000L
    const val MAX_SEGMENTS = 1_000

    fun start(
        sessionId: String,
        accountKey: String,
        timezone: String,
        nowWallMs: Long,
        nowElapsedMs: Long,
    ) = RecordingSession(
        sessionId = sessionId,
        accountKey = accountKey,
        timezone = timezone,
        phase = RecordingPhase.RECORDING,
        startedAtWallMs = nowWallMs,
        accumulatedActiveMs = 0,
        activeSinceWallMs = nowWallMs,
        activeSinceElapsedMs = nowElapsedMs,
        lastHeartbeatWallMs = nowWallMs,
        segment = 0,
        pointCount = 0,
        distanceM = 0.0,
        lastPoint = null,
    )

    fun pause(session: RecordingSession, nowWallMs: Long, nowElapsedMs: Long): RecordingSession {
        if (session.phase != RecordingPhase.RECORDING) return session
        return session.closeInterval(nowWallMs, nowElapsedMs).copy(phase = RecordingPhase.PAUSED)
    }

    /**
     * Recording stopped without the user asking (the foreground service could not start, so no
     * GPS arrives): close the interval now and wait as RECOVERED for an explicit 继续.
     */
    fun interrupt(session: RecordingSession, nowWallMs: Long, nowElapsedMs: Long): RecordingSession {
        if (session.phase != RecordingPhase.RECORDING) return session
        return session.closeInterval(nowWallMs, nowElapsedMs).copy(
            phase = RecordingPhase.RECOVERED,
            recoveredAtWallMs = nowWallMs,
            interruptReason = InterruptReason.SERVICE_REFUSED,
        )
    }

    /**
     * Another account signed in while this session was unfinished: stop counting, keep every
     * point, and wait as RECOVERED until the session's own account signs in and resumes or
     * finishes it. A session that was already RECOVERED (after a process death or a refused
     * service) is marked parked too, so nothing resumes it automatically. A FINISHING one is left
     * alone (it is completed on load).
     */
    fun park(session: RecordingSession, nowWallMs: Long, nowElapsedMs: Long): RecordingSession = when (session.phase) {
        RecordingPhase.RECORDING, RecordingPhase.PAUSED, RecordingPhase.RECOVERED ->
            if (session.isParked) session else session.closeInterval(nowWallMs, nowElapsedMs).copy(
                phase = RecordingPhase.RECOVERED,
                recoveredAtWallMs = nowWallMs,
                interruptReason = InterruptReason.ACCOUNT_SWITCH,
            )
        else -> session
    }

    /**
     * Opens a new segment, so the server never measures distance across the gap. When the last
     * segment the server accepts is already used ([RecordingSession.segmentLimitReached]) the
     * session stays as it is: reusing that segment would bridge the gap, so the run can only be
     * finished.
     */
    fun resume(session: RecordingSession, nowWallMs: Long, nowElapsedMs: Long): RecordingSession {
        if (session.phase != RecordingPhase.PAUSED && session.phase != RecordingPhase.RECOVERED) return session
        if (session.segmentLimitReached) return session
        val segmentUsed = session.lastPoint?.segment == session.segment
        val next = if (segmentUsed) session.segment + 1 else session.segment
        return session.copy(
            phase = RecordingPhase.RECORDING,
            activeSinceWallMs = nowWallMs,
            activeSinceElapsedMs = nowElapsedMs,
            lastHeartbeatWallMs = nowWallMs,
            segment = next,
        )
    }

    fun beginFinish(session: RecordingSession, nowWallMs: Long, nowElapsedMs: Long): RecordingSession =
        when (session.phase) {
            RecordingPhase.RECORDING ->
                session.closeInterval(nowWallMs, nowElapsedMs).copy(phase = RecordingPhase.FINISHING)
            RecordingPhase.PAUSED, RecordingPhase.RECOVERED -> session.copy(phase = RecordingPhase.FINISHING)
            else -> session
        }

    /**
     * Applied once to a session read from disk when no engine in this process owns it. The open
     * interval ends at the last heartbeat: time after it was never measured, and the monotonic
     * clock base may not survive a reboot, so it is dropped.
     */
    fun recover(session: RecordingSession, nowWallMs: Long): RecordingSession = when (session.phase) {
        RecordingPhase.RECORDING -> {
            val since = session.activeSinceWallMs ?: session.lastHeartbeatWallMs
            val measured = (session.lastHeartbeatWallMs - since).coerceAtLeast(0)
            session.copy(
                phase = RecordingPhase.RECOVERED,
                accumulatedActiveMs = session.accumulatedActiveMs + measured,
                activeSinceWallMs = null,
                activeSinceElapsedMs = null,
                recoveredAtWallMs = nowWallMs,
                interruptReason = InterruptReason.PROCESS_DEATH,
            )
        }
        else -> session.copy(activeSinceElapsedMs = null, activeSinceWallMs = null)
    }

    fun heartbeat(session: RecordingSession, nowWallMs: Long): RecordingSession =
        if (session.phase == RecordingPhase.RECORDING && nowWallMs > session.lastHeartbeatWallMs) {
            session.copy(lastHeartbeatWallMs = nowWallMs)
        } else {
            session
        }

    /** Returns the updated session and the point to persist, or null when the fix is dropped. */
    fun acceptFix(session: RecordingSession, fix: LocationFix, nowWallMs: Long): Pair<RecordingSession, TrackPoint?> {
        if (session.phase != RecordingPhase.RECORDING) return session to null
        val beat = heartbeat(session, nowWallMs)
        if (session.pointCount >= MAX_POINTS) {
            return beat.copy(pointLimitReached = true) to null
        }
        return when (val decision = TrackFilter.evaluate(fix, session.lastPoint, session.segment, session.activeSinceWallMs)) {
            is FixDecision.Rejected -> beat.copy(rejectedFixCount = session.rejectedFixCount + 1) to null
            is FixDecision.Accepted -> {
                val point = TrackPoint(
                    seq = session.pointCount,
                    segment = session.segment,
                    latitude = fix.latitude,
                    longitude = fix.longitude,
                    timeMs = fix.timeMs,
                    accuracyM = fix.accuracyM,
                    altitudeM = fix.altitudeM,
                )
                beat.copy(
                    pointCount = session.pointCount + 1,
                    distanceM = session.distanceM + decision.distanceDeltaM,
                    lastPoint = point,
                ) to point
            }
        }
    }

    private fun RecordingSession.closeInterval(nowWallMs: Long, nowElapsedMs: Long): RecordingSession {
        val open = when {
            activeSinceElapsedMs != null -> nowElapsedMs - activeSinceElapsedMs
            activeSinceWallMs != null -> nowWallMs - activeSinceWallMs
            else -> 0L
        }.coerceAtLeast(0)
        return copy(
            accumulatedActiveMs = accumulatedActiveMs + open,
            activeSinceWallMs = null,
            activeSinceElapsedMs = null,
            lastHeartbeatWallMs = maxOf(lastHeartbeatWallMs, nowWallMs),
        )
    }
}
