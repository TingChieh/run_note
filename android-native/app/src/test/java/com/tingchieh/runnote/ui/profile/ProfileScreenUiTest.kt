package com.tingchieh.runnote.ui.profile

import com.tingchieh.runnote.data.ShoeStatus
import com.tingchieh.runnote.data.ShoeListData
import com.tingchieh.runnote.data.ShoeItem
import com.tingchieh.runnote.data.ShoeDraft
import com.tingchieh.runnote.data.GoalPeriod
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.auth.MobileUser
import com.tingchieh.runnote.data.ActivityItem
import com.tingchieh.runnote.data.ActivityListData
import com.tingchieh.runnote.data.ActivityRouteData
import com.tingchieh.runnote.data.AllFootprintsData
import com.tingchieh.runnote.data.Avatar
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.CompanionRepository
import com.tingchieh.runnote.data.FootprintCollectionData
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.data.ProvinceSummaryData
import com.tingchieh.runnote.data.SummaryData
import com.tingchieh.runnote.data.TrendsData
import com.tingchieh.runnote.data.UserProfile
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.screens.AccountScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

private class FakeProfileRepository(
    var profile: UserProfile = UserProfile(
        id = "11111111-1111-4111-8111-111111111111",
        email = "runner@example.test",
        username = "runner_one",
        usernameChangedAt = null,
        displayName = "晨跑选手",
        timezone = "Asia/Shanghai",
        bio = "每天跑五公里",
        avatarUrl = "/api/v1/me/avatar?v=v1",
        createdAt = "2026-01-01T00:00:00Z",
    ),
) : CompanionRepository {
    var updateProfileCalls = 0
    var uploadAvatarCalls = 0
    var deleteAvatarCalls = 0
    var changeUsernameCalls = 0
    var changePasswordCalls = 0

    var nextUpdateError: CompanionApiException? = null
    var nextAvatarError: CompanionApiException? = null
    var nextUsernameError: CompanionApiException? = null
    var nextPasswordError: CompanionApiException? = null

    var getProfileHandler: (suspend () -> UserProfile)? = null
    var updateProfileHandler: (suspend (String?, String?, String?) -> UserProfile)? = null
    var uploadAvatarHandler: (suspend (ByteArray, String) -> Avatar)? = null
    var deleteAvatarHandler: (suspend () -> Avatar)? = null

    override suspend fun getProfile(): UserProfile = getProfileHandler?.invoke() ?: profile

    override suspend fun updateProfile(displayName: String?, bio: String?, timezone: String?): UserProfile {
        updateProfileCalls++
        nextUpdateError?.let { throw it }
        updateProfileHandler?.let { return it(displayName, bio, timezone) }
        profile = profile.copy(
            displayName = displayName ?: profile.displayName,
            bio = bio ?: profile.bio,
            timezone = timezone ?: profile.timezone,
        )
        return profile
    }

    override suspend fun uploadAvatar(bytes: ByteArray, mime: String): Avatar {
        uploadAvatarCalls++
        nextAvatarError?.let { throw it }
        uploadAvatarHandler?.let { return it(bytes, mime) }
        profile = profile.copy(avatarUrl = "/api/v1/me/avatar?v=v2")
        return Avatar(avatarUrl = profile.avatarUrl)
    }

    override suspend fun deleteAvatar(): Avatar {
        deleteAvatarCalls++
        nextAvatarError?.let { throw it }
        deleteAvatarHandler?.let { return it() }
        profile = profile.copy(avatarUrl = null)
        return Avatar(avatarUrl = null)
    }

    override suspend fun changeUsername(username: String): UserProfile {
        changeUsernameCalls++
        nextUsernameError?.let { throw it }
        profile = profile.copy(
            username = username,
            usernameChangedAt = "2026-12-07T10:00:00Z",
        )
        return profile
    }

    override suspend fun changePassword(current: String, new: String) {
        changePasswordCalls++
        nextPasswordError?.let { throw it }
    }

    override suspend fun getSummary(dateFrom: String?, dateTo: String?): SummaryData = error("unused")
    override suspend fun getTrends(dateFrom: String, dateTo: String, period: String): TrendsData = error("unused")
    override suspend fun getCalendar(year: Int): com.tingchieh.runnote.data.CalendarData = error("unused")
    override suspend fun getStreaks(): com.tingchieh.runnote.data.StreaksData = error("unused")
    override suspend fun getGoals(): com.tingchieh.runnote.data.RunningGoalsData = error("unused")
    override suspend fun getActivities(limit: Int, offset: Int, category: String?, activityMonth: String?): ActivityListData = error("unused")
    override suspend fun getActivityCategories(): List<String> = error("unused")
    override suspend fun getActivityDetail(activityId: String): ActivityItem = error("unused")
    override suspend fun getActivityRoute(activityId: String): ActivityRouteData = error("unused")
    override suspend fun updateActivity(activityId: String, payload: com.tingchieh.runnote.data.ActivityUpdatePayload): ActivityItem = error("unused")
    override suspend fun deleteActivity(activityId: String) = error("unused")
    override suspend fun getActivityShoe(activityId: String): com.tingchieh.runnote.data.ShoeBindingData = error("unused")
    override suspend fun bindActivityShoe(activityId: String, shoeId: String?): com.tingchieh.runnote.data.ShoeBindingData = error("unused")
    override suspend fun putGoal(period: GoalPeriod, targetKm: Double): Double = error("unused")
    override suspend fun getShoes(status: ShoeStatus, limit: Int, offset: Int): ShoeListData = error("unused")
    override suspend fun getShoe(shoeId: String): ShoeItem = error("unused")
    override suspend fun createShoe(draft: ShoeDraft): ShoeItem = error("unused")
    override suspend fun updateShoe(shoeId: String, draft: ShoeDraft?, retired: Boolean?): ShoeItem = error("unused")
    override suspend fun deleteShoe(shoeId: String): Unit = error("unused")
    override suspend fun getActiveShoes(limit: Int, offset: Int): com.tingchieh.runnote.data.ShoeListData = error("unused")
    override suspend fun getFootprints(dateFrom: String, dateTo: String, mode: FootprintMode): FootprintCollectionData = error("unused")
    override suspend fun getAllFootprints(mode: FootprintMode): AllFootprintsData = error("unused")
    override suspend fun getFootprintProvinces(year: Int?): ProvinceSummaryData = error("unused")
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    @Test
    fun basicProfileSaveHandlesNoChangeValidationServerErrorAndSuccess() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val updatedUsers = mutableListOf<MobileUser>()
            val vm = ProfileViewModel(
                repository = repo,
                onProfileUpdated = { updatedUsers += it },
            )
            advanceUntilIdle()
            assertEquals("晨跑选手", vm.uiState.value.displayName)

            // No-change: does not hit API
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(0, repo.updateProfileCalls)
            assertEquals("未做任何修改", vm.uiState.value.profileSuccess)

            // Validation errors: empty display name + invalid timezone
            vm.onDisplayNameChange("   ")
            vm.onTimezoneChange("Mars/Olympus")
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(0, repo.updateProfileCalls)
            assertNotNull(vm.uiState.value.displayNameError)
            assertNotNull(vm.uiState.value.timezoneError)

            // Server error preserves unsaved inputs
            vm.onDisplayNameChange("夜跑选手")
            vm.onTimezoneChange("Asia/Tokyo")
            vm.onBioChange("备战半马")
            repo.nextUpdateError = CompanionApiException.NetworkError("网络不可用")
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(1, repo.updateProfileCalls)
            assertEquals("网络不可用", vm.uiState.value.profileError)
            assertEquals("夜跑选手", vm.uiState.value.displayName)
            assertEquals("备战半马", vm.uiState.value.bio)
            assertTrue(updatedUsers.isEmpty())

            // Retry succeeds and notifies session updater
            repo.nextUpdateError = null
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(2, repo.updateProfileCalls)
            assertEquals("个人资料已保存", vm.uiState.value.profileSuccess)
            assertNull(vm.uiState.value.profileError)
            assertEquals(1, updatedUsers.size)
            assertEquals("夜跑选手", updatedUsers.single().displayName)
            assertEquals("Asia/Tokyo", updatedUsers.single().timezone)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun avatarUploadAndDeleteHandleOversizedErrorServerErrorAndSuccess() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val updatedUsers = mutableListOf<MobileUser>()
            val vm = ProfileViewModel(repository = repo, onProfileUpdated = { updatedUsers += it })
            advanceUntilIdle()

            // Oversized (> 5 MiB) rejected client-side
            vm.uploadAvatar(ByteArray(ProfileViewModel.MAX_AVATAR_BYTES + 1), "image/png")
            advanceUntilIdle()
            assertEquals(0, repo.uploadAvatarCalls)
            assertTrue(vm.uiState.value.avatarError!!.contains("5 MiB"))

            // Server error keeps existing avatar
            repo.nextAvatarError = CompanionApiException.ServerError(413, "IMAGE_TOO_LARGE", "图片不能超过 5 MiB")
            vm.uploadAvatar(byteArrayOf(1, 2, 3), "image/png")
            advanceUntilIdle()
            assertEquals(1, repo.uploadAvatarCalls)
            assertEquals("/api/v1/me/avatar?v=v1", vm.uiState.value.profile?.avatarUrl)
            assertTrue(vm.uiState.value.avatarError!!.contains("5 MiB"))

            // Upload succeeds
            repo.nextAvatarError = null
            vm.uploadAvatar(byteArrayOf(1, 2, 3), "image/png")
            advanceUntilIdle()
            assertEquals("/api/v1/me/avatar?v=v2", vm.uiState.value.profile?.avatarUrl)
            assertEquals("头像已更新", vm.uiState.value.avatarSuccess)
            assertEquals("/api/v1/me/avatar?v=v2", updatedUsers.last().avatarUrl)

            // Delete succeeds
            vm.deleteAvatar()
            advanceUntilIdle()
            assertEquals(1, repo.deleteAvatarCalls)
            assertNull(vm.uiState.value.profile?.avatarUrl)
            assertEquals("头像已移除", vm.uiState.value.avatarSuccess)
            assertNull(updatedUsers.last().avatarUrl)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun usernameChangeHandlesNoChangeValidationCooldownAndSuccess() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val updatedUsers = mutableListOf<MobileUser>()
            val vm = ProfileViewModel(
                repository = repo,
                onProfileUpdated = { updatedUsers += it },
                clock = { Instant.parse("2026-12-07T12:00:00Z") },
                displayZone = { ZoneId.of("UTC") },
            )
            advanceUntilIdle()

            // No-change skips API
            vm.saveUsername()
            advanceUntilIdle()
            assertEquals(0, repo.changeUsernameCalls)
            assertEquals("新用户名与当前用户名相同", vm.uiState.value.usernameSuccess)

            // Invalid uppercase/length
            vm.onUsernameChange("BadUser!")
            vm.saveUsername()
            advanceUntilIdle()
            assertEquals(0, repo.changeUsernameCalls)
            assertNotNull(vm.uiState.value.usernameError)

            // Server 409 cooldown error preserved
            vm.onUsernameChange("runner_two")
            repo.nextUsernameError = CompanionApiException.ServerError(
                statusCode = 409,
                code = "USERNAME_COOLDOWN",
                message = "用户名暂不可修改，可于 2027-01-05 后再次修改",
            )
            vm.saveUsername()
            advanceUntilIdle()
            assertEquals(1, repo.changeUsernameCalls)
            assertTrue(vm.uiState.value.usernameServerError!!.contains("2027-01-05"))

            // Success updates profile & session and computes 30-day cooldown
            repo.nextUsernameError = null
            vm.saveUsername()
            advanceUntilIdle()
            assertEquals("runner_two", vm.uiState.value.profile?.username)
            assertEquals("用户名已更新", vm.uiState.value.usernameSuccess)
            assertNotNull(vm.uiState.value.usernameCooldownUntil)
            assertEquals("runner_two", updatedUsers.single().username)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun passwordChangeHandlesValidationNoChangeWrongCurrentAndSuccess() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            var passwordChangedCount = 0
            val vm = ProfileViewModel(
                repository = repo,
                onPasswordChanged = { passwordChangedCount++ },
            )
            advanceUntilIdle()

            // Too short + mismatch
            vm.onCurrentPasswordChange("short")
            vm.onNewPasswordChange("short2")
            vm.onConfirmPasswordChange("different")
            vm.savePassword()
            advanceUntilIdle()
            assertEquals(0, repo.changePasswordCalls)
            assertNotNull(vm.uiState.value.currentPasswordError)
            assertNotNull(vm.uiState.value.newPasswordError)
            assertNotNull(vm.uiState.value.confirmPasswordError)

            // Same password as current -> rejected client-side
            vm.onCurrentPasswordChange("SamePassword123!")
            vm.onNewPasswordChange("SamePassword123!")
            vm.onConfirmPasswordChange("SamePassword123!")
            vm.savePassword()
            advanceUntilIdle()
            assertEquals(0, repo.changePasswordCalls)
            assertEquals("新密码不能与当前密码相同", vm.uiState.value.newPasswordError)

            // Wrong current password (401 INVALID_CREDENTIALS) -> shows error, does not call onPasswordChanged
            vm.onNewPasswordChange("BrandNewPass123!")
            vm.onConfirmPasswordChange("BrandNewPass123!")
            repo.nextPasswordError = CompanionApiException.Unauthorized("INVALID_CREDENTIALS", "邮箱或密码不正确")
            vm.savePassword()
            advanceUntilIdle()
            assertEquals(1, repo.changePasswordCalls)
            assertEquals("当前密码不正确", vm.uiState.value.passwordError)
            assertEquals(0, passwordChangedCount)

            // Success clears fields and invokes onPasswordChanged
            repo.nextPasswordError = null
            vm.savePassword()
            advanceUntilIdle()
            assertEquals(2, repo.changePasswordCalls)
            assertEquals("", vm.uiState.value.currentPassword)
            assertEquals("", vm.uiState.value.newPassword)
            assertEquals("", vm.uiState.value.confirmPassword)
            assertEquals("密码已修改", vm.uiState.value.passwordSuccess)
            assertEquals(1, passwordChangedCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun overlappingUploadAvatarAndSaveProfileMergesBothIntoProfileAndSessionCallback() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val uploadGate = CompletableDeferred<Avatar>()
            repo.uploadAvatarHandler = { _, _ -> uploadGate.await() }
            val updatedUsers = mutableListOf<MobileUser>()
            val vm = ProfileViewModel(repository = repo, onProfileUpdated = { updatedUsers += it })
            advanceUntilIdle()

            // Start avatar upload (stays suspended)
            vm.uploadAvatar(byteArrayOf(1, 2, 3), "image/png")
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isUpdatingAvatar)

            // Edit and save basic profile while uploadAvatar is still in flight
            vm.onDisplayNameChange("夜跑选手")
            vm.onBioChange("备战全马")
            vm.onTimezoneChange("Asia/Tokyo")
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals("夜跑选手", vm.uiState.value.profile?.displayName)
            assertEquals("Asia/Tokyo", vm.uiState.value.profile?.timezone)

            // Release avatar upload: must merge into the latest saved profile, not the stale snapshot
            uploadGate.complete(Avatar(avatarUrl = "/api/v1/me/avatar?v=v2"))
            advanceUntilIdle()

            val finalProfile = vm.uiState.value.profile!!
            assertEquals("夜跑选手", finalProfile.displayName)
            assertEquals("备战全马", finalProfile.bio)
            assertEquals("Asia/Tokyo", finalProfile.timezone)
            assertEquals("/api/v1/me/avatar?v=v2", finalProfile.avatarUrl)
            assertFalse(vm.uiState.value.hasBasicChanges)

            val lastEmittedUser = updatedUsers.last()
            assertEquals("夜跑选手", lastEmittedUser.displayName)
            assertEquals("Asia/Tokyo", lastEmittedUser.timezone)
            assertEquals("/api/v1/me/avatar?v=v2", lastEmittedUser.avatarUrl)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun overlappingDeleteAvatarAndSaveProfileMergesBothIntoProfileAndSessionCallback() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val deleteGate = CompletableDeferred<Avatar>()
            repo.deleteAvatarHandler = { deleteGate.await() }
            val updatedUsers = mutableListOf<MobileUser>()
            val vm = ProfileViewModel(repository = repo, onProfileUpdated = { updatedUsers += it })
            advanceUntilIdle()

            vm.deleteAvatar()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isUpdatingAvatar)

            vm.onDisplayNameChange("清晨跑者")
            vm.onTimezoneChange("UTC")
            vm.saveProfile()
            advanceUntilIdle()

            deleteGate.complete(Avatar(avatarUrl = null))
            advanceUntilIdle()

            val finalProfile = vm.uiState.value.profile!!
            assertEquals("清晨跑者", finalProfile.displayName)
            assertEquals("UTC", finalProfile.timezone)
            assertNull(finalProfile.avatarUrl)
            assertFalse(vm.uiState.value.hasBasicChanges)

            val lastEmittedUser = updatedUsers.last()
            assertEquals("清晨跑者", lastEmittedUser.displayName)
            assertEquals("UTC", lastEmittedUser.timezone)
            assertNull(lastEmittedUser.avatarUrl)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun saveProfileCompletingAfterUploadAvatarPreservesNewerAvatarUrl() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val saveGate = CompletableDeferred<UserProfile>()
            repo.updateProfileHandler = { _, _, _ -> saveGate.await() }
            val updatedUsers = mutableListOf<MobileUser>()
            val vm = ProfileViewModel(repository = repo, onProfileUpdated = { updatedUsers += it })
            advanceUntilIdle()

            vm.onDisplayNameChange("晚风跑者")
            vm.saveProfile()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isSavingProfile)

            // Upload completes first while saveProfile is still in flight
            vm.uploadAvatar(byteArrayOf(4, 5, 6), "image/png")
            advanceUntilIdle()
            assertEquals("/api/v1/me/avatar?v=v2", vm.uiState.value.profile?.avatarUrl)

            // saveProfile finishes second with a server snapshot that still carried old avatar v1
            saveGate.complete(repo.profile.copy(displayName = "晚风跑者", avatarUrl = "/api/v1/me/avatar?v=v1"))
            advanceUntilIdle()

            val finalProfile = vm.uiState.value.profile!!
            assertEquals("晚风跑者", finalProfile.displayName)
            assertEquals("/api/v1/me/avatar?v=v2", finalProfile.avatarUrl)
            assertEquals("/api/v1/me/avatar?v=v2", updatedUsers.last().avatarUrl)
            assertEquals("晚风跑者", updatedUsers.last().displayName)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun overlappingLoadProfileCancelsStaleRequest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val firstLoadGate = CompletableDeferred<UserProfile>()
            var calls = 0
            repo.getProfileHandler = {
                calls++
                if (calls == 1) {
                    firstLoadGate.await()
                } else {
                    repo.profile.copy(displayName = "最新资料")
                }
            }
            val vm = ProfileViewModel(repository = repo)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isLoading)

            // Second loadProfile cancels the first and wins
            vm.loadProfile()
            advanceUntilIdle()
            assertEquals("最新资料", vm.uiState.value.displayName)

            // Even if the first deferred resolves later, it must not overwrite the newer load
            firstLoadGate.complete(repo.profile.copy(displayName = "过时资料"))
            advanceUntilIdle()
            assertEquals("最新资料", vm.uiState.value.displayName)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun ianaTimezoneValidationMatchesBackendAndRejectsFixedOffsets() {
        for (valid in listOf("Asia/Shanghai", "UTC", "America/Los_Angeles", "Etc/GMT-8", " Asia/Tokyo ")) {
            assertTrue("Expected valid IANA timezone: $valid", ProfileViewModel.isValidIanaTimezone(valid))
        }
        for (invalid in listOf("+08:00", "-05:00", "GMT+08:00", "GMT+8", "UTC+08:00", "Z", "", "   ", "Mars/Olympus")) {
            assertFalse("Expected rejected timezone: $invalid", ProfileViewModel.isValidIanaTimezone(invalid))
        }
    }

    @Test
    fun useDeviceTimezoneAppliesValidIanaAndRejectsFixedOffsetWithoutLeavingInvalidValue() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            var deviceZone: ZoneId = ZoneId.of("+08:00")
            val vm = ProfileViewModel(
                repository = repo,
                displayZone = { deviceZone },
            )
            advanceUntilIdle()
            assertEquals("Asia/Shanghai", vm.uiState.value.timezone)

            // Fixed-offset "+08:00": keeps previous valid timezone and sets inline error
            vm.useDeviceTimezone()
            assertEquals("Asia/Shanghai", vm.uiState.value.timezone)
            assertNotNull(vm.uiState.value.timezoneError)
            assertTrue(vm.uiState.value.timezoneError!!.contains("+08:00"))

            // Fixed-offset "GMT+08:00": also rejected without leaving invalid value
            deviceZone = ZoneId.of("GMT+08:00")
            vm.useDeviceTimezone()
            assertEquals("Asia/Shanghai", vm.uiState.value.timezone)
            assertNotNull(vm.uiState.value.timezoneError)

            // Saving an edited display name is not blocked because timezone stayed valid
            vm.onDisplayNameChange("新昵称")
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(1, repo.updateProfileCalls)
            assertNull(vm.uiState.value.timezoneError)
            assertEquals("Asia/Shanghai", vm.uiState.value.profile?.timezone)

            // Valid IANA device zone is applied cleanly
            deviceZone = ZoneId.of("Asia/Tokyo")
            vm.useDeviceTimezone()
            assertEquals("Asia/Tokyo", vm.uiState.value.timezone)
            assertNull(vm.uiState.value.timezoneError)
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(2, repo.updateProfileCalls)
            assertEquals("Asia/Tokyo", vm.uiState.value.profile?.timezone)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun displayNameAndBioValidationCountUnicodeCodePoints() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeProfileRepository()
            val vm = ProfileViewModel(repository = repo)
            advanceUntilIdle()

            val runnerEmoji = "\uD83C\uDFC3" // 1 Unicode code point, 2 UTF-16 code units
            assertEquals(2, runnerEmoji.length)

            // 80 emoji display name (160 UTF-16 units) and 300 emoji bio (600 UTF-16 units) accepted
            val name80 = runnerEmoji.repeat(80)
            val bio300 = runnerEmoji.repeat(300)
            vm.onDisplayNameChange(name80)
            vm.onBioChange(bio300)
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(1, repo.updateProfileCalls)
            assertNull(vm.uiState.value.displayNameError)
            assertNull(vm.uiState.value.bioError)
            assertEquals(name80, vm.uiState.value.profile?.displayName)
            assertEquals(bio300, vm.uiState.value.profile?.bio)

            // 81 emoji display name rejected
            vm.onDisplayNameChange(runnerEmoji.repeat(81))
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(1, repo.updateProfileCalls)
            assertNotNull(vm.uiState.value.displayNameError)

            // 500 emoji bio accepted, 501 emoji bio rejected
            vm.onDisplayNameChange("正常名称")
            val bio500 = runnerEmoji.repeat(500)
            vm.onBioChange(bio500)
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(2, repo.updateProfileCalls)
            assertNull(vm.uiState.value.bioError)
            assertEquals(bio500, vm.uiState.value.profile?.bio)

            vm.onBioChange(runnerEmoji.repeat(501))
            vm.saveProfile()
            advanceUntilIdle()
            assertEquals(2, repo.updateProfileCalls)
            assertNotNull(vm.uiState.value.bioError)
        } finally {
            Dispatchers.resetMain()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ProfileAndAccountUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun profileBasicScreenDisplaysAvatarErrorsAndSavesForm() {
        var saved = 0
        var deleted = 0
        var nameInput = "晨跑选手"
        val profile = FakeProfileRepository().profile

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ProfileScreen(
                    section = ProfileSection.BASIC,
                    state = ProfileUiState(
                        isLoading = false,
                        profile = profile,
                        displayName = nameInput,
                        bio = profile.bio,
                        timezone = profile.timezone,
                        avatarError = "图片不能超过 5 MiB",
                    ),
                    serverUrl = "https://run.example.test",
                    onRetryLoad = {},
                    onDisplayNameChange = { nameInput = it },
                    onBioChange = {},
                    onTimezoneChange = {},
                    onUseDeviceTimezone = {},
                    onSaveProfile = { saved++ },
                    onPickAvatar = {},
                    onDeleteAvatar = { deleted++ },
                    onUsernameChange = {},
                    onSaveUsername = {},
                    onCurrentPasswordChange = {},
                    onNewPasswordChange = {},
                    onConfirmPasswordChange = {},
                    onToggleCurrentPasswordVisibility = {},
                    onToggleNewPasswordVisibility = {},
                    onToggleConfirmPasswordVisibility = {},
                    onSavePassword = {},
                )
            }
        }

        composeRule.onNodeWithTag("profile_avatar_error").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_delete_avatar").performScrollTo().performClick()
        composeRule.onNodeWithTag("profile_delete_avatar_cancel").performClick()
        assertEquals(0, deleted)

        composeRule.onNodeWithTag("profile_delete_avatar").performScrollTo().performClick()
        composeRule.onNodeWithTag("profile_delete_avatar_confirm").performClick()
        assertEquals(1, deleted)

        composeRule.onNodeWithTag("profile_display_name_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("profile_display_name_input").performTextInput("夜跑选手")
        composeRule.onNodeWithTag("profile_save_button").performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, saved)
    }

    @Test
    fun accountHubShowsSectionsDiagnosticsDisclosureAndLogoutConfirmationWithoutDeferredLinks() {
        var profileOpened = 0
        var usernameOpened = 0
        var passwordOpened = 0
        var appearanceOpened = 0
        var serverOpened = 0
        var refreshed = 0
        var loggedOut = 0

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                AccountScreen(
                    state = AuthUiState.Authenticated(session = session()),
                    onRefreshSession = { refreshed++ },
                    onLogout = { loggedOut++ },
                    lastSyncLabel = "刚刚",
                    pendingUploadCount = 2,
                    onOpenServerSettings = { serverOpened++ },
                    onOpenProfile = { profileOpened++ },
                    onOpenUsername = { usernameOpened++ },
                    onOpenPassword = { passwordOpened++ },
                    onOpenAppearance = { appearanceOpened++ },
                    appearanceSummary = "跟随系统 · 系统取色",
                )
            }
        }

        // Deferred Slice 7 items must not appear as dead links
        composeRule.onNodeWithText("跑鞋").assertDoesNotExist()
        composeRule.onNodeWithText("目标").assertDoesNotExist()

        composeRule.onNodeWithTag("account_edit_profile").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, profileOpened)

        composeRule.onNodeWithTag("account_open_username").performScrollTo().performClick()
        assertEquals(1, usernameOpened)

        composeRule.onNodeWithTag("account_open_password").performScrollTo().performClick()
        assertEquals(1, passwordOpened)

        composeRule.onNodeWithTag("account_open_appearance").performScrollTo().performClick()
        assertEquals(1, appearanceOpened)

        composeRule.onNodeWithTag("account_open_server_settings").performScrollTo().performClick()
        assertEquals(1, serverOpened)

        composeRule.onNodeWithTag("account_pending_uploads").performScrollTo().assertTextContains("2 条（仅本机）")

        // Refresh session lives inside diagnostics disclosure
        composeRule.onNodeWithTag("refresh_session_button").assertDoesNotExist()
        composeRule.onNodeWithTag("account_diagnostics_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("refresh_session_button").performScrollTo().performClick()
        assertEquals(1, refreshed)

        // Logout requires confirmation; cancel leaves user signed in
        composeRule.onNodeWithTag("logout_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("logout_confirm_text").assertIsDisplayed()
        composeRule.onNodeWithTag("logout_cancel_button").performClick()
        assertEquals(0, loggedOut)

        composeRule.onNodeWithTag("logout_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("logout_confirm_button").performClick()
        assertEquals(1, loggedOut)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 2.0f)
    fun accountHubPrimaryActionsReachableAt320dpAnd200PercentFont() {
        var profileOpened = 0
        var loggedOut = 0
        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                AccountScreen(
                    state = AuthUiState.Authenticated(session = session()),
                    onRefreshSession = {},
                    onLogout = { loggedOut++ },
                    onOpenProfile = { profileOpened++ },
                    onOpenUsername = {},
                    onOpenPassword = {},
                    onOpenAppearance = {},
                    onOpenServerSettings = {},
                )
            }
        }

        composeRule.onNodeWithTag("account_edit_profile").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, profileOpened)
        composeRule.onNodeWithTag("logout_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("logout_confirm_button").performClick()
        assertEquals(1, loggedOut)
    }

    @Test
    fun passwordFieldsImeNextMovesDirectlyBetweenPasswordInputsSkippingVisibilityToggle() {
        var current by mutableStateOf("CurrentPass1234")
        var newPass by mutableStateOf("BrandNewPass123")
        var confirm by mutableStateOf("")
        val profile = FakeProfileRepository().profile

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ProfileScreen(
                    section = ProfileSection.PASSWORD,
                    state = ProfileUiState(
                        isLoading = false,
                        profile = profile,
                        currentPassword = current,
                        newPassword = newPass,
                        confirmPassword = confirm,
                    ),
                    serverUrl = "https://run.example.test",
                    onRetryLoad = {},
                    onDisplayNameChange = {},
                    onBioChange = {},
                    onTimezoneChange = {},
                    onUseDeviceTimezone = {},
                    onSaveProfile = {},
                    onPickAvatar = {},
                    onDeleteAvatar = {},
                    onUsernameChange = {},
                    onSaveUsername = {},
                    onCurrentPasswordChange = { current = it },
                    onNewPasswordChange = { newPass = it },
                    onConfirmPasswordChange = { confirm = it },
                    onToggleCurrentPasswordVisibility = {},
                    onToggleNewPasswordVisibility = {},
                    onToggleConfirmPasswordVisibility = {},
                    onSavePassword = {},
                )
            }
        }

        composeRule.onNodeWithTag("profile_current_password_input").performScrollTo().performClick()
        composeRule.onNodeWithTag("profile_current_password_input").performImeAction()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_new_password_input").assertIsFocused()

        composeRule.onNodeWithTag("profile_new_password_input").performImeAction()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_confirm_password_input").assertIsFocused()
    }

    @Test
    fun reenteringProfileRouteClearsStaleBannersAndUnsavedPasswordWhilePreservingBasicDraft() {
        val repo = FakeProfileRepository()
        val storeOwner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }
        var activeSection by mutableStateOf<ProfileSection?>(ProfileSection.BASIC)

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                val section = activeSection
                if (section != null) {
                    ProfileRoute(
                        section = section,
                        repository = repo,
                        serverUrl = "https://run.example.test",
                        sessionKey = "session-reentry",
                        viewModelStoreOwner = storeOwner,
                        onProfileUpdated = {},
                        onPasswordChanged = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Save once to show success banner, then type an unsaved basic draft
        composeRule.onNodeWithTag("profile_display_name_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("profile_display_name_input").performTextInput("已保存名")
        composeRule.onNodeWithTag("profile_save_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_success_banner").assertIsDisplayed()

        composeRule.onNodeWithTag("profile_display_name_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("profile_display_name_input").performTextInput("未保存草稿")
        composeRule.waitForIdle()

        // Leave and re-enter BASIC: stale banner cleared, unsaved basic draft preserved
        activeSection = null
        composeRule.waitForIdle()
        activeSection = ProfileSection.BASIC
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_success_banner").assertDoesNotExist()
        composeRule.onNodeWithTag("profile_display_name_input").assertTextContains("未保存草稿")

        // Enter PASSWORD, type unsaved password, leave and re-enter: password draft cleared
        activeSection = ProfileSection.PASSWORD
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_current_password_input").performScrollTo().performTextInput("SecretPassword123")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_current_password_input").assertTextContains("•••••••••••••••••")

        activeSection = null
        composeRule.waitForIdle()
        activeSection = ProfileSection.PASSWORD
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_current_password_input").assertTextContains("")
        storeOwner.viewModelStore.clear()
    }

    @Test
    fun bioCounterDisplaysUnicodeCodePointCountInProfileScreen() {
        val emojiBio = "\uD83C\uDFC3".repeat(5) // 5 code points, 10 UTF-16 units
        val profile = FakeProfileRepository().profile

        composeRule.setContent {
            RunNoteTheme(darkTheme = false) {
                ProfileScreen(
                    section = ProfileSection.BASIC,
                    state = ProfileUiState(
                        isLoading = false,
                        profile = profile,
                        displayName = profile.displayName,
                        bio = emojiBio,
                        timezone = profile.timezone,
                    ),
                    serverUrl = "https://run.example.test",
                    onRetryLoad = {},
                    onDisplayNameChange = {},
                    onBioChange = {},
                    onTimezoneChange = {},
                    onUseDeviceTimezone = {},
                    onSaveProfile = {},
                    onPickAvatar = {},
                    onDeleteAvatar = {},
                    onUsernameChange = {},
                    onSaveUsername = {},
                    onCurrentPasswordChange = {},
                    onNewPasswordChange = {},
                    onConfirmPasswordChange = {},
                    onToggleCurrentPasswordVisibility = {},
                    onToggleNewPasswordVisibility = {},
                    onToggleConfirmPasswordVisibility = {},
                    onSavePassword = {},
                )
            }
        }

        composeRule.onNodeWithText("5/500", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("10/500", useUnmergedTree = true).assertDoesNotExist()
    }
}
