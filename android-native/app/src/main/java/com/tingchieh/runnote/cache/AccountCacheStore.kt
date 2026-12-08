package com.tingchieh.runnote.cache

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.SyncedActivity
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.YearMonth

/**
 * Permission to touch one account's rows. A lease dies as soon as the cache is purged or switched
 * to another account, so a request that was in flight across a logout can neither read nor write.
 */
data class CacheLease(val accountKey: String, val generation: Long)

data class CachedValue<T>(val value: T, val fetchedAtMs: Long)

enum class DeltaResult {
    APPLIED,
    /** The server lists activities this cache has never received; only a full sync can recover. */
    NEEDS_FULL_SYNC,
    STALE_LEASE,
}

/**
 * The only door to the offline cache. Every operation is serialized on one lock and checked
 * against the active account, which [CacheGuardingTokenStore] keeps in step with the token vault.
 *
 * All methods block; call data reads and writes from an IO dispatcher. [activate] and [purge] are
 * deliberately synchronous so that no cached row outlives the credentials that fetched it.
 */
class AccountCacheStore(
    private val database: CacheDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var generation = 0L
    private var activeAccount: String? = null
    private var knownEmpty = false

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Switches to [accountKey], deleting every other account's rows. */
    fun activate(accountKey: String) {
        synchronized(lock) {
            if (activeAccount == accountKey) return
            generation++
            activeAccount = accountKey
            knownEmpty = false
            deleteRows(exceptAccount = accountKey)
        }
    }

    /** Deletes everything. Leases stay dead even if the delete itself fails. */
    fun purge() {
        synchronized(lock) {
            if (activeAccount == null && knownEmpty) return
            generation++
            activeAccount = null
            knownEmpty = deleteRows(exceptAccount = null)
        }
    }

    /**
     * [purge] for a server switch: every row must really be gone. Leases die first either way; a
     * delete that fails (read-only or full storage, I/O error) is rethrown so the caller keeps its
     * retry marker instead of reporting success with the old server's rows still on disk.
     */
    fun purgeOrThrow() {
        synchronized(lock) {
            generation++
            activeAccount = null
            knownEmpty = false
            deleteRowsOrThrow(exceptAccount = null)
            knownEmpty = true
        }
    }

    fun currentLease(): CacheLease? =
        synchronized(lock) { activeAccount?.let { CacheLease(it, generation) } }

    fun isCurrent(lease: CacheLease): Boolean =
        synchronized(lock) { lease.accountKey == activeAccount && lease.generation == generation }

    fun syncState(lease: CacheLease): SyncStateEntity? =
        guarded(lease) { dao -> dao.syncState(lease.accountKey) }

    fun activityCount(lease: CacheLease): Int? =
        guarded(lease) { dao -> dao.activityCount(lease.accountKey, null, null, null) }

    /** Null until a first full sync has completed: "never synced" is not the same as "empty". */
    fun readActivityPage(
        lease: CacheLease,
        category: String?,
        limit: Int,
        offset: Int,
        activityMonth: String? = null,
    ): CachedValue<ActivityListData>? {
        val monthBounds = if (activityMonth == null) {
            null
        } else {
            monthDateBoundsIso(activityMonth) ?: return null
        }
        return guarded(lease) { dao ->
            val state = dao.syncState(lease.accountKey) ?: return@guarded null
            val items = dao.activityPage(
                accountKey = lease.accountKey,
                category = category,
                monthStart = monthBounds?.first,
                monthEndExclusive = monthBounds?.second,
                limit = limit,
                offset = offset,
            ).map { json.decodeFromString(ActivityItem.serializer(), it.payload) }
            CachedValue(
                ActivityListData(
                    items = items,
                    total = dao.activityCount(
                        accountKey = lease.accountKey,
                        category = category,
                        monthStart = monthBounds?.first,
                        monthEndExclusive = monthBounds?.second,
                    ),
                    limit = limit,
                    offset = offset,
                ),
                state.lastSuccessMs,
            )
        }
    }

    fun readActivity(lease: CacheLease, activityId: String): CachedValue<ActivityItem>? =
        guarded(lease) { dao ->
            val state = dao.syncState(lease.accountKey) ?: return@guarded null
            val row = dao.activity(lease.accountKey, activityId) ?: return@guarded null
            CachedValue(json.decodeFromString(ActivityItem.serializer(), row.payload), state.lastSuccessMs)
        }

    fun readCategories(lease: CacheLease): CachedValue<List<String>>? = guarded(lease) { dao ->
        val state = dao.syncState(lease.accountKey) ?: return@guarded null
        CachedValue(dao.categories(lease.accountKey).filter { it.isNotBlank() }, state.lastSuccessMs)
    }

    fun removeActivity(lease: CacheLease, activityId: String) {
        guarded(lease) { dao ->
            dao.deleteActivity(lease.accountKey, activityId)
            dao.deleteSnapshotsWithPrefix(lease.accountKey, ACTIVITY_PAGE_SNAPSHOT_PREFIX)
        }
    }

    /**
     * Updates a cached activity row (if synced) and invalidates all derived snapshots
     * (activity pages, categories, summary, calendar, trends, streaks, footprints, provinces)
     * after a server-confirmed activity mutation.
     */
    fun updateActivityAndInvalidate(lease: CacheLease, updated: ActivityItem) {
        guarded(lease) { dao ->
            val existing = dao.activity(lease.accountKey, updated.id)
            if (existing != null || dao.syncState(lease.accountKey) != null) {
                dao.upsertActivities(
                    listOf(
                        CachedActivityEntity(
                            accountKey = lease.accountKey,
                            activityId = updated.id,
                            activityDate = updated.activityDate,
                            category = updated.category,
                            updatedAt = existing?.updatedAt,
                            payload = json.encodeToString(ActivityItem.serializer(), updated),
                        ),
                    ),
                )
            }
            invalidateActivityDerivedSnapshots(dao, lease.accountKey)
        }
    }

    /**
     * Deletes a cached activity row and invalidates all derived snapshots
     * after a server-confirmed activity deletion.
     */
    fun deleteActivityAndInvalidate(lease: CacheLease, activityId: String) {
        guarded(lease) { dao ->
            dao.deleteActivity(lease.accountKey, activityId)
            invalidateActivityDerivedSnapshots(dao, lease.accountKey)
        }
    }

    fun invalidateSnapshotPrefixes(lease: CacheLease, prefixes: Collection<String>) {
        guarded(lease) { dao ->
            prefixes.forEach { prefix ->
                dao.deleteSnapshotsWithPrefix(lease.accountKey, prefix)
            }
        }
    }

    private fun invalidateActivityDerivedSnapshots(dao: CacheDao, accountKey: String) {
        ACTIVITY_MUTATION_INVALIDATED_PREFIXES.forEach { prefix ->
            dao.deleteSnapshotsWithPrefix(accountKey, prefix)
        }
    }

    fun <T> readSnapshot(lease: CacheLease, key: String, serializer: KSerializer<T>): CachedValue<T>? =
        guarded(lease) { dao ->
            val row = dao.snapshot(lease.accountKey, key) ?: return@guarded null
            CachedValue(json.decodeFromString(serializer, row.payload), row.fetchedAtMs)
        }

    fun <T> writeSnapshot(lease: CacheLease, key: String, serializer: KSerializer<T>, value: T) {
        val payload = json.encodeToString(serializer, value)
        guarded(lease) { dao ->
            dao.upsertSnapshot(CachedSnapshotEntity(lease.accountKey, key, payload, clock()))
        }
    }

    /** Full sync: the server's list becomes the cache, atomically. */
    fun replaceActivities(
        lease: CacheLease,
        activities: Collection<SyncedActivity>,
        dataVersion: Long,
        serverTime: String,
    ): Boolean = guarded(lease) { dao ->
        dao.deleteActivities(lease.accountKey)
        dao.deleteSnapshotsWithPrefix(lease.accountKey, ACTIVITY_PAGE_SNAPSHOT_PREFIX)
        dao.upsertActivities(activities.map { it.toEntity(lease.accountKey) })
        dao.upsertSyncState(SyncStateEntity(lease.accountKey, dataVersion, serverTime, clock()))
        true
    } ?: false

    /**
     * Incremental sync: upsert [changed] (keyed by activity id, so redelivery cannot duplicate),
     * drop rows the server no longer lists in [activeIds], then advance the watermark. Nothing is
     * written when the result would still be missing a listed activity.
     */
    fun applyDelta(
        lease: CacheLease,
        changed: Collection<SyncedActivity>,
        activeIds: Collection<String>,
        dataVersion: Long,
        serverTime: String,
    ): DeltaResult = guarded(lease) { dao ->
        val existing = dao.activityIds(lease.accountKey).toHashSet()
        val delivered = changed.mapTo(HashSet()) { it.item.id }
        val active = activeIds.toHashSet()
        if (active.any { it !in existing && it !in delivered }) {
            return@guarded DeltaResult.NEEDS_FULL_SYNC
        }
        dao.upsertActivities(changed.map { it.toEntity(lease.accountKey) })
        existing.filter { it !in active && it !in delivered }
            .forEach { dao.deleteActivity(lease.accountKey, it) }
        dao.deleteSnapshotsWithPrefix(lease.accountKey, ACTIVITY_PAGE_SNAPSHOT_PREFIX)
        dao.upsertSyncState(SyncStateEntity(lease.accountKey, dataVersion, serverTime, clock()))
        DeltaResult.APPLIED
    } ?: DeltaResult.STALE_LEASE

    /** Records a successful "nothing changed" round trip. */
    fun markSynced(lease: CacheLease): Boolean = guarded(lease) { dao ->
        val state = dao.syncState(lease.accountKey) ?: return@guarded false
        dao.upsertSyncState(state.copy(lastSuccessMs = clock()))
        true
    } ?: false

    private fun SyncedActivity.toEntity(accountKey: String) = CachedActivityEntity(
        accountKey = accountKey,
        activityId = item.id,
        activityDate = item.activityDate,
        category = item.category,
        updatedAt = updatedAt,
        payload = json.encodeToString(ActivityItem.serializer(), item),
    )

    private fun <T> guarded(lease: CacheLease, block: (CacheDao) -> T): T? =
        synchronized(lock) {
            if (lease.accountKey != activeAccount || lease.generation != generation) return null
            var result: T? = null
            database.runInTransaction { result = block(database.cacheDao()) }
            result
        }

    // Raw SQL through the open helper: Room's DAOs refuse the main thread, but credentials are
    // cleared from it and the rows must be gone before that call returns.
    private fun deleteRows(exceptAccount: String?): Boolean = runCatching { deleteRowsOrThrow(exceptAccount) }.isSuccess

    private fun deleteRowsOrThrow(exceptAccount: String?) {
        val db = database.openHelper.writableDatabase
        db.beginTransaction()
        try {
            for (table in TABLES) {
                if (exceptAccount == null) {
                    db.execSQL("DELETE FROM $table")
                } else {
                    db.execSQL("DELETE FROM $table WHERE account_key != ?", arrayOf<Any>(exceptAccount))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        const val DATABASE_NAME = "runnote_cache.db"
        const val ACTIVITY_PAGE_SNAPSHOT_PREFIX = "activities_page:"
        private val ACTIVITY_MUTATION_INVALIDATED_PREFIXES = listOf(
            ACTIVITY_PAGE_SNAPSHOT_PREFIX,
            "categories",
            "summary:",
            "trends:",
            "calendar:",
            "streaks",
            "footprints:",
            "footprints_all:",
            "provinces:",
        )
        private val TABLES = listOf("cached_activities", "cached_snapshots", "sync_state")
        private val ACTIVITY_MONTH_PATTERN =
            Regex("^([1-9][0-9]{3}|0[1-9][0-9]{2}|00[1-9][0-9]|000[1-9])-(0[1-9]|1[0-2])$")

        internal fun monthDateBoundsIso(activityMonth: String): Pair<String, String>? {
            if (!ACTIVITY_MONTH_PATTERN.matches(activityMonth)) return null
            val ym = runCatching { YearMonth.parse(activityMonth) }.getOrNull() ?: return null
            return ym.atDay(1).toString() to ym.plusMonths(1).atDay(1).toString()
        }

        /** The cache lives outside Android backup, with deleted rows overwritten on disk. */
        fun openDatabase(
            context: Context,
            path: String = File(context.applicationContext.noBackupFilesDir, DATABASE_NAME).absolutePath,
        ): CacheDatabase =
            Room.databaseBuilder(context.applicationContext, CacheDatabase::class.java, path)
                .addMigrations(CACHE_MIGRATION_1_2)
                // A downgraded app cannot read a newer shape; the server still has everything.
                .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
                    }
                })
                .build()
    }
}
