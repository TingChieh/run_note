package com.tingchieh.runnote.data

import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.cache.CacheLease
import com.tingchieh.runnote.cache.CachedValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** True for failures where showing the last server answer is better than showing nothing. */
val CompanionApiException.isTransient: Boolean
    get() = this is CompanionApiException.NetworkError ||
        this is CompanionApiException.RateLimited ||
        (this is CompanionApiException.ServerError && statusCode >= 500)

/**
 * Network-first, read-only: the server is always authoritative, and the account-scoped cache only
 * answers when the server cannot. Track geometry is never written to disk.
 *
 * Activity rows are written exclusively by the sync engine; this class only reads them.
 */
class CachingCompanionRepository(
    private val remote: CompanionRepository,
    private val cache: AccountCacheStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CompanionRepository {

    private val _servingCache = MutableStateFlow(false)
    /** True while the most recent read had to be answered from the cache. */
    val servingCache: StateFlow<Boolean> = _servingCache.asStateFlow()

    override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData =
        snapshotted("summary:$dateFrom:$dateTo", SummaryData.serializer()) {
            remote.getSummary(dateFrom, dateTo)
        }

    override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData =
        snapshotted("trends:$dateFrom:$dateTo:$period", TrendsData.serializer()) {
            remote.getTrends(dateFrom, dateTo, period)
        }

    override suspend fun getCalendar(year: Int): CalendarData =
        snapshotted("calendar:$year", CalendarData.serializer()) {
            remote.getCalendar(year)
        }

    override suspend fun getStreaks(): StreaksData =
        snapshotted("streaks", StreaksData.serializer()) {
            remote.getStreaks()
        }

    // A goal read that started before a save can finish after it; it must not store the old targets.
    private val goalCacheLock = Any()
    private var goalSaves = 0

    override suspend fun getGoals(): RunningGoalsData {
        val savesBefore = synchronized(goalCacheLock) { goalSaves }
        val serializer = RunningGoalsData.serializer()
        return networkFirst(
            fetch = { remote.getGoals() },
            store = { lease, value ->
                synchronized(goalCacheLock) {
                    if (savesBefore == goalSaves) cache.writeSnapshot(lease, KEY_GOALS, serializer, value)
                }
            },
            load = { cache.readSnapshot(it, KEY_GOALS, serializer) },
        )
    }

    override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double {
        val lease = cache.currentLease()
        val saved = remote.putGoal(period, targetKm)
        cacheIo {
            synchronized(goalCacheLock) {
                goalSaves++
                if (lease != null) cache.invalidateSnapshotPrefixes(lease, listOf(KEY_GOALS))
            }
        }
        return saved
    }

    override suspend fun getActivities(
        limit: Int,
        offset: Int,
        category: String?,
        activityMonth: String?,
    ): ActivityListData {
        val snapshotKey = activityPageSnapshotKey(
            limit = limit,
            offset = offset,
            category = category,
            activityMonth = activityMonth,
        )
        return networkFirst(
            fetch = { remote.getActivities(limit, offset, category, activityMonth) },
            store = { lease, value ->
                cache.writeSnapshot(lease, snapshotKey, ActivityListData.serializer(), value)
            },
            load = { lease ->
                cache.readActivityPage(
                    lease = lease,
                    category = category,
                    limit = limit,
                    offset = offset,
                    activityMonth = activityMonth,
                ) ?: cache.readSnapshot(lease, snapshotKey, ActivityListData.serializer())
            },
        )
    }

    override suspend fun getActivityCategories(): List<String> {
        val serializer = ListSerializer(String.serializer())
        return networkFirst(
            fetch = { remote.getActivityCategories() },
            store = { lease, value -> cache.writeSnapshot(lease, KEY_CATEGORIES, serializer, value) },
            load = { cache.readCategories(it) ?: cache.readSnapshot(it, KEY_CATEGORIES, serializer) },
        )
    }

    override suspend fun getActivityDetail(activityId: String): ActivityItem {
        val lease = cache.currentLease()
        return try {
            networkFirst(
                fetch = { remote.getActivityDetail(activityId) },
                load = { cache.readActivity(it, activityId) },
            )
        } catch (gone: CompanionApiException.NotFound) {
            if (lease != null) cacheIo { cache.removeActivity(lease, activityId) }
            throw gone
        }
    }

    override suspend fun getActivityRoute(activityId: String): ActivityRouteData =
        try {
            remote.getActivityRoute(activityId).also { _servingCache.value = false }
        } catch (ex: CompanionApiException) {
            if (!ex.isTransient) throw ex
            throw CompanionApiException.NetworkError("轨迹不做离线缓存，联网后可查看", ex)
        }

    override suspend fun updateActivity(
        activityId: String,
        payload: ActivityUpdatePayload,
    ): ActivityItem {
        val lease = cache.currentLease()
        val updated = remote.updateActivity(activityId, payload)
        if (lease != null) {
            cacheIo { cache.updateActivityAndInvalidate(lease, updated) }
        }
        _servingCache.value = false
        return updated
    }

    override suspend fun deleteActivity(activityId: String) {
        val lease = cache.currentLease()
        remote.deleteActivity(activityId)
        if (lease != null) {
            cacheIo { cache.deleteActivityAndInvalidate(lease, activityId) }
        }
        _servingCache.value = false
    }

    // Shoes and shoe bindings are online-only; never cached in AccountCacheStore.
    override suspend fun getActivityShoe(activityId: String): ShoeBindingData =
        remote.getActivityShoe(activityId)

    override suspend fun bindActivityShoe(
        activityId: String,
        shoeId: String?,
    ): ShoeBindingData {
        val lease = cache.currentLease()
        val binding = remote.bindActivityShoe(activityId, shoeId)
        if (lease != null) {
            cacheIo {
                cache.invalidateSnapshotPrefixes(
                    lease = lease,
                    prefixes = listOf(AccountCacheStore.ACTIVITY_PAGE_SNAPSHOT_PREFIX),
                )
            }
        }
        return binding
    }

    override suspend fun getActiveShoes(limit: Int, offset: Int): ShoeListData =
        remote.getActiveShoes(limit = limit, offset = offset)

    override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData =
        remote.getShoes(status, limit, offset)

    override suspend fun getShoe(shoeId: String): ShoeItem = remote.getShoe(shoeId)

    override suspend fun createShoe(draft: ShoeDraft): ShoeItem = remote.createShoe(draft)

    override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem =
        remote.updateShoe(shoeId, draft, retired)

    override suspend fun deleteShoe(shoeId: String) {
        val lease = cache.currentLease()
        remote.deleteShoe(shoeId)
        if (lease != null) {
            cacheIo {
                cache.invalidateSnapshotPrefixes(lease, listOf(AccountCacheStore.ACTIVITY_PAGE_SNAPSHOT_PREFIX))
            }
        }
    }

    override suspend fun getFootprints(
        dateFrom: String,
        dateTo: String,
        mode: FootprintMode,
    ): FootprintCollectionData = snapshotted(
        key = "footprints:$dateFrom:$dateTo:${mode.wireValue}",
        serializer = FootprintCollectionData.serializer(),
        redact = { it.toMetadataOnly() },
    ) { remote.getFootprints(dateFrom, dateTo, mode) }

    override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData = snapshotted(
        key = "footprints_all:${mode.wireValue}",
        serializer = AllFootprintsData.serializer(),
        redact = { it.copy(result = it.result?.toMetadataOnly()) },
        // A pending or failed server snapshot must not replace the last usable one.
        shouldStore = { it.status == AllFootprintStatus.READY && it.result != null },
    ) { remote.getAllFootprints(mode) }

    override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData =
        snapshotted("provinces:${year ?: "all"}", ProvinceSummaryData.serializer()) {
            remote.getFootprintProvinces(year)
        }

    // Profile and avatar are never cached in AccountCacheStore.
    override suspend fun getProfile(): UserProfile = remote.getProfile()

    override suspend fun updateProfile(
        displayName: String?,
        bio: String?,
        timezone: String?,
    ): UserProfile = remote.updateProfile(displayName = displayName, bio = bio, timezone = timezone)

    override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar =
        remote.uploadAvatar(bytes = bytes, mime = mime)

    override suspend fun deleteAvatar(): Avatar = remote.deleteAvatar()

    override suspend fun changeUsername(username: String): UserProfile =
        remote.changeUsername(username = username)

    override suspend fun changePassword(current: String, new: String) =
        remote.changePassword(current = current, new = new)

    override suspend fun getAvatarBytes(avatarUrl: String): ByteArray? =
        remote.getAvatarBytes(avatarUrl = avatarUrl)

    private suspend fun <T> snapshotted(
        key: String,
        serializer: KSerializer<T>,
        redact: (T) -> T = { it },
        shouldStore: (T) -> Boolean = { true },
        fetch: suspend () -> T,
    ): T = networkFirst(
        fetch = fetch,
        store = { lease, value ->
            if (shouldStore(value)) cache.writeSnapshot(lease, key, serializer, redact(value))
        },
        load = { cache.readSnapshot(it, key, serializer) },
    )

    private suspend fun <T> networkFirst(
        fetch: suspend () -> T,
        store: (CacheLease, T) -> Unit = { _, _ -> },
        load: (CacheLease) -> CachedValue<T>?,
    ): T {
        // Taken before the request: if the account changes while it is in flight, the lease dies.
        val lease = cache.currentLease()
        return try {
            val value = fetch()
            if (lease != null) cacheIo { store(lease, value) }
            _servingCache.value = false
            value
        } catch (ex: CompanionApiException) {
            if (lease == null || !ex.isTransient) throw ex
            val cached = cacheIo { load(lease) } ?: throw ex
            _servingCache.value = true
            cached.value
        }
    }

    // A broken cache must never break an online read.
    private suspend fun <T> cacheIo(block: () -> T): T? = withContext(ioDispatcher) {
        try {
            block()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
    }

    internal companion object {
        const val KEY_CATEGORIES = "categories"
        const val KEY_GOALS = "goals"

        fun activityPageSnapshotKey(
            limit: Int,
            offset: Int,
            category: String?,
            activityMonth: String?,
        ): String {
            val encodedCategory = if (category == null) {
                "_"
            } else {
                "v=${URLEncoder.encode(category, StandardCharsets.UTF_8.name())}"
            }
            val encodedMonth = if (activityMonth == null) {
                "_"
            } else {
                "v=${URLEncoder.encode(activityMonth, StandardCharsets.UTF_8.name())}"
            }
            return "${AccountCacheStore.ACTIVITY_PAGE_SNAPSHOT_PREFIX}l=$limit:o=$offset:c=$encodedCategory:m=$encodedMonth"
        }
    }
}
