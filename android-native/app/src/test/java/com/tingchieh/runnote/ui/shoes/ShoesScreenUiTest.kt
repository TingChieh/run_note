package com.tingchieh.runnote.ui.shoes

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.ShoeReminder
import com.tingchieh.runnote.testing.FakeRunningRepository
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.testing.shoe
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Shoe pages driven through the real shell, from the account tab. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ShoesScreenUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val daily = shoe(1, name = "日常训练鞋", activityCount = 4)
    private val spare = shoe(2, name = "备用鞋", reminder = ShoeReminder.DUE, totalM = 810_000.0)
    private val old = shoe(3, name = "旧跑鞋", retiredOn = "2026-05-01")

    private fun show(repo: FakeRunningRepository) {
        compose.setContent {
            RunNoteTheme(reduceMotion = true) {
                CompanionShell(
                    authState = AuthUiState.Authenticated(session = session()),
                    repository = repo,
                    onRefreshSession = {},
                    onLogout = {},
                    dashboardClock = Clock.fixed(Instant.parse("2026-10-13T04:00:00Z"), ZoneOffset.UTC),
                )
            }
        }
        compose.onNodeWithTag("nav_tab_account").performClick()
        compose.waitForIdle()
    }

    private fun click(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** Sheet and dialog nodes live in their own window. */
    private fun press(tag: String) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun openShoes() = click("account_open_shoes")

    private fun openDetail(id: String) {
        openShoes()
        click("shoe_row_$id")
    }

    @Test
    fun accountRowSummarisesAndListSeparatesActiveFromRetired() {
        show(FakeRunningRepository(shoes = listOf(daily, spare, old)))
        compose.onNodeWithText("使用中 2 双 · 已退役 1 双 · 1 双建议更换", useUnmergedTree = true).assertExists()

        openShoes()
        compose.onNodeWithTag("shoes_active").assertExists()
        compose.onNodeWithTag("shoes_retired").assertExists()
        compose.onNodeWithTag("shoe_row_${daily.id}").assertTextContains("日常训练鞋")
        compose.onNodeWithTag("shoe_row_${spare.id}").assertTextContains("建议更换", substring = true)
    }

    @Test
    fun listFailureOffersRetryAndEmptyListOffersAdding() {
        val repo = FakeRunningRepository()
        repo.shoesReadFailure = CompanionApiException.NetworkError("无法连接服务器")
        show(repo)
        compose.onNodeWithText("暂时无法读取", useUnmergedTree = true).assertExists()

        openShoes()
        compose.onNodeWithTag("shoes_error").assertIsDisplayed()
        repo.shoesReadFailure = null
        compose.onNodeWithText("重试").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("shoes_empty").assertExists()
        compose.onNodeWithTag("shoes_add_button").assertExists()
    }

    @Test
    fun creatingValidatesThenSendsMetresAndShowsTheNewShoe() {
        val repo = FakeRunningRepository()
        show(repo)
        openShoes()
        click("shoes_add_button")

        press("shoe_edit_save")
        compose.onNodeWithText("请填写名称", useUnmergedTree = true).assertExists()
        assertTrue(repo.writes.isEmpty())

        compose.onNodeWithTag("shoe_edit_name").performTextReplacement("  新跑鞋 ")
        compose.onNodeWithTag("shoe_edit_initial").performTextReplacement("12.5")
        compose.onNodeWithTag("shoe_edit_replacement").performTextReplacement("800")
        compose.waitForIdle()
        press("shoe_edit_save")

        assertEquals(listOf("create:新跑鞋"), repo.writes)
        assertEquals("12500", repo.lastDraft!!.initialDistanceM)
        assertEquals("800000", repo.lastDraft!!.replacementDistanceM)
        compose.onNodeWithTag("shoe_edit_sheet").assertDoesNotExist()
        compose.onNodeWithText("新跑鞋", useUnmergedTree = true).assertExists()
    }

    @Test
    fun saveFailureKeepsTheFormAndSavingBlocksASecondSubmit() {
        val repo = FakeRunningRepository()
        repo.writeGate = CompletableDeferred()
        repo.writeFailure = CompanionApiException.ServerError(503, null, "服务器暂时无法处理请求")
        show(repo)
        openShoes()
        click("shoes_add_button")
        compose.onNodeWithTag("shoe_edit_name").performTextReplacement("新跑鞋")
        compose.waitForIdle()
        press("shoe_edit_save")

        compose.onNodeWithTag("shoe_edit_save").assertIsNotEnabled()
        compose.onNodeWithTag("shoe_edit_name").assertIsNotEnabled()
        assertEquals(1, repo.writes.size)

        repo.writeGate!!.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithTag("shoe_edit_error").assertExists()
        compose.onNodeWithTag("shoe_edit_name").assertTextContains("新跑鞋")
        assertTrue(repo.shoes.isEmpty())
    }

    @Test
    fun editingReplacesTheDetailWithTheServerAnswer() {
        val repo = FakeRunningRepository(shoes = listOf(daily))
        show(repo)
        openDetail(daily.id)
        compose.onNodeWithTag("shoe_detail_status").assertTextContains("使用中")

        click("shoe_detail_edit")
        compose.onNodeWithTag("shoe_edit_save").assertIsNotEnabled()
        compose.onNodeWithTag("shoe_edit_name").performTextReplacement("改名跑鞋")
        compose.onNodeWithTag("shoe_edit_replacement").performTextReplacement("")
        compose.waitForIdle()
        press("shoe_edit_save")

        assertEquals("改名跑鞋", repo.shoes.single().name)
        assertEquals(null, repo.lastDraft!!.replacementDistanceM)
        assertEquals("2026-03-01", repo.lastDraft!!.purchasedOn)
        compose.onNodeWithTag("shoe_edit_sheet").assertDoesNotExist()
        compose.onNodeWithText("改名跑鞋", useUnmergedTree = true).assertExists()
    }

    @Test
    fun closingAChangedFormAsksFirst() {
        val repo = FakeRunningRepository()
        show(repo)
        openShoes()
        click("shoes_add_button")
        compose.onNodeWithTag("shoe_edit_name").performTextReplacement("写了一半")
        compose.waitForIdle()

        press("shoe_edit_close")
        press("shoe_edit_discard_cancel")
        compose.onNodeWithTag("shoe_edit_name").assertTextContains("写了一半")

        press("shoe_edit_close")
        press("shoe_edit_discard_confirm")
        compose.onNodeWithTag("shoe_edit_sheet").assertDoesNotExist()
        assertTrue(repo.writes.isEmpty())
    }

    @Test
    fun retireAndReactivate() {
        val repo = FakeRunningRepository(shoes = listOf(daily))
        show(repo)
        openDetail(daily.id)

        click("shoe_detail_retire")
        compose.onNodeWithTag("shoe_detail_status").assertTextContains("已退役", substring = true)
        click("shoe_detail_retire")
        compose.onNodeWithTag("shoe_detail_status").assertTextContains("使用中")
        assertEquals(
            listOf("update:${daily.id}:retired=true", "update:${daily.id}:retired=false"),
            repo.writes,
        )
    }

    @Test
    fun retireFailureLeavesTheShoeActive() {
        val repo = FakeRunningRepository(shoes = listOf(daily))
        repo.writeFailure = CompanionApiException.Validation("SHOE_DATE_ORDER", "购入日期不能晚于退役日期")
        show(repo)
        openDetail(daily.id)

        click("shoe_detail_retire")
        compose.onNodeWithTag("shoe_detail_action_error")
            .assertExists()
        compose.onNodeWithText("购入日期不能晚于退役日期", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("shoe_detail_status").assertTextContains("使用中")
    }

    @Test
    fun deleteNeedsConfirmationAndIsNotOptimistic() {
        val repo = FakeRunningRepository(shoes = listOf(spare))
        repo.writeGate = CompletableDeferred()
        show(repo)
        openDetail(spare.id)

        click("shoe_detail_delete")
        compose.onNodeWithTag("shoe_delete_message").assertTextContains("删除后无法恢复", substring = true)
        press("shoe_delete_cancel")
        assertTrue(repo.writes.isEmpty())

        click("shoe_detail_delete")
        press("shoe_delete_confirm")
        // Still on the detail page, with the shoe, until the server answers.
        compose.onNodeWithTag("shoe_detail_screen").assertExists()
        compose.onNodeWithTag("shoe_detail_delete").assertIsNotEnabled()
        compose.onNodeWithTag("shoe_detail_edit").assertIsNotEnabled()

        repo.writeGate!!.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithTag("shoe_detail_screen").assertDoesNotExist()
        compose.onNodeWithTag("shoes_screen").assertExists()
        compose.onNodeWithTag("shoe_row_${spare.id}").assertDoesNotExist()
    }

    @Test
    fun deleteFailureKeepsTheShoeAndShowsWhy() {
        val repo = FakeRunningRepository(shoes = listOf(spare))
        repo.writeFailure = CompanionApiException.ServerError(409, "SHOE_IN_USE", "仍有关联活动，请先解绑或退役跑鞋")
        show(repo)
        openDetail(spare.id)

        click("shoe_detail_delete")
        press("shoe_delete_confirm")

        compose.onNodeWithTag("shoe_detail_screen").assertExists()
        compose.onNodeWithText("删除失败：仍有关联活动，请先解绑或退役跑鞋", useUnmergedTree = true).assertExists()
        assertEquals(1, repo.shoes.size)
    }

    @Test
    fun aShoeAlreadyGoneOnTheServerDoesNotStayOnScreen() {
        val repo = FakeRunningRepository(shoes = listOf(spare))
        repo.writeFailure = CompanionApiException.NetworkError("无法连接服务器")
        show(repo)
        openDetail(spare.id)
        repo.shoes.clear()

        click("shoe_detail_delete")
        press("shoe_delete_confirm")

        compose.onNodeWithTag("shoe_detail_error").assertExists()
        compose.onNodeWithTag("shoe_detail_delete").assertDoesNotExist()
    }

    @Test
    fun shoeWithActivitiesExplainsInsteadOfOfferingAHopelessDelete() {
        val repo = FakeRunningRepository(shoes = listOf(daily))
        show(repo)
        openDetail(daily.id)

        click("shoe_detail_delete")
        compose.onNodeWithTag("shoe_delete_message").assertTextContains("4 条活动", substring = true)
        compose.onNodeWithTag("shoe_delete_confirm").assertDoesNotExist()
        press("shoe_delete_retire")

        assertEquals(listOf("update:${daily.id}:retired=true"), repo.writes)
    }

    @Test
    fun activityDetailReachesShoeManagementAndRefreshesTheBindingOnReturn() {
        val repo = FakeRunningRepository(shoes = listOf(daily))
        repo.boundShoeId = daily.id
        show(repo)
        compose.onNodeWithTag("nav_tab_activities").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("合成跑步 1", useUnmergedTree = true).performClick()
        compose.waitForIdle()

        click("activity_detail_manage_shoes")
        compose.onNodeWithTag("shoes_screen").assertExists()
        click("shoe_row_${daily.id}")
        click("shoe_detail_edit")
        compose.onNodeWithTag("shoe_edit_name").performTextReplacement("改名跑鞋")
        compose.waitForIdle()
        press("shoe_edit_save")

        compose.onNodeWithTag("shoe_detail_back").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("shoes_back").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("activity_detail_shoe_row").performScrollTo()
            .assertTextContains("改名跑鞋")
    }
}
