package com.tingchieh.runnote.healthsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Privacy boundaries for the daily screen (item 272 P1):
 * - the upload and journal code never reads or writes Health Connect itself, never runs in the
 *   background, and never logs; Health Connect values reach it only as the explicit daily aggregate;
 * - wellbeing (including medicines, doses and stock, item 272 P2A) and cloud-health code is reachable
 *   only from the owner-only daily screen and its wiring, so it cannot drift into sharing, showcase,
 *   together or AI features.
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
        val files = sources("healthsync", "wellbeing", "ui/daily", "ui/medications")
        assertTrue(files.size >= 8)
        val forbidden = listOf(
            "HealthConnectClient", "insertRecords", "updateRecords", "deleteRecords", "readRecords",
            "ExerciseRoute", "WorkManager", "androidx.work", "AlarmManager", "JobScheduler",
            "SharedPreferences", "FileOutputStream", "android.util.Log", "println(",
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
            "WellbeingRemote", "HealthSyncRemote", "MedicationRemote",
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
        val ownDirs = listOf("wellbeing/", "healthsync/", "ui/daily/", "ui/medications/")
        val referencing = main.walkTopDown()
            .filter { it.extension == "kt" }
            .map { it.relativeTo(main).invariantSeparatorsPath to it.readText() }
            .filter { (path, _) -> ownDirs.none(path::startsWith) }
            .filter { (_, text) -> owned.any(text::contains) }
            .map { it.first }
            .toSet()
        assertEquals(allowed, referencing)
    }
}
