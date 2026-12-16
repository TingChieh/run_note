package com.tingchieh.runnote.ui.strength

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.data.CompanionApiException
import com.tingchieh.runnote.recording.UploadStatus
import com.tingchieh.runnote.strength.FakeStrengthRemote
import com.tingchieh.runnote.strength.InMemoryStrengthSessionStore
import com.tingchieh.runnote.strength.InMemoryStrengthStore
import com.tingchieh.runnote.strength.SetInput
import com.tingchieh.runnote.strength.StrengthDetailExercise
import com.tingchieh.runnote.strength.StrengthDetailSet
import com.tingchieh.runnote.strength.StrengthEditor
import com.tingchieh.runnote.strength.StrengthExerciseDraft
import com.tingchieh.runnote.strength.StrengthExerciseOption
import com.tingchieh.runnote.strength.StrengthFlushGate
import com.tingchieh.runnote.strength.StrengthLastPerformance
import com.tingchieh.runnote.strength.StrengthMeasure
import com.tingchieh.runnote.strength.StrengthPeriodTotals
import com.tingchieh.runnote.strength.StrengthQueueState
import com.tingchieh.runnote.strength.StrengthRemote
import com.tingchieh.runnote.strength.StrengthSessionSnapshot
import com.tingchieh.runnote.strength.StrengthSessionStore
import com.tingchieh.runnote.strength.StrengthSetDraft
import com.tingchieh.runnote.strength.StrengthStore
import com.tingchieh.runnote.strength.StrengthTemplate
import com.tingchieh.runnote.strength.StrengthTemplateExercise
import com.tingchieh.runnote.strength.StrengthUploadItem
import com.tingchieh.runnote.strength.StrengthUploader
import com.tingchieh.runnote.strength.StrengthWorkoutDetail
import com.tingchieh.runnote.strength.StrengthWorkoutDraft
import com.tingchieh.runnote.strength.StrengthWorkoutSummary
import com.tingchieh.runnote.ui.companion.Loadable
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    private val benchId = "00000000-0000-4000-8000-0000000000b1"
    private val plankId = "00000000-0000-4000-8000-0000000000b2"
    private val library = listOf(
        StrengthExerciseOption("坐姿划船", StrengthMeasure.WEIGHT_REPS, "back"),
        StrengthExerciseOption("高位下拉", StrengthMeasure.WEIGHT_REPS, "back"),
        StrengthExerciseOption("引体向上", StrengthMeasure.REPS, "back"),
        StrengthExerciseOption("杠铃卧推", StrengthMeasure.WEIGHT_REPS, "chest", id = benchId),
        StrengthExerciseOption("平板支撑", StrengthMeasure.DURATION, "core", id = plankId),
    )
    private val push = StrengthTemplate(
        id = "00000000-0000-4000-8000-0000000000c1",
        name = "推日",
        exercises = listOf(
            StrengthTemplateExercise(
                benchId,
                "杠铃卧推",
                StrengthMeasure.WEIGHT_REPS,
                listOf(StrengthSetDraft(40.0, 10, isWarmup = true), StrengthSetDraft(60.0, 8), StrengthSetDraft(60.0, 8)),
            ),
            StrengthTemplateExercise(plankId, "平板支撑", StrengthMeasure.DURATION, listOf(StrengthSetDraft(durationSeconds = 60))),
        ),
    )
    private val outDir = File("build/outputs/compose-screenshots/strength").apply { mkdirs() }

    private fun support(
        remote: StrengthRemote,
        store: StrengthStore = InMemoryStrengthStore(),
        sessions: StrengthSessionStore = InMemoryStrengthSessionStore(),
        online: () -> Boolean = { true },
        io: CoroutineDispatcher = Dispatchers.Unconfined,
    ) = StrengthSupport(
        remote = remote,
        uploader = StrengthUploader(store, remote, isOnline = online, io = Dispatchers.Unconfined, gate = StrengthFlushGate()),
        store = store,
        sessions = sessions,
        isOnline = online,
        networkAvailable = emptyFlow(),
        zone = { zone },
        io = io,
        persistDelayMs = 0,
    )

    private fun remote() = FakeStrengthRemote(library).apply {
        templates += push
        last[benchId] = StrengthLastPerformance(today.minusDays(2).toString(), listOf(StrengthSetDraft(57.5, 8), StrengthSetDraft(57.5, 8)))
        totals = StrengthPeriodTotals(6, 84, 21_400.0)
    }

    private fun showEditor(vm: StrengthViewModel) {
        compose.setContent {
            val state by vm.state.collectAsState()
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                StrengthEditorScreen(state = state, today = today, actions = vm.editorActions)
            }
        }
    }

    @Test
    fun aTemplateWorkoutSavesOnlyTheTickedSetsWithTheTemplateName() {
        val remote = remote()
        val store = InMemoryStrengthStore()
        val vm = StrengthViewModel(account, support(remote, store))
        vm.startTemplate(push)
        showEditor(vm)

        compose.onNodeWithTag("strength_exercise_0_title").assertTextContains("杠铃卧推")
        compose.onNodeWithTag("strength_progress").assertTextContains("已完成 0/4 组")
        compose.onNodeWithTag("strength_set_0_0_warmup").assertIsOn()
        compose.onNodeWithTag("strength_set_0_0_done").performClick()
        compose.onNodeWithTag("strength_set_0_1_done").performScrollTo().performClick()
        compose.onNodeWithTag("strength_set_0_1_done").assertIsOn()
        compose.onNodeWithTag("strength_set_0_2_done").assertIsOff()
        compose.onNodeWithTag("strength_progress").assertTextContains("已完成 2/4 组")
        // TalkBack steps the number by 2.5 kg, the same as a drag.
        val weightCell = compose.onNodeWithTag("strength_set_0_1_weight").performScrollTo().fetchSemanticsNode()
        compose.runOnIdle { weightCell.config[SemanticsActions.CustomActions].first { it.label.startsWith("增加") }.action() }
        compose.onNodeWithTag("strength_set_0_1_weight_input").assertTextContains("62.5")
        compose.onNodeWithTag("strength_effort_plus").performScrollTo().performClick()
        compose.onNodeWithTag("strength_effort_value").assertTextContains("5 · 吃力")

        vm.editorActions.onFinish()
        compose.waitForIdle()

        assertEquals(1, vm.saved.value)
        val sent = remote.sent.single().second
        assertEquals("推日", sent.title)
        assertEquals(5, sent.perceivedEffort)
        assertEquals(
            listOf(StrengthExerciseDraft("杠铃卧推", StrengthMeasure.WEIGHT_REPS, listOf(StrengthSetDraft(40.0, 10, isWarmup = true), StrengthSetDraft(62.5, 8)))),
            sent.exercises,
        )
        assertEquals(UploadStatus.UPLOADED, store.queue(account).single().status)
        assertNull("the finished workout leaves no session behind", vm.state.value.editor)
        assertEquals("ticked sets become 上次 at once", "2 组", "${store.lastPerformance(account)[benchId]?.sets?.size} 组")
    }

    @Test
    fun aLongPressThenDragStepsTheWeight() {
        val vm = StrengthViewModel(account, support(remote()))
        vm.startTemplate(push)
        showEditor(vm)
        compose.onNodeWithTag("strength_set_0_1_weight").performScrollTo().performTouchInput {
            down(center)
            advanceEventTime(SCRUB_HOLD_MS + 100)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -height * 1.2f))
            up()
        }
        compose.waitForIdle()
        val weight = vm.state.value.editor!!.exercises[0].sets[1].weight.toDouble()
        assertTrue("dragging up raises the weight (was 60, now $weight)", weight > 60.0)
    }

    @Test
    fun aQuickSwipeIsLeftToTheScrollAndDoesNotChangeTheNumber() {
        val vm = StrengthViewModel(account, support(remote()))
        vm.startTemplate(push)
        showEditor(vm)
        compose.onNodeWithTag("strength_set_0_1_weight").performScrollTo().performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -height * 2f))
            up()
        }
        compose.waitForIdle()
        assertEquals("60", vm.state.value.editor!!.exercises[0].sets[1].weight)
    }

    @Test
    fun lastTimeIsShownAndFillsAnEmptyExercise() {
        val vm = StrengthViewModel(account, support(remote()))
        vm.startBlank()
        showEditor(vm)
        compose.onNodeWithTag("strength_exercise_0_name").performTextInput("杠铃卧推")
        compose.onNodeWithText("57.5 kg × 8", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("strength_exercise_0_fill_last").performClick()
        val sets = vm.state.value.editor!!.exercises[0].sets
        assertEquals(List(2) { SetInput(weight = "57.5", reps = "8") }, sets)
        compose.onNodeWithTag("strength_exercise_0_fill_last").assertDoesNotExist()
    }

    @Test
    fun theWorkoutInProgressSurvivesANewViewModelAndIsSavedOnce() {
        val remote = remote()
        val store = InMemoryStrengthStore()
        val sessions = InMemoryStrengthSessionStore()
        val first = StrengthViewModel(account, support(remote, store, sessions))
        first.startTemplate(push)
        first.editorActions.onToggleDone(0, 1)
        // As after the process was killed: a fresh view model reads the session from disk.
        val second = StrengthViewModel(account, support(remote, store, sessions))
        compose.waitForIdle()
        val restored = second.state.value.editor
        assertEquals(first.state.value.editor, restored)
        assertEquals("训练进行中 · 已完成 1/4 组", strengthSummaryText(second.state.value))

        compose.setContent {
            val state by second.state.collectAsState()
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                StrengthScreen(state = state, isOnline = true, actions = StrengthListActions(), nowMs = System.currentTimeMillis())
            }
        }
        compose.onNodeWithText("训练进行中").assertIsDisplayed()
        compose.onNodeWithTag("strength_session_progress").assertTextContains("推日 · 已完成 1/4 组")

        second.editorActions.onFinish()
        second.editorActions.onFinish()
        compose.waitForIdle()
        assertEquals(1, remote.sent.size)
        assertEquals(restored!!.idempotencyKey, remote.sent.single().second.idempotencyKey)
        assertNull(sessions.load(account))
    }

    @Test
    fun startingAnotherWorkoutAsksBeforeDroppingTheOneInProgress() {
        val vm = StrengthViewModel(account, support(remote()))
        vm.startTemplate(push)
        vm.editorActions.onToggleDone(0, 0)
        var started: StrengthTemplate? = null
        var continued = false
        compose.setContent {
            val state by vm.state.collectAsState()
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                StrengthScreen(
                    state = state,
                    isOnline = true,
                    actions = StrengthListActions(onStartTemplate = { started = it }, onContinue = { continued = true }),
                )
            }
        }
        compose.onNodeWithTag("strength_template_${push.id}").performScrollTo().performClick()
        compose.onNodeWithText("开始新训练？").assertIsDisplayed()
        compose.onNodeWithText("继续进行中的").performClick()
        assertTrue(continued)
        assertNull(started)
        compose.onNodeWithTag("strength_template_${push.id}").performScrollTo().performClick()
        compose.onNodeWithTag("strength_replace_confirm").performClick()
        assertEquals(push, started)
    }

    @Test
    fun offlineTheCachedTemplatesStillStartAWorkout() {
        val store = InMemoryStrengthStore().apply { saveTemplates(account, listOf(push)) }
        val vm = StrengthViewModel(account, support(FakeStrengthRemote(), store, online = { false }))
        compose.waitForIdle()
        assertEquals(listOf(push), vm.state.value.templates)
    }

    @Test
    fun anOlderServerHidesTemplatesWithoutAnError() {
        val remote = remote().apply { templatesError = CompanionApiException.NotFound() }
        val vm = StrengthViewModel(account, support(remote))
        compose.waitForIdle()
        assertFalse(vm.state.value.templatesSupported)
        assertTrue(vm.state.value.templates.isEmpty())
    }

    @Test
    fun detailSavesAsTemplateOverwritesASameNamedOneAndDeletes() {
        val remote = remote().apply { details[detail.id] = detail }
        val vm = StrengthViewModel(account, support(remote))
        vm.openDetail(detail.id)
        compose.setContent {
            val state by vm.state.collectAsState()
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                StrengthDetailScreen(state.detail, isOnline = true, onRetry = {}, onConfirmDelete = vm::deleteWorkout, onCancelDelete = vm::cancelDeleteWorkout)
            }
        }
        compose.onNodeWithTag("strength_detail_exercise_0_record").assertTextContains("新纪录")
        compose.onNodeWithTag("strength_detail_totals").assertIsDisplayed()

        vm.openTemplateSheet()
        assertEquals("推日", vm.state.value.templateSheet?.name)
        vm.saveTemplate()
        compose.waitForIdle()
        val sheet = vm.state.value.templateSheet!!
        assertEquals(push.id, sheet.overwriteId)
        vm.saveTemplate()
        compose.waitForIdle()
        assertNull(vm.state.value.templateSheet)
        assertEquals("已覆盖模板「推日」", vm.state.value.message)
        assertEquals(listOf(true, false), remote.templates.single().exercises.single().sets.map { it.isWarmup })

        vm.requestDeleteWorkout()
        compose.onNodeWithTag("strength_detail_delete_confirm").performClick()
        compose.waitForIdle()
        assertEquals(listOf(detail.id), remote.deletedWorkouts)
        assertEquals(1, vm.deleted.value)
    }

    // --- synthetic renders -------------------------------------------------------------------

    private val detail = StrengthWorkoutDetail(
        id = "00000000-0000-4000-8000-0000000000d1",
        title = "推日",
        workoutDate = today.minusDays(2),
        perceivedEffort = 7,
        workingSetCount = 1,
        volumeKg = 480.0,
        exercises = listOf(
            StrengthDetailExercise(
                benchId,
                "杠铃卧推",
                StrengthMeasure.WEIGHT_REPS,
                listOf(StrengthDetailSet(40.0, 10, null, true, null), StrengthDetailSet(60.0, 8, null, false, 76.0)),
                newRecords = listOf("best_e1rm_kg"),
            ),
        ),
    )

    private fun inProgress(): StrengthUiState {
        var editor = StrengthEditor.fromTemplate(today, "00000001-0000-4000-8000-000000000000", push)
        editor = StrengthEditor.toggleDone(editor, 0, 0)
        editor = StrengthEditor.toggleDone(editor, 0, 1)
        editor = StrengthEditor.addExercise(editor)
        editor = StrengthEditor.setName(editor, 2, "坐姿划船", library)
        editor = StrengthEditor.updateSet(editor, 2, 0, SetInput(weight = "52.5", reps = "10"))
        editor = StrengthEditor.setEffort(editor, 7)
        return StrengthUiState(
            library = library,
            editor = editor,
            lastPerformance = mapOf(benchId to StrengthLastPerformance(today.minusDays(2).toString(), listOf(StrengthSetDraft(57.5, 8)))),
        )
    }

    private fun listState(withSession: Boolean = true): StrengthUiState {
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
            editor = if (withSession) inProgress().editor else null,
            editorUpdatedAtMs = System.currentTimeMillis(),
            templates = listOf(push, push.copy(id = "x", name = "拉日"), push.copy(id = "y", name = "腿日")),
            month = StrengthPeriodTotals(6, 84, 21_400.0),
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
    private fun List(state: StrengthUiState, online: Boolean = true) =
        StrengthScreen(state, isOnline = online, actions = StrengthListActions(), nowMs = System.currentTimeMillis())

    @Composable
    private fun Editor(state: StrengthUiState) = StrengthEditorScreen(state, today, StrengthEditorActions())

    @Composable
    private fun Detail() = StrengthDetailScreen(
        StrengthDetailState(id = detail.id, content = Loadable.Content(detail)),
        isOnline = true,
        onRetry = {},
        onConfirmDelete = {},
        onCancelDelete = {},
    )

    @Test
    fun listLight() = capture("list_light") { List(listState()) }

    @Test
    fun listDark() = capture("list_dark", dark = true) { List(listState()) }

    @Test
    fun listNoTemplatesOffline() = capture("list_offline") {
        List(StrengthUiState(recent = Loadable.Error("离线中，连网后显示最近训练")), online = false)
    }

    @Test
    fun weightedDurationWithLargeText() = capture("weighted_duration", fontScale = 1.4f) {
        val plank = push.exercises.last().copy(sets = listOf(StrengthSetDraft(12.5, durationSeconds = 60)))
        val editor = StrengthEditor.fromTemplate(today, "weighted", push.copy(exercises = listOf(plank)))
        Editor(StrengthUiState(editor = editor))
    }

    @Test
    fun editorLight() = capture("editor_light") { Editor(inProgress()) }

    @Test
    fun editorDark() = capture("editor_dark", dark = true) { Editor(inProgress()) }

    @Test
    fun editorBlankWithSuggestions() = capture("editor_blank") {
        Editor(StrengthUiState(library = library, editor = StrengthEditor.new(today, "k")))
    }

    @Test
    fun detailLight() = capture("detail_light") { Detail() }

    @Test
    fun detailDark() = capture("detail_dark", dark = true) { Detail() }

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun editorNarrowDoubleFont() = capture("editor_320_200", fontScale = 2f) { Editor(inProgress()) }

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun listNarrowDoubleFont() = capture("list_320_200", fontScale = 2f) { List(listState()) }

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun narrowRowsGainSteppers() {
        val vm = StrengthViewModel(account, support(remote()))
        vm.startTemplate(push)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                val state by vm.state.collectAsState()
                RunNoteTheme(darkTheme = false, reduceMotion = true) {
                    StrengthEditorScreen(state = state, today = today, actions = vm.editorActions)
                }
            }
        }
        compose.onNodeWithTag("strength_set_0_1_reps_plus").performScrollTo().performClick()
        assertEquals("9", vm.state.value.editor!!.exercises[0].sets[1].reps)
        compose.onNodeWithTag("strength_date_next").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun restoredRouteWaitsForTheSessionBeforeCreatingOrClearingAnEditor() {
        val sessions = InMemoryStrengthSessionStore()
        val old = inProgress().editor!!
        sessions.save(StrengthSessionSnapshot.of(account, old, 1, 2))
        val jobs = ArrayDeque<Runnable>()
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                jobs.addLast(block)
            }
        }
        val vm = StrengthViewModel(account, support(remote(), sessions = sessions, io = dispatcher))
        vm.onEditorOpened()
        vm.persistNow()
        assertEquals(SessionLoad.LOADING, vm.state.value.sessionLoad)
        while (jobs.isNotEmpty()) jobs.removeFirst().run()
        compose.waitForIdle()
        vm.persistNow()
        assertEquals(old, vm.state.value.editor)
        assertEquals(old, sessions.load(account)?.toEditor())
    }

    @Test
    fun failedReadBlocksBlankWritesUntilRetryRestoresTheDraft() {
        val disk = InMemoryStrengthSessionStore()
        val old = inProgress().editor!!
        disk.save(StrengthSessionSnapshot.of(account, old, 1, 2))
        var fail = true
        val sessions = object : StrengthSessionStore by disk {
            override fun load(accountKey: String): StrengthSessionSnapshot? {
                if (fail) throw java.io.IOException()
                return disk.load(accountKey)
            }
        }
        val vm = StrengthViewModel(account, support(remote(), sessions = sessions))
        vm.onEditorOpened()
        vm.startBlank()
        vm.persistNow()
        assertEquals(SessionLoad.FAILED, vm.state.value.sessionLoad)
        assertEquals(old, disk.load(account)?.toEditor())
        fail = false
        vm.editorActions.onRetrySession()
        assertEquals(old, vm.state.value.editor)
        vm.onEditorOpened()
        vm.persistNow()
        assertEquals(old, disk.load(account)?.toEditor())
    }

    @Test
    fun weightedPlankKeepsItsLoadFromTemplateAndFromLastTime() {
        val plan = StrengthSetDraft(weightKg = 12.5, durationSeconds = 60)
        val template = push.copy(exercises = listOf(push.exercises.last().copy(sets = listOf(plan))))
        val remote = remote().apply {
            last[plankId] = StrengthLastPerformance(today.minusDays(1).toString(), listOf(plan))
        }
        val vm = StrengthViewModel(account, support(remote))
        vm.startTemplate(template)
        showEditor(vm)
        compose.onNodeWithTag("strength_set_0_0_weight_input").assertTextContains("12.5")
        compose.onNodeWithTag("strength_set_0_0_duration_input").assertTextContains("60")
        compose.onNodeWithTag("strength_set_0_0_weight_input").performTextClearance()
        compose.onNodeWithTag("strength_set_0_0_weight_input").performTextInput("12.5")
        compose.waitForIdle()
        vm.editorActions.onToggleDone(0, 0)
        vm.editorActions.onFinish()
        assertEquals(plan, remote.sent.single().second.exercises.single().sets.single())
        vm.startBlank()
        vm.editorActions.onName(0, "平板支撑")
        vm.editorActions.onFillFromLast(0)
        assertEquals(SetInput(weight = "12.5", duration = "60"), vm.state.value.editor!!.exercises.single().sets.single())
    }

    @Test
    fun deletingTheOnlyWorkoutClearsTheCachedSetsAndAllowsAnotherLookup() {
        val remote = remote().apply {
            details[detail.id] = detail
            last[benchId] = StrengthLastPerformance(detail.workoutDate.toString(), listOf(StrengthSetDraft(60.0, 8)))
        }
        val store = InMemoryStrengthStore()
        val vm = StrengthViewModel(account, support(remote, store))
        vm.startTemplate(push)
        assertTrue(benchId in store.lastPerformance(account))
        vm.discardSession()
        vm.openDetail(detail.id)
        vm.requestDeleteWorkout()
        remote.last.clear()
        vm.deleteWorkout()
        compose.waitForIdle()
        assertEquals(1, vm.deleted.value)
        assertFalse(benchId in store.lastPerformance(account))
        vm.startBlank()
        vm.editorActions.onName(0, "杠铃卧推")
        vm.editorActions.onFillFromLast(0)
        assertTrue(vm.state.value.editor!!.exercises.single().setsBlank)
        assertEquals(2, remote.lastRequests.count { it == benchId })
    }

    @Test
    fun aLateDeleteDoesNotClearOrPopAnotherWorkout() {
        val gate = CompletableDeferred<Unit>()
        val server = remote().apply {
            details[detail.id] = detail
            details["B"] = detail.copy(id = "B")
        }
        val remote = object : StrengthRemote by server {
            override suspend fun deleteStrengthWorkout(accountKey: String, id: String) {
                gate.await()
                server.deleteStrengthWorkout(accountKey, id)
            }
        }
        val vm = StrengthViewModel(account, support(remote))
        vm.openDetail(detail.id)
        vm.requestDeleteWorkout()
        vm.deleteWorkout()
        vm.openDetail("B")
        gate.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf(detail.id), server.deletedWorkouts)
        assertEquals("B", vm.state.value.detail.id)
        assertEquals(0, vm.deleted.value)
    }

    @Test
    fun aLateNameConflictCannotReopenTheSheetOnAnotherWorkout() {
        val gate = CompletableDeferred<Unit>()
        val server = remote().apply {
            details[detail.id] = detail
            details["B"] = detail.copy(id = "B", title = "腿日")
        }
        val remote = object : StrengthRemote by server {
            override suspend fun createStrengthTemplate(
                accountKey: String,
                name: String,
                exercises: List<StrengthTemplateExercise>,
            ): StrengthTemplate {
                gate.await()
                return server.createStrengthTemplate(accountKey, name, exercises)
            }
        }
        val vm = StrengthViewModel(account, support(remote))
        vm.openDetail(detail.id)
        vm.openTemplateSheet()
        vm.saveTemplate()
        vm.dismissTemplateSheet()
        vm.openDetail("B")
        gate.complete(Unit)
        compose.waitForIdle()
        assertEquals("B", vm.state.value.detail.id)
        assertNull(vm.state.value.templateSheet)
    }

    @Test
    fun removingAnExerciseWithCompletedSetsRequiresConfirmation() {
        val vm = StrengthViewModel(account, support(remote()))
        vm.startTemplate(push)
        showEditor(vm)
        compose.onNodeWithTag("strength_set_0_0_done").performClick()
        compose.onNodeWithTag("strength_set_0_1_done").performClick()
        fun requestRemoval() {
            compose.onNodeWithTag("strength_exercise_0_more").performClick()
            compose.onNodeWithTag("strength_exercise_0_remove").performClick()
        }
        requestRemoval()
        compose.onNodeWithText("取消").performClick()
        assertEquals(2, vm.state.value.editor!!.doneSets)
        requestRemoval()
        compose.onNodeWithTag("strength_exercise_remove_confirm").performClick()
        assertEquals("平板支撑", vm.state.value.editor!!.exercises.single().name)
    }

    @Test
    fun offlineRefreshHidesTheMonthAndReconnectFetchesNewTotals() {
        var online = true
        val remote = remote()
        val vm = StrengthViewModel(account, support(remote, online = { online }))
        assertEquals(6, vm.state.value.month?.workoutCount)
        online = false
        vm.refresh()
        assertFalse(vm.state.value.isOnline)
        assertNull(vm.state.value.month)
        remote.totals = StrengthPeriodTotals(7, 88, 22000.0)
        online = true
        vm.refresh()
        assertEquals(7, vm.state.value.month?.workoutCount)
    }

    @Test
    fun atCapacityOnlyAnExistingNameOffersOverwrite() {
        val server = remote().apply {
            details[detail.id] = detail
            for (i in 1..49) templates.add(push.copy(id = "t$i", name = "other$i"))
        }
        val vm = StrengthViewModel(account, support(server))
        vm.openDetail(detail.id)
        vm.openTemplateSheet()
        vm.onTemplateName("全新")
        vm.saveTemplate()
        assertNull(vm.state.value.templateSheet?.overwriteId)
        assertTrue(vm.state.value.templateSheet!!.error!!.contains("50"))
        vm.onTemplateName(push.name)
        vm.saveTemplate()
        assertEquals(push.id, vm.state.value.templateSheet?.overwriteId)
        vm.saveTemplate()
        assertNull(vm.state.value.templateSheet)
        assertEquals(50, server.templates.size)
        assertEquals(1, server.templates.first().exercises.size)
    }

    @Test
    fun pendingDetailReflectsAnUploadWhileItIsOpen() {
        var online = false
        var opened: String? = null
        val vm = StrengthViewModel(account, support(remote(), online = { online }))
        vm.startTemplate(push)
        vm.editorActions.onToggleDone(0, 1)
        vm.editorActions.onFinish()
        val key = vm.state.value.queue.waiting.single().idempotencyKey
        compose.setContent {
            val state by vm.state.collectAsState()
            RunNoteTheme(darkTheme = false, reduceMotion = true) {
                StrengthPendingScreen(state.queue.items.firstOrNull { it.idempotencyKey == key }) { opened = it }
            }
        }
        compose.onNodeWithText("尚未上传，以下为本机记录").assertIsDisplayed()
        online = true
        vm.refresh()
        compose.waitForIdle()
        assertEquals(UploadStatus.UPLOADED, vm.state.value.queue.items.single().status)
        compose.onNodeWithText("尚未上传，以下为本机记录").assertDoesNotExist()
        compose.onNodeWithText("查看训练").performClick()
        assertEquals("w-1", opened)
    }
}
