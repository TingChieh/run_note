package com.tingchieh.runnote.recording

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Durable per-account store for indoor treadmill sessions, preferences, and pending manual uploads.
 *
 * Lives beside [RecordingDatabase] in `noBackupFilesDir` so the slice-4 Room schema stays at v1
 * without risking rollback crashes.
 */
interface TreadmillStore {
    fun loadSession(accountKey: String): TreadmillSession?
    fun saveSession(session: TreadmillSession)
    fun deleteSession(accountKey: String)
    fun loadPrefs(accountKey: String): TreadmillPrefs
    fun savePrefs(accountKey: String, prefs: TreadmillPrefs)
    fun queue(accountKey: String): List<TreadmillUploadItem>
    fun upsertQueueItem(item: TreadmillUploadItem)
    fun deleteQueueItem(accountKey: String, idempotencyKey: String)
    fun resetInterruptedUploads()
    fun pruneUploaded(accountKey: String, keep: Int = KEEP_UPLOADED)

    companion object {
        const val KEEP_UPLOADED = 10
        const val FILE_NAME = "runnote_treadmill_v1.json"

        fun open(context: Context): TreadmillStore =
            FileTreadmillStore(File(context.applicationContext.noBackupFilesDir, FILE_NAME))
    }
}

@Serializable
private data class TreadmillPersistedState(
    val version: Int = 1,
    val sessions: Map<String, TreadmillSession> = emptyMap(),
    val prefs: Map<String, TreadmillPrefs> = emptyMap(),
    val queue: List<TreadmillUploadItem> = emptyList(),
)

class FileTreadmillStore(private val file: File) : TreadmillStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var cached: TreadmillPersistedState? = null

    override fun loadSession(accountKey: String): TreadmillSession? = synchronized(lock) {
        readLocked().sessions[accountKey]
    }

    override fun saveSession(session: TreadmillSession) = synchronized(lock) {
        val current = readLocked()
        writeLocked(current.copy(sessions = current.sessions + (session.accountKey to session)))
    }

    override fun deleteSession(accountKey: String) = synchronized(lock) {
        val current = readLocked()
        if (accountKey !in current.sessions) return@synchronized
        writeLocked(current.copy(sessions = current.sessions - accountKey))
    }

    override fun loadPrefs(accountKey: String): TreadmillPrefs = synchronized(lock) {
        readLocked().prefs[accountKey] ?: TreadmillPrefs()
    }

    override fun savePrefs(accountKey: String, prefs: TreadmillPrefs) = synchronized(lock) {
        val current = readLocked()
        writeLocked(current.copy(prefs = current.prefs + (accountKey to prefs)))
    }

    override fun queue(accountKey: String): List<TreadmillUploadItem> = synchronized(lock) {
        readLocked().queue
            .filter { it.accountKey == accountKey }
            .sortedByDescending { it.createdAtMs }
    }

    override fun upsertQueueItem(item: TreadmillUploadItem) = synchronized(lock) {
        val current = readLocked()
        val remaining = current.queue.filterNot {
            it.accountKey == item.accountKey && it.idempotencyKey == item.idempotencyKey
        }
        writeLocked(current.copy(queue = remaining + item))
    }

    override fun deleteQueueItem(accountKey: String, idempotencyKey: String) = synchronized(lock) {
        val current = readLocked()
        val remaining = current.queue.filterNot {
            it.accountKey == accountKey && it.idempotencyKey == idempotencyKey
        }
        if (remaining.size != current.queue.size) writeLocked(current.copy(queue = remaining))
    }

    override fun resetInterruptedUploads() = synchronized(lock) {
        val current = readLocked()
        var changed = false
        val updated = current.queue.map { item ->
            if (item.status == UploadStatus.UPLOADING) {
                changed = true
                item.copy(status = UploadStatus.PENDING, nextRetryAtMs = null)
            } else {
                item
            }
        }
        if (changed) writeLocked(current.copy(queue = updated))
    }

    override fun pruneUploaded(accountKey: String, keep: Int) = synchronized(lock) {
        val current = readLocked()
        val keepIds = current.queue
            .filter { it.accountKey == accountKey && it.status == UploadStatus.UPLOADED }
            .sortedByDescending { it.createdAtMs }
            .take(keep.coerceAtLeast(0))
            .map { it.idempotencyKey }
            .toSet()
        val pruned = current.queue.filterNot {
            it.accountKey == accountKey && it.status == UploadStatus.UPLOADED && it.idempotencyKey !in keepIds
        }
        if (pruned.size != current.queue.size) writeLocked(current.copy(queue = pruned))
    }

    private fun readLocked(): TreadmillPersistedState {
        cached?.let { return it }
        val loaded = if (!file.isFile) {
            TreadmillPersistedState()
        } else {
            runCatching {
                json.decodeFromString<TreadmillPersistedState>(file.readText(Charsets.UTF_8))
            }.getOrElse { TreadmillPersistedState() }
        }
        cached = loaded
        return loaded
    }

    private fun writeLocked(state: TreadmillPersistedState) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${file.name}.tmp")
        val bytes = json.encodeToString(state).toByteArray(Charsets.UTF_8)
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            runCatching { out.fd.sync() }
        }
        if (!tmp.renameTo(file)) {
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) throw IOException("Failed to persist treadmill state")
        }
        cached = state
    }
}

class InMemoryTreadmillStore : TreadmillStore {
    private val sessions = LinkedHashMap<String, TreadmillSession>()
    private val prefs = LinkedHashMap<String, TreadmillPrefs>()
    private val queueItems = LinkedHashMap<Pair<String, String>, TreadmillUploadItem>()

    override fun loadSession(accountKey: String): TreadmillSession? = sessions[accountKey]
    override fun saveSession(session: TreadmillSession) { sessions[session.accountKey] = session }
    override fun deleteSession(accountKey: String) { sessions.remove(accountKey) }
    override fun loadPrefs(accountKey: String): TreadmillPrefs = prefs[accountKey] ?: TreadmillPrefs()
    override fun savePrefs(accountKey: String, prefs: TreadmillPrefs) { this.prefs[accountKey] = prefs }
    override fun queue(accountKey: String): List<TreadmillUploadItem> =
        queueItems.values.filter { it.accountKey == accountKey }.sortedByDescending { it.createdAtMs }
    override fun upsertQueueItem(item: TreadmillUploadItem) { queueItems[item.accountKey to item.idempotencyKey] = item }
    override fun deleteQueueItem(accountKey: String, idempotencyKey: String) { queueItems.remove(accountKey to idempotencyKey) }
    override fun resetInterruptedUploads() {
        queueItems.replaceAll { _, item ->
            if (item.status == UploadStatus.UPLOADING) item.copy(status = UploadStatus.PENDING, nextRetryAtMs = null) else item
        }
    }
    override fun pruneUploaded(accountKey: String, keep: Int) {
        val keepIds = queue(accountKey).filter { it.status == UploadStatus.UPLOADED }.take(keep).map { it.idempotencyKey }.toSet()
        queueItems.entries.removeIf { (_, item) ->
            item.accountKey == accountKey && item.status == UploadStatus.UPLOADED && item.idempotencyKey !in keepIds
        }
    }
}
