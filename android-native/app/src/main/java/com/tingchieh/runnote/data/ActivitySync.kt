package com.tingchieh.runnote.data

/** One row of `GET /api/v1/activities/sync`. */
data class SyncedActivity(
    val item: ActivityItem,
    val updatedAt: String,
)

/**
 * The server's incremental sync page: keyset pagination over `(updated_at, id)`, a per-account
 * `data_version` for "nothing changed", and `active_ids` (first incremental page only) for
 * deletions. The response also carries `ETag: W/"v{data_version}"`, but the server does not
 * evaluate `If-None-Match`; `since_version` is its conditional request.
 */
data class ActivitySyncPage(
    val dataVersion: Long,
    val unchanged: Boolean,
    val serverTime: String,
    val totalCount: Int,
    val items: List<SyncedActivity>,
    val nextCursor: String?,
    val hasMore: Boolean,
    val activeIds: List<String>?,
    val fullResyncRequired: Boolean,
)

interface ActivitySyncSource {
    suspend fun fetchSyncPage(
        limit: Int,
        sinceVersion: Long? = null,
        updatedSince: String? = null,
        cursor: String? = null,
    ): ActivitySyncPage
}

interface ActivitySyncApi {
    suspend fun getActivitySync(
        serverUrl: String,
        accessToken: String,
        limit: Int,
        sinceVersion: Long? = null,
        updatedSince: String? = null,
        cursor: String? = null,
    ): ActivitySyncPage
}
