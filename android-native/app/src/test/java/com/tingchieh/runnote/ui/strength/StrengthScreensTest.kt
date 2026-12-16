package com.tingchieh.runnote.ui.strength

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.strength.InMemoryStrengthStore
import com.tingchieh.runnote.strength.SetInput
import com.tingchieh.runnote.strength.StrengthEditor
import com.tingchieh.runnote.strength.StrengthExerciseDraft
import com.tingchieh.runnote.strength.StrengthExerciseOption
import com.tingchieh.runnote.strength.StrengthFlushGate
import com.tingchieh.runnote.strength.StrengthMeasure
import com.tingchieh.runnote.strength.StrengthQueueState
import com.tingchieh.runnote.strength.StrengthRemote
import com.tingchieh.runnote.strength.StrengthSetDraft
import com.tingchieh.runnote.strength.StrengthUploadItem
import com.tingchieh.runnote.strength.StrengthUploadResult
import com.tingchieh.runnote.strength.StrengthUploader
import com.tingchieh.runnote.strength.StrengthWorkoutDraft
import com.tingchieh.runnote.strength.StrengthWorkoutSummary
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId

/**
 * Behaviour of the strength screens with the real view model, plus synthetic-data renders written to
 * `build/outputs/compose-screenshots/strength/` for review (Robolectric software renders, not baselines).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class StrengthScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.now(zone)
    private val account = "https://run.example|user-1"
    private val library = listOf(
        StrengthExerciseOption("坐姿划船", StrengthMeasure.WEIGHT_REPS, "back"),
        StrengthExerciseOption("高位下拉", StrengthMeasure.WEIGHT_REPS, "back"),
        StrengthExerciseOption("引体向上", StrengthMeasure.REPS, "back"),
        StrengthExerciseOption("平板支撑", StrengthMeasure.DURATION, "core"),
    )
    private val outDir = File("build/outputs/compose-screenshots/strength").apply { mkdirs() }

    private class FakeRemote(private val library: List<StrengthExerciseOption>) : StrengthRemote {
        val sent = mutableListOf<StrengthWorkoutDraft>()
        override suspend fun createStrengthWorkout(accountKey: String, draft: StrengthWorkoutDraft): StrengthUploadResult {
            sent += draft
            return StrengthUploadResult("w-${sent.size}", replayed = false)
        }
        override suspend fun listStrengthWorkouts(accountKey: String, limit: Int) = emptyList<StrengthWorkoutSummary>()
        override suspend fun strengthExerciseLibrary(accountKey: String) = library
    }

    @Test
    fun quickEntryPicksALibraryExerciseCopiesSetsAndQueuesTheWorkout() {
        val remote = FakeRemote(library)
        val store = InMemoryStrengthStore()
        val support = StrengthSupport(
            remote = remote,
            uploader = StrengthUploader(store, remote, isOnline = { true }, io = Dispatchers.Unconfined, gate = StrengthFlushGate()),
            store = store,
            isOnline = { true },
            networkAvailable = emptyFlow(),
            zone = { zone },
            io = Dispatchers.Unconfined,
        )
        val vm = StrengthViewModel(account, support)
        compose.setContent {
            val state by vm.state.collectAsState()
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                StrengthEditorScreen(state = state, today = today, actions = vm.editorActions)
            }
        }

        compose.onNodeWithTag("strength_date_next").assertIsNotEnabled()
        compose.onNodeWithTag("strength_exercise_0_name").performTextInput("划")
        compose.onNodeWithText("坐姿划船").performClick()
        compose.onNodeWithTag("strength_exercise_0_measure").assertTextContains("按负重×次数记录")
        compose.onNodeWithTag("strength_set_0_0_weight").performTextInput("52.5")
        compose.onNodeWithTag("strength_set_0_0_reps").performTextInput("10")
        compose.onNodeWithTag("strength_exercise_0_add_set").performScrollTo().performClick()
        compose.onNodeWithTag("strength_set_0_1_weight").assertTextContains("52.5")
        compose.onNodeWithTag("strength_totals").assertTextContains("1 个动作 · 2 组 · 训练量 1,050 kg")

        compose.onNodeWithTag("strength_add_exercise").performScrollTo().performClick()
        compose.onNodeWithTag("strength_exercise_1_name").performScrollTo().performTextInput("引体向上")
        compose.onNodeWithTag("strength_save").performScrollTo().performClick()
        compose.onNodeWithTag("strength_set_1_0_error").performScrollTo().assertTextContains("第 1 组：至少填写一组")
        compose.onNodeWithTag("strength_form_error").assertIsDisplayed()

        compose.onNodeWithTag("strength_set_1_0_reps").performScrollTo().performTextInput("8")
        compose.onNodeWithTag("strength_save").performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(1, vm.saved.value)
        val sent = remote.sent.single()
        assertEquals(today.toString(), sent.workoutDate)
        assertEquals(
            listOf(
                StrengthExerciseDraft("坐姿划船", StrengthMeasure.WEIGHT_REPS, List(2) { StrengthSetDraft(52.5, 10) }),
                StrengthExerciseDraft("引体向上", StrengthMeasure.REPS, listOf(StrengthSetDraft(reps = 8))),
            ),
            sent.exercises,
        )
        assertEquals(UploadStatus.UPLOADED, store.queue(account).single().status)
        assertTrue("the form starts over after saving", !vm.state.value.editor.isDirty)
    }

    // --- synthetic renders -------------------------------------------------------------------

    private fun filledEditor(): StrengthUiState {
        var editor = StrengthEditor.new(today)
        editor = StrengthEditor.setName(editor, 0, "坐姿划船", library)
        editor = StrengthEditor.updateSet(editor, 0, 0, SetInput(weight = "52.5", reps = "10"))
        editor = StrengthEditor.addSet(editor, 0)
        editor = StrengthEditor.addSet(editor, 0)
        editor = StrengthEditor.updateSet(editor, 0, 2, SetInput(weight = "55", reps = "8"))
        editor = StrengthEditor.addExercise(editor)
        editor = StrengthEditor.setName(editor, 1, "单腿", library)
        editor = StrengthEditor.updateSet(editor, 1, 0, SetInput(weight = "12.5"))
        editor = StrengthEditor.toDraft(editor, "00000001-0000-4000-8000-000000000000", zone.id).exceptionOrNull()
            ?.let { StrengthEditor.withErrors(editor, it as com.tingchieh.runnote.strength.StrengthFormException) } ?: editor
        return StrengthUiState(library = library, editor = editor)
    }

    private fun listState(): StrengthUiState {
        val draft = StrengthWorkoutDraft(
            "00000002-0000-4000-8000-000000000000",
            today.toString(),
            zone.id,
            listOf(
                StrengthExerciseDraft("坐姿划船", StrengthMeasure.WEIGHT_REPS, List(3) { StrengthSetDraft(50.0, 10) }),
                StrengthExerciseDraft("平板支撑", StrengthMeasure.DURATION, listOf(StrengthSetDraft(durationSeconds = 60))),
            ),
        )
        val failed = StrengthUploadItem(
            account, draft.idempotencyKey, draft, 0, 0, UploadStatus.FAILED,
            lastError = "第 2 个动作第 1 组：计时动作不记录次数", permanentError = true,
        )
        val recent = listOf(
            StrengthWorkoutSummary("a", "背部训练", today.minusDays(1), 3, 10, 4_820.0, listOf("坐姿划船", "高位下拉", "引体向上")),
            StrengthWorkoutSummary("b", "胸部训练", today.minusDays(3), 2, 8, 12_640.0, listOf("杠铃卧推", "上斜哑铃卧推")),
            StrengthWorkoutSummary("c", "核心训练", today.minusDays(5), 1, 3, 0.0, listOf("平板支撑")),
        )
        return StrengthUiState(
            recent = Loadable.Content(recent),
            queue = StrengthQueueState(account, listOf(failed)),
            library = library,
            editor = StrengthEditor.new(today),
        )
    }

    private fun capture(name: String, dark: Boolean = false, fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RunNoteTheme(darkTheme = dark, reduceMotion = true) { content() }
            }
        }
        compose.waitForIdle()
        var bitmap: Bitmap? = null
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
        }
        val file = File(outDir, "$name.png")
        FileOutputStream(file).use { requireNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    @Composable
    private fun List(state: StrengthUiState) =
        StrengthScreen(state, isOnline = true, onNewWorkout = {}, onRetryList = {}, onRetryUpload = {}, onDiscardUpload = {})

    @Composable
    private fun Editor(state: StrengthUiState) = StrengthEditorScreen(state, today, StrengthEditorActions())

    @Test
    fun listLight() = capture("list_light") { List(listState()) }

    @Test
    fun listDark() = capture("list_dark", dark = true) { List(listState()) }

    @Test
    fun listEmptyOffline() = capture("list_offline") {
        StrengthScreen(
            StrengthUiState(recent = Loadable.Error("离线中，连网后显示最近训练"), editor = StrengthEditor.new(today)),
            isOnline = false, onNewWorkout = {}, onRetryList = {}, onRetryUpload = {}, onDiscardUpload = {},
        )
    }

    @Test
    fun editorLight() = capture("editor_light") { Editor(filledEditor()) }

    @Test
    fun editorDark() = capture("editor_dark", dark = true) { Editor(filledEditor()) }

    @Test
    fun editorSuggestions() = capture("editor_suggestions") { Editor(StrengthUiState(library = library, editor = StrengthEditor.new(today))) }

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun editorNarrowDoubleFont() = capture("editor_320_200", fontScale = 2f) { Editor(filledEditor()) }

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun listNarrowDoubleFont() = capture("list_320_200", fontScale = 2f) { List(listState()) }
}
