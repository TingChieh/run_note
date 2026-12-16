package com.tingchieh.runnote.strength

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/**
 * The workout in progress, as last edited. A gym session runs for an hour or more, so the form is kept
 * on disk (one per account) and survives the app leaving the front or its process being killed.
 */
@Serializable
data class StrengthSessionSnapshot(
    val schemaVersion: Int = SCHEMA_VERSION,
    val accountKey: String,
    val idempotencyKey: String,
    val date: String,
    val templateId: String? = null,
    val templateName: String? = null,
    val exercises: List<ExerciseInput>,
    val nextKey: Long,
    val effort: Int? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
) {
    fun toEditor(): StrengthEditorState? {
        val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
        if (exercises.isEmpty()) return null
        return StrengthEditorState(
            date = day,
            exercises = exercises,
            nextKey = maxOf(nextKey, exercises.maxOf { it.key } + 1),
            idempotencyKey = idempotencyKey,
            templateId = templateId,
            templateName = templateName,
            effort = effort,
        )
    }

    companion object {
        const val SCHEMA_VERSION = 1

        fun of(accountKey: String, editor: StrengthEditorState, createdAtMs: Long, updatedAtMs: Long) = StrengthSessionSnapshot(
            accountKey = accountKey,
            idempotencyKey = editor.idempotencyKey,
            date = editor.date.toString(),
            templateId = editor.templateId,
            templateName = editor.templateName,
            exercises = editor.exercises,
            nextKey = editor.nextKey,
            effort = editor.effort,
            createdAtMs = createdAtMs,
            updatedAtMs = updatedAtMs,
        )
    }
}

interface StrengthSessionStore {
    fun load(accountKey: String): StrengthSessionSnapshot?
    fun save(snapshot: StrengthSessionSnapshot)
    fun clear(accountKey: String)

    companion object {
        const val FILE_NAME = "runnote_strength_session_v1.json"

        fun open(context: Context): StrengthSessionStore =
            FileStrengthSessionStore(File(context.applicationContext.noBackupFilesDir, FILE_NAME))
    }
}

@Serializable
private data class StrengthSessionFile(
    val version: Int = 1,
    val sessions: Map<String, StrengthSessionSnapshot> = emptyMap(),
)

/** Atomic-replace JSON file, the same write discipline as [FileStrengthStore]. */
class FileStrengthSessionStore(private val file: File) : StrengthSessionStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var cached: StrengthSessionFile? = null

    override fun load(accountKey: String): StrengthSessionSnapshot? = synchronized(lock) {
        readLocked().sessions[accountKey]?.takeIf { it.schemaVersion == StrengthSessionSnapshot.SCHEMA_VERSION }
    }

    override fun save(snapshot: StrengthSessionSnapshot) = synchronized(lock) {
        val current = readLocked()
        if (current.sessions[snapshot.accountKey] == snapshot) return@synchronized
        writeLocked(current.copy(sessions = current.sessions + (snapshot.accountKey to snapshot)))
    }

    override fun clear(accountKey: String) = synchronized(lock) {
        val current = readLocked()
        if (accountKey !in current.sessions) return@synchronized
        writeLocked(current.copy(sessions = current.sessions - accountKey))
    }

    private fun readLocked(): StrengthSessionFile {
        cached?.let { return it }
        if (!file.exists()) return StrengthSessionFile().also { cached = it }
        val loaded = try {
            json.decodeFromString<StrengthSessionFile>(file.readText(Charsets.UTF_8))
        } catch (_: SerializationException) {
            backupCorruptFile()
            StrengthSessionFile()
        } catch (_: IllegalArgumentException) {
            backupCorruptFile()
            StrengthSessionFile()
        }
        cached = loaded
        return loaded
    }

    private fun backupCorruptFile() {
        runCatching {
            Files.move(file.toPath(), File(file.parentFile, "${file.name}.corrupt").toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun writeLocked(state: StrengthSessionFile) {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${file.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(json.encodeToString(StrengthSessionFile.serializer(), state).toByteArray(Charsets.UTF_8))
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

class InMemoryStrengthSessionStore : StrengthSessionStore {
    private val sessions = LinkedHashMap<String, StrengthSessionSnapshot>()
    override fun load(accountKey: String) = synchronized(sessions) { sessions[accountKey] }
    override fun save(snapshot: StrengthSessionSnapshot) = synchronized(sessions) { sessions[snapshot.accountKey] = snapshot }
    override fun clear(accountKey: String) = synchronized(sessions) {
        sessions.remove(accountKey)
        Unit
    }
}
