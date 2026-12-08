package com.tingchieh.runnote.sync

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.cache.AccountCacheStore
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.Avatar
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CalendarDayData
import com.tingchieh.runnote.data.CachingCompanionRepository
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintHeatmapCell
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.FootprintTrackFeature
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RoutePoint
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.StreakDayData
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.data.UserProfile
import com.tingchieh.runnote.testing.activity
import com.tingchieh.runnote.testing.inMemoryCache
import com.tingchieh.runnote.testing.synced
import com.tingchieh.runnote.testing.uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CachingCompanionRepositoryTest {

    private val summary = SummaryData(2, 10_000.0, 2, 3_600.0, 2, 0, 2, 10_000.0, 360.0, 0)
    private val track = FootprintTrackFeature(uuid(1), 0, "合成", "2026-10-01", listOf(listOf(RoutePoint(121.0, 31.0), RoutePoint(121.1, 31.1))))
    private val collection = FootprintCollectionData(
        mode = FootprintMode.TRACKS, scopeLabel = "全部年份", dateFrom = null, dateTo = null,
        activityCount = 1, visibleActivityCount = 1, unsupportedSegmentCount = 0, gridSizeM = 100,
        gridCrs = "EPSG:3857", countBasis = "x", maxCount = 1, tracks = listOf(track),
        heatmapCells = listOf(FootprintHeatmapCell(1, 1, 1, listOf(RoutePoint(1.0, 1.0)))),
    )

    private class Remote : CompanionRepository {
        var failure: CompanionApiException? = null
        var summary: SummaryData? = null
        var calendars: MutableMap<Int, CalendarData> = mutableMapOf()
        var streaks: StreaksData? = null
        var goals: RunningGoalsData? = null
        var all: AllFootprintsData? = null
        var activities = ActivityListData(emptyList(), 0, 20, 0)
        var activitiesProvider: ((Int, Int, String?, String?) -> ActivityListData)? = null
        var updateActivityHandler: ((String, com.tingchieh.runnote.data.ActivityUpdatePayload) -> ActivityItem)? = null
        var deleteActivityHandler: ((String) -> Unit)? = null
        var shoeBinding: com.tingchieh.runnote.data.ShoeBindingData = com.tingchieh.runnote.data.ShoeBindingData(null)
        var bindShoeHandler: ((String, String?) -> com.tingchieh.runnote.data.ShoeBindingData)? = null
        var activeShoes: com.tingchieh.runnote.data.ShoeListData = com.tingchieh.runnote.data.ShoeListData(emptyList(), 0, 100, 0)
        private fun <T> answer(value: T?): T {
            failure?.let { throw it }
            return value ?: error("not stubbed")
        }
        override suspend fun getSummary(dateFrom: String?, dateTo: String?) = answer(summary)
        override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData = answer(null)
        override suspend fun getCalendar(year: Int): CalendarData = answer(calendars[year])
        override suspend fun getStreaks(): StreaksData = answer(streaks)
        var goalsGate: CompletableDeferred<Unit>? = null
        override suspend fun getGoals(): RunningGoalsData {
            val value = answer(goals)
            goalsGate?.await()
            return value
        }
        override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData {
            failure?.let { throw it }
            return activitiesProvider?.invoke(limit, offset, category, activityMonth) ?: activities
        }
        override suspend fun getActivityCategories(): List<String> = answer(listOf("有氧"))
        override suspend fun getActivityDetail(activityId: String): ActivityItem = answer(activity(1))
        override suspend fun getActivityRoute(activityId: String): ActivityRouteData = answer(null)
        override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem {
            failure?.let { throw it }
            return updateActivityHandler?.invoke(activityId, payload) ?: error("not stubbed")
        }
        override suspend fun deleteActivity(activityId: String) {
            failure?.let { throw it }
            deleteActivityHandler?.invoke(activityId)
        }
        override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData = answer(shoeBinding)
        override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData {
            failure?.let { throw it }
            return bindShoeHandler?.invoke(activityId, shoeId) ?: answer(shoeBinding)
        }
        override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = answer(targetKm)
        override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = answer(activeShoes)
        override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
        override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
        override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
        override suspend fun deleteShoe(shoeId: String) {
            failure?.let { throw it }
        }
        override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData = answer(activeShoes)
        override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData = answer(null)
        override suspend fun getAllFootprints(mode: FootprintMode) = answer(all)
        override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData = answer(null)
        override suspend fun getProfile(): UserProfile = answer(null)
        override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?): UserProfile = answer(null)
        override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar = answer(null)
        override suspend fun deleteAvatar(): Avatar = answer(null)
        override suspend fun changeUsername(username: String): UserProfile = answer(null)
        override suspend fun changePassword(current: String, new: String) {
            failure?.let { throw it }
        }
    }

    private lateinit var cache: AccountCacheStore
    private val remote = Remote()
    private lateinit var repo: CachingCompanionRepository

    @Before
    fun setUp() {
        cache = inMemoryCache().first
        cache.activate("a")
        repo = CachingCompanionRepository(remote, cache, Dispatchers.Unconfined)
    }

    @Test
    fun onlineAnswersComeFromTheServerAndAreRememberedForOffline() = runTest {
        remote.summary = summary
        assertEquals(summary, repo.getSummary())
        assertFalse(repo.servingCache.value)

        remote.failure = CompanionApiException.NetworkError("断网")
        assertEquals(summary, repo.getSummary())
        assertTrue(repo.servingCache.value)

        remote.failure = null
        remote.summary = summary.copy(activityCount = 3)
        assertEquals(3, repo.getSummary().activityCount)
        assertFalse("server wins as soon as it answers", repo.servingCache.value)
    }

    @Test
    fun aSavedGoalDropsTheCachedTargetsAndAFailedSaveDoesNot() = runTest {
        remote.goals = RunningGoalsData(week = 20.0)
        repo.getGoals()

        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.putGoal(GoalPeriod.WEEK, 30.0) }.isFailure)
        assertEquals(20.0, repo.getGoals().week!!, 0.0)

        remote.failure = null
        repo.putGoal(GoalPeriod.WEEK, 30.0)
        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(
            "the old target must not come back from the cache",
            runCatching { repo.getGoals() }.exceptionOrNull() is CompanionApiException.NetworkError,
        )
    }

    @Test
    fun aGoalReadStillInFlightDuringASaveDoesNotCacheTheOldTargets() = runTest {
        remote.goals = RunningGoalsData(week = 20.0)
        remote.goalsGate = CompletableDeferred()
        val slowRead = async(start = CoroutineStart.UNDISPATCHED) { repo.getGoals() }

        repo.putGoal(GoalPeriod.WEEK, 30.0)
        remote.goalsGate!!.complete(Unit)
        assertEquals(20.0, slowRead.await().week!!, 0.0)

        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.getGoals() }.exceptionOrNull() is CompanionApiException.NetworkError)

        // A read that starts after the save is cached as usual.
        remote.failure = null
        remote.goals = RunningGoalsData(week = 30.0)
        remote.goalsGate = null
        repo.getGoals()
        remote.failure = CompanionApiException.NetworkError("断网")
        assertEquals(30.0, repo.getGoals().week!!, 0.0)
    }

    @Test
    fun shoesAreOnlineOnlyAndDeletingDropsCachedActivityPages() = runTest {
        repo.getShoes(ShoeStatus.ACTIVE)
        remote.activities = ActivityListData(listOf(activity(1)), 1, 20, 0)
        repo.getActivities(20, 0, null)

        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.getShoes(ShoeStatus.ACTIVE) }.isFailure)
        assertTrue(runCatching { repo.deleteShoe(uuid(9)) }.isFailure)
        assertEquals(1, repo.getActivities(20, 0, null).total)

        remote.failure = null
        repo.deleteShoe(uuid(9))
        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.getActivities(20, 0, null) }.isFailure)
    }

    @Test
    fun authAndValidationErrorsAreNeverMaskedByTheCache() = runTest {
        remote.summary = summary
        repo.getSummary()
        for (failure in listOf(CompanionApiException.Unauthorized(), CompanionApiException.Validation(message = "x"))) {
            remote.failure = failure
            try {
                repo.getSummary()
                fail("expected $failure")
            } catch (expected: CompanionApiException) {
                assertEquals(failure, expected)
            }
        }
    }

    @Test
    fun footprintGeometryIsNeverWrittenToTheCache() = runTest {
        remote.all = AllFootprintsData(AllFootprintStatus.READY, "2026-11-01T00:00:00Z", false, false, collection)
        assertEquals(1, repo.getAllFootprints(FootprintMode.TRACKS).result!!.tracks.size)

        // A later pending snapshot does not replace the usable one.
        remote.all = AllFootprintsData(AllFootprintStatus.PENDING, null, true, false, null)
        repo.getAllFootprints(FootprintMode.TRACKS)

        remote.failure = CompanionApiException.NetworkError("断网")
        val offline = repo.getAllFootprints(FootprintMode.TRACKS).result!!
        assertTrue(offline.geometryOmitted)
        assertTrue(offline.tracks.isEmpty() && offline.heatmapCells.isEmpty())
        assertEquals(1, offline.activityCount)
        assertFalse(offline.isEmpty)
    }

    @Test
    fun routesAreNotAvailableOffline() = runTest {
        remote.failure = CompanionApiException.NetworkError("断网")
        val error = runCatching { repo.getActivityRoute(uuid(1)) }.exceptionOrNull()
        assertTrue(error is CompanionApiException.NetworkError)
        assertTrue(error!!.message!!.contains("轨迹不做离线缓存"))
    }

    @Test
    fun offlineActivitiesComeFromSyncedRowsAndNeverSyncedMeansError() = runTest {
        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.getActivities(20, 0, null) }.exceptionOrNull() is CompanionApiException.NetworkError)

        cache.replaceActivities(cache.currentLease()!!, listOf(synced(1), synced(2)), 1, "2026-11-01T00:00:00Z")
        val page = repo.getActivities(20, 0, null)
        assertEquals(2, page.total)
        assertEquals(uuid(1), repo.getActivityDetail(uuid(1)).id)
        assertEquals(listOf("有氧"), repo.getActivityCategories())
    }

    @Test
    fun deletedOnServerIsDroppedFromCacheOnDetailOpen() = runTest {
        cache.replaceActivities(cache.currentLease()!!, listOf(synced(1)), 1, "2026-11-01T00:00:00Z")
        remote.failure = CompanionApiException.NotFound()
        assertTrue(runCatching { repo.getActivityDetail(uuid(1)) }.isFailure)
        assertEquals(0, cache.activityCount(cache.currentLease()!!))
    }

    @Test
    fun aResponseThatArrivesAfterLogoutIsNotCached() = runTest {
        remote.summary = summary
        val slowRemote = object : CompanionRepository by remote {
            override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData {
                cache.purge()
                cache.activate("b")
                return summary
            }
        }
        CachingCompanionRepository(slowRemote, cache, Dispatchers.Unconfined).getSummary()
        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.getSummary() }.isFailure)
    }

    @Test
    fun calendarStreaksAndGoalsUseExpectedCacheKeysAndServeOffline() = runTest {
        val cal2026 = CalendarData(
            year = 2026,
            metric = "distance",
            days = listOf(CalendarDayData("2026-12-07", 1, 5_200.0, 1_800.0, 1, 0)),
            activityCount = 132,
            distanceM = 812_400.0,
        )
        val streakData = StreaksData(
            today = "2026-12-07",
            currentDays = 2,
            longestDays = 10,
            currentWeeks = 3,
            longestWeeks = 6,
            week = listOf(StreakDayData("2026-12-07", true)),
        )
        val goalsData = RunningGoalsData(week = 30.0, month = 120.0, year = 1000.0)
        remote.calendars[2026] = cal2026
        remote.streaks = streakData
        remote.goals = goalsData

        assertEquals(cal2026, repo.getCalendar(2026))
        assertEquals(streakData, repo.getStreaks())
        assertEquals(goalsData, repo.getGoals())
        assertFalse(repo.servingCache.value)

        // Verify exact cache snapshot keys required by Slice 2 contract
        val lease = cache.currentLease()!!
        assertEquals(cal2026, cache.readSnapshot(lease, "calendar:2026", CalendarData.serializer())?.value)
        assertEquals(streakData, cache.readSnapshot(lease, "streaks", StreaksData.serializer())?.value)
        assertEquals(goalsData, cache.readSnapshot(lease, "goals", RunningGoalsData.serializer())?.value)

        // Offline fallback serves cached values and marks servingCache = true
        remote.failure = CompanionApiException.NetworkError("断网")
        assertEquals(cal2026, repo.getCalendar(2026))
        assertTrue(repo.servingCache.value)
        assertEquals(streakData, repo.getStreaks())
        assertEquals(goalsData, repo.getGoals())

        // Uncached year fails cleanly offline
        assertTrue(runCatching { repo.getCalendar(2025) }.exceptionOrNull() is CompanionApiException.NetworkError)
    }

    @Test
    fun activityPageSnapshotKeysAreCollisionFreeAcrossFiltersAndDoNotBleedOffline() = runTest {
        val decEasy = activity(1).copy(activityDate = "2026-12-07", category = "有氧")
        val novInterval = activity(2).copy(activityDate = "2026-11-15", category = "间歇")
        val allItems = listOf(decEasy, novInterval)

        remote.activitiesProvider = { limit, offset, category, activityMonth ->
            val filtered = allItems.filter { item ->
                (category == null || item.category == category) &&
                    (activityMonth == null || item.activityDate.startsWith("$activityMonth-"))
            }
            ActivityListData(
                items = filtered.drop(offset).take(limit),
                total = filtered.size,
                limit = limit,
                offset = offset,
            )
        }

        // Verify collision-free snapshot keys for tricky inputs
        val keys = setOf(
            CachingCompanionRepository.activityPageSnapshotKey(20, 0, null, null),
            CachingCompanionRepository.activityPageSnapshotKey(20, 0, "", null),
            CachingCompanionRepository.activityPageSnapshotKey(20, 0, "_", null),
            CachingCompanionRepository.activityPageSnapshotKey(20, 0, "null", null),
            CachingCompanionRepository.activityPageSnapshotKey(20, 0, "有氧", "2026-12"),
            CachingCompanionRepository.activityPageSnapshotKey(20, 0, "有氧:m=v=2026-12", null),
            CachingCompanionRepository.activityPageSnapshotKey(20, 20, "有氧", "2026-12"),
        )
        assertEquals("Every distinct filter/page combination must have a unique cache key", 7, keys.size)

        // Online fetch for filtered query ONLY (category="有氧", month="2026-12")
        val onlineFiltered = repo.getActivities(limit = 20, offset = 0, category = "有氧", activityMonth = "2026-12")
        assertEquals(listOf(decEasy.id), onlineFiltered.items.map { it.id })
        assertEquals(1, onlineFiltered.total)

        // Go offline without full sync: exact filtered query succeeds from snapshot,
        // while unfiltered or different month/category/offset MUST NOT bleed and must fail.
        remote.failure = CompanionApiException.NetworkError("断网")
        val offlineFiltered = repo.getActivities(limit = 20, offset = 0, category = "有氧", activityMonth = "2026-12")
        assertEquals(listOf(decEasy.id), offlineFiltered.items.map { it.id })
        assertTrue(repo.servingCache.value)

        assertTrue(
            "Unfiltered query must not bleed from filtered snapshot",
            runCatching { repo.getActivities(limit = 20, offset = 0, category = null, activityMonth = null) }.isFailure,
        )
        assertTrue(
            "Different month must not bleed from 2026-12 snapshot",
            runCatching { repo.getActivities(limit = 20, offset = 0, category = "有氧", activityMonth = "2026-11") }.isFailure,
        )
        assertTrue(
            "Page 2 must not bleed from page 1 snapshot",
            runCatching { repo.getActivities(limit = 20, offset = 20, category = "有氧", activityMonth = "2026-12") }.isFailure,
        )
    }

    @Test
    fun syncedCacheFiltersByMonthCategoryAndPaginationWithoutBleedAndInvalidatesSnapshots() = runTest {
        val dec1 = activity(1).copy(activityDate = "2026-12-07", category = "有氧")
        val dec2 = activity(2).copy(activityDate = "2026-12-01", category = "有氧")
        val decInterval = activity(3).copy(activityDate = "2026-12-05", category = "间歇")
        val nov1 = activity(4).copy(activityDate = "2026-11-30", category = "有氧")
        val jan2027 = activity(5).copy(activityDate = "2027-01-01", category = "有氧")

        // Store a stale snapshot before sync
        remote.activities = ActivityListData(listOf(dec1), total = 99, limit = 1, offset = 0)
        repo.getActivities(limit = 1, offset = 0, category = "有氧", activityMonth = "2026-12")

        // Sync authoritative rows (also invalidates old page snapshots)
        val lease = cache.currentLease()!!
        cache.replaceActivities(
            lease = lease,
            activities = listOf(dec1, dec2, decInterval, nov1, jan2027).map {
                com.tingchieh.runnote.data.SyncedActivity(item = it, updatedAt = "2027-01-02T00:00:00Z")
            },
            dataVersion = 2L,
            serverTime = "2027-01-02T00:00:00Z",
        )
        val snapKey = CachingCompanionRepository.activityPageSnapshotKey(1, 0, "有氧", "2026-12")
        assertEquals(null, cache.readSnapshot(lease, snapKey, ActivityListData.serializer()))

        // Offline queries read filtered synced rows with accurate total & pagination
        remote.failure = CompanionApiException.NetworkError("断网")

        val decEasyPage1 = repo.getActivities(limit = 1, offset = 0, category = "有氧", activityMonth = "2026-12")
        assertEquals(2, decEasyPage1.total)
        assertTrue(decEasyPage1.hasMore)
        assertEquals(listOf(dec1.id), decEasyPage1.items.map { it.id })

        val decEasyPage2 = repo.getActivities(limit = 1, offset = 1, category = "有氧", activityMonth = "2026-12")
        assertEquals(2, decEasyPage2.total)
        assertFalse(decEasyPage2.hasMore)
        assertEquals(listOf(dec2.id), decEasyPage2.items.map { it.id })

        // Month-only filter (2026-12) includes all categories in Dec 2026, excludes Nov 30 and Jan 1
        val decAll = repo.getActivities(limit = 20, offset = 0, category = null, activityMonth = "2026-12")
        assertEquals(3, decAll.total)
        assertEquals(listOf(dec1.id, decInterval.id, dec2.id), decAll.items.map { it.id })

        // Unfiltered returns all 5 rows
        val unfiltered = repo.getActivities(limit = 20, offset = 0, category = null, activityMonth = null)
        assertEquals(5, unfiltered.total)

        // Month with no rows returns empty without bleeding other months
        val octEmpty = repo.getActivities(limit = 20, offset = 0, category = null, activityMonth = "2026-10")
        assertEquals(0, octEmpty.total)
        assertTrue(octEmpty.items.isEmpty())
    }

    @Test
    fun exactPrefixSnapshotInvalidationDoesNotDeleteUnderscoreWildcardSiblings() = runTest {
        val lease = cache.currentLease()!!
        val pageKey = CachingCompanionRepository.activityPageSnapshotKey(20, 0, null, null)
        val wildcardSiblingKey = "activitiesXpage:custom"
        val dummyPage = ActivityListData(emptyList(), 0, 20, 0)

        cache.writeSnapshot(lease, pageKey, ActivityListData.serializer(), dummyPage)
        cache.writeSnapshot(lease, wildcardSiblingKey, ActivityListData.serializer(), dummyPage)

        // Full sync clears exact `activities_page:` snapshots without treating `_` as a SQL wildcard
        cache.replaceActivities(
            lease = lease,
            activities = listOf(synced(1)),
            dataVersion = 1L,
            serverTime = "2026-12-08T00:00:00Z",
        )
        assertEquals(null, cache.readSnapshot(lease, pageKey, ActivityListData.serializer()))
        assertEquals(dummyPage, cache.readSnapshot(lease, wildcardSiblingKey, ActivityListData.serializer())?.value)

        // removeActivity also deletes only exact `activities_page:` prefix
        cache.writeSnapshot(lease, pageKey, ActivityListData.serializer(), dummyPage)
        cache.removeActivity(lease, uuid(1))
        assertEquals(null, cache.readSnapshot(lease, pageKey, ActivityListData.serializer()))
        assertEquals(dummyPage, cache.readSnapshot(lease, wildcardSiblingKey, ActivityListData.serializer())?.value)
    }

    @Test
    fun updateActivityUpdatesCachedRowAndInvalidatesDerivedSnapshotsOnlyOnSuccess() = runTest {
        val lease = cache.currentLease()!!
        val original = activity(1).copy(title = "旧标题", category = "有氧", notes = "旧备注")
        cache.replaceActivities(lease, listOf(synced(1).copy(item = original)), 1L, "2026-12-08T00:00:00Z")
        remote.summary = summary
        remote.calendars[2026] = CalendarData(2026, "distance", emptyList(), 1, 5_000.0)
        remote.streaks = StreaksData("2026-12-08", 1, 1, 1, 1, emptyList())
        remote.all = AllFootprintsData(AllFootprintStatus.READY, "2026-12-08T00:00:00Z", false, false, collection)
        remote.activities = ActivityListData(listOf(original), 1, 20, 0)

        // Prime snapshots
        repo.getSummary()
        repo.getCalendar(2026)
        repo.getStreaks()
        repo.getAllFootprints(FootprintMode.TRACKS)
        repo.getActivities(20, 0, null, null)
        repo.getActivityCategories()

        // Failed update leaves cache & snapshots intact
        remote.failure = CompanionApiException.ServerError(500, null, "保存失败")
        assertTrue(
            runCatching {
                repo.updateActivity(original.id, com.tingchieh.runnote.data.ActivityUpdatePayload(title = "新标题"))
            }.isFailure,
        )
        assertEquals("旧标题", cache.readActivity(lease, original.id)?.value?.title)
        assertTrue(cache.readSnapshot(lease, "summary:null:null", SummaryData.serializer()) != null)

        // Successful update updates cached activity row and invalidates derived snapshots
        remote.failure = null
        val updated = original.copy(title = "新标题", category = "节奏", notes = "更新备注")
        remote.updateActivityHandler = { _, _ -> updated }
        val result = repo.updateActivity(
            original.id,
            com.tingchieh.runnote.data.ActivityUpdatePayload(title = "新标题", category = "节奏", notes = "更新备注"),
        )
        assertEquals("新标题", result.title)
        assertEquals("新标题", cache.readActivity(lease, original.id)?.value?.title)
        assertEquals("节奏", cache.readActivity(lease, original.id)?.value?.category)
        assertEquals(null, cache.readSnapshot(lease, "summary:null:null", SummaryData.serializer()))
        assertEquals(null, cache.readSnapshot(lease, "calendar:2026", CalendarData.serializer()))
        assertEquals(null, cache.readSnapshot(lease, "streaks", StreaksData.serializer()))
        assertEquals(null, cache.readSnapshot(lease, "footprints_all:tracks", AllFootprintsData.serializer()))
        val pageKey = CachingCompanionRepository.activityPageSnapshotKey(20, 0, null, null)
        assertEquals(null, cache.readSnapshot(lease, pageKey, ActivityListData.serializer()))
    }

    @Test
    fun deleteActivityRemovesCachedRowAndInvalidatesSnapshotsOnlyOnSuccess() = runTest {
        val lease = cache.currentLease()!!
        val item1 = activity(1)
        val item2 = activity(2)
        cache.replaceActivities(lease, listOf(synced(1), synced(2)), 1L, "2026-12-08T00:00:00Z")
        remote.summary = summary
        remote.calendars[2026] = CalendarData(2026, "distance", emptyList(), 2, 10_000.0)
        repo.getSummary()
        repo.getCalendar(2026)

        // Failure keeps cached row and snapshots
        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.deleteActivity(item1.id) }.isFailure)
        assertEquals(2, cache.activityCount(lease))
        assertTrue(cache.readSnapshot(lease, "summary:null:null", SummaryData.serializer()) != null)

        // Success removes cached row and invalidates derived snapshots
        remote.failure = null
        var deletedId: String? = null
        remote.deleteActivityHandler = { deletedId = it }
        repo.deleteActivity(item1.id)
        assertEquals(item1.id, deletedId)
        assertEquals(1, cache.activityCount(lease))
        assertEquals(null, cache.readActivity(lease, item1.id))
        assertEquals(item2.id, cache.readActivity(lease, item2.id)?.value?.id)
        assertEquals(null, cache.readSnapshot(lease, "summary:null:null", SummaryData.serializer()))
        assertEquals(null, cache.readSnapshot(lease, "calendar:2026", CalendarData.serializer()))
    }

    @Test
    fun bindShoeInvalidatesActivityPageSnapshotsAndShoesAreNotOfflineCached() = runTest {
        val lease = cache.currentLease()!!
        val pageKey = CachingCompanionRepository.activityPageSnapshotKey(20, 0, null, null)
        cache.writeSnapshot(lease, pageKey, ActivityListData.serializer(), ActivityListData(emptyList(), 0, 20, 0))

        val bound = com.tingchieh.runnote.data.ShoeBindingData(
            com.tingchieh.runnote.data.ShoeRef(uuid(9), "飞马 41", null),
        )
        remote.bindShoeHandler = { _, _ -> bound }
        assertEquals(bound, repo.bindActivityShoe(uuid(1), uuid(9)))
        assertEquals(null, cache.readSnapshot(lease, pageKey, ActivityListData.serializer()))

        remote.failure = CompanionApiException.NetworkError("断网")
        assertTrue(runCatching { repo.getActivityShoe(uuid(1)) }.exceptionOrNull() is CompanionApiException.NetworkError)
        assertTrue(runCatching { repo.getActiveShoes() }.exceptionOrNull() is CompanionApiException.NetworkError)
    }
}
