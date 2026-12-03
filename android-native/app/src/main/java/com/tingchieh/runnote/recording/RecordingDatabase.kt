package com.tingchieh.runnote.recording

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Unfinished sessions: at most one per account. Only the signed-in account's session is live; one
 * of another account is parked as RECOVERED until that account signs in again.
 */
@Entity(tableName = "recording_session")
data class RecordingSessionEntity(
    @PrimaryKey @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "account_key") val accountKey: String,
    @ColumnInfo(name = "timezone") val timezone: String,
    @ColumnInfo(name = "phase") val phase: String,
    @ColumnInfo(name = "started_at_wall_ms") val startedAtWallMs: Long,
    @ColumnInfo(name = "accumulated_active_ms") val accumulatedActiveMs: Long,
    @ColumnInfo(name = "active_since_wall_ms") val activeSinceWallMs: Long?,
    @ColumnInfo(name = "active_since_elapsed_ms") val activeSinceElapsedMs: Long?,
    @ColumnInfo(name = "last_heartbeat_wall_ms") val lastHeartbeatWallMs: Long,
    @ColumnInfo(name = "segment") val segment: Int,
    @ColumnInfo(name = "point_count") val pointCount: Long,
    @ColumnInfo(name = "distance_m") val distanceM: Double,
    @ColumnInfo(name = "recovered_at_wall_ms") val recoveredAtWallMs: Long?,
    @ColumnInfo(name = "rejected_fix_count") val rejectedFixCount: Long,
    @ColumnInfo(name = "point_limit_reached") val pointLimitReached: Boolean,
    /** [InterruptReason] name; added in schema v2, null on older rows. */
    @ColumnInfo(name = "interrupt_reason") val interruptReason: String? = null,
)

/**
 * Accepted points. The primary key makes a replayed append a no-op, and the unique timestamp index
 * stops a fix redelivered after a restart from being stored twice.
 */
@Entity(
    tableName = "recording_points",
    primaryKeys = ["session_id", "seq"],
    indices = [Index(value = ["session_id", "time_ms"], unique = true)],
)
data class TrackPointEntity(
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "seq") val seq: Long,
    @ColumnInfo(name = "segment") val segment: Int,
    @ColumnInfo(name = "lat") val latitude: Double,
    @ColumnInfo(name = "lon") val longitude: Double,
    @ColumnInfo(name = "time_ms") val timeMs: Long,
    @ColumnInfo(name = "accuracy_m") val accuracyM: Float?,
    @ColumnInfo(name = "altitude_m") val altitudeM: Double?,
)

/**
 * A finished recording waiting for (or done with) upload. [idempotencyKey] is the session id and
 * the request's Idempotency-Key. The GPX itself lives in [UploadPayloadChunkEntity] rows so no
 * single row outgrows Android's 2 MiB cursor window; it is deleted once the server has the activity.
 */
@Entity(
    tableName = "upload_queue",
    indices = [Index(value = ["account_key", "created_at_ms"])],
)
data class UploadQueueEntity(
    @PrimaryKey @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    @ColumnInfo(name = "account_key") val accountKey: String,
    @ColumnInfo(name = "timezone") val timezone: String,
    @ColumnInfo(name = "started_at_ms") val startedAtMs: Long,
    @ColumnInfo(name = "ended_at_ms") val endedAtMs: Long,
    @ColumnInfo(name = "active_ms") val activeMs: Long,
    @ColumnInfo(name = "preview_distance_m") val previewDistanceM: Double,
    @ColumnInfo(name = "point_count") val pointCount: Int,
    @ColumnInfo(name = "segment_count") val segmentCount: Int,
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "attempt_count") val attemptCount: Int,
    @ColumnInfo(name = "next_retry_at_ms") val nextRetryAtMs: Long?,
    @ColumnInfo(name = "last_error") val lastError: String?,
    @ColumnInfo(name = "permanent_error") val permanentError: Boolean,
    @ColumnInfo(name = "uploaded_activity_id") val uploadedActivityId: String?,
    @ColumnInfo(name = "server_distance_m") val serverDistanceM: Double?,
    @ColumnInfo(name = "server_elapsed_s") val serverElapsedS: Double?,
    @ColumnInfo(name = "created_at_ms") val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long,
)

/** One slice (at most [RecordingStore.PAYLOAD_CHUNK_CHARS] characters) of a queued run's GPX. */
@Entity(
    tableName = "upload_payload",
    primaryKeys = ["idempotency_key", "chunk_index"],
)
data class UploadPayloadChunkEntity(
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    @ColumnInfo(name = "chunk_index") val chunkIndex: Int,
    @ColumnInfo(name = "data") val data: String,
)

@Dao
interface RecordingDao {
    /**
     * The session written to most recently, whatever its account: what a process without a
     * signed-in account (a sticky service restart) continues. A parked session's last write is the
     * moment it was parked, so the account that recorded after it comes first.
     */
    @Query("SELECT * FROM recording_session ORDER BY last_heartbeat_wall_ms DESC, started_at_wall_ms DESC LIMIT 1")
    fun activeSession(): RecordingSessionEntity?

    @Query("SELECT * FROM recording_session WHERE account_key = :accountKey ORDER BY started_at_wall_ms DESC LIMIT 1")
    fun activeSessionFor(accountKey: String): RecordingSessionEntity?

    @Query("SELECT * FROM recording_session WHERE session_id = :sessionId")
    fun session(sessionId: String): RecordingSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertSession(row: RecordingSessionEntity)

    @Query("DELETE FROM recording_session WHERE session_id = :sessionId")
    fun deleteSession(sessionId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertPoint(row: TrackPointEntity): Long

    @Query("SELECT * FROM recording_points WHERE session_id = :sessionId ORDER BY seq")
    fun points(sessionId: String): List<TrackPointEntity>

    @Query("SELECT * FROM recording_points WHERE session_id = :sessionId ORDER BY seq DESC LIMIT 1")
    fun lastPoint(sessionId: String): TrackPointEntity?

    @Query("SELECT COUNT(*) FROM recording_points WHERE session_id = :sessionId")
    fun pointCount(sessionId: String): Long

    @Query("DELETE FROM recording_points WHERE session_id = :sessionId")
    fun deletePoints(sessionId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertQueueItem(row: UploadQueueEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertQueueItem(row: UploadQueueEntity)

    @Query("SELECT * FROM upload_queue WHERE account_key = :accountKey ORDER BY created_at_ms DESC")
    fun queue(accountKey: String): List<UploadQueueEntity>

    @Query("SELECT * FROM upload_queue WHERE idempotency_key = :key")
    fun queueItem(key: String): UploadQueueEntity?

    @Query("DELETE FROM upload_queue WHERE account_key = :accountKey AND idempotency_key = :key")
    fun deleteQueueItem(accountKey: String, key: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPayloadChunks(rows: List<UploadPayloadChunkEntity>)

    @Query("SELECT data FROM upload_payload WHERE idempotency_key = :key ORDER BY chunk_index")
    fun payloadChunks(key: String): List<String>

    @Query("SELECT COUNT(*) FROM upload_payload WHERE idempotency_key = :key")
    fun payloadChunkCount(key: String): Int

    @Query("DELETE FROM upload_payload WHERE idempotency_key = :key")
    fun deletePayload(key: String)

    @Query("DELETE FROM upload_payload WHERE idempotency_key NOT IN (SELECT idempotency_key FROM upload_queue)")
    fun deleteOrphanPayloads()

    /** A request cut off by process death is due again now (the server dedups it by its key). */
    @Query("UPDATE upload_queue SET status = 'PENDING', next_retry_at_ms = NULL WHERE status = 'UPLOADING'")
    fun resetInterruptedUploads()

    @Query(
        "DELETE FROM upload_queue WHERE account_key = :accountKey AND status = 'UPLOADED' " +
            "AND idempotency_key NOT IN (SELECT idempotency_key FROM upload_queue " +
            "WHERE account_key = :accountKey AND status = 'UPLOADED' ORDER BY created_at_ms DESC LIMIT :keep)",
    )
    fun pruneUploaded(accountKey: String, keep: Int)
}

const val RECORDING_SCHEMA_VERSION = 2

/** v2: why a RECOVERED session was interrupted (so a parked account switch can say so). */
val RECORDING_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE recording_session ADD COLUMN interrupt_reason TEXT")
    }
}

@Database(
    entities = [RecordingSessionEntity::class, TrackPointEntity::class, UploadQueueEntity::class, UploadPayloadChunkEntity::class],
    version = RECORDING_SCHEMA_VERSION,
    exportSchema = true,
)
abstract class RecordingDatabase : RoomDatabase() {
    abstract fun recordingDao(): RecordingDao
}
