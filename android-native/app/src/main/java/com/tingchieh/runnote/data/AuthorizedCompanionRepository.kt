package com.tingchieh.runnote.data

import com.tingchieh.runnote.auth.MobileAuthRepository
import com.tingchieh.runnote.auth.RefreshResult
import com.tingchieh.runnote.auth.StoredAuthSession
import com.tingchieh.runnote.cache.accountKeyOf
import com.tingchieh.runnote.healthsync.CloudHealthDay
import com.tingchieh.runnote.healthsync.HealthDailyAggregate
import com.tingchieh.runnote.healthsync.HealthSyncApi
import com.tingchieh.runnote.healthsync.HealthSyncSettings
import com.tingchieh.runnote.healthsync.HealthSyncUploadResult
import com.tingchieh.runnote.recording.ManualActivityDraft
import com.tingchieh.runnote.recording.RecordingUploadApi
import com.tingchieh.runnote.recording.RecordingUploadException
import com.tingchieh.runnote.recording.RecordingUploadRequest
import com.tingchieh.runnote.recording.RecordingUploadResult
import com.tingchieh.runnote.recording.RecordingUploadSource
import com.tingchieh.runnote.recording.TreadmillUploadApi
import com.tingchieh.runnote.recording.TreadmillUploadSource
import com.tingchieh.runnote.strength.StrengthApi
import com.tingchieh.runnote.strength.StrengthExerciseOption
import com.tingchieh.runnote.strength.StrengthLastPerformance
import com.tingchieh.runnote.strength.StrengthPeriodTotals
import com.tingchieh.runnote.strength.StrengthRemote
import com.tingchieh.runnote.strength.StrengthTemplate
import com.tingchieh.runnote.strength.StrengthTemplateExercise
import com.tingchieh.runnote.strength.StrengthUploadResult
import com.tingchieh.runnote.strength.StrengthWorkoutDetail
import com.tingchieh.runnote.strength.StrengthWorkoutDraft
import com.tingchieh.runnote.strength.StrengthWorkoutSummary
import com.tingchieh.runnote.wellbeing.BatchDosePayload
import com.tingchieh.runnote.wellbeing.BatchDoseResult
import com.tingchieh.runnote.wellbeing.Dose
import com.tingchieh.runnote.wellbeing.DosePatch
import com.tingchieh.runnote.wellbeing.DosePayload
import com.tingchieh.runnote.wellbeing.Medication
import com.tingchieh.runnote.wellbeing.MedicationApi
import com.tingchieh.runnote.wellbeing.MedicationPatch
import com.tingchieh.runnote.wellbeing.MedicationPayload
import com.tingchieh.runnote.wellbeing.StockAction
import com.tingchieh.runnote.wellbeing.StockPayload
import com.tingchieh.runnote.wellbeing.Symptom
import com.tingchieh.runnote.wellbeing.SymptomName
import com.tingchieh.runnote.wellbeing.SymptomPayload
import com.tingchieh.runnote.wellbeing.WellbeingApi
import com.tingchieh.runnote.wellbeing.WellbeingBase
import com.tingchieh.runnote.wellbeing.WellbeingCsvExport
import com.tingchieh.runnote.wellbeing.WellbeingCsvKind
import com.tingchieh.runnote.wellbeing.WellbeingDay
import com.tingchieh.runnote.wellbeing.WellbeingEntry
import com.tingchieh.runnote.wellbeing.WellbeingPayload
import com.tingchieh.runnote.wellbeing.WellbeingReport
import com.tingchieh.runnote.wellbeing.WellbeingReportLimits
import com.tingchieh.runnote.wellbeing.WellbeingReportMath
import com.tingchieh.runnote.wellbeing.WellbeingTrends
import com.tingchieh.runnote.wellbeing.WellbeingTrendsLimits
import java.time.LocalDate

interface CompanionRepository {
    suspend fun getSummary(dateFrom: String? = null, dateTo: String? = null): SummaryData
    suspend fun getTrends(dateFrom: String, dateTo: String, period: String = "month"): TrendsData
    suspend fun getCalendar(year: Int): CalendarData
    suspend fun getStreaks(): StreaksData
    suspend fun getGoals(): RunningGoalsData
    /** Returns the target the server stored. Goals cannot be cleared: there is no delete route. */
    suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double
    suspend fun getActivities(
        limit: Int = 20,
        offset: Int = 0,
        category: String? = null,
        activityMonth: String? = null,
    ): ActivityListData
    suspend fun getActivityCategories(): List<String>
    suspend fun getActivityDetail(activityId: String): ActivityItem
    suspend fun getActivityRoute(activityId: String): ActivityRouteData
    suspend fun updateActivity(activityId: String, payload: ActivityUpdatePayload): ActivityItem
    suspend fun deleteActivity(activityId: String)
    suspend fun getActivityShoe(activityId: String): ShoeBindingData
    suspend fun bindActivityShoe(activityId: String, shoeId: String?): ShoeBindingData
    suspend fun getActiveShoes(limit: Int = 100, offset: Int = 0): ShoeListData
    suspend fun getShoes(status: ShoeStatus, limit: Int = 100, offset: Int = 0): ShoeListData
    suspend fun getShoe(shoeId: String): ShoeItem
    suspend fun createShoe(draft: ShoeDraft): ShoeItem
    suspend fun updateShoe(shoeId: String, draft: ShoeDraft? = null, retired: Boolean? = null): ShoeItem
    suspend fun deleteShoe(shoeId: String)
    suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData
    suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData
    suspend fun getFootprintProvinces(year: Int? = null): ProvinceSummaryData
    suspend fun getProfile(): UserProfile
    suspend fun updateProfile(
        displayName: String? = null,
        bio: String? = null,
        timezone: String? = null,
    ): UserProfile
    suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar
    suspend fun deleteAvatar(): Avatar
    suspend fun changeUsername(username: String): UserProfile
    suspend fun changePassword(current: String, new: String)
    suspend fun getAvatarBytes(avatarUrl: String): ByteArray? = null
}

/**
 * Authorized repository (reads, plus the recording upload) that transparently uses the Keystore-backed
 * Bearer session from slice 1, attempts one serialized token refresh on HTTP 401,
 * and signals session expiration cleanly when credentials are no longer valid.
 */
class AuthorizedCompanionRepository(
    private val api: CompanionApi,
    private val authRepository: MobileAuthRepository,
    private val onSessionUpdated: (Long, StoredAuthSession) -> Unit = { _, _ -> },
    private val onSessionExpired: (Long, String) -> Unit = { _, _ -> },
    private val syncApi: ActivitySyncApi? = api as? ActivitySyncApi,
    private val uploadApi: RecordingUploadApi? = null,
    private val treadmillUploadApi: TreadmillUploadApi? = null,
    private val wellbeingApi: WellbeingApi? = null,
    private val healthSyncApi: HealthSyncApi? = null,
    private val medicationApi: MedicationApi? = null,
    private val strengthApi: StrengthApi? = null,
) : CompanionRepository, ActivitySyncSource, RecordingUploadSource, TreadmillUploadSource, WellbeingRemote, HealthSyncRemote,
    MedicationRemote, StrengthRemote {

    /**
     * The one write this client makes. The session is checked against the recording's account on
     * every attempt (including after a refresh), and `expected_owner_id` lets the server refuse a
     * mismatch too, so a run is never filed under another account.
     */
    override suspend fun uploadRecording(
        accountKey: String,
        request: RecordingUploadRequest,
    ): RecordingUploadResult {
        val upload = requireNotNull(uploadApi) { "This repository has no upload client" }
        return withAuthorizedSession { session ->
            if (accountKeyOf(session) != accountKey) throw RecordingUploadException.AccountMismatch()
            upload.uploadGpx(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                expectedOwnerId = session.user.id,
                request = request,
            )
        }
    }

    override suspend fun createManualActivity(
        accountKey: String,
        draft: ManualActivityDraft,
    ): RecordingUploadResult {
        val upload = requireNotNull(treadmillUploadApi) { "This repository has no manual activity upload client" }
        return withAuthorizedSession { session ->
            if (accountKeyOf(session) != accountKey) throw RecordingUploadException.AccountMismatch()
            upload.createManualActivity(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                expectedOwnerId = session.user.id,
                draft = draft,
            )
        }
    }

    override suspend fun createStrengthWorkout(accountKey: String, draft: StrengthWorkoutDraft): StrengthUploadResult {
        val api = requireNotNull(strengthApi) { "This repository has no strength client" }
        return withAuthorizedSession { session ->
            if (accountKeyOf(session) != accountKey) throw RecordingUploadException.AccountMismatch()
            api.createWorkout(session.serverUrl, session.accessToken, session.user.id, draft)
        }
    }

    override suspend fun listStrengthWorkouts(accountKey: String, limit: Int): List<StrengthWorkoutSummary> {
        val api = requireNotNull(strengthApi) { "This repository has no strength client" }
        return forAccount(accountKey) { session -> api.listWorkouts(session.serverUrl, session.accessToken, limit) }
    }

    override suspend fun strengthExerciseLibrary(accountKey: String): List<StrengthExerciseOption> {
        val api = requireNotNull(strengthApi) { "This repository has no strength client" }
        return forAccount(accountKey) { session -> api.exerciseLibrary(session.serverUrl, session.accessToken) }
    }

    private fun strength(): StrengthApi = requireNotNull(strengthApi) { "This repository has no strength client" }

    override suspend fun strengthTemplates(accountKey: String): List<StrengthTemplate> =
        forAccount(accountKey) { session -> strength().listTemplates(session.serverUrl, session.accessToken) }

    override suspend fun createStrengthTemplate(
        accountKey: String,
        name: String,
        exercises: List<StrengthTemplateExercise>,
    ): StrengthTemplate = forAccount(accountKey) { session ->
        strength().saveTemplate(session.serverUrl, session.accessToken, name, exercises)
    }

    override suspend fun replaceStrengthTemplate(
        accountKey: String,
        id: String,
        name: String,
        exercises: List<StrengthTemplateExercise>,
    ): StrengthTemplate = forAccount(accountKey) { session ->
        strength().saveTemplate(session.serverUrl, session.accessToken, name, exercises, replaceId = id)
    }

    override suspend fun deleteStrengthTemplate(accountKey: String, id: String) =
        forAccount(accountKey) { session -> strength().deleteTemplate(session.serverUrl, session.accessToken, id) }

    override suspend fun strengthWorkout(accountKey: String, id: String): StrengthWorkoutDetail =
        forAccount(accountKey) { session -> strength().workout(session.serverUrl, session.accessToken, id) }

    override suspend fun deleteStrengthWorkout(accountKey: String, id: String) =
        forAccount(accountKey) { session -> strength().deleteWorkout(session.serverUrl, session.accessToken, id) }

    override suspend fun strengthLastPerformance(accountKey: String, exerciseId: String): StrengthLastPerformance? =
        forAccount(accountKey) { session -> strength().lastPerformance(session.serverUrl, session.accessToken, exerciseId) }

    override suspend fun strengthTotals(accountKey: String, from: LocalDate, to: LocalDate): StrengthPeriodTotals =
        forAccount(accountKey) { session -> strength().totals(session.serverUrl, session.accessToken, from, to) }

    override suspend fun getWellbeingDay(accountKey: String, day: LocalDate): WellbeingDay =
        forAccount(accountKey) { session -> wellbeing().getDay(session.serverUrl, session.accessToken, day) }

    override suspend fun saveWellbeingEntry(
        accountKey: String,
        day: LocalDate,
        payload: WellbeingPayload,
        base: WellbeingBase?,
    ): WellbeingEntry = forAccount(accountKey) { session ->
        wellbeing().putEntry(session.serverUrl, session.accessToken, day, payload, base)
    }

    override suspend fun deleteWellbeingEntry(accountKey: String, day: LocalDate) =
        forAccount(accountKey) { session -> wellbeing().deleteEntry(session.serverUrl, session.accessToken, day) }

    override suspend fun getWellbeingTrends(accountKey: String, days: Int): WellbeingTrends {
        require(days in WellbeingTrendsLimits.VALID_DAYS) { "趋势范围只支持 7、14 或 30 天" }
        return forAccount(accountKey) { session -> wellbeing().getTrends(session.serverUrl, session.accessToken, days) }
    }

    override suspend fun getWellbeingReport(accountKey: String, start: LocalDate, end: LocalDate): WellbeingReport {
        requireValidReportRange(start, end)
        return forAccount(accountKey) { session -> wellbeing().getReport(session.serverUrl, session.accessToken, start, end) }
    }

    override suspend fun downloadWellbeingReportCsv(
        accountKey: String,
        start: LocalDate,
        end: LocalDate,
        kind: WellbeingCsvKind,
    ): WellbeingCsvExport {
        requireValidReportRange(start, end)
        return forAccount(accountKey) { session ->
            wellbeing().downloadReportCsv(session.serverUrl, session.accessToken, start, end, kind)
        }
    }

    private fun requireValidReportRange(start: LocalDate, end: LocalDate) {
        require(!start.isAfter(end)) { "结束日期不能早于开始日期" }
        val span = WellbeingReportMath.spanDays(start, end)
        require(span in 1..WellbeingReportLimits.MAX_RANGE_DAYS) { "日期范围最多 ${WellbeingReportLimits.MAX_RANGE_DAYS} 天" }
    }

    override suspend fun getHealthSyncSettings(accountKey: String): HealthSyncSettings =
        forAccount(accountKey) { session -> healthSync().getSettings(session.serverUrl, session.accessToken) }

    override suspend fun setHealthSyncEnabled(accountKey: String, enabled: Boolean): HealthSyncSettings =
        forAccount(accountKey) { session -> healthSync().setEnabled(session.serverUrl, session.accessToken, enabled) }

    override suspend fun getCloudHealthDay(accountKey: String, day: LocalDate): CloudHealthDay? =
        forAccount(accountKey) { session -> healthSync().getDay(session.serverUrl, session.accessToken, day) }

    override suspend fun uploadHealthDay(accountKey: String, aggregate: HealthDailyAggregate): HealthSyncUploadResult =
        forAccount(accountKey) { session -> healthSync().uploadDay(session.serverUrl, session.accessToken, aggregate) }

    override suspend fun deleteCloudHealthDay(accountKey: String, day: LocalDate, expectedId: String) =
        forAccount(accountKey) { session ->
            healthSync().deleteDay(session.serverUrl, session.accessToken, day, expectedId)
        }

    override suspend fun deleteAllCloudHealth(accountKey: String, disable: Boolean): Int =
        forAccount(accountKey) { session -> healthSync().deleteAll(session.serverUrl, session.accessToken, disable) }

    override suspend fun listMedications(accountKey: String): List<Medication> =
        forAccount(accountKey) { session -> medications().listMedications(session.serverUrl, session.accessToken) }

    override suspend fun createMedication(accountKey: String, payload: MedicationPayload): Medication =
        forAccount(accountKey) { session -> medications().createMedication(session.serverUrl, session.accessToken, payload) }

    override suspend fun updateMedication(accountKey: String, id: String, patch: MedicationPatch): Medication =
        forAccount(accountKey) { session -> medications().updateMedication(session.serverUrl, session.accessToken, id, patch) }

    override suspend fun deleteMedication(accountKey: String, id: String) =
        forAccount(accountKey) { session -> medications().deleteMedication(session.serverUrl, session.accessToken, id) }

    override suspend fun changeStock(accountKey: String, id: String, action: StockAction, payload: StockPayload): Medication =
        forAccount(accountKey) { session -> medications().changeStock(session.serverUrl, session.accessToken, id, action, payload) }

    override suspend fun getDoseDay(accountKey: String, day: LocalDate): WellbeingDay =
        forAccount(accountKey) { session -> wellbeing().getDay(session.serverUrl, session.accessToken, day) }

    override suspend fun createDose(accountKey: String, payload: DosePayload): Dose =
        forAccount(accountKey) { session -> medications().createDose(session.serverUrl, session.accessToken, payload) }

    override suspend fun batchDoses(accountKey: String, payload: BatchDosePayload): BatchDoseResult =
        forAccount(accountKey) { session -> medications().batchDoses(session.serverUrl, session.accessToken, payload) }

    override suspend fun updateDose(accountKey: String, id: String, patch: DosePatch): Dose =
        forAccount(accountKey) { session -> medications().updateDose(session.serverUrl, session.accessToken, id, patch) }

    override suspend fun deleteDose(accountKey: String, id: String) =
        forAccount(accountKey) { session -> medications().deleteDose(session.serverUrl, session.accessToken, id) }

    override suspend fun listSymptomNames(accountKey: String): List<SymptomName> =
        forAccount(accountKey) { session -> medications().listSymptomNames(session.serverUrl, session.accessToken) }

    override suspend fun createSymptom(accountKey: String, payload: SymptomPayload): Symptom =
        forAccount(accountKey) { session -> medications().createSymptom(session.serverUrl, session.accessToken, payload) }

    override suspend fun deleteSymptom(accountKey: String, id: String) =
        forAccount(accountKey) { session -> medications().deleteSymptom(session.serverUrl, session.accessToken, id) }

    private fun medications(): MedicationApi = requireNotNull(medicationApi) { "This repository has no medication client" }

    private fun wellbeing(): WellbeingApi = requireNotNull(wellbeingApi) { "This repository has no wellbeing client" }

    private fun healthSync(): HealthSyncApi = requireNotNull(healthSyncApi) { "This repository has no health sync client" }

    /** Like [uploadRecording]: the session is re-checked against [accountKey] on every attempt, refresh included. */
    private suspend fun <T> forAccount(accountKey: String, block: suspend (StoredAuthSession) -> T): T =
        withAuthorizedSession { session ->
            if (accountKeyOf(session) != accountKey) throw OwnerAccountMismatchException()
            block(session)
        }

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

    override suspend fun getCalendar(year: Int): CalendarData =
        withAuthorizedSession { session ->
            api.getCalendar(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                year = year,
            )
        }

    override suspend fun getStreaks(): StreaksData =
        withAuthorizedSession { session ->
            api.getStreaks(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
            )
        }

    override suspend fun getGoals(): RunningGoalsData =
        withAuthorizedSession { session ->
            api.getGoals(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
            )
        }

    override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double =
        withAuthorizedSession { session ->
            api.putGoal(session.serverUrl, session.accessToken, period, targetKm)
        }

    override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData =
        withAuthorizedSession { session ->
            api.getShoes(session.serverUrl, session.accessToken, status, limit, offset)
        }

    override suspend fun getShoe(shoeId: String): ShoeItem =
        withAuthorizedSession { session -> api.getShoe(session.serverUrl, session.accessToken, shoeId) }

    override suspend fun createShoe(draft: ShoeDraft): ShoeItem =
        withAuthorizedSession { session -> api.createShoe(session.serverUrl, session.accessToken, draft) }

    override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem =
        withAuthorizedSession { session ->
            api.updateShoe(session.serverUrl, session.accessToken, shoeId, draft, retired)
        }

    override suspend fun deleteShoe(shoeId: String) =
        withAuthorizedSession { session -> api.deleteShoe(session.serverUrl, session.accessToken, shoeId) }

    override suspend fun getActivities(
        limit: Int,
        offset: Int,
        category: String?,
        activityMonth: String?,
    ): ActivityListData =
        withAuthorizedSession { session ->
            api.getActivities(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                limit = limit,
                offset = offset,
                category = category,
                activityMonth = activityMonth,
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

    override suspend fun updateActivity(
        activityId: String,
        payload: ActivityUpdatePayload,
    ): ActivityItem = withAuthorizedSession { session ->
        api.updateActivity(
            serverUrl = session.serverUrl,
            accessToken = session.accessToken,
            activityId = activityId,
            payload = payload,
        )
    }

    override suspend fun deleteActivity(activityId: String) =
        withAuthorizedSession { session ->
            api.deleteActivity(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                activityId = activityId,
            )
        }

    override suspend fun getActivityShoe(activityId: String): ShoeBindingData =
        withAuthorizedSession { session ->
            api.getActivityShoe(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                activityId = activityId,
            )
        }

    override suspend fun bindActivityShoe(
        activityId: String,
        shoeId: String?,
    ): ShoeBindingData = withAuthorizedSession { session ->
        api.bindActivityShoe(
            serverUrl = session.serverUrl,
            accessToken = session.accessToken,
            activityId = activityId,
            shoeId = shoeId,
        )
    }

    override suspend fun getActiveShoes(limit: Int, offset: Int): ShoeListData =
        withAuthorizedSession { session ->
            api.getActiveShoes(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                limit = limit,
                offset = offset,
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

    override suspend fun getProfile(): UserProfile =
        withAuthorizedSession { session ->
            api.getProfile(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
            )
        }

    override suspend fun updateProfile(
        displayName: String?,
        bio: String?,
        timezone: String?,
    ): UserProfile = withAuthorizedSession { session ->
        api.updateProfile(
            serverUrl = session.serverUrl,
            accessToken = session.accessToken,
            displayName = displayName,
            bio = bio,
            timezone = timezone,
        )
    }

    override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar =
        withAuthorizedSession { session ->
            api.uploadAvatar(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                bytes = bytes,
                mime = mime,
            )
        }

    override suspend fun deleteAvatar(): Avatar =
        withAuthorizedSession { session ->
            api.deleteAvatar(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
            )
        }

    override suspend fun changeUsername(username: String): UserProfile =
        withAuthorizedSession { session ->
            api.changeUsername(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                username = username,
            )
        }

    override suspend fun changePassword(current: String, new: String) =
        withAuthorizedSession { session ->
            api.changePassword(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                currentPassword = current,
                newPassword = new,
            )
        }

    override suspend fun getAvatarBytes(avatarUrl: String): ByteArray? =
        withAuthorizedSession { session ->
            api.getAvatarBytes(
                serverUrl = session.serverUrl,
                accessToken = session.accessToken,
                avatarUrl = avatarUrl,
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
        } catch (unauthorized: CompanionApiException.Unauthorized) {
            // Wrong current password on PATCH /api/v1/me/password returns 401 INVALID_CREDENTIALS;
            // the Bearer session itself is still valid, so do not refresh or sign the user out.
            if (unauthorized.code == CODE_INVALID_CREDENTIALS) throw unauthorized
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
                        if (retryUnauthorized.code == CODE_INVALID_CREDENTIALS) throw retryUnauthorized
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
        private const val CODE_INVALID_CREDENTIALS = "INVALID_CREDENTIALS"
    }
}
