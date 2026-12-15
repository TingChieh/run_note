package com.tingchieh.runnote.data

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

interface CompanionApi {
    suspend fun getSummary(
        serverUrl: String,
        accessToken: String,
        dateFrom: String? = null,
        dateTo: String? = null,
    ): SummaryData

    suspend fun getTrends(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        period: String = "month",
    ): TrendsData

    suspend fun getCalendar(
        serverUrl: String,
        accessToken: String,
        year: Int,
    ): CalendarData

    suspend fun getStreaks(
        serverUrl: String,
        accessToken: String,
    ): StreaksData

    suspend fun getGoals(
        serverUrl: String,
        accessToken: String,
    ): RunningGoalsData

    suspend fun putGoal(
        serverUrl: String,
        accessToken: String,
        period: GoalPeriod,
        targetKm: Double,
    ): Double

    suspend fun getActivities(
        serverUrl: String,
        accessToken: String,
        limit: Int = 20,
        offset: Int = 0,
        category: String? = null,
        activityMonth: String? = null,
    ): ActivityListData

    suspend fun getActivityCategories(
        serverUrl: String,
        accessToken: String,
    ): List<String>

    suspend fun getActivityDetail(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityItem

    suspend fun getActivityRoute(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityRouteData

    suspend fun updateActivity(
        serverUrl: String,
        accessToken: String,
        activityId: String,
        payload: ActivityUpdatePayload,
    ): ActivityItem

    suspend fun deleteActivity(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    )

    suspend fun getActivityShoe(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ShoeBindingData

    suspend fun bindActivityShoe(
        serverUrl: String,
        accessToken: String,
        activityId: String,
        shoeId: String?,
    ): ShoeBindingData

    suspend fun getActiveShoes(
        serverUrl: String,
        accessToken: String,
        limit: Int = 100,
        offset: Int = 0,
    ): ShoeListData

    suspend fun getShoes(
        serverUrl: String,
        accessToken: String,
        status: ShoeStatus,
        limit: Int = 100,
        offset: Int = 0,
    ): ShoeListData

    suspend fun getShoe(
        serverUrl: String,
        accessToken: String,
        shoeId: String,
    ): ShoeItem

    suspend fun createShoe(
        serverUrl: String,
        accessToken: String,
        draft: ShoeDraft,
    ): ShoeItem

    /** PATCH: [draft] replaces every editable field, [retired] retires or reactivates. */
    suspend fun updateShoe(
        serverUrl: String,
        accessToken: String,
        shoeId: String,
        draft: ShoeDraft? = null,
        retired: Boolean? = null,
    ): ShoeItem

    suspend fun deleteShoe(
        serverUrl: String,
        accessToken: String,
        shoeId: String,
    )

    suspend fun getFootprints(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        mode: FootprintMode,
    ): FootprintCollectionData

    suspend fun getAllFootprints(
        serverUrl: String,
        accessToken: String,
        mode: FootprintMode,
    ): AllFootprintsData

    suspend fun getFootprintProvinces(
        serverUrl: String,
        accessToken: String,
        year: Int? = null,
    ): ProvinceSummaryData

    suspend fun getProfile(
        serverUrl: String,
        accessToken: String,
    ): UserProfile

    suspend fun updateProfile(
        serverUrl: String,
        accessToken: String,
        displayName: String? = null,
        bio: String? = null,
        timezone: String? = null,
    ): UserProfile

    suspend fun uploadAvatar(
        serverUrl: String,
        accessToken: String,
        bytes: ByteArray,
        mime: String,
    ): Avatar

    suspend fun deleteAvatar(
        serverUrl: String,
        accessToken: String,
    ): Avatar

    suspend fun changeUsername(
        serverUrl: String,
        accessToken: String,
        username: String,
    ): UserProfile

    suspend fun changePassword(
        serverUrl: String,
        accessToken: String,
        currentPassword: String,
        newPassword: String,
    )

    suspend fun getAvatarBytes(
        serverUrl: String,
        accessToken: String,
        avatarUrl: String,
    ): ByteArray? = null
}

class OkHttpCompanionApi(
    private val httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : CompanionApi, ActivitySyncApi {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    override suspend fun getSummary(
        serverUrl: String,
        accessToken: String,
        dateFrom: String?,
        dateTo: String?,
    ): SummaryData {
        val params = buildMap {
            if (dateFrom != null) put("date_from", dateFrom)
            if (dateTo != null) put("date_to", dateTo)
        }
        val data = getEnvelopeData(serverUrl, PATH_SUMMARY, params, accessToken)
        return parseSummary(data.requireObject())
    }

    override suspend fun getTrends(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        period: String,
    ): TrendsData {
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_TRENDS,
            queryParams = mapOf(
                "date_from" to dateFrom,
                "date_to" to dateTo,
                "period" to period,
            ),
            accessToken = accessToken,
        )
        return parseTrends(data.requireObject())
    }

    override suspend fun getCalendar(
        serverUrl: String,
        accessToken: String,
        year: Int,
    ): CalendarData {
        if (year !in 1900..2100) {
            throw CompanionApiException.Validation(message = "统计年份支持 1900–2100 年")
        }
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_CALENDAR,
            queryParams = mapOf("year" to year.toString()),
            accessToken = accessToken,
        )
        return parseCalendar(data.requireObject(), expectedYear = year)
    }

    override suspend fun getStreaks(
        serverUrl: String,
        accessToken: String,
    ): StreaksData {
        val data = getEnvelopeData(serverUrl, PATH_STREAKS, emptyMap(), accessToken)
        return parseStreaks(data.requireObject())
    }

    override suspend fun getGoals(
        serverUrl: String,
        accessToken: String,
    ): RunningGoalsData {
        val data = getEnvelopeData(serverUrl, PATH_RUNNING_GOALS, emptyMap(), accessToken)
        return parseRunningGoals(data.requireObject())
    }

    override suspend fun putGoal(
        serverUrl: String,
        accessToken: String,
        period: GoalPeriod,
        targetKm: Double,
    ): Double {
        if (!(targetKm > 0.0 && targetKm <= MAX_GOAL_KM)) {
            throw CompanionApiException.Validation(message = "请输入有效的目标公里数")
        }
        val data = requestEnvelopeData(
            method = "PUT",
            serverUrl = serverUrl,
            path = "$PATH_RUNNING_GOALS/${period.wireValue}",
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = buildJsonObject { put("target_km", targetKm) }.toString().toRequestBody(JSON_UTF8_MEDIA_TYPE),
        )
        val obj = data.requireObject()
        if (obj.requireString("period") != period.wireValue) throw CompanionApiException.InvalidResponse()
        return obj.optionalGoalTargetKm("target_km") ?: throw CompanionApiException.InvalidResponse()
    }

    override suspend fun getActivities(
        serverUrl: String,
        accessToken: String,
        limit: Int,
        offset: Int,
        category: String?,
        activityMonth: String?,
    ): ActivityListData {
        if (category != null && category.codePointCount(0, category.length) > MAX_CATEGORY_LENGTH) {
            throw CompanionApiException.Validation(message = "分类筛选长度不能超过 $MAX_CATEGORY_LENGTH 个字符")
        }
        if (activityMonth != null && !ACTIVITY_MONTH_REGEX.matches(activityMonth)) {
            throw CompanionApiException.Validation(message = "月份筛选格式无效，应为 YYYY-MM")
        }
        val params = buildMap {
            put("limit", limit.toString())
            put("offset", offset.toString())
            if (category != null) put("category", category)
            if (activityMonth != null) put("activity_month", activityMonth)
        }
        val data = getEnvelopeData(serverUrl, PATH_ACTIVITIES, params, accessToken)
        return parseActivityList(data.requireObject(), expectedLimit = limit, expectedOffset = offset)
    }

    override suspend fun getActivityCategories(
        serverUrl: String,
        accessToken: String,
    ): List<String> {
        val data = getEnvelopeData(serverUrl, PATH_ACTIVITY_CATEGORIES, emptyMap(), accessToken)
        val arr = data as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        return arr.map { elem ->
            val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
            if (!prim.isString) throw CompanionApiException.InvalidResponse()
            prim.content
        }
    }

    override suspend fun getActivityDetail(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityItem {
        requireValidUuid(activityId)
        val data = getEnvelopeData(serverUrl, "$PATH_ACTIVITIES/$activityId", emptyMap(), accessToken)
        val parsed = parseActivity(data.requireObject())
        if (parsed.id != activityId) throw CompanionApiException.InvalidResponse()
        return parsed
    }

    override suspend fun getActivityRoute(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ActivityRouteData {
        requireValidUuid(activityId)
        val data = getEnvelopeData(serverUrl, "$PATH_ACTIVITIES/$activityId/route", emptyMap(), accessToken)
        return parseRoute(data.requireObject())
    }

    override suspend fun updateActivity(
        serverUrl: String,
        accessToken: String,
        activityId: String,
        payload: ActivityUpdatePayload,
    ): ActivityItem {
        requireValidUuid(activityId)
        if (payload.isEmpty) {
            throw CompanionApiException.Validation(message = "未做任何修改")
        }
        val bodyObj = buildJsonObject {
            payload.title?.let { raw ->
                val trimmed = raw.trim()
                val titleLen = trimmed.codePointCount(0, trimmed.length)
                if (titleLen == 0) {
                    throw CompanionApiException.Validation(message = "标题不能为空")
                }
                if (titleLen > MAX_TITLE_LENGTH) {
                    throw CompanionApiException.Validation(message = "标题不能超过 $MAX_TITLE_LENGTH 个字符")
                }
                put("title", trimmed)
            }
            payload.notes?.let { notes ->
                if (notes.codePointCount(0, notes.length) > MAX_NOTES_LENGTH) {
                    throw CompanionApiException.Validation(message = "备注不能超过 $MAX_NOTES_LENGTH 个字符")
                }
                put("notes", notes)
            }
            payload.category?.let { raw ->
                val trimmed = raw.trim()
                if (trimmed.codePointCount(0, trimmed.length) > MAX_CATEGORY_LENGTH) {
                    throw CompanionApiException.Validation(message = "分类不能超过 $MAX_CATEGORY_LENGTH 个字符")
                }
                put("category", trimmed)
            }
            payload.tags?.let { rawTags ->
                val normalized = rawTags.map { it.trim() }.distinct()
                if (normalized.size > MAX_TAGS_COUNT) {
                    throw CompanionApiException.Validation(message = "标签最多 $MAX_TAGS_COUNT 个")
                }
                for (tag in normalized) {
                    val tagLen = tag.codePointCount(0, tag.length)
                    if (tagLen == 0 || tagLen > MAX_TAG_LENGTH) {
                        throw CompanionApiException.Validation(message = "单个标签长度需在 1–$MAX_TAG_LENGTH 个字符之间")
                    }
                }
                put(
                    "tags",
                    buildJsonArray {
                        normalized.forEach { add(JsonPrimitive(it)) }
                    },
                )
            }
            payload.visibility?.let { vis ->
                put("visibility", vis.wireValue)
            }
            payload.distanceM?.let { d ->
                if (!d.isFinite() || d <= 0.0 || d >= 1_000_000_000.0) {
                    throw CompanionApiException.Validation(message = "距离超出合法范围")
                }
                put("distance_m", d)
            }
            payload.timerSeconds?.let { s ->
                if (!s.isFinite() || s <= 0.0 || s >= 1_000_000_000.0) {
                    throw CompanionApiException.Validation(message = "用时超出合法范围")
                }
                put("timer_seconds", s)
            }
            payload.elapsedSeconds?.let { s ->
                if (!s.isFinite() || s <= 0.0 || s >= 1_000_000_000.0) {
                    throw CompanionApiException.Validation(message = "总耗时超出合法范围")
                }
                put("elapsed_seconds", s)
            }
            when {
                payload.clearInclinePct -> put("incline_pct", JsonNull)
                payload.inclinePct != null -> {
                    val inc = payload.inclinePct
                    if (!inc.isFinite() || inc < -10.0 || inc > 40.0) {
                        throw CompanionApiException.Validation(message = "坡度需在 -10.0% 到 40.0% 之间")
                    }
                    put("incline_pct", inc)
                }
            }
        }
        val data = requestEnvelopeData(
            method = "PATCH",
            serverUrl = serverUrl,
            path = "$PATH_ACTIVITIES/$activityId",
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = bodyObj.toString().toRequestBody(JSON_UTF8_MEDIA_TYPE),
        )
        val parsed = parseActivity(data.requireObject())
        if (parsed.id != activityId) throw CompanionApiException.InvalidResponse()
        return parsed
    }

    override suspend fun deleteActivity(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ) {
        requireValidUuid(activityId)
        val data = requestEnvelopeData(
            method = "DELETE",
            serverUrl = serverUrl,
            path = "$PATH_ACTIVITIES/$activityId",
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = null,
        )
        if (!data.requireObject().requireBoolean("deleted")) {
            throw CompanionApiException.InvalidResponse()
        }
    }

    override suspend fun getActivityShoe(
        serverUrl: String,
        accessToken: String,
        activityId: String,
    ): ShoeBindingData {
        requireValidUuid(activityId)
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = "$PATH_ME_ACTIVITIES/$activityId/shoe",
            queryParams = emptyMap(),
            accessToken = accessToken,
        )
        return parseShoeBinding(data.requireObject())
    }

    override suspend fun bindActivityShoe(
        serverUrl: String,
        accessToken: String,
        activityId: String,
        shoeId: String?,
    ): ShoeBindingData {
        requireValidUuid(activityId)
        if (shoeId != null) {
            runCatching { UUID.fromString(shoeId) }.getOrElse {
                throw CompanionApiException.Validation(message = "跑鞋标识无效")
            }
        }
        val bodyObj = buildJsonObject {
            if (shoeId == null) {
                put("shoe_id", JsonNull)
            } else {
                put("shoe_id", shoeId)
            }
        }
        val data = requestEnvelopeData(
            method = "PATCH",
            serverUrl = serverUrl,
            path = "$PATH_ME_ACTIVITIES/$activityId/shoe",
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = bodyObj.toString().toRequestBody(JSON_UTF8_MEDIA_TYPE),
        )
        return parseShoeBinding(data.requireObject())
    }

    override suspend fun getActiveShoes(
        serverUrl: String,
        accessToken: String,
        limit: Int,
        offset: Int,
    ): ShoeListData = getShoes(serverUrl, accessToken, ShoeStatus.ACTIVE, limit, offset)

    override suspend fun getShoes(
        serverUrl: String,
        accessToken: String,
        status: ShoeStatus,
        limit: Int,
        offset: Int,
    ): ShoeListData {
        if (limit !in 1..100 || offset !in 0..1_000_000) {
            throw CompanionApiException.Validation(message = "跑鞋分页参数无效")
        }
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_ME_SHOES,
            queryParams = mapOf(
                "status" to status.wireValue,
                "order" to "reminder",
                "limit" to limit.toString(),
                "offset" to offset.toString(),
            ),
            accessToken = accessToken,
        )
        return parseShoeList(data.requireObject(), expectedLimit = limit, expectedOffset = offset)
    }

    override suspend fun getShoe(
        serverUrl: String,
        accessToken: String,
        shoeId: String,
    ): ShoeItem {
        requireShoeId(shoeId)
        val data = getEnvelopeData(serverUrl, "$PATH_ME_SHOES/$shoeId", emptyMap(), accessToken)
        return parseExpectedShoe(data, shoeId)
    }

    override suspend fun createShoe(
        serverUrl: String,
        accessToken: String,
        draft: ShoeDraft,
    ): ShoeItem {
        val data = requestEnvelopeData(
            method = "POST",
            serverUrl = serverUrl,
            path = PATH_ME_SHOES,
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = shoeBody(draft, retired = null),
        )
        return parseShoeItem(data.requireObject())
    }

    override suspend fun updateShoe(
        serverUrl: String,
        accessToken: String,
        shoeId: String,
        draft: ShoeDraft?,
        retired: Boolean?,
    ): ShoeItem {
        requireShoeId(shoeId)
        if (draft == null && retired == null) {
            throw CompanionApiException.Validation(message = "未做任何修改")
        }
        val data = requestEnvelopeData(
            method = "PATCH",
            serverUrl = serverUrl,
            path = "$PATH_ME_SHOES/$shoeId",
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = shoeBody(draft, retired),
        )
        return parseExpectedShoe(data, shoeId)
    }

    override suspend fun deleteShoe(
        serverUrl: String,
        accessToken: String,
        shoeId: String,
    ) {
        requireShoeId(shoeId)
        val data = requestEnvelopeData(
            method = "DELETE",
            serverUrl = serverUrl,
            path = "$PATH_ME_SHOES/$shoeId",
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = null,
        )
        if (!data.requireObject().requireBoolean("deleted")) {
            throw CompanionApiException.InvalidResponse()
        }
    }

    private fun shoeBody(draft: ShoeDraft?, retired: Boolean?): RequestBody = buildJsonObject {
        if (draft != null) {
            put("name", draft.name)
            put("brand", draft.brand)
            put("model", draft.model)
            put("notes", draft.notes)
            put("purchased_on", draft.purchasedOn)
            put("initial_distance_m", draft.initialDistanceM)
            put("replacement_distance_m", draft.replacementDistanceM)
        }
        if (retired != null) put("retired", retired)
    }.toString().toRequestBody(JSON_UTF8_MEDIA_TYPE)

    private fun requireShoeId(id: String) {
        runCatching { UUID.fromString(id) }.getOrElse {
            throw CompanionApiException.NotFound(message = "跑鞋不存在")
        }
    }

    private fun parseExpectedShoe(data: JsonElement, shoeId: String): ShoeItem {
        val shoe = parseShoeItem(data.requireObject())
        if (shoe.id != shoeId) throw CompanionApiException.InvalidResponse()
        return shoe
    }

    override suspend fun getFootprints(
        serverUrl: String,
        accessToken: String,
        dateFrom: String,
        dateTo: String,
        mode: FootprintMode,
    ): FootprintCollectionData {
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_FOOTPRINTS,
            queryParams = mapOf(
                "date_from" to dateFrom,
                "date_to" to dateTo,
                "mode" to mode.wireValue,
            ),
            accessToken = accessToken,
        )
        return parseFootprintCollection(data.requireObject(), scopeLabel = dateFrom.take(4))
    }

    override suspend fun getAllFootprints(
        serverUrl: String,
        accessToken: String,
        mode: FootprintMode,
    ): AllFootprintsData {
        val data = getEnvelopeData(
            serverUrl = serverUrl,
            path = PATH_FOOTPRINTS_ALL,
            queryParams = mapOf("mode" to mode.wireValue),
            accessToken = accessToken,
        )
        return parseAllFootprints(data.requireObject())
    }

    override suspend fun getFootprintProvinces(
        serverUrl: String,
        accessToken: String,
        year: Int?,
    ): ProvinceSummaryData {
        val params = buildMap {
            if (year != null) put("year", year.toString())
        }
        val data = getEnvelopeData(serverUrl, PATH_FOOTPRINTS_PROVINCES, params, accessToken)
        return parseProvinceSummary(data.requireObject())
    }

    override suspend fun getActivitySync(
        serverUrl: String,
        accessToken: String,
        limit: Int,
        sinceVersion: Long?,
        updatedSince: String?,
        cursor: String?,
    ): ActivitySyncPage {
        val params = buildMap {
            put("limit", limit.toString())
            if (sinceVersion != null) put("since_version", sinceVersion.toString())
            if (updatedSince != null) put("updated_since", updatedSince)
            if (cursor != null) put("cursor", cursor)
        }
        val data = getEnvelopeData(serverUrl, PATH_ACTIVITY_SYNC, params, accessToken)
        return parseActivitySync(data.requireObject())
    }

    override suspend fun getProfile(
        serverUrl: String,
        accessToken: String,
    ): UserProfile {
        val data = getEnvelopeData(serverUrl, PATH_ME, emptyMap(), accessToken)
        return parseUserProfile(data.requireObject())
    }

    override suspend fun updateProfile(
        serverUrl: String,
        accessToken: String,
        displayName: String?,
        bio: String?,
        timezone: String?,
    ): UserProfile {
        val payload = buildJsonObject {
            if (displayName != null) put("display_name", displayName)
            if (bio != null) put("bio", bio)
            if (timezone != null) put("timezone", timezone)
        }
        if (payload.isEmpty()) {
            throw CompanionApiException.Validation(message = "未做任何修改")
        }
        val data = requestEnvelopeData(
            method = "PATCH",
            serverUrl = serverUrl,
            path = PATH_ME,
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = payload.toString().toRequestBody(JSON_UTF8_MEDIA_TYPE),
        )
        return parseUserProfile(data.requireObject())
    }

    override suspend fun uploadAvatar(
        serverUrl: String,
        accessToken: String,
        bytes: ByteArray,
        mime: String,
    ): Avatar {
        if (bytes.isEmpty()) {
            throw CompanionApiException.Validation(message = "请选择有效的图片文件")
        }
        val safeMime = mime.trim().lowercase().takeIf { it.startsWith("image/") } ?: "image/png"
        val ext = when (safeMime) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/webp" -> "webp"
            else -> "png"
        }
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                name = "file",
                filename = "avatar.$ext",
                body = bytes.toRequestBody(safeMime.toMediaTypeOrNull() ?: IMAGE_PNG_MEDIA_TYPE),
            )
            .build()
        val data = requestEnvelopeData(
            method = "PUT",
            serverUrl = serverUrl,
            path = PATH_ME_AVATAR,
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = multipart,
        )
        return parseAvatar(data.requireObject())
    }

    override suspend fun deleteAvatar(
        serverUrl: String,
        accessToken: String,
    ): Avatar {
        val data = requestEnvelopeData(
            method = "DELETE",
            serverUrl = serverUrl,
            path = PATH_ME_AVATAR,
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = null,
        )
        return parseAvatar(data.requireObject())
    }

    override suspend fun changeUsername(
        serverUrl: String,
        accessToken: String,
        username: String,
    ): UserProfile {
        val payload = buildJsonObject { put("username", username) }
        val data = requestEnvelopeData(
            method = "PATCH",
            serverUrl = serverUrl,
            path = PATH_ME_USERNAME,
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = payload.toString().toRequestBody(JSON_UTF8_MEDIA_TYPE),
        )
        return parseUserProfile(data.requireObject())
    }

    override suspend fun changePassword(
        serverUrl: String,
        accessToken: String,
        currentPassword: String,
        newPassword: String,
    ) {
        val payload = buildJsonObject {
            put("current_password", currentPassword)
            put("new_password", newPassword)
        }
        val data = requestEnvelopeData(
            method = "PATCH",
            serverUrl = serverUrl,
            path = PATH_ME_PASSWORD,
            queryParams = emptyMap(),
            accessToken = accessToken,
            body = payload.toString().toRequestBody(JSON_UTF8_MEDIA_TYPE),
        )
        val obj = data.requireObject()
        if (!obj.requireBoolean("password_changed")) {
            throw CompanionApiException.InvalidResponse()
        }
    }

    override suspend fun getAvatarBytes(
        serverUrl: String,
        accessToken: String,
        avatarUrl: String,
    ): ByteArray? = withContext(ioDispatcher) {
        val resolved = resolveAvatarUrl(serverUrl, avatarUrl) ?: return@withContext null
        val request = Request.Builder()
            .url(resolved)
            .header("Accept", "image/png, image/*")
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val response = try {
            httpClient.newCall(request).execute()
        } catch (ex: IOException) {
            throw CompanionApiException.NetworkError("无法加载头像，请检查网络后重试", ex)
        }
        response.use { res ->
            if (res.code == 404) return@withContext null
            if (!res.isSuccessful) {
                val rawBody = runCatching { res.body?.string().orEmpty() }.getOrDefault("")
                val rootObj = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()
                throw mapHttpError(res.code, rootObj, res.header("Retry-After")?.trim()?.toIntOrNull())
            }
            val bytes = try {
                res.body?.bytes()
            } catch (ex: IOException) {
                throw CompanionApiException.NetworkError("读取头像失败", ex)
            }
            if (bytes == null || bytes.isEmpty() || bytes.size > MAX_AVATAR_DOWNLOAD_BYTES) {
                null
            } else {
                bytes
            }
        }
    }

    private suspend fun getEnvelopeData(
        serverUrl: String,
        path: String,
        queryParams: Map<String, String>,
        accessToken: String,
    ): JsonElement = requestEnvelopeData(
        method = "GET",
        serverUrl = serverUrl,
        path = path,
        queryParams = queryParams,
        accessToken = accessToken,
        body = null,
    )

    private suspend fun requestEnvelopeData(
        method: String,
        serverUrl: String,
        path: String,
        queryParams: Map<String, String>,
        accessToken: String,
        body: RequestBody?,
    ): JsonElement = withContext(ioDispatcher) {
        val baseUrl = "${serverUrl.trimEnd('/')}$path".toHttpUrlOrNull()
            ?: throw CompanionApiException.Validation(message = "服务器地址无效")
        val urlBuilder = baseUrl.newBuilder()
        for ((k, v) in queryParams) {
            urlBuilder.addQueryParameter(k, v)
        }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", JSON_MEDIA_TYPE)
            .header("Cache-Control", "no-store")
            .header("Authorization", "Bearer $accessToken")
            .method(method, body)
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (ex: IOException) {
            throw CompanionApiException.NetworkError("无法连接服务器，请检查网络后重试", ex)
        }

        response.use { res ->
            val rawBody = try {
                res.body?.string().orEmpty()
            } catch (ex: IOException) {
                throw CompanionApiException.NetworkError("读取服务器响应失败，请重试", ex)
            }
            val retryAfter = res.header("Retry-After")?.trim()?.toIntOrNull()
            val rootObj = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull()

            if (!res.isSuccessful) {
                throw mapHttpError(res.code, rootObj, retryAfter)
            }
            if (rootObj == null) {
                throw CompanionApiException.InvalidResponse()
            }
            val errorObj = rootObj["error"] as? JsonObject
            if (errorObj != null) {
                throw mapHttpError(res.code, rootObj, retryAfter)
            }
            val dataElem = rootObj["data"]
            if (dataElem == null || dataElem is JsonNull) {
                throw CompanionApiException.InvalidResponse()
            }
            dataElem
        }
    }

    private fun mapHttpError(
        statusCode: Int,
        rootObj: JsonObject?,
        retryAfterSeconds: Int?,
    ): CompanionApiException {
        val errObj = rootObj?.get("error") as? JsonObject
        val code = (errObj?.get("code") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        val message = (errObj?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

        return when (statusCode) {
            401 -> CompanionApiException.Unauthorized(
                code = code ?: "AUTH_REQUIRED",
                message = message ?: "登录已过期，请重新登录",
            )
            404 -> CompanionApiException.NotFound(
                code = code ?: "RESOURCE_NOT_FOUND",
                message = message ?: "找不到对应的运动记录",
            )
            422 -> CompanionApiException.Validation(
                code = code ?: "VALIDATION_ERROR",
                message = message ?: "查询参数无效",
            )
            429 -> CompanionApiException.RateLimited(
                message = buildString {
                    append(message ?: "请求过于频繁，请稍后再试")
                    if (retryAfterSeconds != null && retryAfterSeconds > 0) {
                        append("（请在 $retryAfterSeconds 秒后重试）")
                    }
                },
                retryAfterSeconds = retryAfterSeconds,
            )
            else -> CompanionApiException.ServerError(
                statusCode = statusCode,
                code = code,
                message = message ?: "服务器暂时无法处理请求（HTTP $statusCode）",
            )
        }
    }

    private fun requireValidUuid(id: String) {
        try {
            UUID.fromString(id)
        } catch (_: IllegalArgumentException) {
            throw CompanionApiException.NotFound(message = "找不到对应的运动记录")
        }
    }

    internal fun parseSummary(obj: JsonObject): SummaryData = SummaryData(
        activityCount = obj.requireNonNegativeInt("activity_count"),
        distanceM = obj.requireNonNegativeMetric("distance_m"),
        activityDays = obj.requireNonNegativeInt("activity_days"),
        durationSumSeconds = obj.optionalNonNegativeMetric("duration_sum_seconds"),
        knownDurationCount = obj.requireNonNegativeInt("known_duration_count"),
        missingDurationCount = obj.requireNonNegativeInt("missing_duration_count"),
        paceEligibleCount = obj.requireNonNegativeInt("pace_eligible_count"),
        paceEligibleDistanceM = obj.requireNonNegativeMetric("pace_eligible_distance_m"),
        avgPaceSecondsPerKm = obj.optionalNonNegativeMetric("avg_pace_seconds_per_km"),
        qualityWarningCount = obj.requireNonNegativeInt("quality_warning_count"),
    )

    internal fun parseTrends(obj: JsonObject): TrendsData {
        val period = obj.requireString("period")
        val dateFrom = obj.requireIsoDate("date_from")
        val dateTo = obj.requireIsoDate("date_to")
        val arr = obj["buckets"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val buckets = arr.map { elem ->
            val b = elem.requireObject()
            TrendBucket(
                bucketStart = b.requireIsoDate("bucket_start"),
                bucketEnd = b.requireIsoDate("bucket_end"),
                isPartial = b.requireBoolean("is_partial"),
                activityCount = b.requireNonNegativeInt("activity_count"),
                distanceM = b.requireNonNegativeMetric("distance_m"),
                activityDays = b.requireNonNegativeInt("activity_days"),
                durationSumSeconds = b.optionalNonNegativeMetric("duration_sum_seconds"),
                knownDurationCount = b.requireNonNegativeInt("known_duration_count"),
                missingDurationCount = b.requireNonNegativeInt("missing_duration_count"),
                paceEligibleCount = b.requireNonNegativeInt("pace_eligible_count"),
                paceEligibleDistanceM = b.requireNonNegativeMetric("pace_eligible_distance_m"),
                avgPaceSecondsPerKm = b.optionalNonNegativeMetric("avg_pace_seconds_per_km"),
                qualityWarningCount = b.requireNonNegativeInt("quality_warning_count"),
            )
        }
        return TrendsData(
            period = period,
            dateFrom = dateFrom,
            dateTo = dateTo,
            buckets = buckets,
        )
    }

    internal fun parseCalendar(
        obj: JsonObject,
        expectedYear: Int? = null,
    ): CalendarData {
        val year = obj.requireNonNegativeInt("year")
        if (year !in 1900..2100) throw CompanionApiException.InvalidResponse()
        if (expectedYear != null && year != expectedYear) throw CompanionApiException.InvalidResponse()
        val metric = obj.requireString("metric")
        if (metric != "distance" && metric != "count") throw CompanionApiException.InvalidResponse()
        val arr = obj["days"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val days = arr.map { elem ->
            val d = elem.requireObject()
            CalendarDayData(
                date = d.requireIsoDate("date"),
                activityCount = d.requireNonNegativeInt("activity_count"),
                distanceM = d.requireNonNegativeMetric("distance_m"),
                durationSumSeconds = d.optionalNonNegativeMetric("duration_sum_seconds"),
                knownDurationCount = d.requireNonNegativeInt("known_duration_count"),
                missingDurationCount = d.requireNonNegativeInt("missing_duration_count"),
            )
        }
        return CalendarData(
            year = year,
            metric = metric,
            days = days,
            activityCount = obj.requireNonNegativeInt("activity_count"),
            distanceM = obj.requireNonNegativeMetric("distance_m"),
        )
    }

    internal fun parseStreaks(obj: JsonObject): StreaksData {
        val today = obj.requireIsoDate("today")
        val arr = obj["week"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val week = arr.map { elem ->
            val d = elem.requireObject()
            StreakDayData(
                date = d.requireIsoDate("date"),
                active = d.requireBoolean("active"),
            )
        }
        return StreaksData(
            today = today,
            currentDays = obj.requireNonNegativeInt("current_days"),
            longestDays = obj.requireNonNegativeInt("longest_days"),
            currentWeeks = obj.requireNonNegativeInt("current_weeks"),
            longestWeeks = obj.requireNonNegativeInt("longest_weeks"),
            week = week,
        )
    }

    internal fun parseRunningGoals(obj: JsonObject): RunningGoalsData = RunningGoalsData(
        week = obj.optionalGoalTargetKm("week"),
        month = obj.optionalGoalTargetKm("month"),
        year = obj.optionalGoalTargetKm("year"),
    )

    private fun JsonObject.optionalGoalTargetKm(key: String): Double? {
        val value = optionalNonNegativeMetric(key) ?: return null
        if (value <= 0.0 || value > 100_000.0) throw CompanionApiException.InvalidResponse()
        return value
    }

    internal fun parseActivityList(
        obj: JsonObject,
        expectedLimit: Int,
        expectedOffset: Int,
    ): ActivityListData {
        val arr = obj["items"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val total = obj.requireNonNegativeInt("total")
        val limit = obj.requireNonNegativeInt("limit")
        val offset = obj.requireNonNegativeInt("offset")
        if (limit != expectedLimit || offset != expectedOffset) {
            throw CompanionApiException.InvalidResponse()
        }
        return ActivityListData(
            items = arr.map { parseActivity(it.requireObject()) },
            total = total,
            limit = limit,
            offset = offset,
        )
    }

    internal fun parseActivity(obj: JsonObject): ActivityItem {
        val id = obj.requireString("id")
        runCatching { UUID.fromString(id) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        val temporalQuality = TemporalQuality.fromWire(obj.requireString("temporal_quality"))
            ?: throw CompanionApiException.InvalidResponse()
        val visibility = ActivityVisibility.fromWire(obj.requireString("visibility"))
            ?: throw CompanionApiException.InvalidResponse()

        val tags = (obj["tags"] as? JsonArray)?.map { elem ->
            val p = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
            if (!p.isString) throw CompanionApiException.InvalidResponse()
            p.content
        } ?: emptyList()

        val qualityObj = obj["quality_summary"] as? JsonObject
            ?: throw CompanionApiException.InvalidResponse()
        val warnings = (qualityObj["warnings"] as? JsonArray)?.mapNotNull { elem ->
            (elem as? JsonPrimitive)?.takeIf { it.isString }?.content
        } ?: emptyList()
        val qualityDetails = qualityObj.entries
            .filter { (key, value) -> key != "warnings" && !key.startsWith("_") && value !is JsonNull }
            .map { (key, value) ->
                val label = CompanionFormatters.qualityDetailLabel(key)
                val formatted = when (value) {
                    is JsonPrimitive -> CompanionFormatters.qualityDetailValue(value.content)
                    else -> value.toString()
                }
                label to formatted
            }
        val activityMode = (qualityObj["mode"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val recordingMethod = (qualityObj["recording_method"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val inclinePct = (qualityObj["incline_pct"] as? JsonPrimitive)
            ?.takeUnless { it is JsonNull }
            ?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }
            ?.takeIf { it.isFinite() && it in -10.0..40.0 }

        return ActivityItem(
            id = id,
            title = obj.requireString("title"),
            notes = obj.optionalString("notes").orEmpty(),
            category = obj.optionalString("category").orEmpty(),
            tags = tags,
            activityDate = obj.requireIsoDate("activity_date"),
            timezone = obj.requireString("timezone"),
            startedAt = obj.optionalString("started_at"),
            endedAt = obj.optionalString("ended_at"),
            distanceM = obj.requireNonNegativeMetric("distance_m"),
            elapsedSeconds = obj.optionalNonNegativeMetric("elapsed_seconds"),
            timerSeconds = obj.optionalNonNegativeMetric("timer_seconds"),
            caloriesKcal = obj.optionalNonNegativeInt("calories_kcal"),
            steps = obj.optionalNonNegativeInt("steps"),
            avgHeartRateBpm = obj.optionalIntInRange("avg_heart_rate_bpm", 1, 300),
            maxHeartRateBpm = obj.optionalIntInRange("max_heart_rate_bpm", 1, 300),
            minHeartRateBpm = obj.optionalIntInRange("min_heart_rate_bpm", 1, 300),
            avgCadenceSpm = obj.optionalNonNegativeMetric("avg_cadence_spm"),
            maxCadenceSpm = obj.optionalNonNegativeMetric("max_cadence_spm"),
            avgPaceSecondsPerKm = obj.optionalNonNegativeMetric("avg_pace_seconds_per_km"),
            temporalQuality = temporalQuality,
            qualityWarnings = warnings,
            qualityDetails = qualityDetails,
            metricsVersion = obj.requireString("metrics_version"),
            visibility = visibility,
            allowSharedRoute = obj.requireBoolean("allow_shared_route"),
            hasRoute = obj.requireBoolean("has_route"),
            createdAt = obj.requireString("created_at"),
            activityMode = activityMode,
            recordingMethod = recordingMethod,
            inclinePct = inclinePct,
        )
    }

    internal fun parseActivitySync(obj: JsonObject): ActivitySyncPage {
        val items = obj["items"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val activeIds = obj["active_ids"]?.takeUnless { it is JsonNull }?.let { element ->
            val array = element as? JsonArray ?: throw CompanionApiException.InvalidResponse()
            array.map { entry ->
                val id = (entry as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?: throw CompanionApiException.InvalidResponse()
                runCatching { UUID.fromString(id) }.getOrElse { throw CompanionApiException.InvalidResponse() }
                id
            }
        }
        val dataVersion = (obj["data_version"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?.takeIf { it >= 0L }
            ?: throw CompanionApiException.InvalidResponse()
        return ActivitySyncPage(
            dataVersion = dataVersion,
            unchanged = obj.requireBoolean("unchanged"),
            serverTime = obj.requireTimestamp("server_time"),
            totalCount = obj.requireNonNegativeInt("total_count"),
            items = items.map { element ->
                val item = element.requireObject()
                SyncedActivity(item = parseActivity(item), updatedAt = item.requireTimestamp("updated_at"))
            },
            nextCursor = obj.optionalString("next_cursor"),
            hasMore = obj.requireBoolean("has_more"),
            activeIds = activeIds,
            fullResyncRequired = obj.requireBoolean("full_resync_required"),
        )
    }

    internal fun parseRoute(obj: JsonObject): ActivityRouteData {
        if (obj.requireString("type") != "FeatureCollection") {
            throw CompanionApiException.InvalidResponse()
        }
        val featuresArr = obj["features"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val segments = featuresArr.map { featElem ->
            val feat = featElem.requireObject()
            if (feat.requireString("type") != "Feature") {
                throw CompanionApiException.InvalidResponse()
            }
            val props = feat["properties"]?.requireObject()
                ?: throw CompanionApiException.InvalidResponse()
            val segmentIndex = props.requireNonNegativeInt("segment_index")
            val pointCount = props.requireNonNegativeInt("point_count")
            val geom = feat["geometry"]?.requireObject()
                ?: throw CompanionApiException.InvalidResponse()
            val points = when (geom.requireString("type")) {
                "Point" -> listOf(parseCoordinate(geom["coordinates"]))
                "LineString" -> parseCoordinateLine(geom["coordinates"])
                else -> throw CompanionApiException.InvalidResponse()
            }
            RouteSegmentData(
                segmentIndex = segmentIndex,
                pointCount = pointCount,
                points = points,
            )
        }
        val start = obj["start"]?.takeUnless { it is JsonNull }?.let { parseCoordinate(it) }
        val end = obj["end"]?.takeUnless { it is JsonNull }?.let { parseCoordinate(it) }
        return ActivityRouteData(
            segments = segments,
            start = start,
            end = end,
        )
    }

    internal fun parseAllFootprints(obj: JsonObject): AllFootprintsData {
        val status = AllFootprintStatus.fromWire(obj.requireString("status"))
            ?: throw CompanionApiException.InvalidResponse()
        val resultObj = obj["result"]?.takeUnless { it is JsonNull }?.requireObject()
        return AllFootprintsData(
            status = status,
            generatedAt = obj.optionalString("generated_at"),
            refreshing = obj.requireBoolean("refreshing"),
            refreshFailed = obj.requireBoolean("refresh_failed"),
            result = resultObj?.let { parseFootprintCollection(it, scopeLabel = "全部年份") },
        )
    }

    internal fun parseFootprintCollection(
        obj: JsonObject,
        scopeLabel: String,
    ): FootprintCollectionData {
        if (obj.requireString("type") != "FeatureCollection") {
            throw CompanionApiException.InvalidResponse()
        }
        val mode = when (obj.requireString("mode")) {
            "tracks" -> FootprintMode.TRACKS
            "heatmap" -> FootprintMode.HEATMAP
            else -> throw CompanionApiException.InvalidResponse()
        }
        val featuresArr = obj["features"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val tracks = mutableListOf<FootprintTrackFeature>()
        val cells = mutableListOf<FootprintHeatmapCell>()

        for (elem in featuresArr) {
            val feat = elem.requireObject()
            if (feat.requireString("type") != "Feature") continue
            val geom = feat["geometry"] as? JsonObject ?: continue
            val props = feat["properties"] as? JsonObject ?: JsonObject(emptyMap())
            when (mode) {
                FootprintMode.TRACKS -> {
                    val lines = extractTrackLines(geom)
                    if (lines.isNotEmpty()) {
                        tracks.add(
                            FootprintTrackFeature(
                                activityId = props.optionalString("activity_id").orEmpty(),
                                segmentIndex = props.optionalNonNegativeInt("segment_index") ?: 0,
                                title = props.optionalString("title").orEmpty(),
                                activityDate = props.optionalString("activity_date").orEmpty(),
                                lines = lines,
                            ),
                        )
                    }
                }
                FootprintMode.HEATMAP -> {
                    val ring = extractPolygonOuterRing(geom)
                    val count = props.optionalNonNegativeInt("count") ?: 0
                    if (ring != null && count > 0) {
                        cells.add(
                            FootprintHeatmapCell(
                                i = (props["i"] as? JsonPrimitive)?.intOrNull ?: 0,
                                j = (props["j"] as? JsonPrimitive)?.intOrNull ?: 0,
                                count = count,
                                ring = ring,
                            ),
                        )
                    }
                }
            }
        }

        return FootprintCollectionData(
            mode = mode,
            scopeLabel = scopeLabel,
            dateFrom = obj.optionalString("date_from"),
            dateTo = obj.optionalString("date_to"),
            activityCount = obj.requireNonNegativeInt("activity_count"),
            visibleActivityCount = obj.requireNonNegativeInt("visible_activity_count"),
            unsupportedSegmentCount = obj.requireNonNegativeInt("unsupported_segment_count"),
            gridSizeM = obj.optionalNonNegativeInt("grid_size_m") ?: 100,
            gridCrs = obj.optionalString("grid_crs") ?: "EPSG:3857",
            countBasis = obj.optionalString("count_basis") ?: "distinct_activity_per_cell",
            maxCount = obj.requireNonNegativeInt("max_count"),
            tracks = tracks,
            heatmapCells = cells,
        )
    }

    internal fun parseProvinceSummary(obj: JsonObject): ProvinceSummaryData {
        val arr = obj["provinces"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val provinces = arr.map { elem ->
            val p = elem.requireObject()
            ProvinceCountData(
                code = p.requireNonNegativeInt("code"),
                name = p.requireString("name"),
                activityCount = p.requireNonNegativeInt("activity_count"),
            )
        }
        return ProvinceSummaryData(
            year = obj.optionalNonNegativeInt("year"),
            total = obj.requireNonNegativeInt("total"),
            activityCount = obj.requireNonNegativeInt("activity_count"),
            locatedActivityCount = obj.requireNonNegativeInt("located_activity_count"),
            provinces = provinces,
        )
    }

    internal fun parseUserProfile(obj: JsonObject): UserProfile {
        val id = obj.requireString("id")
        runCatching { UUID.fromString(id) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        return UserProfile(
            id = id,
            email = obj.requireString("email"),
            username = obj.requireString("username"),
            usernameChangedAt = obj.optionalString("username_changed_at"),
            displayName = obj.requireString("display_name"),
            timezone = obj.requireString("timezone"),
            bio = obj.optionalString("bio").orEmpty(),
            profileIsPublic = obj["profile_is_public"]?.let { obj.requireBoolean("profile_is_public") } ?: false,
            isAdmin = obj["is_admin"]?.let { obj.requireBoolean("is_admin") } ?: false,
            avatarUrl = obj.optionalString("avatar_url"),
            createdAt = obj.optionalString("created_at").orEmpty(),
        )
    }

    internal fun parseAvatar(obj: JsonObject): Avatar = Avatar(
        avatarUrl = obj.optionalString("avatar_url"),
    )

    internal fun parseShoeRef(obj: JsonObject): ShoeRef {
        val id = obj.requireString("id")
        runCatching { UUID.fromString(id) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        return ShoeRef(
            id = id,
            name = obj.requireString("name"),
            retiredOn = obj.optionalIsoDate("retired_on"),
        )
    }

    internal fun parseShoeBinding(obj: JsonObject): ShoeBindingData {
        val shoeElem = obj["shoe"]
        val shoeRef = when (shoeElem) {
            null, is JsonNull -> null
            else -> parseShoeRef(shoeElem.requireObject())
        }
        return ShoeBindingData(shoe = shoeRef)
    }

    internal fun parseShoeItem(obj: JsonObject): ShoeItem {
        val id = obj.requireString("id")
        runCatching { UUID.fromString(id) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        val reminder = obj.optionalString("reminder")?.let { raw ->
            ShoeReminder.fromWire(raw) ?: throw CompanionApiException.InvalidResponse()
        }
        return ShoeItem(
            id = id,
            name = obj.requireString("name"),
            retiredOn = obj.optionalIsoDate("retired_on"),
            brand = obj.optionalString("brand"),
            model = obj.optionalString("model"),
            notes = obj.optionalString("notes"),
            purchasedOn = obj.optionalIsoDate("purchased_on"),
            initialDistanceM = obj.requireNonNegativeMetric("initial_distance_m"),
            replacementDistanceM = obj.optionalNonNegativeMetric("replacement_distance_m"),
            activityDistanceM = obj.requireNonNegativeMetric("activity_distance_m"),
            totalDistanceM = obj.requireNonNegativeMetric("total_distance_m"),
            activityCount = obj.requireNonNegativeInt("activity_count"),
            reminder = reminder,
            remainingDistanceM = obj.optionalNonNegativeMetric("remaining_distance_m"),
            createdAt = obj.requireTimestamp("created_at"),
            updatedAt = obj.requireTimestamp("updated_at"),
        )
    }

    internal fun parseShoeList(
        obj: JsonObject,
        expectedLimit: Int,
        expectedOffset: Int,
    ): ShoeListData {
        val arr = obj["items"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        val total = obj.requireNonNegativeInt("total")
        val limit = obj.requireNonNegativeInt("limit")
        val offset = obj.requireNonNegativeInt("offset")
        if (limit != expectedLimit || offset != expectedOffset) {
            throw CompanionApiException.InvalidResponse()
        }
        return ShoeListData(
            items = arr.map { parseShoeItem(it.requireObject()) },
            total = total,
            limit = limit,
            offset = offset,
        )
    }

    private fun extractTrackLines(geom: JsonObject): List<List<RoutePoint>> {
        return when (geom.optionalString("type")) {
            "LineString" -> {
                val line = runCatching { parseCoordinateLine(geom["coordinates"]) }.getOrNull()
                if (line != null && line.size >= 2) listOf(line) else emptyList()
            }
            "MultiLineString" -> {
                val arr = geom["coordinates"] as? JsonArray ?: return emptyList()
                arr.mapNotNull { lineElem ->
                    runCatching { parseCoordinateLine(lineElem) }.getOrNull()?.takeIf { it.size >= 2 }
                }
            }
            "Point" -> {
                val pt = runCatching { parseCoordinate(geom["coordinates"]) }.getOrNull()
                if (pt != null) listOf(listOf(pt)) else emptyList()
            }
            "GeometryCollection" -> {
                val geoms = geom["geometries"] as? JsonArray ?: return emptyList()
                geoms.flatMap { sub ->
                    val subObj = sub as? JsonObject ?: return@flatMap emptyList()
                    extractTrackLines(subObj)
                }
            }
            else -> emptyList()
        }
    }

    private fun extractPolygonOuterRing(geom: JsonObject): List<RoutePoint>? {
        if (geom.optionalString("type") != "Polygon") return null
        val rings = geom["coordinates"] as? JsonArray ?: return null
        val outer = rings.firstOrNull() ?: return null
        return runCatching { parseCoordinateLine(outer) }.getOrNull()?.takeIf { it.size >= 4 }
    }

    private fun parseCoordinate(elem: JsonElement?): RoutePoint {
        val arr = elem as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        if (arr.size < 2) throw CompanionApiException.InvalidResponse()
        val lon = (arr[0] as? JsonPrimitive)?.doubleOrNull ?: throw CompanionApiException.InvalidResponse()
        val lat = (arr[1] as? JsonPrimitive)?.doubleOrNull ?: throw CompanionApiException.InvalidResponse()
        if (!lon.isFinite() || !lat.isFinite() || kotlin.math.abs(lon) > 181.0 || kotlin.math.abs(lat) > 90.0) {
            throw CompanionApiException.InvalidResponse()
        }
        return RoutePoint(lon = lon, lat = lat)
    }

    private fun parseCoordinateLine(elem: JsonElement?): List<RoutePoint> {
        val arr = elem as? JsonArray ?: throw CompanionApiException.InvalidResponse()
        if (arr.isEmpty()) throw CompanionApiException.InvalidResponse()
        return arr.map { parseCoordinate(it) }
    }

    private fun JsonElement.requireObject(): JsonObject =
        this as? JsonObject ?: throw CompanionApiException.InvalidResponse()

    private fun JsonObject.requireString(key: String): String {
        val prim = this[key] as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (!prim.isString) throw CompanionApiException.InvalidResponse()
        return prim.content
    }

    private fun JsonObject.optionalString(key: String): String? {
        val elem = this[key] ?: return null
        if (elem is JsonNull) return null
        val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (!prim.isString) throw CompanionApiException.InvalidResponse()
        return prim.content
    }

    private fun JsonObject.requireIsoDate(key: String): String {
        val raw = requireString(key)
        runCatching { LocalDate.parse(raw) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        return raw
    }

    private fun JsonObject.optionalIsoDate(key: String): String? {
        val raw = optionalString(key) ?: return null
        runCatching { LocalDate.parse(raw) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        return raw
    }

    private fun JsonObject.requireTimestamp(key: String): String {
        val raw = requireString(key)
        runCatching { OffsetDateTime.parse(raw) }.getOrElse { throw CompanionApiException.InvalidResponse() }
        return raw
    }

    private fun JsonObject.requireBoolean(key: String): Boolean {
        val prim = this[key] as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        return prim.booleanOrNull ?: throw CompanionApiException.InvalidResponse()
    }

    private fun JsonObject.requireNonNegativeInt(key: String): Int {
        val prim = this[key] as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (prim.isString) throw CompanionApiException.InvalidResponse()
        val value = prim.intOrNull ?: throw CompanionApiException.InvalidResponse()
        if (value < 0) throw CompanionApiException.InvalidResponse()
        return value
    }

    private fun JsonObject.optionalNonNegativeInt(key: String): Int? {
        val elem = this[key] ?: return null
        if (elem is JsonNull) return null
        val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (prim.isString) throw CompanionApiException.InvalidResponse()
        val value = prim.intOrNull ?: throw CompanionApiException.InvalidResponse()
        if (value < 0) throw CompanionApiException.InvalidResponse()
        return value
    }

    private fun JsonObject.optionalIntInRange(key: String, min: Int, max: Int): Int? {
        val value = optionalNonNegativeInt(key) ?: return null
        if (value !in min..max) throw CompanionApiException.InvalidResponse()
        return value
    }

    private fun JsonObject.requireNonNegativeMetric(key: String): Double =
        optionalNonNegativeMetric(key) ?: throw CompanionApiException.InvalidResponse()

    private fun JsonObject.optionalNonNegativeMetric(key: String): Double? {
        val elem = this[key] ?: return null
        if (elem is JsonNull) return null
        val prim = elem as? JsonPrimitive ?: throw CompanionApiException.InvalidResponse()
        if (prim.booleanOrNull != null) throw CompanionApiException.InvalidResponse()
        val parsed = prim.doubleOrNull
            ?: prim.content.toDoubleOrNull()
            ?: throw CompanionApiException.InvalidResponse()
        if (!parsed.isFinite() || parsed < 0.0) throw CompanionApiException.InvalidResponse()
        return parsed
    }

    companion object {
        const val PATH_SUMMARY = "/api/v1/statistics/summary"
        const val PATH_TRENDS = "/api/v1/statistics/trends"
        const val PATH_CALENDAR = "/api/v1/statistics/calendar"
        const val PATH_STREAKS = "/api/v1/statistics/streaks"
        const val PATH_RUNNING_GOALS = "/api/v1/me/running-goals"
        const val PATH_ACTIVITIES = "/api/v1/activities"
        const val PATH_ACTIVITY_SYNC = "/api/v1/activities/sync"
        const val PATH_ACTIVITY_CATEGORIES = "/api/v1/activities/categories"
        const val PATH_FOOTPRINTS = "/api/v1/footprints"
        const val PATH_FOOTPRINTS_ALL = "/api/v1/footprints/all"
        const val PATH_FOOTPRINTS_PROVINCES = "/api/v1/footprints/provinces"
        const val PATH_ME = "/api/v1/me"
        const val PATH_ME_AVATAR = "/api/v1/me/avatar"
        const val PATH_ME_USERNAME = "/api/v1/me/username"
        const val PATH_ME_PASSWORD = "/api/v1/me/password"
        const val PATH_ME_SHOES = "/api/v1/me/shoes"
        const val PATH_ME_ACTIVITIES = "/api/v1/me/activities"

        private const val JSON_MEDIA_TYPE = "application/json"
        private val JSON_UTF8_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val IMAGE_PNG_MEDIA_TYPE = "image/png".toMediaType()
        private const val MAX_AVATAR_DOWNLOAD_BYTES = 6 * 1024 * 1024
        private const val MAX_TITLE_LENGTH = 120
        private const val MAX_NOTES_LENGTH = 5000
        private const val MAX_CATEGORY_LENGTH = 30
        private const val MAX_TAG_LENGTH = 30
        private const val MAX_TAGS_COUNT = 10
        private const val MAX_GOAL_KM = 100_000.0
        private val ACTIVITY_MONTH_REGEX =
            Regex("^([1-9][0-9]{3}|0[1-9][0-9]{2}|00[1-9][0-9]|000[1-9])-(0[1-9]|1[0-2])$")
    }
}
