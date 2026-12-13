package com.tingchieh.runnote.ui.goals

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.auth.AuthUiState
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.data.GoalPeriod
import com.tingchieh.runnote.data.RunningGoalsData
import com.tingchieh.runnote.testing.FakeRunningRepository
import com.tingchieh.runnote.testing.session
import com.tingchieh.runnote.ui.screens.CompanionShell
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class GoalsScreenUiTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val savedWeekly = mutableListOf<Double>()

    private fun show(repo: FakeRunningRepository, fontScale: Float = 1f): GoalsViewModel {
        val vm = GoalsViewModel(repo, onWeeklyGoalSaved = { savedWeekly += it })
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RunNoteTheme(reduceMotion = true) {
                    val state by vm.uiState.collectAsState()
                    GoalsScreen(state, onInput = vm::onInput, onSave = vm::save, onRetry = vm::load)
                }
            }
        }
        compose.runOnUiThread { vm.load() }
        compose.waitForIdle()
        return vm
    }

    private fun type(period: String, value: String) {
        compose.onNodeWithTag("goal_input_$period").performScrollTo().performTextReplacement(value)
    }

    private fun save(period: String) {
        compose.onNodeWithTag("goal_save_$period").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun loadsStoredTargetsIntoTheFields() {
        show(FakeRunningRepository(goals = RunningGoalsData(week = 30.0, year = 1500.5)))

        compose.onNodeWithTag("goal_current_week").assertTextContains("当前 30 km")
        compose.onNodeWithTag("goal_input_week").assertTextContains("30")
        compose.onNodeWithTag("goal_current_month").assertTextContains("未设置")
        compose.onNodeWithTag("goal_input_year").assertTextContains("1500.5")
        compose.onNodeWithTag("goals_empty").assertDoesNotExist()
        // Nothing typed, nothing to save.
        compose.onNodeWithTag("goal_save_week").assertIsNotEnabled()
    }

    @Test
    fun withoutAnyGoalTheUserCanSetOne() {
        val repo = FakeRunningRepository()
        show(repo)

        compose.onNodeWithTag("goals_empty").assertIsDisplayed()
        type("month", "80")
        save("month")

        assertEquals(listOf("goal:month:80.0"), repo.writes)
        compose.onNodeWithTag("goal_current_month").assertTextContains("当前 80 km")
        compose.onNodeWithTag("goal_saved_month").assertExists()
        compose.onNodeWithTag("goals_empty").assertDoesNotExist()
        assertTrue("only the weekly target feeds Today", savedWeekly.isEmpty())
    }

    @Test
    fun loadFailureOffersRetry() {
        val repo = FakeRunningRepository(goals = RunningGoalsData(week = 20.0))
        repo.goalsReadFailure = CompanionApiException.NetworkError("无法连接服务器")
        show(repo)

        compose.onNodeWithTag("goals_error").assertIsDisplayed()
        compose.onNodeWithTag("goal_input_week").assertDoesNotExist()

        repo.goalsReadFailure = null
        compose.onNodeWithText("重试").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("goal_current_week").assertTextContains("当前 20 km")
    }

    @Test
    fun invalidInputIsRejectedBeforeAnyRequest() {
        val repo = FakeRunningRepository()
        show(repo)

        for (bad in listOf("0", "-1", "abc", "12.34", "100000.1", "")) {
            type("week", "5")
            type("week", bad)
            save("week")
            compose.onNodeWithText(GOAL_INPUT_ERROR, useUnmergedTree = true).assertExists()
        }
        assertTrue(repo.writes.isEmpty())
        assertNull(parseGoalKm("1e3"))
        assertEquals(100000.0, parseGoalKm("100000")!!, 0.0)
        assertEquals(0.1, parseGoalKm(" 0.1 ")!!, 0.0)
    }

    @Test
    fun savingDisablesTheFieldAndSendsOnce() {
        val repo = FakeRunningRepository()
        repo.writeGate = CompletableDeferred()
        val vm = show(repo)

        type("week", "25.5")
        save("week")
        compose.onNodeWithText("正在保存…", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("goal_save_week").assertIsNotEnabled()
        compose.onNodeWithTag("goal_input_week").assertIsNotEnabled()
        compose.runOnUiThread { vm.save(GoalPeriod.WEEK) }
        assertEquals(1, repo.writes.size)
        assertTrue("nothing is reported saved before the server answers", savedWeekly.isEmpty())

        repo.writeGate!!.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithTag("goal_saved_week").assertExists()
        assertEquals(listOf(25.5), savedWeekly)
    }

    @Test
    fun saveFailureKeepsTheTypedValueForRetry() {
        val repo = FakeRunningRepository(goals = RunningGoalsData(week = 20.0))
        repo.writeFailure = CompanionApiException.NetworkError("无法连接服务器")
        show(repo)

        type("week", "40")
        save("week")

        compose.onNodeWithTag("goal_save_error_week").assertExists()
        compose.onNodeWithTag("goal_input_week").assertTextContains("40")
        compose.onNodeWithTag("goal_current_week").assertTextContains("当前 20 km")
        compose.onNodeWithTag("goal_save_week").assertIsEnabled()
        assertTrue(savedWeekly.isEmpty())

        repo.writeFailure = null
        save("week")
        compose.onNodeWithTag("goal_current_week").assertTextContains("当前 40 km")
    }

    @Test
    fun doubleFontKeepsEveryPeriodReachable() {
        show(FakeRunningRepository(goals = RunningGoalsData(week = 30.0)), fontScale = 2f)

        for (period in GoalPeriod.entries) {
            compose.onNodeWithTag("goal_input_${period.wireValue}").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("goal_save_${period.wireValue}").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun accountRowOpensGoalsAndTodayShowsTheNewTargetOnReturn() {
        val repo = FakeRunningRepository(goals = RunningGoalsData(week = 30.0))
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
        compose.waitForIdle()
        compose.onNodeWithText("目标 30 km · 还差 18.0 km", substring = true, useUnmergedTree = true).assertExists()

        compose.onNodeWithTag("nav_tab_account").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("周 30 km · 月未设置 · 年未设置", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("account_open_goals").performScrollTo().performClick()
        compose.waitForIdle()
        type("week", "50")
        save("week")
        // Prove Today does not depend on a later read succeeding.
        repo.goalsReadFailure = CompanionApiException.NetworkError("断网")
        val readsBeforeReturn = repo.goalReads

        compose.onNodeWithTag("goals_back").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("nav_tab_dashboard").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("目标 50 km · 还差 38.0 km", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("目标 30 km", substring = true, useUnmergedTree = true).assertDoesNotExist()
        assertTrue(repo.goalReads >= readsBeforeReturn)
    }
}
