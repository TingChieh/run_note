package com.tingchieh.runnote.healthsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Privacy boundaries for the daily screen (item 272 P1):
 * - the upload and journal code never reads or writes Health Connect itself, never runs in the
 *   background, and never logs; Health Connect values reach it only as the explicit daily aggregate;
 * - wellbeing (including medicines, doses and stock, item 272 P2A, and side effects, P2B) and
 *   cloud-health code is reachable only from the owner-only daily screen and its wiring, so it cannot
 *   drift into sharing, showcase, together or AI features.
 */
class OwnerHealthBoundaryTest {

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

    private val main by lazy { File(appDir(), "src/main/java/com/tingchieh/runnote") }

    private fun sources(vararg dirs: String) = dirs.flatMap { dir ->
        File(main, dir).walkTopDown().filter { it.extension == "kt" }.toList()
    }

    @Test
    fun uploadAndJournalCodeCannotTouchHealthConnectBackgroundWorkOrLogs() {
        val files = sources("healthsync", "wellbeing", "ui/daily", "ui/medications", "ui/trends", "ui/report")
        assertTrue(files.size >= 14)
        val forbidden = listOf(
            "HealthConnectClient", "insertRecords", "updateRecords", "deleteRecords", "readRecords",
            "ExerciseRoute", "WorkManager", "androidx.work", "AlarmManager", "JobScheduler",
            "SharedPreferences", "FileOutputStream", "android.util.Log", "println(",
            "printStackTrace", "Timber", "androidx.datastore", "androidx.room", "openFileOutput",
        )
        for (file in files) {
            val text = file.readText()
            for (token in forbidden) {
                assertTrue("${file.name} must not reference $token", !text.contains(token))
            }
        }
    }

    @Test
    fun wellbeingMedicationsAndCloudHealthAreOnlyReachableFromTheDailyScreen() {
        val owned = listOf(
            "runnote.wellbeing", "runnote.healthsync", "runnote.ui.daily", "runnote.ui.medications",
            "runnote.ui.trends", "runnote.ui.report", "WellbeingRemote", "HealthSyncRemote", "MedicationRemote",
        )
        val allowed = setOf(
            "data/AuthorizedCompanionRepository.kt",
            "data/OwnerHealthRemote.kt",
            "cache/PrivateHealthLocalStore.kt",
            "RunNoteApplication.kt",
            "MainActivity.kt",
            "ui/RunNoteApp.kt",
            "ui/screens/CompanionShell.kt",
        )
        val ownDirs = listOf("wellbeing/", "healthsync/", "ui/daily/", "ui/medications/", "ui/trends/", "ui/report/")
        val referencing = main.walkTopDown()
            .filter { it.extension == "kt" }
            .map { it.relativeTo(main).invariantSeparatorsPath to it.readText() }
            .filter { (path, _) -> ownDirs.none(path::startsWith) }
            .filter { (_, text) -> owned.any(text::contains) }
            .map { it.first }
            .toSet()
        assertEquals(allowed, referencing)
    }

    /**
     * Side effects and their names (P2B) are written only by the medications screen through the
     * owner repository: nothing else names their types or routes, and the screen keeps them in memory.
     */
    @Test
    fun sideEffectsStayInsideTheMedicationsScreenAndItsOwnerWiring() {
        val tokens = listOf("SymptomPayload", "SymptomName", "createSymptom", "deleteSymptom", "/symptoms", "symptom-names")
        val allowedDirs = listOf("wellbeing/", "ui/medications/")
        val allowedFiles = setOf("data/AuthorizedCompanionRepository.kt", "data/OwnerHealthRemote.kt")
        val referencing = main.walkTopDown()
            .filter { it.extension == "kt" }
            .map { it.relativeTo(main).invariantSeparatorsPath to it.readText() }
            .filter { (path, text) -> allowedDirs.none(path::startsWith) && tokens.any(text::contains) }
            .map { it.first }
            .toSet()
        assertEquals(allowedFiles, referencing)

        val screen = sources("ui/medications").joinToString("\n") { it.readText() }
        // Side-effect names never go into saved instance state: they live only in the view model's memory.
        assertTrue(!Regex("rememberSaveable[^\\n]*(effects|symptom|otherEffect)", RegexOption.IGNORE_CASE).containsMatchIn(screen))
    }

    /**
     * Trends (P3A) stay owner-only through WellbeingRemote: no MedicationRemote writes, no running
     * CompanionRepository, no saved instance state for private trends or side effects.
     */
    @Test
    fun trendsStayIsolatedFromPublicAndPersistentState() {
        val trendsSources = sources("ui/trends")
        assertTrue(trendsSources.size >= 4)
        val combined = trendsSources.joinToString("\n") { it.readText() }
        val forbidden = listOf("MedicationRemote", "CompanionRepository", "rememberSaveable", "PrivateHealthLocalStore", "WellbeingDraft")
        for (token in forbidden) {
            assertTrue("ui/trends must not reference $token", !combined.contains(token))
        }
    }

    /**
     * Report & CSV export (P3B) stay owner-only through WellbeingRemote: no MedicationRemote writes,
     * no CompanionRepository, no saved instance state or persistent storage outside app cache.
     */
    @Test
    fun reportAndCsvStayIsolatedFromPublicAndPersistentState() {
        val reportSources = sources("ui/report")
        assertTrue(reportSources.size >= 4)
        val combined = reportSources.joinToString("\n") { it.readText() }
        val forbidden = listOf(
            "MedicationRemote",
            "CompanionRepository",
            "rememberSaveable",
            "PrivateHealthLocalStore",
            "WellbeingDraft",
            "getExternalStorage",
        )
        for (token in forbidden) {
            assertTrue("ui/report must not reference $token", !combined.contains(token))
        }
    }
}
