package com.tingchieh.runnote.cache

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Builds a real version-1 database from the committed v1 schema export, then opens it with the
 * current Room database. Room validates every table and index against the current schema on open,
 * so a wrong migration fails here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CacheMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun schemaDir(): File {
        val configured = System.getProperty("runnote.roomSchemas")
        val dir = File(configured ?: "schemas", CacheDatabase::class.java.name)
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
        (1..CACHE_SCHEMA_VERSION).forEach { assertTrue("missing schema $it", File(schemaDir(), "$it.json").isFile) }
    }

    @Test
    fun migratesV1ToCurrentKeepingRows() {
        val name = "migration-${System.nanoTime()}.db"
        val v1 = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        createSql(1).forEach(db::execSQL)
                    }
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        v1.writableDatabase.apply {
            execSQL(
                "INSERT INTO cached_activities VALUES ('acct', 'a1', '2026-10-01', '有氧', '2026-11-01T00:00:00Z', '{}')",
            )
            execSQL("INSERT INTO sync_state VALUES ('acct', 5, '2026-11-01T00:00:00Z', 1000)")
        }
        v1.close()

        val migrated = Room.databaseBuilder(context, CacheDatabase::class.java, name)
            .addMigrations(CACHE_MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        val dao = migrated.cacheDao()
        assertEquals(listOf("a1"), dao.activityIds("acct"))
        assertEquals(5L, dao.syncState("acct")!!.dataVersion)
        migrated.openHelper.readableDatabase
            .query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'cached_activities'")
            .use { cursor ->
                val names = buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                assertTrue(names.contains("index_cached_activities_account_key_activity_date_activity_id"))
            }
        migrated.close()
        context.deleteDatabase(name)
    }
}
