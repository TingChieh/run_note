package com.tingchieh.runnote.strength

import com.tingchieh.runnote.data.CompanionApiException
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** In-memory server for strength tests: records uploads and answers like `/api/v1/me/strength`. */
class FakeStrengthRemote(var library: List<StrengthExerciseOption> = emptyList()) : StrengthRemote {
    val sent = mutableListOf<Pair<String, StrengthWorkoutDraft>>()
    val failures = ArrayDeque<Exception>()
    var recent: List<StrengthWorkoutSummary> = emptyList()
    val templates = mutableListOf<StrengthTemplate>()
    /** Thrown by every template call, e.g. NotFound for a server older than Web 2.10.0. */
    var templatesError: Exception? = null
    val details = mutableMapOf<String, StrengthWorkoutDetail>()
    val last = mutableMapOf<String, StrengthLastPerformance>()
    val lastRequests = mutableListOf<String>()
    var totals: StrengthPeriodTotals? = null
    val deletedWorkouts = mutableListOf<String>()

    override suspend fun createStrengthWorkout(accountKey: String, draft: StrengthWorkoutDraft): StrengthUploadResult {
        sent += accountKey to draft
        failures.removeFirstOrNull()?.let { throw it }
        return StrengthUploadResult("w-${sent.size}", replayed = false)
    }

    override suspend fun listStrengthWorkouts(accountKey: String, limit: Int) = recent
    override suspend fun strengthExerciseLibrary(accountKey: String) = library

    override suspend fun strengthTemplates(accountKey: String): List<StrengthTemplate> {
        templatesError?.let { throw it }
        return templates.toList()
    }

    override suspend fun createStrengthTemplate(
        accountKey: String,
        name: String,
        exercises: List<StrengthTemplateExercise>,
    ): StrengthTemplate {
        templatesError?.let { throw it }
        // The service checks capacity before checking the name, even for an existing template.
        if (templates.size >= 50) throw StrengthTemplateException("STRENGTH_TEMPLATE_LIMIT", "最多保存 50 个训练模板")
        if (templates.any { it.name.lowercase(Locale.ROOT) == name.lowercase(Locale.ROOT) }) {
            throw StrengthTemplateException("STRENGTH_TEMPLATE_NAME_TAKEN", "已有同名模板")
        }
        return StrengthTemplate(UUID.randomUUID().toString(), name, exercises).also { templates += it }
    }

    override suspend fun replaceStrengthTemplate(
        accountKey: String,
        id: String,
        name: String,
        exercises: List<StrengthTemplateExercise>,
    ): StrengthTemplate {
        val index = templates.indexOfFirst { it.id == id }
        if (index < 0) throw CompanionApiException.NotFound()
        return StrengthTemplate(id, name, exercises).also { templates[index] = it }
    }

    override suspend fun deleteStrengthTemplate(accountKey: String, id: String) {
        if (!templates.removeAll { it.id == id }) throw CompanionApiException.NotFound()
    }

    override suspend fun strengthWorkout(accountKey: String, id: String): StrengthWorkoutDetail =
        details[id] ?: throw CompanionApiException.NotFound()

    override suspend fun deleteStrengthWorkout(accountKey: String, id: String) {
        if (details.remove(id) == null) throw CompanionApiException.NotFound()
        deletedWorkouts += id
        recent = recent.filterNot { it.id == id }
    }

    override suspend fun strengthLastPerformance(accountKey: String, exerciseId: String): StrengthLastPerformance? {
        lastRequests += exerciseId
        return last[exerciseId]
    }

    override suspend fun strengthTotals(accountKey: String, from: LocalDate, to: LocalDate): StrengthPeriodTotals =
        totals ?: throw CompanionApiException.NetworkError("offline")
}
