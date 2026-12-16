package com.tingchieh.runnote.strength

import android.content.Context
import com.tingchieh.runnote.recording.UploadStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Per-account store for strength workouts waiting to upload and the cached exercise library that
 * lets the form pick the right measure offline. Kept in `noBackupFilesDir` like [com.tingchieh.runnote.recording.TreadmillStore].
 */
interface StrengthStore {
    fun queue(accountKey: String): List<StrengthUploadItem>
    fun upsertQueueItem(item: StrengthUploadItem)
    fun deleteQueueItem(accountKey: String, idempotencyKey: String)
    fun resetInterruptedUploads()
    fun pruneUploaded(accountKey: String, keep: Int = KEEP_UPLOADED)
    fun library(accountKey: String): List<StrengthExerciseOption>
    fun saveLibrary(accountKey: String, options: List<StrengthExerciseOption>)
    fun templates(accountKey: String): List<StrengthTemplate>
    fun saveTemplates(accountKey: String, templates: List<StrengthTemplate>)
    fun lastPerformance(accountKey: String): Map<String, StrengthLastPerformance>
    /** A null session clears this exercise after deletion or an empty history response; keeps the [KEEP_LAST_PERFORMANCE] most recently written. */
    fun saveLastPerformance(accountKey: String, exerciseId: String, value: StrengthLastPerformance?)
    /** Clears server-cached libraries and already-uploaded items on logout/server switch while keeping unsent drafts. */
    fun clearServerCache()

    companion object {
        const val KEEP_UPLOADED = 5
        const val KEEP_LAST_PERFORMANCE = 100
        const val FILE_NAME = "runnote_strength_v1.json"

        fun open(context: Context): StrengthStore =
            FileStrengthStore(File(context.applicationContext.noBackupFilesDir, FILE_NAME))
    }
}

@Serializable
private data class StrengthPersistedState(
    val version: Int = 1,
    val queue: List<StrengthUploadItem> = emptyList(),
    val libraries: Map<String, List<StrengthExerciseOption>> = emptyMap(),
    val templates: Map<String, List<StrengthTemplate>> = emptyMap(),
    /** Per account, exercise id → latest session, in insertion order so the oldest is dropped first. */
    val lastPerformance: Map<String, Map<String, StrengthLastPerformance>> = emptyMap(),
)

class FileStrengthStore(private val file: File) : StrengthStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var cached: StrengthPersistedState? = null

    override fun queue(accountKey: String): List<StrengthUploadItem> = synchronized(lock) {
        readLocked().queue.filter { it.accountKey == accountKey }.sortedByDescending { it.createdAtMs }
    }

    override fun upsertQueueItem(item: StrengthUploadItem) = synchronized(lock) {
        val current = readLocked()
        val others = current.queue.filterNot { it.accountKey == item.accountKey && it.idempotencyKey == item.idempotencyKey }
        writeLocked(current.copy(queue = others + item))
    }

    override fun deleteQueueItem(accountKey: String, idempotencyKey: String) = synchronized(lock) {
        val current = readLocked()
        val remaining = current.queue.filterNot { it.accountKey == accountKey && it.idempotencyKey == idempotencyKey }
        if (remaining.size != current.queue.size) writeLocked(current.copy(queue = remaining))
    }

    override fun resetInterruptedUploads() = synchronized(lock) {
        val current = readLocked()
        if (current.queue.none { it.status == UploadStatus.UPLOADING }) return@synchronized
        writeLocked(current.copy(queue = current.queue.map { it.resetIfInterrupted() }))
    }

    override fun pruneUploaded(accountKey: String, keep: Int) = synchronized(lock) {
        val current = readLocked()
        val pruned = current.queue.prunedUploaded(accountKey, keep)
        if (pruned.size != current.queue.size) writeLocked(current.copy(queue = pruned))
    }

    override fun library(accountKey: String): List<StrengthExerciseOption> = synchronized(lock) {
        readLocked().libraries[accountKey].orEmpty()
    }

    override fun saveLibrary(accountKey: String, options: List<StrengthExerciseOption>) = synchronized(lock) {
        val current = readLocked()
        if (current.libraries[accountKey] == options) return@synchronized
        writeLocked(current.copy(libraries = current.libraries + (accountKey to options)))
    }

    override fun templates(accountKey: String): List<StrengthTemplate> = synchronized(lock) {
        readLocked().templates[accountKey].orEmpty()
    }

    override fun saveTemplates(accountKey: String, templates: List<StrengthTemplate>) = synchronized(lock) {
        val current = readLocked()
        if (current.templates[accountKey] == templates) return@synchronized
        writeLocked(current.copy(templates = current.templates + (accountKey to templates)))
    }

    override fun lastPerformance(accountKey: String): Map<String, StrengthLastPerformance> = synchronized(lock) {
        readLocked().lastPerformance[accountKey].orEmpty()
    }

    override fun saveLastPerformance(accountKey: String, exerciseId: String, value: StrengthLastPerformance?) = synchronized(lock) {
        val current = readLocked()
        val mine = current.lastPerformance[accountKey].orEmpty()
        if (mine[exerciseId] == value) return@synchronized
        val updated = mine.withLatest(exerciseId, value)
        writeLocked(current.copy(lastPerformance = current.lastPerformance + (accountKey to updated)))
    }

    override fun clearServerCache() = synchronized(lock) {
        val current = readLocked()
        val remaining = current.queue.filter { it.status != UploadStatus.UPLOADED }
        val noCaches = current.libraries.isEmpty() && current.templates.isEmpty() && current.lastPerformance.isEmpty()
        if (noCaches && remaining.size == current.queue.size) return@synchronized
        writeLocked(current.copy(queue = remaining, libraries = emptyMap(), templates = emptyMap(), lastPerformance = emptyMap()))
    }

    private fun readLocked(): StrengthPersistedState {
        cached?.let { return it }
        if (!file.exists()) {
            return StrengthPersistedState().also { cached = it }
        }
        // Let I/O errors propagate so the uploader surfaces storageError instead of wiping queued items.
        val raw = file.readText(Charsets.UTF_8)
        val loaded = try {
            json.decodeFromString<StrengthPersistedState>(raw)
        } catch (_: SerializationException) {
            backupCorruptFile()
            StrengthPersistedState()
        } catch (_: IllegalArgumentException) {
            backupCorruptFile()
            StrengthPersistedState()
        }
        cached = loaded
        return loaded
    }

    private fun backupCorruptFile() {
        val backup = File(file.parentFile, "${file.name}.corrupt")
        runCatching {
            Files.move(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun writeLocked(state: StrengthPersistedState) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${file.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(json.encodeToString(StrengthPersistedState.serializer(), state).toByteArray(Charsets.UTF_8))
            out.flush()
            runCatching { out.fd.sync() }
        }
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        cached = state
    }
}

class InMemoryStrengthStore : StrengthStore {
    private val lock = Any()
    private val items = LinkedHashMap<Pair<String, String>, StrengthUploadItem>()
    private val libraries = LinkedHashMap<String, List<StrengthExerciseOption>>()
    private val templates = LinkedHashMap<String, List<StrengthTemplate>>()
    private val lastPerformance = LinkedHashMap<String, Map<String, StrengthLastPerformance>>()

    override fun queue(accountKey: String) = synchronized(lock) {
        items.values.filter { it.accountKey == accountKey }.sortedByDescending { it.createdAtMs }
    }
    override fun upsertQueueItem(item: StrengthUploadItem) = synchronized(lock) {
        items[item.accountKey to item.idempotencyKey] = item
    }
    override fun deleteQueueItem(accountKey: String, idempotencyKey: String) = synchronized(lock) {
        items.remove(accountKey to idempotencyKey)
        Unit
    }
    override fun resetInterruptedUploads() = synchronized(lock) {
        items.replaceAll { _, item -> item.resetIfInterrupted() }
    }
    override fun pruneUploaded(accountKey: String, keep: Int) = synchronized(lock) {
        val kept = items.values.toList().prunedUploaded(accountKey, keep).mapTo(mutableSetOf()) { it.accountKey to it.idempotencyKey }
        items.keys.retainAll(kept)
        Unit
    }
    override fun library(accountKey: String) = synchronized(lock) { libraries[accountKey].orEmpty() }
    override fun saveLibrary(accountKey: String, options: List<StrengthExerciseOption>) = synchronized(lock) {
        libraries[accountKey] = options
    }
    override fun templates(accountKey: String) = synchronized(lock) { templates[accountKey].orEmpty() }
    override fun saveTemplates(accountKey: String, templates: List<StrengthTemplate>) = synchronized(lock) {
        this.templates[accountKey] = templates
    }
    override fun lastPerformance(accountKey: String) = synchronized(lock) { lastPerformance[accountKey].orEmpty() }
    override fun saveLastPerformance(accountKey: String, exerciseId: String, value: StrengthLastPerformance?) = synchronized(lock) {
        lastPerformance[accountKey] = lastPerformance[accountKey].orEmpty().withLatest(exerciseId, value)
    }
    override fun clearServerCache() = synchronized(lock) {
        libraries.clear()
        templates.clear()
        lastPerformance.clear()
        items.entries.removeIf { it.value.status == UploadStatus.UPLOADED }
        Unit
    }
}

private fun StrengthUploadItem.resetIfInterrupted() =
    if (status == UploadStatus.UPLOADING) copy(status = UploadStatus.PENDING, nextRetryAtMs = null) else this

private fun List<StrengthUploadItem>.prunedUploaded(accountKey: String, keep: Int): List<StrengthUploadItem> {
    val keepIds = filter { it.accountKey == accountKey && it.status == UploadStatus.UPLOADED }
        .sortedByDescending { it.createdAtMs }
        .take(keep.coerceAtLeast(0))
        .mapTo(mutableSetOf()) { it.idempotencyKey }
    return filterNot { it.accountKey == accountKey && it.status == UploadStatus.UPLOADED && it.idempotencyKey !in keepIds }
}

private fun Map<String, StrengthLastPerformance>.withLatest(
    exerciseId: String,
    value: StrengthLastPerformance?,
): Map<String, StrengthLastPerformance> {
    val ordered = LinkedHashMap(this)
    ordered.remove(exerciseId)
    if (value != null) ordered[exerciseId] = value
    while (ordered.size > StrengthStore.KEEP_LAST_PERFORMANCE) ordered.remove(ordered.keys.first())
    return ordered
}
