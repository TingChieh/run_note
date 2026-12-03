package com.tingchieh.runnote.recording

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A recording database created by the slice-4 build (schema v1, from the committed export) opens
 * with the current build through [RecordingStore.openDatabase]: Room validates every table against
 * the current schema, and an unfinished run and a queued upload survive with their points.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun schemaDir(): File {
        val configured = System.getProperty("runnote.roomSchemas")
        val dir = File(configured ?: "schemas", RecordingDatabase::class.java.name)
        check(dir.isDirectory) { "Room schema exports missing: $dir" }
        return dir
    }

    private fun createSql(version: Int): List<String> {
        val root = Json.parseToJsonElement(File(schemaDir(), "$version.json").readText()).jsonObject
        val database = root.getValue("database").jsonObject
        assertEquals(version, database.getValue("version").jsonPrimitive.int)
        val statements = mutableListOf<String>()
        for (entity in database.getValue("entities").jsonArray) {
            val obj = entity.jsonObject
            val table = obj.getValue("tableName").jsonPrimitive.content
            statements += obj.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)
            obj["indices"]?.jsonArray?.forEach { index ->
                statements += index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)
            }
        }
        database["setupQueries"]?.jsonArray?.forEach { statements += it.jsonPrimitive.content }
        return statements
    }

    @Test
    fun everyVersionUpToCurrentHasAnExportedSchema() {
        (1..RECORDING_SCHEMA_VERSION).forEach { assertTrue("missing schema $it", File(schemaDir(), "$it.json").isFile) }
    }

    @Test
    fun migratesV1ToCurrentKeepingTheUnfinishedRunAndTheQueue() {
        val name = "recording-migration-${System.nanoTime()}.db"
        val path = context.getDatabasePath(name).apply { parentFile?.mkdirs() }.absolutePath
        val v1 = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(path)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        createSql(1).forEach(db::execSQL)
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        v1.writableDatabase.apply {
            execSQL(
                "INSERT INTO recording_session (session_id, account_key, timezone, phase, started_at_wall_ms, " +
                    "accumulated_active_ms, active_since_wall_ms, active_since_elapsed_ms, last_heartbeat_wall_ms, segment, " +
                    "point_count, distance_m, recovered_at_wall_ms, rejected_fix_count, point_limit_reached) " +
                    "VALUES ('s1', 'acct', 'Asia/Shanghai', 'RECOVERED', 1000, 5000, NULL, NULL, 6000, 0, 2, 12.5, 7000, 0, 0)",
            )
            execSQL("INSERT INTO recording_points VALUES ('s1', 0, 0, 31.23, 121.47, 2000, 5.0, NULL)")
            execSQL("INSERT INTO recording_points VALUES ('s1', 1, 0, 31.2301, 121.47, 3000, 5.0, NULL)")
            execSQL(
                "INSERT INTO upload_queue VALUES ('q1', 'acct', 'UTC', 1, 2, 1, 10.0, 2, 1, 'PENDING', 0, NULL, NULL, 0, " +
                    "NULL, NULL, NULL, 1, 1)",
            )
            execSQL("INSERT INTO upload_payload VALUES ('q1', 0, '<gpx/>')")
        }
        v1.close()

        // The production builder (no main-thread queries), as the app opens it.
        val migrated = RecordingStore.openDatabase(context, path)
        val store = RecordingStore(migrated)
        runBlocking(Dispatchers.IO) { assertMigrated(store) }
        migrated.close()
        context.deleteDatabase(name)
    }

    private fun assertMigrated(store: RecordingStore) {
        val session = store.loadActiveSession("acct")!!
        assertEquals(RecordingPhase.RECOVERED, session.phase)
        assertEquals(2, session.pointCount)
        assertEquals(1, session.lastPoint!!.seq)
        assertNull("rows from v1 have no reason (shown as a system interruption)", session.interruptReason)
        assertEquals(2, store.points("s1").size)
        assertEquals("<gpx/>", store.gpx("acct", "q1"))

        store.saveSession(session.copy(interruptReason = InterruptReason.ACCOUNT_SWITCH))
        assertEquals(InterruptReason.ACCOUNT_SWITCH, store.loadSession("s1")!!.interruptReason)
    }
}
