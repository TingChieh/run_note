package com.tingchieh.runnote.theme

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Enforces the RunNote Android design-token, Material You isolation, and privacy-logging invariants:
 * - No hardcoded Color(0x...) literals outside ui/theme/generated/
 * - No hardcoded raw .dp or .sp literals inside ui/ (outside ui/theme/generated/)
 * - dynamicLightColorScheme / dynamicDarkColorScheme only allowed in ui/theme/RunNoteTheme.kt
 * - Map drawing code (map/) never reads dynamic MaterialTheme.colorScheme
 * - No android.util.Log or println calls leaking tokens, coordinates, or personal data
 */
class UiTokenPolicyTest {

    private fun mainSourceRoot(): File {
        val repoProp = System.getProperty("runnote.repoRoot")
        if (!repoProp.isNullOrBlank()) {
            val candidate = File(repoProp, "android-native/app/src/main/java/com/tingchieh/runnote")
            if (candidate.isDirectory) return candidate
        }
        var cur = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(6) {
            val direct = File(cur, "app/src/main/java/com/tingchieh/runnote")
            if (direct.isDirectory) return direct
            val nested = File(cur, "android-native/app/src/main/java/com/tingchieh/runnote")
            if (nested.isDirectory) return nested
            cur = cur.parentFile ?: return@repeat
        }
        error("Could not locate android-native main Kotlin source directory")
    }

    @Test
    fun noHardcodedColorsOrRawDpSpLiteralsInUiSources() {
        val root = mainSourceRoot()
        val uiDir = File(root, "ui")
        val generatedDir = File(uiDir, "theme/generated").canonicalFile
        val colorHexRegex = Regex("""Color\(\s*0x[0-9A-Fa-f]+""")
        val rawDpSpRegex = Regex("""\b\d+(?:\.\d+)?\.(?:dp|sp)\b""")
        val violations = mutableListOf<String>()

        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { !it.canonicalFile.startsWith(generatedDir) }
            .forEach { file ->
                val rel = file.relativeTo(root).path
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if (colorHexRegex.containsMatchIn(line)) {
                        violations.add("$rel:${idx + 1} contains hardcoded Color(0x...): $trimmed")
                    }
                    if (file.canonicalFile.startsWith(uiDir.canonicalFile) && rawDpSpRegex.containsMatchIn(line)) {
                        violations.add("$rel:${idx + 1} contains raw .dp/.sp literal: $trimmed")
                    }
                }
            }

        assertTrue(
            "Found design-token policy violations:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun dynamicColorApisRestrictedToRunNoteTheme() {
        val root = mainSourceRoot()
        val allowedFile = File(root, "ui/theme/RunNoteTheme.kt").canonicalFile
        val dynamicApiRegex = Regex("""\b(?:dynamicLightColorScheme|dynamicDarkColorScheme)\b""")
        val violations = mutableListOf<String>()

        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.canonicalFile != allowedFile }
            .forEach { file ->
                val rel = file.relativeTo(root).path
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if (dynamicApiRegex.containsMatchIn(line)) {
                        violations.add("$rel:${idx + 1} uses dynamic color API outside RunNoteTheme.kt: $trimmed")
                    }
                }
            }

        assertTrue(
            "Dynamic color extraction APIs must only appear in ui/theme/RunNoteTheme.kt:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun mapDrawingCodeDoesNotReadDynamicMaterialThemeColorScheme() {
        val root = mainSourceRoot()
        val mapDir = File(root, "map")
        val violations = mutableListOf<String>()

        mapDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(root).path
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if ("MaterialTheme.colorScheme" in line) {
                        violations.add("$rel:${idx + 1} reads MaterialTheme.colorScheme in map drawing code: $trimmed")
                    }
                }
            }

        assertTrue(
            "Map drawing code must read RunNoteTheme.fixed instead of dynamic MaterialTheme.colorScheme:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun noSensitiveDebugLoggingInMainSources() {
        val root = mainSourceRoot()
        val forbiddenLogRegex = Regex("""\b(?:Log\.[dvie]|println\s*\()""")
        val violations = mutableListOf<String>()

        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val rel = file.relativeTo(root).path
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                    if (forbiddenLogRegex.containsMatchIn(line)) {
                        violations.add("$rel:${idx + 1} contains forbidden log/println call: $trimmed")
                    }
                }
            }

        assertTrue(
            "Found forbidden logging calls in main sources:\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }
}
