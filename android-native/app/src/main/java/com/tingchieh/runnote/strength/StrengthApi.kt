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
}

/**
 * `/api/v1/me/strength`. The workout POST carries `expected_owner_id` and an `Idempotency-Key`,
 * so a retry after a lost response is answered with the first result instead of a duplicate.
 * Titles and notes are never sent from the phone; the server names the workout from its exercises.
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
                )
            }
            suggested.forEach { element ->
                val item = element as? JsonObject ?: return@forEach
                val name = item.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                val measure = StrengthMeasure.fromWire(item.string("measure")) ?: return@forEach
                if (!seen.add(name.lowercase(Locale.ROOT))) return@forEach
                val hasId = item.string("exercise_id") != null
                result += StrengthExerciseOption(
                    name = name,
                    measure = measure,
                    muscleGroup = item.string("muscle_group") ?: "other",
                    fromOwnLibrary = hasId,
                    archived = false,
                )
            }
            result
        }

    internal fun buildBody(draft: StrengthWorkoutDraft, expectedOwnerId: String): JsonObject = buildJsonObject {
        put("workout_date", draft.workoutDate)
        put("timezone", draft.timezone)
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
                                buildJsonArray {
                                    exercise.sets.forEach { set ->
                                        add(
                                            buildJsonObject {
                                                set.weightKg?.let { put("weight_kg", it) }
                                                set.reps?.let { put("reps", it) }
                                                set.durationSeconds?.let { put("duration_seconds", it) }
                                            },
                                        )
                                    }
                                },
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
        private const val EXERCISE_PAGE_LIMIT = 100
        private const val MAX_OWN_EXERCISES = 1000
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
