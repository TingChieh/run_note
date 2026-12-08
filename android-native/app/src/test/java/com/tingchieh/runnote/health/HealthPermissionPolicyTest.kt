package com.tingchieh.runnote.health

import com.tingchieh.runnote.ui.health.HealthNotice
import com.tingchieh.runnote.ui.health.HealthRowState
import com.tingchieh.runnote.ui.health.HealthStateAction
import com.tingchieh.runnote.ui.health.HealthUiState
import com.tingchieh.runnote.ui.health.PermissionPrompt
import com.tingchieh.runnote.ui.health.notices
import com.tingchieh.runnote.ui.health.stateAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Health Connect boundaries from docs/108, checked against the sources that ship:
 * exactly the twelve approved READ permissions, no write, background or route access, and no
 * path from health code to storage or the network.
 */
class HealthPermissionPolicyTest {

    private fun appDir(): File {
        val repo = System.getProperty("runnote.repoRoot")
        if (!repo.isNullOrBlank()) File(repo, "android-native/app").takeIf { it.isDirectory }?.let { return it }
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            File(dir, "src/main/AndroidManifest.xml").takeIf { it.isFile }?.let { return dir }
            File(dir, "app/src/main/AndroidManifest.xml").takeIf { it.isFile }?.let { return File(dir, "app") }
            dir = dir.parentFile ?: return@repeat
        }
        error("android-native/app not found")
    }

    private val approved = setOf(
        "READ_STEPS", "READ_DISTANCE", "READ_ACTIVE_CALORIES_BURNED", "READ_HEART_RATE",
        "READ_RESTING_HEART_RATE", "READ_SLEEP", "READ_EXERCISE", "READ_HEART_RATE_VARIABILITY",
        "READ_OXYGEN_SATURATION", "READ_VO2_MAX", "READ_WEIGHT", "READ_BODY_FAT",
    ).mapTo(HashSet()) { "android.permission.health.$it" }

    @Test
    fun theAllowlistIsExactlyTheTwelveApprovedReadPermissions() {
        assertEquals(12, HealthMetric.entries.size)
        assertEquals(approved, HealthMetric.allPermissions)
    }

    @Test
    fun manifestDeclaresOnlyTheApprovedHealthPermissions() {
        val manifests = File(appDir(), "src").walkTopDown().filter { it.name == "AndroidManifest.xml" }.toList()
        val declared = manifests.flatMap { file ->
            Regex("""android:name="(android\.permission\.health\.[A-Z_0-9]+)"""").findAll(file.readText())
                .map { it.groupValues[1] }.toList()
        }.toSet()
        assertEquals(approved, declared)
        for (file in manifests) {
            val text = file.readText()
            for (forbidden in listOf("health.WRITE_", "READ_HEALTH_DATA_IN_BACKGROUND", "READ_EXERCISE_ROUTE", "READ_HEALTH_DATA_HISTORY")) {
                assertTrue("${file.path} must not mention $forbidden", !text.contains(forbidden))
            }
        }
    }

    @Test
    fun everyStateThatNeedsTheOwnerOffersOneAction() {
        assertEquals(HealthStateAction.RECHECK, HealthUiState.Unsupported.stateAction())
        assertEquals(HealthStateAction.INSTALL, HealthUiState.ProviderRequired.stateAction())
        assertEquals(HealthStateAction.RETRY, HealthUiState.Error("x").stateAction())
        assertEquals(HealthStateAction.REQUEST, HealthUiState.NeedsPermission(PermissionPrompt.FIRST_USE).stateAction())
        assertEquals(HealthStateAction.SETTINGS, HealthUiState.NeedsPermission(PermissionPrompt.DENIED).stateAction())
        assertEquals(HealthStateAction.SETTINGS, HealthUiState.NeedsPermission(PermissionPrompt.REVOKED).stateAction())
        assertNull(HealthUiState.Checking.stateAction())
    }

    @Test
    fun partialAccessEmptyDaysAndReadFailuresEachCarryTheirOwnAction() {
        fun ready(revoked: Boolean = false, vararg rows: Pair<HealthMetric, HealthRowState>) = HealthUiState.Ready(
            date = LocalDate.parse("2026-12-03"),
            canGoPrevious = true,
            canGoNext = false,
            rows = rows.toMap(),
            permissionsRevoked = revoked,
        )
        val value = HealthMetric.STEPS to HealthRowState.Value(HealthReading.Steps(1))
        val missing = HealthMetric.SLEEP to HealthRowState.NotAuthorized
        val failed = HealthMetric.WEIGHT to HealthRowState.Failed
        assertEquals(listOf(HealthNotice.NOT_AUTHORIZED), ready(false, value, missing).notices())
        // A revocation replaces the generic "not authorized" notice instead of stacking on it.
        assertEquals(listOf(HealthNotice.REVOKED), ready(true, value, missing).notices())
        assertEquals(listOf(HealthNotice.READ_FAILED), ready(false, value, failed).notices())
        assertEquals(listOf(HealthNotice.NO_DATA), ready(false, HealthMetric.STEPS to HealthRowState.NoData).notices())
        assertEquals(emptyList<HealthNotice>(), ready(false, value).notices())
    }

    @Test
    fun todayNeverStartsAPermissionRequest() {
        val main = File(appDir(), "src/main/java/com/tingchieh/runnote")
        val today = listOf("ui/screens/DashboardScreen.kt", "ui/companion/CompanionViewModels.kt")
        for (path in today) {
            val text = File(main, path).readText()
            for (token in listOf("PermissionController", "rememberHealthSystemActions", "requestPermissions")) {
                assertTrue("$path must not reference $token", !text.contains(token))
            }
        }
    }

    @Test
    fun healthCodeCannotReachStorageNetworkOrLogs() {
        val main = File(appDir(), "src/main/java/com/tingchieh/runnote")
        val sources = listOf(File(main, "health"), File(main, "ui/health")).flatMap { dir ->
            dir.walkTopDown().filter { it.extension == "kt" }.toList()
        }
        assertTrue(sources.size >= 5)
        val forbidden = listOf(
            "okhttp", "OkHttp", "CompanionApi", "CompanionRepository", ".cache.", "AccountCacheStore",
            "SharedPreferences", "DataStore", "FileOutputStream", "insertRecords", "updateRecords",
            "deleteRecords", "WorkManager", "ExerciseRoute", "android.util.Log",
        )
        for (file in sources) {
            val text = file.readText()
            for (token in forbidden) {
                assertTrue("${file.name} must not reference $token", !text.contains(token))
            }
        }
    }
}
