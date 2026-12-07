package com.tingchieh.runnote.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.tingchieh.runnote.data.resolveAvatarUrl
import com.tingchieh.runnote.ui.theme.RunNoteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Small bounded in-memory cache for decoded avatar bitmaps (never persisted to disk).
 * Keyed by resolved same-origin URL (which includes `?v=<sha256-prefix>`).
 */
internal object AvatarBitmapMemoryCache {
    private const val MAX_ENTRIES = 8
    private val entries = LinkedHashMap<String, ImageBitmap>(MAX_ENTRIES, 0.75f, true)

    @Synchronized
    fun get(url: String): ImageBitmap? = entries[url]

    @Synchronized
    fun put(url: String, bitmap: ImageBitmap) {
        entries[url] = bitmap
        while (entries.size > MAX_ENTRIES) {
            val eldest = entries.entries.firstOrNull()?.key ?: break
            entries.remove(eldest)
        }
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}

fun avatarInitial(displayName: String, username: String): String {
    val source = displayName.trim().ifEmpty { username.trim() }
    if (source.isEmpty()) return "?"
    val firstCodePoint = source.codePointAt(0)
    return String(Character.toChars(firstCodePoint)).uppercase(Locale.ROOT)
}

@Composable
fun RunNoteAvatar(
    displayName: String,
    username: String,
    avatarUrl: String?,
    serverUrl: String,
    modifier: Modifier = Modifier,
    size: Dp = RunNoteTheme.dimens.emptyStateIconSize,
    preloadedBitmap: ImageBitmap? = null,
    loadAvatarBytes: (suspend (String) -> ByteArray?)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val resolvedUrl = remember(serverUrl, avatarUrl) { resolveAvatarUrl(serverUrl, avatarUrl) }
    var loadedBitmap by remember(resolvedUrl, preloadedBitmap) {
        mutableStateOf(preloadedBitmap ?: resolvedUrl?.let(AvatarBitmapMemoryCache::get))
    }

    LaunchedEffect(resolvedUrl, preloadedBitmap, loadAvatarBytes) {
        if (preloadedBitmap != null) {
            loadedBitmap = preloadedBitmap
            return@LaunchedEffect
        }
        val url = resolvedUrl
        val rawPath = avatarUrl
        if (url == null || rawPath == null || loadAvatarBytes == null) {
            loadedBitmap = null
            return@LaunchedEffect
        }
        AvatarBitmapMemoryCache.get(url)?.let { cached ->
            loadedBitmap = cached
            return@LaunchedEffect
        }
        val decoded = runCatching {
            val bytes = loadAvatarBytes(rawPath) ?: return@runCatching null
            withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }.getOrNull()
        if (decoded != null) {
            AvatarBitmapMemoryCache.put(url, decoded)
            loadedBitmap = decoded
        } else {
            loadedBitmap = null
        }
    }

    val initial = remember(displayName, username) { avatarInitial(displayName, username) }
    val label = displayName.trim().ifEmpty { username.trim() }.ifEmpty { "用户" }

    Box(
        modifier = modifier
            .size(size)
            .clip(RunNoteTheme.androidShapes.full)
            .background(scheme.primaryContainer)
            .semantics { contentDescription = "${label}的头像" },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = loadedBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onPrimaryContainer,
            )
        }
    }
}
