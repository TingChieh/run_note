package com.tingchieh.runnote.strength

import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.recording.RecordingUploadException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class StrengthApiTest {
    private lateinit var server: MockWebServer
    private val api = OkHttpStrengthApi()
    private val key = "00000001-0000-4000-8000-000000000000"
    private val owner = "11111111-1111-4111-8111-111111111111"
    private val workoutId = "22222222-2222-4222-8222-222222222222"

    private val draft = StrengthWorkoutDraft(
        idempotencyKey = key,
        workoutDate = "2026-12-16",
        timezone = "Asia/Shanghai",
        exercises = listOf(
            StrengthExerciseDraft("坐姿划船", StrengthMeasure.WEIGHT_REPS, listOf(StrengthSetDraft(52.5, 10), StrengthSetDraft(null, 12))),
            StrengthExerciseDraft("平板支撑", StrengthMeasure.DURATION, listOf(StrengthSetDraft(durationSeconds = 60))),
        ),
    )

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val base get() = server.url("/").toString().trimEnd('/')

    private fun ok(code: Int, data: String) =
        MockResponse().setResponseCode(code).setBody("""{"data": $data, "error": null, "meta": {"request_id": "r"}}""")

    private fun error(code: Int, errorCode: String, retryAfter: String? = null) =
        MockResponse().setResponseCode(code).apply { retryAfter?.let { setHeader("Retry-After", it) } }
            .setBody("""{"data": null, "error": {"code": "$errorCode", "message": "服务端说明", "details": []}, "meta": {"request_id": "r"}}""")

    private suspend fun create() = api.createWorkout(base, "tok-synthetic", owner, draft)

    @Test
    fun postsTheWorkoutWithBearerIdempotencyKeyAndOwnerButNoTitleOrNotes() = runTest {
        server.enqueue(ok(201, """{"id": "$workoutId"}"""))
        val result = create()
        assertEquals(workoutId, result.workoutId)
        assertFalse(result.replayed)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals(OkHttpStrengthApi.WORKOUTS, request.path)
        assertEquals("Bearer tok-synthetic", request.getHeader("Authorization"))
        assertEquals(key, request.getHeader("Idempotency-Key"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(setOf("workout_date", "timezone", "exercises", "expected_owner_id"), body.keys)
        assertEquals(owner, body["expected_owner_id"]!!.jsonPrimitive.content)
        val rowing = body["exercises"]!!.jsonArray[0].jsonObject
        assertEquals("weight_reps", rowing["measure"]!!.jsonPrimitive.content)
        val sets = rowing["sets"]!!.jsonArray
        // The server's decimal fields accept JSON numbers only.
        assertFalse(sets[0].jsonObject["weight_kg"]!!.jsonPrimitive.isString)
        assertEquals(52.5, sets[0].jsonObject["weight_kg"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals(setOf("reps"), sets[1].jsonObject.keys)
        val plank = body["exercises"]!!.jsonArray[1].jsonObject["sets"]!!.jsonArray[0].jsonObject
        assertEquals(setOf("duration_seconds"), plank.keys)
    }

    @Test
    fun aReplayedKeyIsReportedAsReplayed() = runTest {
        server.enqueue(ok(200, """{"id": "$workoutId"}"""))
        assertTrue(create().replayed)
    }

    @Test
    fun uploadErrorsMapToQueueOutcomes() = runTest {
        server.enqueue(error(401, "AUTH_REQUIRED"))
        server.enqueue(error(404, "RESOURCE_NOT_FOUND"))
        server.enqueue(error(422, "STRENGTH_SET_INVALID"))
        server.enqueue(error(409, "ACCOUNT_MISMATCH"))
        server.enqueue(error(429, "RATE_LIMITED", retryAfter = "30"))
        server.enqueue(error(503, "UNAVAILABLE"))
        server.enqueue(ok(201, """{"id": "not-a-uuid"}"""))

        expect<CompanionApiException.Unauthorized> { create() }
        expect<RecordingUploadException.Rejected> { create() }.also { assertEquals("SERVER_UNSUPPORTED", it.code) }
        expect<RecordingUploadException.Rejected> { create() }.also {
            assertEquals("STRENGTH_SET_INVALID", it.code)
            assertEquals("服务端说明", it.message)
        }
        expect<RecordingUploadException.AccountMismatch> { create() }
        expect<RecordingUploadException.RateLimited> { create() }.also { assertEquals(30, it.retryAfterSeconds) }
        expect<RecordingUploadException.Server> { create() }
        expect<RecordingUploadException.InvalidResponse> { create() }
    }

    @Test
    fun anUnreachableServerIsANetworkError() = runTest {
        server.shutdown()
        expect<RecordingUploadException.Network> { create() }
    }

    @Test
    fun listsRecentWorkoutsWithDecimalStrings() = runTest {
        server.enqueue(
            ok(
                200,
                """{"items": [{"id": "$workoutId", "title": "背部训练", "workout_date": "2026-12-15",
                "exercise_count": 2, "working_set_count": 7, "volume_kg": "2310.00",
                "exercise_names": ["坐姿划船", "高位下拉"]}], "total": 1, "limit": 20, "offset": 0}""",
            ),
        )
        val items = api.listWorkouts(base, "tok-synthetic", 20)
        assertEquals("${OkHttpStrengthApi.WORKOUTS}?limit=20", server.takeRequest().path)
        assertEquals(
            listOf(StrengthWorkoutSummary(workoutId, "背部训练", LocalDate.of(2026, 12, 15), 2, 7, 2310.0, listOf("坐姿划船", "高位下拉"))),
            items,
        )
    }

    @Test
    fun libraryPutsOwnExercisesFirstIncludesArchivedAndPaginates() = runTest {
        server.enqueue(
            ok(
                200,
                """{"items": [
                    {"id": "$workoutId", "name": "坐姿划船", "muscle_group": "back", "equipment": "cable", "measure": "weight_reps", "archived": false},
                    {"id": "$workoutId", "name": "归档引体", "muscle_group": "back", "equipment": "bodyweight", "measure": "reps", "archived": true},
                    {"id": "$workoutId", "name": "怪动作", "measure": "unknown", "archived": false}
                ], "total": 3, "limit": 100, "offset": 0}""",
            ),
        )
        server.enqueue(
            ok(
                200,
                """[{"exercise_id": null, "name": "坐姿划船", "muscle_group": "back", "equipment": "cable", "measure": "reps"},
                {"exercise_id": null, "name": "平板支撑", "muscle_group": "core", "equipment": "bodyweight", "measure": "duration"}]""",
            ),
        )
        val library = api.exerciseLibrary(base, "tok-synthetic")
        assertEquals(
            listOf(
                StrengthExerciseOption("坐姿划船", StrengthMeasure.WEIGHT_REPS, "back", fromOwnLibrary = true, archived = false),
                StrengthExerciseOption("归档引体", StrengthMeasure.REPS, "back", fromOwnLibrary = true, archived = true),
                StrengthExerciseOption("平板支撑", StrengthMeasure.DURATION, "core", fromOwnLibrary = false, archived = false),
            ),
            library,
        )
        assertEquals("${OkHttpStrengthApi.EXERCISES}?status=all&limit=100&offset=0", server.takeRequest().path)
        assertEquals("${OkHttpStrengthApi.EXERCISES}/suggestions", server.takeRequest().path)
    }

    @Test
    fun readErrorsUseCompanionExceptions() = runTest {
        server.enqueue(error(401, "AUTH_REQUIRED"))
        server.enqueue(error(404, "NOT_FOUND"))
        server.enqueue(ok(200, """{"items": "nope"}"""))
        expect<CompanionApiException.Unauthorized> { api.listWorkouts(base, "t", 20) }
        expect<CompanionApiException.NotFound> { api.listWorkouts(base, "t", 20) }
        expect<CompanionApiException.InvalidResponse> { api.listWorkouts(base, "t", 20) }
    }

    private suspend inline fun <reified T : Throwable> expect(block: suspend () -> Unit): T {
        try {
            block()
        } catch (error: Throwable) {
            if (error is T) return error
            fail("Expected ${T::class.simpleName}, got $error")
        }
        fail("Expected ${T::class.simpleName}")
        throw AssertionError()
    }
}
