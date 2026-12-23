package com.desir.music.playback

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal sealed interface LocalAudioResolution {
    data class Ready(val track: PlaybackTrack) : LocalAudioResolution
    data class Failed(val error: PlaybackError) : LocalAudioResolution
}

/**
 * Resolves user-selected SAF content URIs into PlaybackTrack items using least-privilege
 * document access. Never requests broad storage permissions.
 */
internal class LocalAudioResolver(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    suspend fun resolveAll(uris: List<Uri>): Pair<List<PlaybackTrack>, PlaybackError?> =
        withContext(Dispatchers.IO) {
            val resolved = mutableListOf<PlaybackTrack>()
            var firstError: PlaybackError? = null
            for (uri in uris) {
                when (val result = resolveSingle(uri)) {
                    is LocalAudioResolution.Ready -> resolved += result.track
                    is LocalAudioResolution.Failed -> if (firstError == null) firstError = result.error
                }
            }
            resolved to firstError
        }

    fun resolveSingle(uri: Uri): LocalAudioResolution {
        val uriText = uri.toString()
        if (!PlaybackPolicy.isValidContentUri(uriText)) {
            return LocalAudioResolution.Failed(PlaybackError.InvalidLocalUri())
        }

        // Persist read access when the SAF provider supports it; temporary grants remain valid
        // for the active session when providers disallow persistable grants.
        runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val readableError = verifyReadable(uri)
        if (readableError != null) {
            return LocalAudioResolution.Failed(readableError)
        }

        val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
        if (mimeType != null && !isLikelyAudioMime(mimeType)) {
            return LocalAudioResolution.Failed(PlaybackError.UnsupportedFormat())
        }

        val displayName = queryDisplayName(uri)
        val metadata = extractMetadata(uri)

        if (mimeType == null && metadata == null && displayName == null) {
            return LocalAudioResolution.Failed(PlaybackError.UnsupportedFormat())
        }
        if (metadata?.hasAudio == false) {
            return LocalAudioResolution.Failed(PlaybackError.UnsupportedFormat())
        }

        val title = metadata?.title?.takeIf { it.isNotBlank() }
            ?: displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: "Local audio"
        val artist = metadata?.artist?.takeIf { it.isNotBlank() }
        val album = metadata?.album?.takeIf { it.isNotBlank() }
        val durationMs = metadata?.durationMs?.takeIf { it > 0L }

        return LocalAudioResolution.Ready(
            PlaybackTrack(
                id = "local:${uriText.hashCode().toUInt().toString(16)}",
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                origin = PlaybackOrigin.LocalAudio(contentUri = uriText, mimeType = mimeType),
                sourceLabel = "Local audio · background capable",
            ),
        )
    }

    fun verifyReadable(uri: Uri): PlaybackError? = try {
        val descriptor = resolver.openAssetFileDescriptor(uri, "r")
        if (descriptor == null) {
            PlaybackError.InvalidLocalUri()
        } else {
            descriptor.use { null }
        }
    } catch (_: SecurityException) {
        PlaybackError.PermissionRevoked()
    } catch (_: FileNotFoundException) {
        PlaybackError.InvalidLocalUri()
    } catch (_: IllegalArgumentException) {
        PlaybackError.InvalidLocalUri()
    } catch (_: Exception) {
        PlaybackError.InvalidLocalUri()
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }
    }.getOrNull()

    private fun extractMetadata(uri: Uri): ExtractedMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val hasAudioFlag = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
            ExtractedMetadata(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                durationMs = duration,
                hasAudio = hasAudioFlag == null || hasAudioFlag.equals("yes", ignoreCase = true),
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun isLikelyAudioMime(mimeType: String): Boolean {
        val normalized = mimeType.substringBefore(';').trim().lowercase()
        return normalized.startsWith("audio/") ||
            normalized == "application/ogg" ||
            normalized == "application/octet-stream"
    }

    private data class ExtractedMetadata(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long?,
        val hasAudio: Boolean,
    )
}
