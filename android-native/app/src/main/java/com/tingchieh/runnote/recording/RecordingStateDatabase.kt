package com.tingchieh.runnote.recording

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import java.io.File

/**
 * Why a RECOVERED session stopped ([InterruptReason]). It is kept beside, not inside,
 * [RecordingDatabase], so that file keeps the schema the slice-4 app can open after a rollback.
 *
 * A row counts only while the session is still RECOVERED at [recoveredAtWallMs]: an older app
 * can resume or re-interrupt the session without knowing about this file, and then the row no
 * longer describes it.
 */
@Entity(tableName = "session_interrupt")
data class SessionInterruptEntity(
    @PrimaryKey @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "reason") val reason: String,
    @ColumnInfo(name = "recovered_at_wall_ms") val recoveredAtWallMs: Long,
)

@Dao
interface RecordingStateDao {
    @Query("SELECT * FROM session_interrupt WHERE session_id = :sessionId")
    fun interrupt(sessionId: String): SessionInterruptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertInterrupts(rows: List<SessionInterruptEntity>)

    @Query("DELETE FROM session_interrupt WHERE session_id = :sessionId")
    fun deleteInterrupt(sessionId: String)
}

const val RECORDING_STATE_SCHEMA_VERSION = 1

@Database(entities = [SessionInterruptEntity::class], version = RECORDING_STATE_SCHEMA_VERSION, exportSchema = true)
abstract class RecordingStateDatabase : RoomDatabase() {
    abstract fun stateDao(): RecordingStateDao

    companion object {
        const val DATABASE_NAME = "runnote_recording_state.db"

        /** Beside the recording database: outside Android backup. */
        fun open(
            context: Context,
            path: String = File(context.applicationContext.noBackupFilesDir, DATABASE_NAME).absolutePath,
        ): RecordingStateDatabase =
            Room.databaseBuilder(context.applicationContext, RecordingStateDatabase::class.java, path)
                .setJournalMode(JournalMode.TRUNCATE)
                .build()
    }
}
