package com.tingchieh.runnote.testing

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheDatabase
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityVisibility
import com.tingchieh.runnote.data.SyncedActivity
import com.tingchieh.runnote.data.TemporalQuality

fun uuid(n: Int): String = "%08d-0000-4000-8000-000000000000".format(n)

fun activity(
    n: Int,
    title: String = "合成跑步 $n",
    date: String = "2026-10-%02d".format((n % 28) + 1),
    category: String = "有氧",
) = ActivityItem(
    id = uuid(n),
    title = title,
    category = category,
    activityDate = date,
    timezone = "Asia/Shanghai",
    startedAt = null,
    endedAt = null,
    distanceM = 5_000.0 + n,
    elapsedSeconds = 1_800.0,
    avgPaceSecondsPerKm = 360.0,
    temporalQuality = TemporalQuality.COMPLETE,
    metricsVersion = "v2",
    visibility = ActivityVisibility.PRIVATE,
    allowSharedRoute = false,
    hasRoute = false,
    createdAt = "2026-10-01T00:00:00Z",
)

fun synced(n: Int, title: String = "合成跑步 $n", updatedAt: String = "2026-11-01T00:00:00Z") =
    SyncedActivity(activity(n, title), updatedAt)

fun session(
    userId: String = "user-a",
    server: String = "https://run.example.test",
    access: String = "access-secret-$userId",
    refresh: String = "refresh-secret-$userId",
    refreshExpiresAt: String = "2099-01-01T00:00:00Z",
) = StoredAuthSession(
    serverUrl = server,
    accessToken = access,
    accessExpiresAt = "2099-01-01T00:00:00Z",
    refreshToken = refresh,
    refreshExpiresAt = refreshExpiresAt,
    user = MobileUser(
        id = userId,
        email = "$userId@example.test",
        username = userId,
        displayName = "合成用户 $userId",
    ),
)

fun inMemoryCache(clock: () -> Long = { 1_000L }): Pair<AccountCacheStore, CacheDatabase> {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, CacheDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    return AccountCacheStore(db, clock) to db
}
