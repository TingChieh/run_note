package com.tingchieh.runnote.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CompanionApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var api: OkHttpCompanionApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = OkHttpCompanionApi()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun getSummaryParsesDecimalStringsAndSendsBearerHeader() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "data": {
                        "activity_count": 3,
                        "distance_m": "15250.500",
                        "activity_days": 2,
                        "duration_sum_seconds": "3600.0",
                        "known_duration_count": 2,
                        "missing_duration_count": 1,
                        "pace_eligible_count": 2,
                        "pace_eligible_distance_m": "10150.500",
                        "avg_pace_seconds_per_km": "354.662",
                        "quality_warning_count": 1,
                        "date_assignment": "activity_local_date"
                      },
                      "error": null,
                      "meta": { "request_id": "req-1" }
                    }
                    """.trimIndent(),
                ),
        )

        val summary = api.getSummary(
            serverUrl = server.url("/").toString().trimEnd('/'),
            accessToken = "tok-secret-123",
            dateFrom = "2026-01-01",
            dateTo = "2027-01-01",
        )

        val req = server.takeRequest()
        assertEquals("Bearer tok-secret-123", req.getHeader("Authorization"))
        assertEquals("no-store", req.getHeader("Cache-Control"))
        assertEquals("/api/v1/statistics/summary?date_from=2026-01-01&date_to=2027-01-01", req.path)
        assertEquals(3, summary.activityCount)
        assertEquals(15250.5, summary.distanceM, 0.001)
        assertEquals(1, summary.missingDurationCount)
        assertEquals(354.662, summary.avgPaceSecondsPerKm!!, 0.001)
    }

    @Test
    fun getActivitiesAndDetailAndRouteParseValidPayloads() = runTest {
        val activityId = "11111111-1111-4111-8111-111111111111"
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "items": [
                      {
                        "id": "$activityId",
                        "title": "河畔晨跑",
                        "notes": "体感轻松",
                        "category": "有氧",
                        "tags": ["晨跑"],
                        "activity_date": "2026-10-13",
                        "timezone": "Asia/Shanghai",
                        "started_at": "2026-10-13T00:00:00Z",
                        "ended_at": "2026-10-13T00:30:00Z",
                        "distance_m": "5100.000",
                        "elapsed_seconds": "1800.000",
                        "timer_seconds": "1780.000",
                        "avg_heart_rate_bpm": 148,
                        "avg_pace_seconds_per_km": "352.941",
                        "temporal_quality": "complete",
                        "quality_summary": { "warnings": ["TIME_GAP"], "valid_point_count": 320 },
                        "metrics_version": "v2",
                        "visibility": "private",
                        "allow_shared_route": false,
                        "has_route": true,
                        "created_at": "2026-10-13T01:00:00Z"
                      }
                    ],
                    "total": 25,
                    "limit": 20,
                    "offset": 0
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "type": "FeatureCollection",
                    "features": [
                      {
                        "type": "Feature",
                        "geometry": {
                          "type": "LineString",
                          "coordinates": [[121.4737, 31.2304], [121.4837, 31.2404]]
                        },
                        "properties": { "segment_index": 0, "point_count": 2 }
                      }
                    ],
                    "start": [121.4737, 31.2304],
                    "end": [121.4837, 31.2404]
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val list = api.getActivities(baseUrl, "tok-1", limit = 20, offset = 0, category = "有氧")
        assertEquals(25, list.total)
        assertTrue(list.hasMore)
        assertEquals(1, list.items.size)
        assertEquals("河畔晨跑", list.items.first().title)
        assertEquals(1780.0, list.items.first().primaryDurationSeconds!!, 0.001)
        assertEquals(listOf("TIME_GAP"), list.items.first().qualityWarnings)

        val route = api.getActivityRoute(baseUrl, "tok-1", activityId)
        assertFalse(route.isEmpty)
        assertEquals(1, route.segments.size)
        assertEquals(2, route.totalPointCount)
        assertEquals(121.4737, route.start!!.lon, 0.0001)
        assertEquals(31.2404, route.end!!.lat, 0.0001)
    }

    @Test
    fun getAllFootprintsHandlesPendingAndReadyHeatmapAndProvinces() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "status": "pending",
                    "generated_at": null,
                    "refreshing": true,
                    "refresh_failed": false,
                    "result": null
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "type": "FeatureCollection",
                    "mode": "heatmap",
                    "date_from": "2026-01-01",
                    "date_to": "2027-01-01",
                    "activity_count": 2,
                    "visible_activity_count": 2,
                    "unsupported_segment_count": 0,
                    "grid_size_m": 100,
                    "grid_crs": "EPSG:3857",
                    "count_basis": "distinct_activity_per_cell",
                    "max_count": 4,
                    "features": [
                      {
                        "type": "Feature",
                        "geometry": {
                          "type": "Polygon",
                          "coordinates": [[[121.47, 31.23], [121.48, 31.23], [121.48, 31.24], [121.47, 31.24], [121.47, 31.23]]]
                        },
                        "properties": { "i": 10, "j": 20, "count": 4 }
                      }
                    ]
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )

        val baseUrl = server.url("/").toString().trimEnd('/')
        val pending = api.getAllFootprints(baseUrl, "tok-1", FootprintMode.TRACKS)
        assertEquals(AllFootprintStatus.PENDING, pending.status)
        assertNull(pending.result)

        val heatmap = api.getFootprints(baseUrl, "tok-1", "2026-01-01", "2027-01-01", FootprintMode.HEATMAP)
        assertEquals(FootprintMode.HEATMAP, heatmap.mode)
        assertEquals(1, heatmap.heatmapCells.size)
        assertEquals(4, heatmap.heatmapCells.first().count)
    }

    @Test
    fun maps401And429AndRejectsInvalidCoordinates() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')

        server.enqueue(
            MockResponse().setResponseCode(401).setBody(
                """{"data":null,"error":{"code":"AUTH_REQUIRED","message":"请先登录"}}""",
            ),
        )
        val unauth = runCatching { api.getSummary(baseUrl, "expired") }.exceptionOrNull()
        assertTrue(unauth is CompanionApiException.Unauthorized)

        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "30")
                .setBody("""{"data":null,"error":{"code":"RATE_LIMITED","message":"请求过于频繁"}}"""),
        )
        val rateLimited = runCatching { api.getSummary(baseUrl, "tok") }.exceptionOrNull()
        assertTrue(rateLimited is CompanionApiException.RateLimited)
        assertTrue(rateLimited!!.message!!.contains("30"))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "type": "FeatureCollection",
                    "features": [
                      {
                        "type": "Feature",
                        "geometry": { "type": "Point", "coordinates": [999.0, 31.2] },
                        "properties": { "segment_index": 0, "point_count": 1 }
                      }
                    ],
                    "start": [999.0, 31.2],
                    "end": [999.0, 31.2]
                  }
                }
                """.trimIndent(),
            ),
        )
        val invalid = runCatching {
            api.getActivityRoute(baseUrl, "tok", "11111111-1111-4111-8111-111111111111")
        }.exceptionOrNull()
        assertTrue(invalid is CompanionApiException.InvalidResponse)
    }

    @Test
    fun profileUpdateAvatarUsernameAndPasswordSucceedAndValidateRequests() = runTest {
        val userId = "11111111-1111-4111-8111-111111111111"
        val userJson = """
            {
              "data": {
                "id": "$userId",
                "email": "runner@example.test",
                "username": "runner_one",
                "username_changed_at": "2026-12-01T00:00:00Z",
                "display_name": "晨跑选手",
                "timezone": "Asia/Shanghai",
                "bio": "每周跑四次",
                "profile_is_public": false,
                "is_admin": false,
                "avatar_url": "/api/v1/me/avatar?v=abcd1234",
                "created_at": "2026-01-01T00:00:00Z"
              },
              "error": null
            }
        """.trimIndent()

        // 1. GET /api/v1/me
        server.enqueue(MockResponse().setResponseCode(200).setBody(userJson))
        // 2. PATCH /api/v1/me
        server.enqueue(MockResponse().setResponseCode(200).setBody(userJson.replace("晨跑选手", "夜跑选手")))
        // 3. PUT /api/v1/me/avatar
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"avatar_url":"/api/v1/me/avatar?v=new999"},"error":null}"""))
        // 4. DELETE /api/v1/me/avatar
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"avatar_url":null},"error":null}"""))
        // 5. PATCH /api/v1/me/username
        server.enqueue(MockResponse().setResponseCode(200).setBody(userJson.replace("runner_one", "runner_two")))
        // 6. PATCH /api/v1/me/password
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"password_changed":true},"error":null}"""))
        // 7. GET /api/v1/me/avatar?v=abcd1234
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(pngBytes)))

        val baseUrl = server.url("/").toString().trimEnd('/')

        val profile = api.getProfile(baseUrl, "tok-1")
        assertEquals("晨跑选手", profile.displayName)
        assertEquals("每周跑四次", profile.bio)
        assertEquals("/api/v1/me/avatar?v=abcd1234", profile.avatarUrl)
        val getReq = server.takeRequest()
        assertEquals("GET", getReq.method)
        assertEquals("/api/v1/me", getReq.path)

        val updated = api.updateProfile(baseUrl, "tok-1", displayName = "夜跑选手", bio = null, timezone = null)
        assertEquals("夜跑选手", updated.displayName)
        val patchReq = server.takeRequest()
        assertEquals("PATCH", patchReq.method)
        assertEquals("/api/v1/me", patchReq.path)
        val patchBody = patchReq.body.readUtf8()
        assertTrue(patchBody.contains("display_name"))
        assertFalse(patchBody.contains("timezone"))

        val uploaded = api.uploadAvatar(baseUrl, "tok-1", pngBytes, "image/png")
        assertEquals("/api/v1/me/avatar?v=new999", uploaded.avatarUrl)
        val putReq = server.takeRequest()
        assertEquals("PUT", putReq.method)
        assertEquals("/api/v1/me/avatar", putReq.path)
        assertTrue(putReq.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        assertTrue(putReq.body.readUtf8().contains("name=\"file\""))

        val deleted = api.deleteAvatar(baseUrl, "tok-1")
        assertNull(deleted.avatarUrl)
        val delReq = server.takeRequest()
        assertEquals("DELETE", delReq.method)
        assertEquals("/api/v1/me/avatar", delReq.path)

        val renamed = api.changeUsername(baseUrl, "tok-1", "runner_two")
        assertEquals("runner_two", renamed.username)
        val userReq = server.takeRequest()
        assertEquals("PATCH", userReq.method)
        assertEquals("/api/v1/me/username", userReq.path)

        api.changePassword(baseUrl, "tok-1", "CurrentPass1234", "NewPassword1234")
        val pwReq = server.takeRequest()
        assertEquals("PATCH", pwReq.method)
        assertEquals("/api/v1/me/password", pwReq.path)

        val fetchedAvatar = api.getAvatarBytes(baseUrl, "tok-1", "/api/v1/me/avatar?v=abcd1234")
        assertTrue(fetchedAvatar != null && fetchedAvatar.contentEquals(pngBytes))
        val avatarReq = server.takeRequest()
        assertEquals("Bearer tok-1", avatarReq.getHeader("Authorization"))
        assertEquals("/api/v1/me/avatar?v=abcd1234", avatarReq.path)

        // Same-origin safety for avatar URL resolution
        assertEquals("$baseUrl/api/v1/me/avatar?v=1", resolveAvatarUrl(baseUrl, "/api/v1/me/avatar?v=1"))
        assertNull(resolveAvatarUrl(baseUrl, "https://evil.example/avatar.png"))
        assertNull(resolveAvatarUrl(baseUrl, "//evil.example/avatar.png"))
    }

    @Test
    fun profileEndpointsMap4xxAndNetworkErrors() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')

        // 409 cooldown on username
        server.enqueue(
            MockResponse().setResponseCode(409).setBody(
                """{"data":null,"error":{"code":"USERNAME_COOLDOWN","message":"用户名暂不可修改，可于 2027-01-01 后再次修改"}}""",
            ),
        )
        val cooldown = runCatching { api.changeUsername(baseUrl, "tok", "runner_new") }.exceptionOrNull()
        assertTrue(cooldown is CompanionApiException.ServerError)
        assertEquals(409, (cooldown as CompanionApiException.ServerError).statusCode)
        assertEquals("USERNAME_COOLDOWN", cooldown.code)
        assertTrue(cooldown.message.contains("2027-01-01"))

        // 413 image too large
        server.enqueue(
            MockResponse().setResponseCode(413).setBody(
                """{"data":null,"error":{"code":"IMAGE_TOO_LARGE","message":"图片不能超过 5 MiB"}}""",
            ),
        )
        val tooLarge = runCatching { api.uploadAvatar(baseUrl, "tok", byteArrayOf(1, 2), "image/png") }.exceptionOrNull()
        assertTrue(tooLarge is CompanionApiException.ServerError)
        assertEquals(413, (tooLarge as CompanionApiException.ServerError).statusCode)

        // 401 INVALID_CREDENTIALS on changePassword
        server.enqueue(
            MockResponse().setResponseCode(401).setBody(
                """{"data":null,"error":{"code":"INVALID_CREDENTIALS","message":"邮箱或密码不正确"}}""",
            ),
        )
        val wrongPw = runCatching { api.changePassword(baseUrl, "tok", "OldPassword1234", "NewPassword1234") }.exceptionOrNull()
        assertTrue(wrongPw is CompanionApiException.Unauthorized)
        assertEquals("INVALID_CREDENTIALS", (wrongPw as CompanionApiException.Unauthorized).code)

        // 404 avatar bytes returns null gracefully
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(api.getAvatarBytes(baseUrl, "tok", "/api/v1/me/avatar?v=missing"))

        // Network failure after shutdown
        server.shutdown()
        val netErr = runCatching { api.getProfile(baseUrl, "tok") }.exceptionOrNull()
        assertTrue(netErr is CompanionApiException.NetworkError)
    }

    @Test
    fun getCalendarStreaksAndGoalsParseValidPayloadsAndRejectMalformed() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "year": 2026,
                    "metric": "distance",
                    "days": [
                      {
                        "date": "2026-12-06",
                        "activity_count": 1,
                        "distance_m": "5200.500",
                        "duration_sum_seconds": "1800.0",
                        "known_duration_count": 1,
                        "missing_duration_count": 0
                      },
                      {
                        "date": "2026-12-07",
                        "activity_count": 0,
                        "distance_m": "0",
                        "duration_sum_seconds": null,
                        "known_duration_count": 0,
                        "missing_duration_count": 0
                      }
                    ],
                    "activity_count": 132,
                    "distance_m": "812400.000",
                    "date_assignment": "activity_local_date"
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "today": "2026-12-07",
                    "current_days": 2,
                    "longest_days": 14,
                    "current_weeks": 3,
                    "longest_weeks": 8,
                    "week": [
                      { "date": "2026-12-07", "active": true }
                    ]
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "week": 30.0,
                    "month": 120.5,
                    "year": null
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )

        val cal = api.getCalendar(baseUrl, "tok-today", 2026)
        val calReq = server.takeRequest()
        assertEquals("Bearer tok-today", calReq.getHeader("Authorization"))
        assertEquals("/api/v1/statistics/calendar?year=2026", calReq.path)
        assertEquals(2026, cal.year)
        assertEquals(132, cal.activityCount)
        assertEquals(812_400.0, cal.distanceM, 0.01)
        assertEquals(2, cal.days.size)
        assertEquals("2026-12-06", cal.days[0].date)
        assertEquals(5200.5, cal.days[0].distanceM, 0.01)
        assertNull(cal.days[1].durationSumSeconds)

        val streaks = api.getStreaks(baseUrl, "tok-today")
        val streakReq = server.takeRequest()
        assertEquals("/api/v1/statistics/streaks", streakReq.path)
        assertEquals("2026-12-07", streaks.today)
        assertEquals(3, streaks.currentWeeks)
        assertEquals(2, streaks.currentDays)
        assertEquals(1, streaks.week.size)
        assertTrue(streaks.week[0].active)

        val goals = api.getGoals(baseUrl, "tok-today")
        val goalsReq = server.takeRequest()
        assertEquals("/api/v1/me/running-goals", goalsReq.path)
        assertEquals(30.0, goals.week!!, 0.001)
        assertEquals(120.5, goals.month!!, 0.001)
        assertNull(goals.year)

        // Validation: out-of-range year rejected client-side
        assertTrue(runCatching { api.getCalendar(baseUrl, "tok", 1899) }.exceptionOrNull() is CompanionApiException.Validation)

        // Malformed responses: year mismatch, negative goal, bad metric
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"year":2025,"metric":"distance","days":[],"activity_count":0,"distance_m":0},"error":null}""",
            ),
        )
        assertTrue(runCatching { api.getCalendar(baseUrl, "tok", 2026) }.exceptionOrNull() is CompanionApiException.InvalidResponse)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"week":0,"month":null,"year":null},"error":null}""",
            ),
        )
        assertTrue(runCatching { api.getGoals(baseUrl, "tok") }.exceptionOrNull() is CompanionApiException.InvalidResponse)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"today":"not-a-date","current_days":0,"longest_days":0,"current_weeks":0,"longest_weeks":0,"week":[]},"error":null}""",
            ),
        )
        assertTrue(runCatching { api.getStreaks(baseUrl, "tok") }.exceptionOrNull() is CompanionApiException.InvalidResponse)
    }

    @Test
    fun getActivitiesEncodesActivityMonthAndCategoryAndValidatesInputs() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val emptyListBody = """{"data":{"items":[],"total":0,"limit":20,"offset":0},"error":null}"""
        server.enqueue(MockResponse().setResponseCode(200).setBody(emptyListBody))
        server.enqueue(MockResponse().setResponseCode(200).setBody(emptyListBody))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"items":[],"total":0,"limit":10,"offset":20},"error":null}"""))

        // 1) Both category (CJK + space + symbol) and activity_month encoded properly
        api.getActivities(
            serverUrl = baseUrl,
            accessToken = "tok-1",
            limit = 20,
            offset = 0,
            category = "有氧 & 间歇",
            activityMonth = "2026-12",
        )
        val req1 = server.takeRequest()
        assertEquals("20", req1.requestUrl!!.queryParameter("limit"))
        assertEquals("0", req1.requestUrl!!.queryParameter("offset"))
        assertEquals("有氧 & 间歇", req1.requestUrl!!.queryParameter("category"))
        assertEquals("2026-12", req1.requestUrl!!.queryParameter("activity_month"))
        assertTrue("category should be percent-encoded on wire", req1.path!!.contains("category=%E6%9C%89%E6%B0%A7"))
        assertTrue("activity_month should be sent verbatim", req1.path!!.contains("activity_month=2026-12"))

        // 2) Only activity_month, no category parameter
        api.getActivities(
            serverUrl = baseUrl,
            accessToken = "tok-1",
            limit = 20,
            offset = 0,
            category = null,
            activityMonth = "2025-01",
        )
        val req2 = server.takeRequest()
        assertNull(req2.requestUrl!!.queryParameter("category"))
        assertEquals("2025-01", req2.requestUrl!!.queryParameter("activity_month"))

        // 3) Unfiltered paginated request omits category and activity_month
        api.getActivities(
            serverUrl = baseUrl,
            accessToken = "tok-1",
            limit = 10,
            offset = 20,
            category = null,
            activityMonth = null,
        )
        val req3 = server.takeRequest()
        assertEquals("/api/v1/activities?limit=10&offset=20", req3.path)

        // 4) Client-side validation rejects malformed activity_month and overlong category
        for (badMonth in listOf("2026-13", "2026-00", "2026-1", "0000-01", "2026/12", "not-a-month")) {
            assertTrue(
                "Expected Validation for bad month '$badMonth'",
                runCatching {
                    api.getActivities(baseUrl, "tok-1", activityMonth = badMonth)
                }.exceptionOrNull() is CompanionApiException.Validation,
            )
        }
        assertTrue(
            runCatching {
                api.getActivities(baseUrl, "tok-1", category = "a".repeat(31))
            }.exceptionOrNull() is CompanionApiException.Validation,
        )
    }

    @Test
    fun updateAndDeleteActivitySendExactMethodsPayloadsAndMapErrors() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val activityId = "11111111-1111-4111-8111-111111111111"
        val updatedJson = """
            {
              "data": {
                "id": "$activityId",
                "title": "修改后滨江跑",
                "notes": "微风很舒服",
                "category": "节奏",
                "tags": ["夜跑", "公园"],
                "activity_date": "2026-12-07",
                "timezone": "Asia/Shanghai",
                "started_at": "2026-12-07T00:00:00Z",
                "ended_at": "2026-12-07T00:30:00Z",
                "distance_m": "5200.000",
                "elapsed_seconds": "1800.000",
                "timer_seconds": "1750.000",
                "calories_kcal": 340,
                "steps": 5100,
                "avg_heart_rate_bpm": 152,
                "max_heart_rate_bpm": 168,
                "min_heart_rate_bpm": 124,
                "avg_cadence_spm": "176.0",
                "max_cadence_spm": "188.0",
                "avg_pace_seconds_per_km": "336.5",
                "temporal_quality": "complete",
                "quality_summary": {"warnings": []},
                "metrics_version": "v2",
                "visibility": "public",
                "allow_shared_route": false,
                "has_route": true,
                "created_at": "2026-12-07T01:00:00Z",
                "health_fill_skipped_reason": "health_sync_disabled"
              },
              "error": null
            }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(updatedJson))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"deleted":true},"error":null}"""))
        server.enqueue(
            MockResponse().setResponseCode(404).setBody(
                """{"data":null,"error":{"code":"ACTIVITY_NOT_FOUND","message":"找不到该活动"}}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(422).setBody(
                """{"data":null,"error":{"code":"VALIDATION_ERROR","message":"标题格式无效"}}""",
            ),
        )

        // PATCH /api/v1/activities/{id}
        val updated = api.updateActivity(
            serverUrl = baseUrl,
            accessToken = "tok-edit",
            activityId = activityId,
            payload = ActivityUpdatePayload(
                title = "  修改后滨江跑  ",
                notes = "微风很舒服",
                category = " 节奏 ",
                tags = listOf(" 夜跑 ", "公园", "夜跑"),
                visibility = ActivityVisibility.PUBLIC,
            ),
        )
        val patchReq = server.takeRequest()
        assertEquals("PATCH", patchReq.method)
        assertEquals("/api/v1/activities/$activityId", patchReq.path)
        assertEquals("Bearer tok-edit", patchReq.getHeader("Authorization"))
        val patchBody = patchReq.body.readUtf8()
        assertTrue(patchBody.contains("\"title\":\"修改后滨江跑\""))
        assertTrue(patchBody.contains("\"category\":\"节奏\""))
        assertTrue(patchBody.contains("\"notes\":\"微风很舒服\""))
        assertTrue(patchBody.contains("\"tags\":[\"夜跑\",\"公园\"]"))
        assertTrue(patchBody.contains("\"visibility\":\"public\""))
        assertEquals("修改后滨江跑", updated.title)
        assertEquals(ActivityVisibility.PUBLIC, updated.visibility)
        assertEquals(listOf("夜跑", "公园"), updated.tags)

        // DELETE /api/v1/activities/{id}
        api.deleteActivity(baseUrl, "tok-del", activityId)
        val delReq = server.takeRequest()
        assertEquals("DELETE", delReq.method)
        assertEquals("/api/v1/activities/$activityId", delReq.path)
        assertEquals("Bearer tok-del", delReq.getHeader("Authorization"))

        // Error mapping: 404 NotFound, 422 Validation
        val notFoundErr = runCatching { api.deleteActivity(baseUrl, "tok-del", activityId) }.exceptionOrNull()
        assertTrue(notFoundErr is CompanionApiException.NotFound)
        assertEquals("找不到该活动", notFoundErr?.message)

        val validationErr = runCatching {
            api.updateActivity(baseUrl, "tok-edit", activityId, ActivityUpdatePayload(title = "有效标题"))
        }.exceptionOrNull()
        assertTrue(validationErr is CompanionApiException.Validation)
        assertEquals("标题格式无效", validationErr?.message)

        // Client-side validation: empty patch, blank title, overlong title/category/notes/tags
        assertTrue(runCatching { api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload()) }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(title = "   ")) }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(title = "x".repeat(121))) }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(category = "x".repeat(31))) }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(notes = "x".repeat(5001))) }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(tags = (1..11).map { "t$it" })) }.exceptionOrNull() is CompanionApiException.Validation)
    }

    @Test
    fun shoeBindingAndActiveShoesEndpointsParseBindUnbindAndValidate() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val activityId = "11111111-1111-4111-8111-111111111111"
        val shoeId = "22222222-2222-4222-8222-222222222222"

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"shoe":null},"error":null}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":{"shoe":{"id":"$shoeId","name":"飞马 41","retired_on":null}},"error":null}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"shoe":null},"error":null}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "items": [
                      {
                        "id": "$shoeId",
                        "name": "飞马 41",
                        "brand": "Nike",
                        "model": "Pegasus 41",
                        "notes": "日常训练",
                        "purchased_on": "2026-01-15",
                        "retired_on": null,
                        "initial_distance_m": "10000.000",
                        "replacement_distance_m": "600000.000",
                        "activity_distance_m": "540000.000",
                        "total_distance_m": "550000.000",
                        "activity_count": 62,
                        "reminder": "near",
                        "remaining_distance_m": "50000.000",
                        "created_at": "2026-01-15T08:00:00Z",
                        "updated_at": "2026-12-07T08:00:00Z"
                      }
                    ],
                    "total": 1,
                    "limit": 100,
                    "offset": 0
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )

        // 1) GET /api/v1/me/activities/{id}/shoe (unbound)
        val initialBinding = api.getActivityShoe(baseUrl, "tok-shoe", activityId)
        val getReq = server.takeRequest()
        assertEquals("GET", getReq.method)
        assertEquals("/api/v1/me/activities/$activityId/shoe", getReq.path)
        assertNull(initialBinding.shoe)

        // 2) PATCH /api/v1/me/activities/{id}/shoe (bind)
        val bound = api.bindActivityShoe(baseUrl, "tok-shoe", activityId, shoeId)
        val bindReq = server.takeRequest()
        assertEquals("PATCH", bindReq.method)
        assertEquals("/api/v1/me/activities/$activityId/shoe", bindReq.path)
        assertEquals("""{"shoe_id":"$shoeId"}""", bindReq.body.readUtf8())
        assertEquals("飞马 41", bound.shoe?.name)

        // 3) PATCH /api/v1/me/activities/{id}/shoe (unbind with shoe_id = null)
        val unbound = api.bindActivityShoe(baseUrl, "tok-shoe", activityId, null)
        val unbindReq = server.takeRequest()
        assertEquals("PATCH", unbindReq.method)
        assertEquals("""{"shoe_id":null}""", unbindReq.body.readUtf8())
        assertNull(unbound.shoe)

        // 4) GET /api/v1/me/shoes?status=active&order=reminder&limit=100&offset=0
        val shoes = api.getActiveShoes(baseUrl, "tok-shoe")
        val listReq = server.takeRequest()
        assertEquals("GET", listReq.method)
        assertEquals("/api/v1/me/shoes", listReq.requestUrl!!.encodedPath)
        assertEquals("active", listReq.requestUrl!!.queryParameter("status"))
        assertEquals("reminder", listReq.requestUrl!!.queryParameter("order"))
        assertEquals("100", listReq.requestUrl!!.queryParameter("limit"))
        assertEquals("0", listReq.requestUrl!!.queryParameter("offset"))
        assertEquals(1, shoes.items.size)
        assertEquals(550_000.0, shoes.items[0].totalDistanceM, 0.01)
        assertEquals(ShoeReminder.NEAR, shoes.items[0].reminder)
        assertEquals(50_000.0, shoes.items[0].remainingDistanceM!!, 0.01)

        // 5) Validation rejects invalid shoe UUID and invalid paging
        assertTrue(runCatching { api.bindActivityShoe(baseUrl, "tok", activityId, "not-a-uuid") }.exceptionOrNull() is CompanionApiException.Validation)
        assertTrue(runCatching { api.getActiveShoes(baseUrl, "tok", limit = 0) }.exceptionOrNull() is CompanionApiException.Validation)
    }

    private fun enqueueData(data: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody("""{"data":$data,"error":null,"meta":{}}"""))
    }

    private fun enqueueError(status: Int, code: String, message: String) {
        server.enqueue(
            MockResponse().setResponseCode(status)
                .setBody("""{"data":null,"error":{"code":"$code","message":"$message"},"meta":{}}"""),
        )
    }

    private fun shoeJson(id: String, retiredOn: String = "null") = """
        {"id":"$id","name":"飞马 41","brand":"Nike","model":null,"notes":null,"purchased_on":"2026-03-01",
         "retired_on":$retiredOn,"initial_distance_m":"12500.000","replacement_distance_m":"800000.000",
         "activity_distance_m":"5000.000","total_distance_m":"17500.000","activity_count":2,"reminder":null,
         "remaining_distance_m":null,"created_at":"2026-03-01T00:00:00Z","updated_at":"2026-03-02T00:00:00Z"}
    """.trimIndent()

    @Test
    fun putGoalSendsANumberToThePeriodAndChecksTheEcho() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        enqueueData("""{"period":"week","target_km":42.5}""")
        assertEquals(42.5, api.putGoal(baseUrl, "tok", GoalPeriod.WEEK, 42.5), 0.0)
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/me/running-goals/week", request.path)
        assertEquals("""{"target_km":42.5}""", request.body.readUtf8())

        enqueueData("""{"period":"year","target_km":100000.0}""")
        api.putGoal(baseUrl, "tok", GoalPeriod.YEAR, 100_000.0)
        assertEquals("""{"target_km":100000.0}""", server.takeRequest().body.readUtf8())

        enqueueData("""{"period":"month","target_km":10}""")
        assertTrue(
            runCatching { api.putGoal(baseUrl, "tok", GoalPeriod.WEEK, 10.0) }.exceptionOrNull()
                is CompanionApiException.InvalidResponse,
        )
        server.takeRequest()

        enqueueError(422, "VALIDATION_ERROR", "请求参数无效")
        val rejected = runCatching { api.putGoal(baseUrl, "tok", GoalPeriod.WEEK, 10.0) }.exceptionOrNull()
        assertEquals("请求参数无效", (rejected as CompanionApiException.Validation).message)

        val sent = server.requestCount
        for (bad in listOf(0.0, -1.0, 100_000.1, Double.NaN)) {
            assertTrue(
                runCatching { api.putGoal(baseUrl, "tok", GoalPeriod.WEEK, bad) }.exceptionOrNull()
                    is CompanionApiException.Validation,
            )
        }
        assertEquals(sent, server.requestCount)
    }

    @Test
    fun shoeReadsAndWritesFollowTheBackendContract() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val id = "22222222-2222-4222-8222-222222222222"

        enqueueData("""{"items":[${shoeJson(id, "\"2026-05-01\"")}],"total":1,"limit":100,"offset":0}""")
        val retired = api.getShoes(baseUrl, "tok", ShoeStatus.RETIRED)
        assertEquals("/api/v1/me/shoes?status=retired&order=reminder&limit=100&offset=0", server.takeRequest().path)
        assertTrue(retired.items.single().isRetired)

        enqueueData(shoeJson(id))
        val shoe = api.getShoe(baseUrl, "tok", id)
        assertEquals("/api/v1/me/shoes/$id", server.takeRequest().path)
        assertEquals(12_500.0, shoe.initialDistanceM, 0.0)
        assertEquals(2, shoe.activityCount)

        enqueueData(shoeJson(id), code = 201)
        api.createShoe(
            baseUrl,
            "tok",
            ShoeDraft(name = "飞马 41", brand = "Nike", initialDistanceM = "12500", replacementDistanceM = "800000"),
        )
        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertEquals("/api/v1/me/shoes", create.path)
        assertEquals(
            """{"name":"飞马 41","brand":"Nike","model":null,"notes":null,"purchased_on":null,""" +
                """"initial_distance_m":"12500","replacement_distance_m":"800000"}""",
            create.body.readUtf8(),
        )

        enqueueData(shoeJson(id))
        api.updateShoe(baseUrl, "tok", id, draft = ShoeDraft(name = "改名", purchasedOn = "2026-03-01"))
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("/api/v1/me/shoes/$id", patch.path)
        val body = patch.body.readUtf8()
        assertTrue(body.contains(""""replacement_distance_m":null"""))
        assertFalse("an edit must not change the retired state", body.contains("retired"))

        enqueueData(shoeJson(id, "\"2026-12-01\""))
        assertTrue(api.updateShoe(baseUrl, "tok", id, retired = true).isRetired)
        assertEquals("""{"retired":true}""", server.takeRequest().body.readUtf8())

        enqueueData(shoeJson(id))
        api.updateShoe(baseUrl, "tok", id, retired = false)
        assertEquals("""{"retired":false}""", server.takeRequest().body.readUtf8())

        enqueueData("""{"deleted":true}""")
        api.deleteShoe(baseUrl, "tok", id)
        val delete = server.takeRequest()
        assertEquals("DELETE", delete.method)
        assertEquals("/api/v1/me/shoes/$id", delete.path)
    }

    @Test
    fun shoeErrorsKeepTheServerMessage() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val id = "22222222-2222-4222-8222-222222222222"

        enqueueError(409, "SHOE_IN_USE", "仍有关联活动，请先解绑或退役跑鞋")
        val inUse = runCatching { api.deleteShoe(baseUrl, "tok", id) }.exceptionOrNull()
        assertEquals("SHOE_IN_USE", (inUse as CompanionApiException.ServerError).code)
        assertEquals("仍有关联活动，请先解绑或退役跑鞋", inUse.message)

        enqueueError(422, "SHOE_DATE_ORDER", "购入日期不能晚于退役日期")
        val order = runCatching { api.updateShoe(baseUrl, "tok", id, retired = true) }.exceptionOrNull()
        assertEquals("购入日期不能晚于退役日期", (order as CompanionApiException.Validation).message)

        enqueueError(404, "RESOURCE_NOT_FOUND", "跑鞋不存在")
        val gone = runCatching { api.getShoe(baseUrl, "tok", id) }.exceptionOrNull()
        assertEquals("跑鞋不存在", (gone as CompanionApiException.NotFound).message)

        enqueueData(shoeJson("33333333-3333-4333-8333-333333333333"))
        assertTrue(
            runCatching { api.getShoe(baseUrl, "tok", id) }.exceptionOrNull()
                is CompanionApiException.InvalidResponse,
        )

        val sent = server.requestCount
        assertTrue(
            runCatching { api.deleteShoe(baseUrl, "tok", "../me") }.exceptionOrNull()
                is CompanionApiException.NotFound,
        )
        assertTrue(
            runCatching { api.updateShoe(baseUrl, "tok", id) }.exceptionOrNull()
                is CompanionApiException.Validation,
        )
        assertEquals(sent, server.requestCount)
    }

    @Test
    fun updateActivityCountsSupplementaryUnicodeCodePointsAtLimits() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val activityId = "11111111-1111-4111-8111-111111111111"
        val emoji = "\uD83C\uDFC3" // 🏃 = 1 Unicode codepoint, 2 UTF-16 code units
        val title120 = emoji.repeat(120)
        val category30 = emoji.repeat(30)
        val tag30 = emoji.repeat(30)
        val notes5000 = emoji.repeat(5000)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "id": "$activityId",
                    "title": "$title120",
                    "notes": "$notes5000",
                    "category": "$category30",
                    "tags": ["$tag30"],
                    "activity_date": "2026-12-07",
                    "timezone": "Asia/Shanghai",
                    "started_at": "2026-12-07T00:00:00Z",
                    "ended_at": "2026-12-07T00:30:00Z",
                    "distance_m": "5000.000",
                    "elapsed_seconds": "1800.000",
                    "avg_pace_seconds_per_km": "360.0",
                    "temporal_quality": "complete",
                    "quality_summary": {"warnings": []},
                    "metrics_version": "v2",
                    "visibility": "private",
                    "allow_shared_route": false,
                    "has_route": false,
                    "created_at": "2026-12-07T01:00:00Z"
                  },
                  "error": null
                }
                """.trimIndent(),
            ),
        )

        // Exactly at limits in codepoints (double the UTF-16 length) succeeds
        val updated = api.updateActivity(
            serverUrl = baseUrl,
            accessToken = "tok-unicode",
            activityId = activityId,
            payload = ActivityUpdatePayload(
                title = title120,
                category = category30,
                notes = notes5000,
                tags = listOf(tag30),
            ),
        )
        assertEquals(title120, updated.title)
        assertEquals(120, updated.title.codePointCount(0, updated.title.length))

        // Exceeding by 1 codepoint fails client-side validation
        assertTrue(
            runCatching {
                api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(title = emoji.repeat(121)))
            }.exceptionOrNull() is CompanionApiException.Validation,
        )
        assertTrue(
            runCatching {
                api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(category = emoji.repeat(31)))
            }.exceptionOrNull() is CompanionApiException.Validation,
        )
        assertTrue(
            runCatching {
                api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(tags = listOf(emoji.repeat(31))))
            }.exceptionOrNull() is CompanionApiException.Validation,
        )
        assertTrue(
            runCatching {
                api.updateActivity(baseUrl, "tok", activityId, ActivityUpdatePayload(notes = emoji.repeat(5001)))
            }.exceptionOrNull() is CompanionApiException.Validation,
        )
    }

    @Test
    fun getActivitiesCountsSupplementaryUnicodeCodePointsForCategoryFilter() = runTest {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val emoji = "\uD83C\uDFC3" // 🏃 = 1 Unicode codepoint, 2 UTF-16 code units
        val cat30 = emoji.repeat(30)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"items":[],"total":0,"limit":20,"offset":0},"error":null,"meta":{"request_id":"r-cat"}}"""),
        )

        val list = api.getActivities(baseUrl, "tok", limit = 20, offset = 0, category = cat30, activityMonth = null)
        assertEquals(0, list.total)
        val req = server.takeRequest()
        assertEquals(cat30, req.requestUrl?.queryParameter("category"))

        assertTrue(
            runCatching {
                api.getActivities(baseUrl, "tok", limit = 20, offset = 0, category = emoji.repeat(31), activityMonth = null)
            }.exceptionOrNull() is CompanionApiException.Validation,
        )
    }
}
