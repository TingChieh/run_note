package com.tingchieh.runnote.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.tingchieh.runnote.data.FootprintMode
import com.tingchieh.runnote.map.BasemapStatus
import com.tingchieh.runnote.map.LocalMapRendererMode
import com.tingchieh.runnote.map.MapRendererMode
import com.tingchieh.runnote.ui.companion.FootprintScope
import com.tingchieh.runnote.ui.companion.FootprintsContentState
import com.tingchieh.runnote.ui.companion.FootprintsUiState
import com.tingchieh.runnote.ui.footprints.FootprintsViewState
import com.tingchieh.runnote.ui.footprints.footprintCollection
import com.tingchieh.runnote.ui.footprints.footprintState
import com.tingchieh.runnote.ui.screens.FootprintsScreen
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Synthetic-data renders for Slice 6 (足迹), written to `build/outputs/compose-screenshots/slice6/`
 * for review. Robolectric software renders with the local canvas map: no MapLibre tiles, not device
 * screenshots and not checked-in baselines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class Slice6FootprintsScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/outputs/compose-screenshots/slice6").apply { mkdirs() }

    private fun capture(
        name: String,
        state: FootprintsUiState = footprintState(),
        dark: Boolean = false,
        fontScale: Float = 1f,
        expanded: Boolean = false,
        basemap: BasemapStatus = BasemapStatus.Ready,
        isOffline: Boolean = false,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalMapRendererMode provides MapRendererMode.LocalCanvasFallback,
            ) {
                RunNoteTheme(darkTheme = dark, reduceMotion = true) {
                    FootprintsScreen(
                        state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                        initialMapBasemapStatus = basemap,
                        viewState = FootprintsViewState().apply { sheetExpanded = expanded },
                        isOffline = isOffline,
                    )
                }
            }
        }
        compose.waitForIdle()
        var bitmap: Bitmap? = null
        compose.runOnUiThread {
            val root = compose.activity.window.decorView
            bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                .also { root.draw(Canvas(it)) }
        }
        val file = File(outDir, "$name.png")
        FileOutputStream(file).use { requireNotNull(bitmap).compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    private val heat = footprintState(
        content = FootprintsContentState.Content(
            footprintCollection(FootprintMode.HEATMAP),
            generatedAt = "2026-10-20T00:00:00Z",
        ),
        mode = FootprintMode.HEATMAP,
    )

    @Test
    fun tracksPeekLight() = capture("tracks_peek_light")

    @Test
    fun tracksPeekDark() = capture("tracks_peek_dark", dark = true)

    @Test
    fun tracksExpandedLight() = capture("tracks_expanded_light", expanded = true)

    @Test
    fun heatPeekLight() = capture("heat_peek_light", state = heat)

    @Test
    fun heatExpandedDark() = capture("heat_expanded_dark", state = heat, expanded = true, dark = true)

    @Test
    fun tracksDoubleFont() = capture("tracks_year_200", state = footprintState(scope = FootprintScope.Year(2026)), fontScale = 2f)

    @Test
    fun tracksExpandedDoubleFont() = capture("tracks_expanded_200", fontScale = 2f, expanded = true)

    @Test
    fun empty() = capture(
        "empty",
        state = footprintState(content = FootprintsContentState.Content(footprintCollection(empty = true))),
    )

    @Test
    fun offline() = capture(
        "offline_stats_only",
        state = footprintState(content = FootprintsContentState.Content(footprintCollection().toMetadataOnly())),
        isOffline = true,
    )

    @Test
    fun snapshotFailure() = capture(
        "snapshot_failed",
        state = footprintState(content = FootprintsContentState.Error("全部足迹快照生成失败，可重试或切换单个年份查看。")),
    )

    @Test
    fun snapshotPending() = capture(
        "snapshot_pending",
        state = footprintState(content = FootprintsContentState.PendingSnapshot("正在生成全部足迹快照，请稍后点击刷新查看。")),
    )

    @Test
    fun basemapFallbackAndPolar() = capture(
        "basemap_fallback_polar",
        state = footprintState(
            content = FootprintsContentState.Content(
                footprintCollection(FootprintMode.HEATMAP, unsupportedSegmentCount = 2),
            ),
            mode = FootprintMode.HEATMAP,
        ),
        basemap = BasemapStatus.Failed,
    )
}
