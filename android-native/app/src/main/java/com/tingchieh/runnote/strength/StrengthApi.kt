package com.tingchieh.runnote.strength

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.recording.RecordingUploadException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** Strength calls made with the active session, each checked against [accountKey]. */
interface StrengthRemote {
    suspend fun createStrengthWorkout(accountKey: String, draft: StrengthWorkoutDraft): StrengthUploadResult
    suspend fun listStrengthWorkouts(accountKey: String, limit: Int): List<StrengthWorkoutSummary>
    suspend fun strengthExerciseLibrary(accountKey: String): List<StrengthExerciseOption>
    suspend fun strengthTemplates(accountKey: String): List<StrengthTemplate>
    suspend fun createStrengthTemplate(accountKey: String, name: String, exercises: List<StrengthTemplateExercise>): StrengthTemplate
    suspend fun replaceStrengthTemplate(
        accountKey: String,
        id: String,
        name: String,
        exercises: List<StrengthTemplateExercise>,
    ): StrengthTemplate
    suspend fun deleteStrengthTemplate(accountKey: String, id: String)
    suspend fun strengthWorkout(accountKey: String, id: String): StrengthWorkoutDetail
    suspend fun deleteStrengthWorkout(accountKey: String, id: String)
    suspend fun strengthLastPerformance(accountKey: String, exerciseId: String): StrengthLastPerformance?
    suspend fun strengthTotals(accountKey: String, from: LocalDate, to: LocalDate): StrengthPeriodTotals
}

interface StrengthApi {
    suspend fun createWorkout(
        serverUrl: String,
        accessToken: String,
        expectedOwnerId: String,
        draft: StrengthWorkoutDraft,
    ): StrengthUploadResult

    suspend fun listWorkouts(serverUrl: String, accessToken: String, limit: Int): List<StrengthWorkoutSummary>

    suspend fun exerciseLibrary(serverUrl: String, accessToken: String): List<StrengthExerciseOption>

    suspend fun listTemplates(serverUrl: String, accessToken: String): List<StrengthTemplate>

    /** Creates a template, or replaces [replaceId]'s name and sets as a whole. */
    suspend fun saveTemplate(
        serverUrl: String,
        accessToken: String,
        name: String,
        exercises: List<StrengthTemplateExercise>,
        replaceId: String? = null,
    ): StrengthTemplate

    suspend fun deleteTemplate(serverUrl: String, accessToken: String, id: String)

    suspend fun workout(serverUrl: String, accessToken: String, id: String): StrengthWorkoutDetail

    suspend fun deleteWorkout(serverUrl: String, accessToken: String, id: String)

    suspend fun lastPerformance(serverUrl: String, accessToken: String, exerciseId: String): StrengthLastPerformance?

    suspend fun totals(serverUrl: String, accessToken: String, from: LocalDate, to: LocalDate): StrengthPeriodTotals
}

/**
 * `/api/v1/me/strength`. The workout POST carries `expected_owner_id` and an `Idempotency-Key`,
 * so a retry after a lost response is answered with the first result instead of a duplicate.
 * Notes are never sent from the phone, and the only title sent is a template's name; otherwise the
 * server names the workout by time of day.
 */
class OkHttpStrengthApi(
    private val httpClient: OkHttpClient = OkHttpMobileAuthApi.defaultHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : StrengthApi {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun createWorkout(
        serverUrl: String,
        accessToken: String,
        expectedOwnerId: String,
        draft: StrengthWorkoutDraft,
    ): StrengthUploadResult = withContext(ioDispatcher) {
        if (runCatching { UUID.fromString(draft.idempotencyKey) }.isFailure) {
            throw RecordingUploadException.Rejected("INVALID_IDEMPOTENCY_KEY", "本地请求标识无效")
        }
        val url = "${serverUrl.trimEnd('/')}$WORKOUTS".toHttpUrlOrNull()
            ?: throw RecordingUploadException.Rejected("INVALID_SERVER", "服务器地址无效")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .header("Idempotency-Key", draft.idempotencyKey)
            .post(buildBody(draft, expectedOwnerId).toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val (code, root, retryAfter) = try {
            httpClient.newCall(request).execute().use { res ->
                Triple(res.code, parse(res.body?.string().orEmpty()), res.header("Retry-After")?.trim()?.toIntOrNull())
            }
        } catch (_: IOException) {
            throw RecordingUploadException.Network()
        }
        if (code !in 200..299) throw mapUploadError(code, root, retryAfter)
        val data = root?.get("data") as? JsonObject ?: throw RecordingUploadException.InvalidResponse()
        val id = data.string("id")?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }
            ?: throw RecordingUploadException.InvalidResponse()
        StrengthUploadResult(workoutId = id, replayed = code == 200)
    }

    override suspend fun listWorkouts(serverUrl: String, accessToken: String, limit: Int): List<StrengthWorkoutSummary> =
        withContext(ioDispatcher) {
            val data = getData(serverUrl, accessToken, "$WORKOUTS?limit=${limit.coerceIn(1, 100)}") as? JsonObject
            val items = data?.get("items") as? JsonArray ?: throw CompanionApiException.InvalidResponse()
            items.map { parseSummary(it as? JsonObject ?: throw CompanionApiException.InvalidResponse()) }
        }

    /** The owner's library (active + archived, paginated), then unused built-in presets. */
    override suspend fun exerciseLibrary(serverUrl: String, accessToken: String): List<StrengthExerciseOption> =
        withContext(ioDispatcher) {
            val ownItems = mutableListOf<JsonObject>()
            var offset = 0
            while (true) {
                val page = getData(serverUrl, accessToken, "$EXERCISES?status=all&limit=$EXERCISE_PAGE_LIMIT&offset=$offset") as? JsonObject
                    ?: throw CompanionApiException.InvalidResponse()
                val items = page["items"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
                val total = page.int("total") ?: items.size
                items.forEach { element ->
                    (element as? JsonObject)?.let(ownItems::add)
                }
                offset += items.size
                if (items.size < EXERCISE_PAGE_LIMIT || offset >= total || offset >= MAX_OWN_EXERCISES) break
            }
            val suggested = getData(serverUrl, accessToken, "$EXERCISES/suggestions") as? JsonArray
                ?: throw CompanionApiException.InvalidResponse()
            val seen = mutableSetOf<String>()
            val result = mutableListOf<StrengthExerciseOption>()
            ownItems.forEach { item ->
                val name = item.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                val measure = StrengthMeasure.fromWire(item.string("measure")) ?: return@forEach
                if (!seen.add(name.lowercase(Locale.ROOT))) return@forEach
                result += StrengthExerciseOption(
                    name = name,
                    measure = measure,
                    muscleGroup = item.string("muscle_group") ?: "other",
                    fromOwnLibrary = true,
                    archived = item.bool("archived") == true,
                    id = item.string("id")?.takeIf(::isUuid),
                )
            }
            suggested.forEach { element ->
                val item = element as? JsonObject ?: return@forEach
                val name = item.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                val measure = StrengthMeasure.fromWire(item.string("measure")) ?: return@forEach
                if (!seen.add(name.lowercase(Locale.ROOT))) return@forEach
                val id = item.string("exercise_id")?.takeIf(::isUuid)
                result += StrengthExerciseOption(
                    name = name,
                    measure = measure,
                    muscleGroup = item.string("muscle_group") ?: "other",
                    fromOwnLibrary = id != null,
                    archived = false,
                    id = id,
                )
            }
            result
        }

    override suspend fun listTemplates(serverUrl: String, accessToken: String): List<StrengthTemplate> =
        withContext(ioDispatcher) {
            val data = getData(serverUrl, accessToken, "$TEMPLATES?limit=$TEMPLATE_LIMIT") as? JsonObject
            val items = data?.get("items") as? JsonArray ?: throw CompanionApiException.InvalidResponse()
            items.map { parseTemplate(it as? JsonObject ?: throw CompanionApiException.InvalidResponse()) }
        }

    override suspend fun saveTemplate(
        serverUrl: String,
        accessToken: String,
        name: String,
        exercises: List<StrengthTemplateExercise>,
        replaceId: String?,
    ): StrengthTemplate = withContext(ioDispatcher) {
        val body = buildTemplateBody(name, exercises)
        val data = try {
            if (replaceId == null) {
                send(serverUrl, accessToken, "POST", TEMPLATES, body)
            } else {
                send(serverUrl, accessToken, "PUT", "$TEMPLATES/${uuid(replaceId)}", body)
            }
        } catch (ex: CompanionApiException.ServerError) {
            if (ex.statusCode == 409 && ex.code != null) throw StrengthTemplateException(ex.code, ex.message)
            throw ex
        }
        parseTemplate(data as? JsonObject ?: throw CompanionApiException.InvalidResponse())
    }

    override suspend fun deleteTemplate(serverUrl: String, accessToken: String, id: String) = withContext(ioDispatcher) {
        send(serverUrl, accessToken, "DELETE", "$TEMPLATES/${uuid(id)}", null)
        Unit
    }

    override suspend fun workout(serverUrl: String, accessToken: String, id: String): StrengthWorkoutDetail =
        withContext(ioDispatcher) {
            val data = getData(serverUrl, accessToken, "$WORKOUTS/${uuid(id)}") as? JsonObject
                ?: throw CompanionApiException.InvalidResponse()
            parseDetail(data)
        }

    override suspend fun deleteWorkout(serverUrl: String, accessToken: String, id: String) = withContext(ioDispatcher) {
        send(serverUrl, accessToken, "DELETE", "$WORKOUTS/${uuid(id)}", null)
        Unit
    }

    override suspend fun lastPerformance(serverUrl: String, accessToken: String, exerciseId: String): StrengthLastPerformance? =
        withContext(ioDispatcher) {
            val data = getData(serverUrl, accessToken, "$EXERCISES/${uuid(exerciseId)}/history?limit=1") as? JsonObject
                ?: throw CompanionApiException.InvalidResponse()
            val sessions = data["sessions"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()
            val latest = sessions.firstOrNull() as? JsonObject ?: return@withContext null
            val date = latest.string("workout_date")?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }
                ?: throw CompanionApiException.InvalidResponse()
            val sets = (latest["sets"] as? JsonArray ?: throw CompanionApiException.InvalidResponse())
                .map { parsePlannedSet(it as? JsonObject ?: throw CompanionApiException.InvalidResponse()) }
            StrengthLastPerformance(workoutDate = date, sets = sets)
        }

    override suspend fun totals(serverUrl: String, accessToken: String, from: LocalDate, to: LocalDate): StrengthPeriodTotals =
        withContext(ioDispatcher) {
            val data = getData(serverUrl, accessToken, "$SUMMARY?from=$from&to=$to") as? JsonObject
                ?: throw CompanionApiException.InvalidResponse()
            StrengthPeriodTotals(
                workoutCount = data.int("workout_count") ?: throw CompanionApiException.InvalidResponse(),
                workingSetCount = data.int("working_set_count") ?: throw CompanionApiException.InvalidResponse(),
                volumeKg = data.number("volume_kg")?.takeIf { it.isFinite() && it >= 0 } ?: throw CompanionApiException.InvalidResponse(),
            )
        }

    internal fun buildTemplateBody(name: String, exercises: List<StrengthTemplateExercise>): JsonObject = buildJsonObject {
        put("name", name)
        put(
            "exercises",
            buildJsonArray {
                exercises.forEach { exercise ->
                    add(
                        buildJsonObject {
                            put("exercise_id", exercise.exerciseId)
                            put("sets", buildJsonArray { exercise.sets.forEach { add(setJson(it)) } })
                        },
                    )
                }
            },
        )
    }

    internal fun parseTemplate(item: JsonObject): StrengthTemplate {
        val id = item.string("id")?.takeIf(::isUuid) ?: throw CompanionApiException.InvalidResponse()
        val name = item.string("name") ?: throw CompanionApiException.InvalidResponse()
        val exercises = (item["exercises"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()).map { element ->
            val entry = element as? JsonObject ?: throw CompanionApiException.InvalidResponse()
            val ref = parseExerciseRef(entry)
            StrengthTemplateExercise(
                exerciseId = ref.first,
                name = ref.second,
                measure = ref.third,
                sets = (entry["sets"] as? JsonArray ?: throw CompanionApiException.InvalidResponse())
                    .map { parsePlannedSet(it as? JsonObject ?: throw CompanionApiException.InvalidResponse()) },
            )
        }
        return StrengthTemplate(id = id, name = name, exercises = exercises)
    }

    internal fun parseDetail(item: JsonObject): StrengthWorkoutDetail {
        val summary = parseSummary(item)
        val exercises = (item["exercises"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()).map { element ->
            val entry = element as? JsonObject ?: throw CompanionApiException.InvalidResponse()
            val ref = parseExerciseRef(entry)
            StrengthDetailExercise(
                exerciseId = ref.first,
                name = ref.second,
                measure = ref.third,
                sets = (entry["sets"] as? JsonArray ?: throw CompanionApiException.InvalidResponse()).map { setElement ->
                    val set = setElement as? JsonObject ?: throw CompanionApiException.InvalidResponse()
                    val planned = parsePlannedSet(set)
                    StrengthDetailSet(
                        weightKg = planned.weightKg,
                        reps = planned.reps,
                        durationSeconds = planned.durationSeconds,
                        isWarmup = planned.isWarmup,
                        estimated1rmKg = set.number("estimated_1rm_kg")?.takeIf { it.isFinite() && it > 0 },
                    )
                },
                newRecords = (entry["new_records"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                    .orEmpty(),
            )
        }
        return StrengthWorkoutDetail(
            id = summary.id,
            title = summary.title,
            workoutDate = summary.workoutDate,
            perceivedEffort = item.int("perceived_effort")?.takeIf { it in StrengthEffort.MIN..StrengthEffort.MAX },
            workingSetCount = summary.workingSetCount,
            volumeKg = summary.volumeKg,
            exercises = exercises,
        )
    }

    private fun parseExerciseRef(entry: JsonObject): Triple<String, String, StrengthMeasure> {
        val exercise = entry["exercise"] as? JsonObject ?: throw CompanionApiException.InvalidResponse()
        val id = exercise.string("id")?.takeIf(::isUuid) ?: throw CompanionApiException.InvalidResponse()
        val name = exercise.string("name") ?: throw CompanionApiException.InvalidResponse()
        val measure = StrengthMeasure.fromWire(exercise.string("measure")) ?: throw CompanionApiException.InvalidResponse()
        return Triple(id, name, measure)
    }

    private fun parsePlannedSet(set: JsonObject): StrengthSetDraft {
        val weight = set.number("weight_kg")
        val reps = set.int("reps")
        val duration = set.int("duration_seconds")
        if (weight != null && (!weight.isFinite() || weight < 0 || weight > 1000)) throw CompanionApiException.InvalidResponse()
        if (reps != null && reps !in 0..StrengthMath.MAX_REPS) throw CompanionApiException.InvalidResponse()
        if (duration != null && duration !in 0..StrengthMath.MAX_DURATION_SECONDS) throw CompanionApiException.InvalidResponse()
        return StrengthSetDraft(weightKg = weight, reps = reps, durationSeconds = duration, isWarmup = set.bool("is_warmup") == true)
    }

    private fun setJson(set: StrengthSetDraft): JsonObject = buildJsonObject {
        set.weightKg?.let { put("weight_kg", it) }
        set.reps?.let { put("reps", it) }
        set.durationSeconds?.let { put("duration_seconds", it) }
        if (set.isWarmup) put("is_warmup", true)
    }

    internal fun buildBody(draft: StrengthWorkoutDraft, expectedOwnerId: String): JsonObject = buildJsonObject {
        put("workout_date", draft.workoutDate)
        put("timezone", draft.timezone)
        draft.title?.let { put("title", it) }
        draft.perceivedEffort?.let { put("perceived_effort", it) }
        put(
            "exercises",
            buildJsonArray {
                draft.exercises.forEach { exercise ->
                    add(
                        buildJsonObject {
                            put("name", exercise.name)
                            put("measure", exercise.measure.wire)
                            put(
                                "sets",
                                buildJsonArray { exercise.sets.forEach { add(setJson(it)) } },
                            )
                        },
                    )
                }
            },
        )
        put("expected_owner_id", expectedOwnerId)
    }

    internal fun parseSummary(item: JsonObject): StrengthWorkoutSummary {
        val id = item.string("id") ?: throw CompanionApiException.InvalidResponse()
        val date = item.string("workout_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: throw CompanionApiException.InvalidResponse()
        val names = (item["exercise_names"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            ?: emptyList()
        return StrengthWorkoutSummary(
            id = id,
            title = item.string("title").orEmpty(),
            workoutDate = date,
            exerciseCount = item.int("exercise_count") ?: names.size,
            workingSetCount = item.int("working_set_count") ?: 0,
            volumeKg = item.number("volume_kg")?.takeIf { it.isFinite() && it >= 0 } ?: 0.0,
            exerciseNames = names,
        )
    }

    internal fun mapUploadError(status: Int, root: JsonObject?, retryAfter: Int?): Exception {
        val (code, message) = errorOf(root)
        return when {
            status == 401 -> CompanionApiException.Unauthorized(code.ifEmpty { "AUTH_REQUIRED" }, message ?: "登录已过期，请重新登录")
            // Mobile POST never sends exercise_id, so 404/405 can only mean an older server without strength routes.
            status == 404 || status == 405 ->
                RecordingUploadException.Rejected("SERVER_UNSUPPORTED", "当前服务器版本暂不支持力量训练，请先更新服务端")
            status == 409 && code == "ACCOUNT_MISMATCH" ->
                RecordingUploadException.AccountMismatch(message ?: "当前登录账号已变更，已取消保存")
            status == 429 -> RecordingUploadException.RateLimited(retryAfter, message ?: "服务器繁忙，稍后自动重试")
            status == 408 || status >= 500 ->
                RecordingUploadException.Server(status, message ?: "服务器暂时无法处理（HTTP $status），稍后自动重试")
            else -> RecordingUploadException.Rejected(code.ifEmpty { "HTTP_$status" }, message ?: "服务器拒绝了这次训练（HTTP $status）")
        }
    }

    private fun getData(serverUrl: String, accessToken: String, path: String): kotlinx.serialization.json.JsonElement? {
        val url = "${serverUrl.trimEnd('/')}$path".toHttpUrlOrNull()
            ?: throw CompanionApiException.NetworkError("服务器地址无效")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val (code, root) = try {
            httpClient.newCall(request).execute().use { res -> res.code to parse(res.body?.string().orEmpty()) }
        } catch (ex: IOException) {
            throw CompanionApiException.NetworkError("无法连接服务器", ex)
        }
        if (code in 200..299) return root?.get("data")
        val (errorCode, message) = errorOf(root)
        throw when {
            code == 401 -> CompanionApiException.Unauthorized(errorCode.ifEmpty { "AUTH_REQUIRED" }, message ?: "登录已过期，请重新登录")
            code == 404 || code == 405 -> CompanionApiException.NotFound(
                errorCode.ifEmpty { "SERVER_UNSUPPORTED" },
                "当前服务器版本暂不支持力量训练，请先更新服务端",
            )
            code == 429 -> CompanionApiException.RateLimited(message ?: "请求过于频繁，请稍后再试")
            else -> CompanionApiException.ServerError(code, errorCode.ifEmpty { null }, message ?: "服务器暂时无法处理（HTTP $code）")
        }
    }

    /** A JSON write with the Bearer session; errors map like [getData], and 409 keeps the server's code. */
    private fun send(
        serverUrl: String,
        accessToken: String,
        method: String,
        path: String,
        body: JsonObject?,
    ): kotlinx.serialization.json.JsonElement? {
        val url = "${serverUrl.trimEnd('/')}$path".toHttpUrlOrNull()
            ?: throw CompanionApiException.NetworkError("服务器地址无效")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $accessToken")
            .method(method, body?.toString()?.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val (code, root) = try {
            httpClient.newCall(request).execute().use { res -> res.code to parse(res.body?.string().orEmpty()) }
        } catch (ex: IOException) {
            throw CompanionApiException.NetworkError("无法连接服务器", ex)
        }
        if (code in 200..299) return root?.get("data")
        val (errorCode, message) = errorOf(root)
        throw when (code) {
            401 -> CompanionApiException.Unauthorized(errorCode.ifEmpty { "AUTH_REQUIRED" }, message ?: "登录已过期，请重新登录")
            404 -> CompanionApiException.NotFound(errorCode.ifEmpty { "RESOURCE_NOT_FOUND" }, message ?: "找不到对应记录")
            422 -> CompanionApiException.Validation(errorCode.ifEmpty { "VALIDATION_ERROR" }, message ?: "提交的内容无效")
            429 -> CompanionApiException.RateLimited(message ?: "请求过于频繁，请稍后再试")
            else -> CompanionApiException.ServerError(code, errorCode.ifEmpty { null }, message ?: "服务器暂时无法处理（HTTP $code）")
        }
    }

    private fun isUuid(value: String) = runCatching { UUID.fromString(value) }.isSuccess

    /** Ids go into URL paths only after parsing as UUIDs, so nothing else can reach the path. */
    private fun uuid(value: String): String = runCatching { UUID.fromString(value).toString() }
        .getOrElse { throw CompanionApiException.NotFound(message = "找不到对应记录") }

    private fun parse(raw: String): JsonObject? = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()

    private fun errorOf(root: JsonObject?): Pair<String, String?> {
        val error = root?.get("error") as? JsonObject
        val code = (error?.get("code") as? JsonPrimitive)?.content.orEmpty()
        val message = (error?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        return code to message
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    /** Decimals arrive as JSON strings (Pydantic `Decimal`) or numbers. */
    private fun JsonObject.number(key: String): Double? {
        val value = this[key] ?: return null
        if (value is JsonNull) return null
        val prim = value as? JsonPrimitive ?: return null
        return prim.doubleOrNull ?: prim.content.toDoubleOrNull()
    }

    companion object {
        const val WORKOUTS = "/api/v1/me/strength/workouts"
        const val EXERCISES = "/api/v1/me/strength/exercises"
        const val TEMPLATES = "/api/v1/me/strength/templates"
        const val SUMMARY = "/api/v1/me/strength/summary"
        private const val TEMPLATE_LIMIT = 50
        private const val EXERCISE_PAGE_LIMIT = 100
        private const val MAX_OWN_EXERCISES = 1000
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
