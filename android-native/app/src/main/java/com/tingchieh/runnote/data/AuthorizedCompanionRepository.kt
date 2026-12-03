package com.tingchieh.runnote.data

import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.RefreshResult
import com.tingchieh.runnote.auth.StoredAuthSession

interface CompanionRepository {
    suspend fun getSummary(dateFrom: String? = null, dateTo: String? = null): SummaryData
    suspend fun getTrends(dateFrom: String, dateTo: String, period: String = "month"): TrendsData
    suspend fun getActivities(limit: Int = 20, offset: Int = 0, category: String? = null): ActivityListData
    suspend fun getActivityCategories(): List<String>
    suspend fun getActivityDetail(activityId: String): ActivityItem
    suspend fun getActivityRoute(activityId: String): ActivityRouteData
    suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData
    suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData
    suspend fun getFootprintProvinces(year: Int? = null): ProvinceSummaryData
}

/**
 * Authorized read-only repository that transparently uses the Keystore-backed
 * Bearer session from slice 1, attempts one serialized token refresh on HTTP 401,
 * and signals session expiration cleanly when credentials are no longer valid.
 */
class AuthorizedCompanionRepository(
    private val api: CompanionApi,
    private val authRepository: MobileAuthRepository,
    private val onSessionUpdated: (Long, StoredAuthSession) -> Unit = { _, _ -> },
    private val onSessionExpired: (Long, String) -> Unit = { _, _ -> },
    private val syncApi: ActivitySyncApi? = api as? ActivitySyncApi,
) : CompanionRepository, ActivitySyncSource {

    override suspend fun fetchSyncPage(
        limit: Int,
        sinceVersion: Long?,
        updatedSince: String?,
        cursor: String?,
    ): ActivitySyncPage {
        val sync = requireNotNull(syncApi) { "This API client does not support incremental sync" }
        return withAuthorizedSession { session ->
            sync.getActivitySync(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                limit = limit,
                sinceVersion = sinceVersion,
                updatedSince = updatedSince,
                cursor = cursor,
            )
        }
    }

    override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData =
        withAuthorizedSession { session ->
            api.getSummary(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                dateFrom = dateFrom,
                dateTo = dateTo,
            )
        }

    override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData =
        withAuthorizedSession { session ->
            api.getTrends(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                dateFrom = dateFrom,
                dateTo = dateTo,
                period = period,
            )
        }

    override suspend fun getActivities(limit: Int, offset: Int, category: String?): ActivityListData =
        withAuthorizedSession { session ->
            api.getActivities(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                limit = limit,
                offset = offset,
                category = category,
            )
        }

    override suspend fun getActivityCategories(): List<String> =
        withAuthorizedSession { session ->
            api.getActivityCategories(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
            )
        }

    override suspend fun getActivityDetail(activityId: String): ActivityItem =
        withAuthorizedSession { session ->
            api.getActivityDetail(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                activityId = activityId,
            )
        }

    override suspend fun getActivityRoute(activityId: String): ActivityRouteData =
        withAuthorizedSession { session ->
            api.getActivityRoute(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                activityId = activityId,
            )
        }

    override suspend fun getFootprints(
        dateFrom: String,
        dateTo: String,
        mode: FootprintMode,
    ): FootprintCollectionData = withAuthorizedSession { session ->
        api.getFootprints(
            serverUrl = session.serverUrl,
            accessToken = session.accessToken,
            dateFrom = dateFrom,
            dateTo = dateTo,
            mode = mode,
        )
    }

    override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData =
        withAuthorizedSession { session ->
            api.getAllFootprints(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                mode = mode,
            )
        }

    override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData =
        withAuthorizedSession { session ->
            api.getFootprintProvinces(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                year = year,
            )
        }

    private suspend fun <T> withAuthorizedSession(
        block: suspend (StoredAuthSession) -> T,
    ): T {
        val (originEpoch, initialSession) = authRepository.currentSessionWithEpoch()
        if (initialSession == null) {
            onSessionExpired(originEpoch, EXPIRED_MESSAGE)
            throw CompanionApiException.Unauthorized(message = EXPIRED_MESSAGE)
        }

        return try {
            block(initialSession)
        } catch (_: CompanionApiException.Unauthorized) {
            when (
                val refresh = authRepository.refreshSessionForAccessToken(
                    failedAccessToken = initialSession.accessToken,
                    expectedEpoch = originEpoch,
                )
            ) {
                is RefreshResult.Success -> {
                    onSessionUpdated(originEpoch, refresh.session)
                    try {
                        block(refresh.session)
                    } catch (retryUnauthorized: CompanionApiException.Unauthorized) {
                        if (
                            authRepository.clearSessionIfMatchingAccessToken(
                                accessToken = refresh.session.accessToken,
                                expectedEpoch = originEpoch,
                            )
                        ) {
                            onSessionExpired(originEpoch, retryUnauthorized.message)
                        }
                        throw retryUnauthorized
                    }
                }
                is RefreshResult.SessionExpired -> {
                    // Never expire a replacement login session if a stale in-flight refresh was
                    // superseded by logout + fresh login.
                    if (!refresh.superseded) {
                        onSessionExpired(originEpoch, refresh.message)
                    }
                    throw CompanionApiException.Unauthorized(message = refresh.message)
                }
                is RefreshResult.Failure -> {
                    // Transient network/server failure during refresh: do not sign user out.
                    throw CompanionApiException.NetworkError(refresh.message)
                }
            }
        }
    }

    companion object {
        private const val EXPIRED_MESSAGE = "登录已过期，请重新登录"
    }
}
