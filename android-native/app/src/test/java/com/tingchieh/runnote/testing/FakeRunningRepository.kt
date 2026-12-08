package com.tingchieh.runnote.testing

import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.ActivityUpdatePayload
import com.tingchieh.runnote.data.AllFootprintStatus
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.Avatar
import com.tingchieh.runnote.data.CalendarData
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.data.ShoeBindingData
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeRef
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.StreaksData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.data.UserProfile
import kotlinx.coroutines.CompletableDeferred

fun shoe(
    n: Int,
    name: String = "合成跑鞋 $n",
    retiredOn: String? = null,
    activityCount: Int = 0,
    totalM: Double = 120_000.0,
    replacementM: Double? = 800_000.0,
    reminder: ShoeReminder? = null,
    remainingM: Double? = null,
) = ShoeItem(
    id = uuid(100 + n),
    name = name,
    retiredOn = retiredOn,
    brand = "合成品牌",
    model = "型号 $n",
    notes = null,
    purchasedOn = "2026-03-01",
    initialDistanceM = 0.0,
    replacementDistanceM = replacementM,
    activityDistanceM = totalM,
    totalDistanceM = totalM,
    activityCount = activityCount,
    reminder = reminder,
    remainingDistanceM = remainingM,
    createdAt = "2026-03-01T00:00:00Z",
    updatedAt = "2026-03-01T00:00:00Z",
)

/** In-memory goals and shoes with the backend's rules, plus enough of the rest to run the shell. */
class FakeRunningRepository(
    var goals: RunningGoalsData = RunningGoalsData(),
    shoes: List<ShoeItem> = emptyList(),
) : CompanionRepository {
    val shoes = shoes.toMutableList()
    var goalsReadFailure: CompanionApiException? = null
    var shoesReadFailure: CompanionApiException? = null
    var writeFailure: CompanionApiException? = null
    var writeGate: CompletableDeferred<Unit>? = null
    var boundShoeId: String? = null
    val writes = mutableListOf<String>()
    var lastDraft: ShoeDraft? = null
    var goalReads = 0

    private suspend fun write(label: String) {
        writes += label
        writeGate?.await()
        writeFailure?.let { throw it }
    }

    override suspend fun getGoals(): RunningGoalsData {
        goalReads++
        goalsReadFailure?.let { throw it }
        return goals
    }

    override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double {
        write("goal:${period.wireValue}:$targetKm")
        goals = goals.with(period, targetKm)
        return targetKm
    }

    override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData {
        shoesReadFailure?.let { throw it }
        val matching = shoes.filter { it.isRetired == (status == ShoeStatus.RETIRED) }
        return ShoeListData(matching.drop(offset).take(limit), matching.size, limit, offset)
    }

    override suspend fun getShoe(shoeId: String): ShoeItem {
        shoesReadFailure?.let { throw it }
        return shoes.firstOrNull { it.id == shoeId } ?: throw CompanionApiException.NotFound(message = "跑鞋不存在")
    }

    override suspend fun createShoe(draft: ShoeDraft): ShoeItem {
        write("create:${draft.name}")
        lastDraft = draft
        return shoe(shoes.size + 1, name = draft.name).applying(draft).also { shoes += it }
    }

    override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem {
        write("update:$shoeId:retired=$retired")
        draft?.let { lastDraft = it }
        val index = shoes.indexOfFirst { it.id == shoeId }
        var next = shoes[index]
        if (draft != null) next = next.applying(draft)
        if (retired != null) next = next.copy(retiredOn = if (retired) "2026-12-01" else null)
        shoes[index] = next
        return next
    }

    override suspend fun deleteShoe(shoeId: String) {
        write("delete:$shoeId")
        if (shoes.first { it.id == shoeId }.activityCount > 0) {
            throw CompanionApiException.ServerError(409, "SHOE_IN_USE", "仍有关联活动，请先解绑或退役跑鞋")
        }
        shoes.removeAll { it.id == shoeId }
    }

    private fun ShoeItem.applying(draft: ShoeDraft) = copy(
        name = draft.name,
        brand = draft.brand,
        model = draft.model,
        notes = draft.notes,
        purchasedOn = draft.purchasedOn,
        initialDistanceM = draft.initialDistanceM.toDouble(),
        replacementDistanceM = draft.replacementDistanceM?.toDouble(),
    )

    override suspend fun getActiveShoes(limit: Int, offset: Int): ShoeListData =
        getShoes(ShoeStatus.ACTIVE, limit, offset)

    override suspend fun getActivityShoe(activityId: String): ShoeBindingData = ShoeBindingData(
        shoes.firstOrNull { it.id == boundShoeId }?.let { ShoeRef(it.id, it.name, it.retiredOn) },
    )

    override suspend fun bindActivityShoe(activityId: String, shoeId: String?): ShoeBindingData {
        boundShoeId = shoeId
        return getActivityShoe(activityId)
    }

    override suspend fun getSummary(dateFrom: String?, dateTo: String?) =
        SummaryData(1, 12_000.0, 1, 3_600.0, 1, 0, 1, 12_000.0, 300.0, 0)

    override suspend fun getTrends(dateFrom: String, dateTo: String, period: String) =
        TrendsData(period, dateFrom, dateTo, emptyList())

    override suspend fun getCalendar(year: Int) = CalendarData(year, "distance", emptyList(), 0, 0.0)

    override suspend fun getStreaks() = StreaksData("2026-10-13", 1, 2, 2, 3, emptyList())

    override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?) =
        ActivityListData(listOf(activity(1, date = "2026-10-13")), 1, limit, offset)

    override suspend fun getActivityCategories() = listOf("有氧")

    override suspend fun getActivityDetail(activityId: String): ActivityItem = activity(1, date = "2026-10-13")

    override suspend fun getActivityRoute(activityId: String): ActivityRouteData = error("no route")

    override suspend fun updateActivity(activityId: String, payload: ActivityUpdatePayload): ActivityItem =
        error("unused")

    override suspend fun deleteActivity(activityId: String): Unit = error("unused")

    override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData =
        error("unused")

    override suspend fun getAllFootprints(mode: FootprintMode) =
        AllFootprintsData(AllFootprintStatus.PENDING, null, false, false, null)

    override suspend fun getFootprintProvinces(year: Int?) = ProvinceSummaryData(year, 0, 0, 0, emptyList())

    override suspend fun getProfile(): UserProfile = error("unused")

    override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?): UserProfile =
        error("unused")

    override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar = error("unused")

    override suspend fun deleteAvatar(): Avatar = error("unused")

    override suspend fun changeUsername(username: String): UserProfile = error("unused")

    override suspend fun changePassword(current: String, new: String): Unit = error("unused")
}
