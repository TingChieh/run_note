package com.tingchieh.runnote.recording

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

enum class UploadStatus { PENDING, UPLOADING, FAILED, UPLOADED }

data class UploadItem(
    val idempotencyKey: String,
    val accountKey: String,
    val timezone: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val activeMs: Long,
    val previewDistanceM: Double,
    val pointCount: Int,
    val segmentCount: Int,
    val status: UploadStatus,
    val attemptCount: Int,
    val nextRetryAtMs: Long?,
    val lastError: String?,
    val permanentError: Boolean,
    val uploadedActivityId: String?,
    val serverDistanceM: Double?,
    val serverElapsedS: Double?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

/**
 * Durable state for recording and upload. Every multi-row change is one SQLite transaction, so a
 * process kill leaves either the old state or the new one.
 *
 * Recordings are not purged when a session ends: until uploaded they exist nowhere else. They are
 * keyed by the hashed account (see [com.tingchieh.runnote.cache.accountKeyOf]) and only ever read,
 * shown or uploaded for that account.
 *
 * Why a session was interrupted is kept in [stateDatabase], not in [database], which keeps the
 * schema the slice-4 app reads (see [RECORDING_SCHEMA_VERSION]).
 *
 * All methods block; call them off the main thread.
 */
class RecordingStore(private val database: RecordingDatabase, stateDatabase: RecordingStateDatabase) {
    private val dao = database.recordingDao()
    private val stateDao = stateDatabase.stateDao()

    /** The most recently written session of any account (see [RecordingDao.activeSession]). */
    fun loadActiveSession(): RecordingSession? = dao.activeSession()?.withLastPoint()

    /** [accountKey]'s unfinished session, if it has one. */
    fun loadActiveSession(accountKey: String): RecordingSession? = dao.activeSessionFor(accountKey)?.withLastPoint()

    fun loadSession(sessionId: String): RecordingSession? = dao.session(sessionId)?.withLastPoint()

    private fun RecordingSessionEntity.withLastPoint() =
        toModel(dao.lastPoint(sessionId)?.toModel(), interruptReasonOf(this))

    /** The stored reason, if it still describes this row (see [SessionInterruptEntity]). */
    private fun interruptReasonOf(row: RecordingSessionEntity): InterruptReason? {
        if (row.phase != RecordingPhase.RECOVERED.name || row.recoveredAtWallMs == null) return null
        val stored = stateDao.interrupt(row.sessionId)?.takeIf { it.recoveredAtWallMs == row.recoveredAtWallMs } ?: return null
        return InterruptReason.entries.firstOrNull { it.name == stored.reason }
    }

    /**
     * The reason is written before the session and removed after it, so a kill in between leaves
     * either no reason (shown as a system interruption) or one that no longer matches the row.
     */
    fun saveSession(session: RecordingSession) {
        val reason = session.interruptReason.takeIf { session.phase == RecordingPhase.RECOVERED }
        val recoveredAt = session.recoveredAtWallMs
        if (reason != null && recoveredAt != null) {
            stateDao.upsertInterrupts(listOf(SessionInterruptEntity(session.sessionId, reason.name, recoveredAt)))
            dao.upsertSession(session.toEntity())
        } else {
            dao.upsertSession(session.toEntity())
            stateDao.deleteInterrupt(session.sessionId)
        }
    }

    /** Stores [point] and the session that counts it together; false if the point was already stored. */
    fun appendPoint(session: RecordingSession, point: TrackPoint): Boolean {
        var inserted = false
        database.runInTransaction {
            inserted = dao.insertPoint(point.toEntity(session.sessionId)) != -1L
            if (inserted) dao.upsertSession(session.toEntity())
        }
        return inserted
    }

    fun points(sessionId: String): List<TrackPoint> = dao.points(sessionId).map { it.toModel() }

    /**
     * Moves a finishing session into the upload queue: insert the queue row (a repeat keeps the
     * first), then drop the points and the session, in one transaction.
     */
    fun finalize(session: RecordingSession, gpx: GpxWriter.Result, nowMs: Long): UploadItem {
        database.runInTransaction {
            val inserted = dao.insertQueueItem(
                UploadQueueEntity(
                    idempotencyKey = session.sessionId,
                    accountKey = session.accountKey,
                    timezone = session.timezone,
                    startedAtMs = session.startedAtWallMs,
                    endedAtMs = maxOf(session.lastPoint?.timeMs ?: session.startedAtWallMs, session.startedAtWallMs),
                    activeMs = session.accumulatedActiveMs,
                    previewDistanceM = session.distanceM,
                    pointCount = gpx.pointCount,
                    segmentCount = gpx.segmentCount,
                    status = UploadStatus.PENDING.name,
                    attemptCount = 0,
                    nextRetryAtMs = null,
                    lastError = null,
                    permanentError = false,
                    uploadedActivityId = null,
                    serverDistanceM = null,
                    serverElapsedS = null,
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs,
                ),
            )
            if (inserted != -1L) {
                // A repeat (row already queued) keeps the first payload, like the first row.
                dao.insertPayloadChunks(
                    gpx.xml.chunked(PAYLOAD_CHUNK_CHARS).mapIndexed { index, data ->
                        UploadPayloadChunkEntity(session.sessionId, index, data)
                    },
                )
            }
            dao.deletePoints(session.sessionId)
            dao.deleteSession(session.sessionId)
        }
        stateDao.deleteInterrupt(session.sessionId)
        return requireNotNull(dao.queueItem(session.sessionId)).toModel()
    }

    fun discard(sessionId: String) {
        database.runInTransaction {
            dao.deletePoints(sessionId)
            dao.deleteSession(sessionId)
        }
        stateDao.deleteInterrupt(sessionId)
    }

    fun queue(accountKey: String): List<UploadItem> = dao.queue(accountKey).map { it.toModel() }

    fun queueItem(key: String): UploadItem? = dao.queueItem(key)?.toModel()

    fun gpx(accountKey: String, key: String): String? = database.runInTransaction<String?> {
        if (dao.queueItem(key)?.accountKey != accountKey) return@runInTransaction null
        dao.payloadChunks(key).joinToString("").takeIf { it.isNotEmpty() }
    }

    /** Writes [item]'s mutable fields; the GPX is kept unless the item is uploaded. */
    fun updateQueueItem(item: UploadItem) {
        database.runInTransaction {
            val current = dao.queueItem(item.idempotencyKey) ?: return@runInTransaction
            if (current.accountKey != item.accountKey) return@runInTransaction
            dao.upsertQueueItem(
                current.copy(
                    status = item.status.name,
                    attemptCount = item.attemptCount,
                    nextRetryAtMs = item.nextRetryAtMs,
                    lastError = item.lastError,
                    permanentError = item.permanentError,
                    uploadedActivityId = item.uploadedActivityId,
                    serverDistanceM = item.serverDistanceM,
                    serverElapsedS = item.serverElapsedS,
                    updatedAtMs = item.updatedAtMs,
                ),
            )
            if (item.status == UploadStatus.UPLOADED) dao.deletePayload(item.idempotencyKey)
        }
    }

    fun deleteQueueItem(accountKey: String, key: String) {
        database.runInTransaction {
            if (dao.deleteQueueItem(accountKey, key) > 0) dao.deletePayload(key)
        }
    }

    /** An upload cut short by a process kill is simply pending again: the key makes it safe to resend. */
    fun resetInterruptedUploads() = dao.resetInterruptedUploads()

    fun pruneUploaded(accountKey: String, keep: Int = KEEP_UPLOADED) {
        database.runInTransaction {
            dao.pruneUploaded(accountKey, keep)
            dao.deleteOrphanPayloads()
        }
    }

    private fun RecordingSessionEntity.toModel(last: TrackPoint?, interruptReason: InterruptReason?) = RecordingSession(
        sessionId = sessionId,
        accountKey = accountKey,
        timezone = timezone,
        phase = runCatching { RecordingPhase.valueOf(phase) }.getOrDefault(RecordingPhase.RECOVERED),
        startedAtWallMs = startedAtWallMs,
        accumulatedActiveMs = accumulatedActiveMs,
        activeSinceWallMs = activeSinceWallMs,
        activeSinceElapsedMs = activeSinceElapsedMs,
        lastHeartbeatWallMs = lastHeartbeatWallMs,
        segment = segment,
        pointCount = pointCount,
        distanceM = distanceM,
        lastPoint = last,
        recoveredAtWallMs = recoveredAtWallMs,
        rejectedFixCount = rejectedFixCount,
        pointLimitReached = pointLimitReached,
        interruptReason = interruptReason,
    )

    private fun RecordingSession.toEntity() = RecordingSessionEntity(
        sessionId = sessionId,
        accountKey = accountKey,
        timezone = timezone,
        phase = phase.name,
        startedAtWallMs = startedAtWallMs,
        accumulatedActiveMs = accumulatedActiveMs,
        activeSinceWallMs = activeSinceWallMs,
        activeSinceElapsedMs = activeSinceElapsedMs,
        lastHeartbeatWallMs = lastHeartbeatWallMs,
        segment = segment,
        pointCount = pointCount,
        distanceM = distanceM,
        recoveredAtWallMs = recoveredAtWallMs,
        rejectedFixCount = rejectedFixCount,
        pointLimitReached = pointLimitReached,
    )

    private fun TrackPoint.toEntity(sessionId: String) =
        TrackPointEntity(sessionId, seq, segment, latitude, longitude, timeMs, accuracyM, altitudeM)

    private fun TrackPointEntity.toModel() =
        TrackPoint(seq, segment, latitude, longitude, timeMs, accuracyM, altitudeM)

    private fun UploadQueueEntity.toModel() = UploadItem(
        idempotencyKey = idempotencyKey,
        accountKey = accountKey,
        timezone = timezone,
        startedAtMs = startedAtMs,
        endedAtMs = endedAtMs,
        activeMs = activeMs,
        previewDistanceM = previewDistanceM,
        pointCount = pointCount,
        segmentCount = segmentCount,
        status = runCatching { UploadStatus.valueOf(status) }.getOrDefault(UploadStatus.PENDING),
        attemptCount = attemptCount,
        nextRetryAtMs = nextRetryAtMs,
        lastError = lastError,
        permanentError = permanentError,
        uploadedActivityId = uploadedActivityId,
        serverDistanceM = serverDistanceM,
        serverElapsedS = serverElapsedS,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
    )

    companion object {
        const val DATABASE_NAME = "runnote_recording.db"
        const val KEEP_UPLOADED = 10

        /** GPX characters per payload row: far below the 2 MiB cursor window even as UTF-8. */
        const val PAYLOAD_CHUNK_CHARS = 256 * 1024

        /**
         * Outside Android backup, with deleted rows overwritten on disk. A file left at v2 by a
         * pre-release build is brought back to v1, its interrupt reasons moved to [state].
         */
        fun openDatabase(
            context: Context,
            state: RecordingStateDatabase,
            path: String = File(context.applicationContext.noBackupFilesDir, DATABASE_NAME).absolutePath,
        ): RecordingDatabase =
            Room.databaseBuilder(context.applicationContext, RecordingDatabase::class.java, path)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .addMigrations(recordingDowngrade2To1 { state.stateDao().upsertInterrupts(it) })
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
                    }
                })
                .build()
    }
}
