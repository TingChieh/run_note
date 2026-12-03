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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The recording database must stay readable by the slice-4 app (#213, base `fcb5a85`): that build
 * knows only schema v1 and has no downgrade path, so after a rollback a newer file would crash it
 * on the first read. Room accepts a file when its `user_version` matches and the identity hash in
 * `room_master_table` matches the build's, so these tests compare both against the committed v1
 * export, which `fcb5a85` was built from.
 *
 * Interrupt reasons live in [RecordingStateDatabase] instead. A file a pre-release build of #214
 * raised to v2 is brought back to v1 without losing rows or reasons.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val files = mutableListOf<String>()

    @After
    fun cleanUp() = files.forEach { context.deleteDatabase(it) }

    private fun schemaDir(): File {
        val configured = System.getProperty("runnote.roomSchemas")
        val dir = File(configured ?: "schemas", RecordingDatabase::class.java.name)
        check(dir.isDirectory) { "Room schema exports missing: $dir" }
        return dir
    }

    private fun schema(version: Int) =
        Json.parseToJsonElement(File(schemaDir(), "$version.json").readText()).jsonObject.getValue("database").jsonObject

    private fun createSql(version: Int): List<String> {
        val database = schema(version)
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

    private fun newPath(): String {
        val name = "recording-compat-${System.nanoTime()}.db"
        files += name
        return context.getDatabasePath(name).apply { parentFile?.mkdirs() }.absolutePath
    }

    /** Opens [path] with plain SQLite at [version], as a build that knows only that version would. */
    private fun raw(path: String, version: Int, create: (SupportSQLiteDatabase) -> Unit = {}): SupportSQLiteOpenHelper =
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(path)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) = create(db)
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                        error("unexpected upgrade $oldVersion -> $newVersion")
                    override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                        error("unexpected downgrade $oldVersion -> $newVersion")
                })
                .build(),
        )

    /** What the slice-4 app checks before its first read: version, identity hash, and the session columns it maps. */
    private fun assertSlice4CanOpen(path: String) {
        val helper = raw(path, 1)
        val db = helper.readableDatabase
        db.query("PRAGMA user_version").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use {
            assertTrue(it.moveToFirst())
            assertEquals(schema(1).getValue("identityHash").jsonPrimitive.content, it.getString(0))
        }
        val columns = mutableListOf<String>()
        db.query("PRAGMA table_info(recording_session)").use { while (it.moveToNext()) columns += it.getString(1) }
        val expected = schema(1).getValue("entities").jsonArray.first { it.jsonObject.getValue("tableName").jsonPrimitive.content == "recording_session" }
            .jsonObject.getValue("fields").jsonArray.map { it.jsonObject.getValue("columnName").jsonPrimitive.content }
        assertEquals(expected, columns)
        helper.close()
    }

    private fun open(path: String): Pair<RecordingStore, () -> Unit> {
        val state = RecordingStateDatabase.open(context, "$path-state")
        files += File("$path-state").name
        // The production builders (no main-thread queries), as the app opens them.
        val db = RecordingStore.openDatabase(context, state, path)
        return RecordingStore(db, state) to { db.close(); state.close() }
    }

    private fun insertSlice4Rows(db: SupportSQLiteDatabase) {
        db.execSQL(
            "INSERT INTO recording_session (session_id, account_key, timezone, phase, started_at_wall_ms, " +
                "accumulated_active_ms, active_since_wall_ms, active_since_elapsed_ms, last_heartbeat_wall_ms, segment, " +
                "point_count, distance_m, recovered_at_wall_ms, rejected_fix_count, point_limit_reached) " +
                "VALUES ('s1', 'acct', 'Asia/Shanghai', 'RECOVERED', 1000, 5000, NULL, NULL, 6000, 0, 2, 12.5, 7000, 0, 0)",
        )
        db.execSQL("INSERT INTO recording_points VALUES ('s1', 0, 0, 31.23, 121.47, 2000, 5.0, NULL)")
        db.execSQL("INSERT INTO recording_points VALUES ('s1', 1, 0, 31.2301, 121.47, 3000, 5.0, NULL)")
        db.execSQL(
            "INSERT INTO upload_queue VALUES ('q1', 'acct', 'UTC', 1, 2, 1, 10.0, 2, 1, 'PENDING', 0, NULL, NULL, 0, " +
                "NULL, NULL, NULL, 1, 1)",
        )
        db.execSQL("INSERT INTO upload_payload VALUES ('q1', 0, '<gpx/>')")
    }

    private fun parked(store: RecordingStore, accountKey: String = "acct"): RecordingSession {
        val clock = FakeClock()
        val started = RecordingStateMachine.start("00000000-0000-4000-8000-0000000000aa", accountKey, "UTC", clock.wall, clock.elapsed)
        val (recording, point) = RecordingStateMachine.acceptFix(started, runFix(0.0, clock.wall + 1_000), clock.wall + 1_000)
        store.appendPoint(recording, point!!)
        val parked = RecordingStateMachine.park(recording, clock.wall + 5_000, clock.elapsed + 5_000)
        store.saveSession(parked)
        return parked
    }

    @Test
    fun theRecordingSchemaStaysAtTheVersionSlice4Knows() {
        assertEquals(1, RECORDING_SCHEMA_VERSION)
        assertTrue(File(schemaDir(), "1.json").isFile)
        assertTrue("no v2 export: the shared schema must not move", !File(schemaDir(), "2.json").exists())
    }

    /**
     * Rollback regression (CRQA on #214): the current build writes a parked run and a pending
     * upload; the file must still be the v1 file the slice-4 app opens. Then the old app's edits
     * are read back by the current build.
     */
    @Test
    fun aFileWrittenByTheCurrentBuildOpensInSlice4AndComesBack() {
        val path = newPath()
        val (store, close) = open(path)
        val parked = runBlocking(Dispatchers.IO) {
            val parked = parked(store)
            store.finalize(parked.copy(sessionId = "00000000-0000-4000-8000-0000000000bb", phase = RecordingPhase.FINISHING), GpxWriter.Result("<gpx>pending</gpx>", 1, 1), 9_000)
            assertEquals(UploadStatus.PENDING, store.queue("acct").single().status)
            parked
        }
        close()

        assertSlice4CanOpen(path)
        // The old app reads the run and the queue through its v1 columns.
        raw(path, 1).let { helper ->
            helper.readableDatabase.query("SELECT phase, point_count FROM recording_session WHERE session_id = ?", arrayOf(parked.sessionId)).use {
                assertTrue(it.moveToFirst()); assertEquals("RECOVERED", it.getString(0)); assertEquals(1, it.getInt(1))
            }
            helper.readableDatabase.query("SELECT status FROM upload_queue").use { assertTrue(it.moveToFirst()); assertEquals("PENDING", it.getString(0)) }
            helper.close()
        }

        // Reinstalling the current build: the parked state and the pending upload are still there.
        val (again, closeAgain) = open(path)
        runBlocking(Dispatchers.IO) {
            val back = again.loadSession(parked.sessionId)!!
            assertEquals(InterruptReason.ACCOUNT_SWITCH, back.interruptReason)
            assertTrue(back.isParked)
            assertEquals(1, again.points(parked.sessionId).size)
            assertEquals("<gpx>pending</gpx>", again.gpx("acct", "00000000-0000-4000-8000-0000000000bb"))
        }
        closeAgain()
    }

    /** If the old app touched the run (resumed it, or it was interrupted again), the stored reason no longer applies. */
    @Test
    fun aReasonNoLongerMatchingTheRowIsIgnored() {
        val path = newPath()
        val (store, close) = open(path)
        val parked = runBlocking(Dispatchers.IO) { parked(store) }
        close()

        raw(path, 1).let { helper ->
            helper.writableDatabase.execSQL("UPDATE recording_session SET recovered_at_wall_ms = recovered_at_wall_ms + 60000")
            helper.close()
        }
        val (again, closeAgain) = open(path)
        runBlocking(Dispatchers.IO) {
            val session = again.loadSession(parked.sessionId)!!
            assertEquals(RecordingPhase.RECOVERED, session.phase)
            assertNull(session.interruptReason)
            assertNotEquals(true, session.isParked)
        }
        closeAgain()
    }

    @Test
    fun aSlice4FileOpensWithTheCurrentBuildKeepingTheRunAndTheQueue() {
        val path = newPath()
        raw(path, 1) { db -> createSql(1).forEach(db::execSQL) }.let { it.writableDatabase.apply(::insertSlice4Rows); it.close() }

        val (store, close) = open(path)
        runBlocking(Dispatchers.IO) {
            val session = store.loadActiveSession("acct")!!
            assertEquals(RecordingPhase.RECOVERED, session.phase)
            assertEquals(2, session.pointCount)
            assertEquals(1, session.lastPoint!!.seq)
            assertNull("slice-4 rows have no reason (shown as a system interruption)", session.interruptReason)
            assertEquals(2, store.points("s1").size)
            assertEquals("<gpx/>", store.gpx("acct", "q1"))
            store.saveSession(session.copy(interruptReason = InterruptReason.ACCOUNT_SWITCH))
            assertEquals(InterruptReason.ACCOUNT_SWITCH, store.loadSession("s1")!!.interruptReason)
        }
        close()
        assertSlice4CanOpen(path)
    }

    /** A pre-release build of #214 left the file at v2 with an `interrupt_reason` column. */
    @Test
    fun aPreReleaseV2FileIsBroughtBackToV1KeepingRowsAndReasons() {
        val path = newPath()
        raw(path, 2) { db ->
            createSql(1).forEach(db::execSQL)
            db.execSQL("ALTER TABLE recording_session ADD COLUMN interrupt_reason TEXT")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, 'pre-release-v2')")
        }.let { helper ->
            helper.writableDatabase.apply {
                insertSlice4Rows(this)
                execSQL("UPDATE recording_session SET interrupt_reason = 'ACCOUNT_SWITCH' WHERE session_id = 's1'")
                execSQL(
                    "INSERT INTO recording_session VALUES ('s2', 'other', 'UTC', 'PAUSED', 1, 2, NULL, NULL, 3, 0, 0, 0.0, NULL, 0, 0, NULL)",
                )
            }
            helper.close()
        }

        val (store, close) = open(path)
        runBlocking(Dispatchers.IO) {
            val s1 = store.loadSession("s1")!!
            assertEquals(InterruptReason.ACCOUNT_SWITCH, s1.interruptReason)
            assertTrue(s1.isParked)
            assertEquals(2, store.points("s1").size)
            assertEquals(RecordingPhase.PAUSED, store.loadSession("s2")!!.phase)
            assertEquals(UploadStatus.PENDING, store.queue("acct").single().status)
            assertEquals("<gpx/>", store.gpx("acct", "q1"))
        }
        close()
        assertSlice4CanOpen(path)
    }
}
