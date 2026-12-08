package com.tingchieh.runnote.cache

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
 * One server-authoritative activity. [payload] is the validated client model serialized as JSON;
 * the remaining columns only exist so offline lists can filter, order and de-duplicate in SQL.
 * Every row is owned by exactly one [accountKey].
 */
@Entity(
    tableName = "cached_activities",
    primaryKeys = ["account_key", "activity_id"],
    indices = [Index(value = ["account_key", "activity_date", "activity_id"])],
)
data class CachedActivityEntity(
    @ColumnInfo(name = "account_key") val accountKey: String,
    @ColumnInfo(name = "activity_id") val activityId: String,
    @ColumnInfo(name = "activity_date") val activityDate: String,
    @ColumnInfo(name = "category") val category: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String?,
    @ColumnInfo(name = "payload") val payload: String,
)

/** Last successful server response for a read such as a summary or footprint metadata query. */
@Entity(
    tableName = "cached_snapshots",
    primaryKeys = ["account_key", "snapshot_key"],
)
data class CachedSnapshotEntity(
    @ColumnInfo(name = "account_key") val accountKey: String,
    @ColumnInfo(name = "snapshot_key") val snapshotKey: String,
    @ColumnInfo(name = "payload") val payload: String,
    @ColumnInfo(name = "fetched_at_ms") val fetchedAtMs: Long,
)

/** Incremental sync watermark for one account. Absent until a first full sync has completed. */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey @ColumnInfo(name = "account_key") val accountKey: String,
    @ColumnInfo(name = "data_version") val dataVersion: Long,
    @ColumnInfo(name = "server_time") val serverTime: String,
    @ColumnInfo(name = "last_success_ms") val lastSuccessMs: Long,
)

@Dao
interface CacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertActivities(rows: List<CachedActivityEntity>)

    @Query("SELECT activity_id FROM cached_activities WHERE account_key = :accountKey")
    fun activityIds(accountKey: String): List<String>

    @Query(
        "SELECT * FROM cached_activities WHERE account_key = :accountKey " +
            "AND (:category IS NULL OR category = :category) " +
            "AND (:monthStart IS NULL OR (activity_date >= :monthStart AND activity_date < :monthEndExclusive)) " +
            "ORDER BY activity_date DESC, activity_id DESC LIMIT :limit OFFSET :offset",
    )
    fun activityPage(
        accountKey: String,
        category: String?,
        monthStart: String?,
        monthEndExclusive: String?,
        limit: Int,
        offset: Int,
    ): List<CachedActivityEntity>

    @Query(
        "SELECT COUNT(*) FROM cached_activities WHERE account_key = :accountKey " +
            "AND (:category IS NULL OR category = :category) " +
            "AND (:monthStart IS NULL OR (activity_date >= :monthStart AND activity_date < :monthEndExclusive))",
    )
    fun activityCount(
        accountKey: String,
        category: String?,
        monthStart: String?,
        monthEndExclusive: String?,
    ): Int

    @Query("SELECT * FROM cached_activities WHERE account_key = :accountKey AND activity_id = :activityId")
    fun activity(accountKey: String, activityId: String): CachedActivityEntity?

    @Query(
        "SELECT DISTINCT category FROM cached_activities WHERE account_key = :accountKey " +
            "ORDER BY category",
    )
    fun categories(accountKey: String): List<String>

    @Query("DELETE FROM cached_activities WHERE account_key = :accountKey AND activity_id = :activityId")
    fun deleteActivity(accountKey: String, activityId: String)

    @Query("DELETE FROM cached_activities WHERE account_key = :accountKey")
    fun deleteActivities(accountKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertSnapshot(row: CachedSnapshotEntity)

    @Query("SELECT * FROM cached_snapshots WHERE account_key = :accountKey AND snapshot_key = :snapshotKey")
    fun snapshot(accountKey: String, snapshotKey: String): CachedSnapshotEntity?

    @Query(
        "DELETE FROM cached_snapshots WHERE account_key = :accountKey " +
            "AND substr(snapshot_key, 1, length(:prefix)) = :prefix",
    )
    fun deleteSnapshotsWithPrefix(accountKey: String, prefix: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertSyncState(row: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE account_key = :accountKey")
    fun syncState(accountKey: String): SyncStateEntity?
}

const val CACHE_SCHEMA_VERSION = 2

@Database(
    entities = [CachedActivityEntity::class, CachedSnapshotEntity::class, SyncStateEntity::class],
    version = CACHE_SCHEMA_VERSION,
    exportSchema = true,
)
abstract class CacheDatabase : RoomDatabase() {
    abstract fun cacheDao(): CacheDao
}

/** v2 adds the covering index for the offline list order (activity_date, id) within one account. */
val CACHE_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_cached_activities_account_key_activity_date_activity_id` " +
                "ON `cached_activities` (`account_key`, `activity_date`, `activity_id`)",
        )
    }
}
