package com.desir.music.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogProvider
import java.io.FileNotFoundException
import java.net.SocketTimeoutException

internal object PlaybackMediaItemMapper {
    private const val EXTRA_TRACK_ID = "desir.track_id"
    private const val EXTRA_ORIGIN_TYPE = "desir.origin_type"
    private const val EXTRA_PROVIDER = "desir.provider"
    private const val EXTRA_SOURCE_VALUE = "desir.source_value"
    private const val EXTRA_SOURCE_LABEL = "desir.source_label"
    private const val EXTRA_DURATION_MS = "desir.duration_ms"
    private const val EXTRA_BACKGROUND_ALLOWED = "desir.background_allowed"
    private const val EXTRA_MIME_TYPE = "desir.mime_type"

    private const val ORIGIN_LOCAL = "local"
    private const val ORIGIN_PROVIDER_DIRECT = "provider_direct"

    fun toMediaItem(
        item: PlaybackQueueItem,
        sourceResolver: PlaybackSourceResolver,
    ): MediaItem? {
        val track = item.track
        val extras = Bundle().apply {
            putString(EXTRA_TRACK_ID, track.id)
            putString(EXTRA_SOURCE_LABEL, track.sourceLabel)
            track.durationMs?.let { putLong(EXTRA_DURATION_MS, it) }
        }
        val uri: Uri
        val mimeType: String?
        when (val origin = track.origin) {
            is PlaybackOrigin.LocalAudio -> {
                if (PlaybackPolicy.evaluate(origin) != PlaybackPolicyDecision.AllowBackground) {
                    return null
                }
                extras.putString(EXTRA_ORIGIN_TYPE, ORIGIN_LOCAL)
                extras.putBoolean(EXTRA_BACKGROUND_ALLOWED, true)
                origin.mimeType?.let { extras.putString(EXTRA_MIME_TYPE, it) }
                uri = Uri.parse(origin.contentUri)
                mimeType = origin.mimeType
            }
            is PlaybackOrigin.ProviderDirect -> {
                if (PlaybackPolicy.evaluate(origin) != PlaybackPolicyDecision.AllowForegroundOnly) {
                    return null
                }
                extras.putString(EXTRA_ORIGIN_TYPE, ORIGIN_PROVIDER_DIRECT)
                extras.putString(EXTRA_PROVIDER, origin.sourceId.provider.name)
                extras.putString(EXTRA_SOURCE_VALUE, origin.sourceId.value)
                extras.putBoolean(EXTRA_BACKGROUND_ALLOWED, false)
                uri = Uri.parse(sourceResolver.buildResolveUri(item.entryId, origin.sourceId))
                mimeType = when (origin.sourceId.provider) {
                    CatalogProvider.AUDIUS -> MimeTypes.AUDIO_MPEG
                    CatalogProvider.ITUNES -> null
                }
            }
            else -> return null
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(item.entryId)
            .setUri(uri)
            .apply { if (mimeType != null) setMimeType(mimeType) }
            .setMediaMetadata(metadata)
            .build()
    }

    fun fromMediaItem(mediaItem: MediaItem): PlaybackQueueItem? {
        val metadata = mediaItem.mediaMetadata
        val extras = metadata.extras ?: return null
        val originType = extras.getString(EXTRA_ORIGIN_TYPE) ?: return null
        val trackId = extras.getString(EXTRA_TRACK_ID) ?: mediaItem.mediaId
        val sourceLabel = extras.getString(EXTRA_SOURCE_LABEL) ?: ""
        val durationMs = if (extras.containsKey(EXTRA_DURATION_MS)) {
            extras.getLong(EXTRA_DURATION_MS).takeIf { it > 0L }
        } else {
            null
        }
        val origin: PlaybackOrigin = when (originType) {
            ORIGIN_LOCAL -> {
                val contentUri = mediaItem.localConfiguration?.uri?.toString() ?: return null
                PlaybackOrigin.LocalAudio(
                    contentUri = contentUri,
                    mimeType = extras.getString(EXTRA_MIME_TYPE),
                )
            }
            ORIGIN_PROVIDER_DIRECT -> {
                val providerName = extras.getString(EXTRA_PROVIDER) ?: return null
                val provider = runCatching { CatalogProvider.valueOf(providerName) }.getOrNull()
                    ?: return null
                val sourceValue = extras.getString(EXTRA_SOURCE_VALUE) ?: return null
                PlaybackOrigin.ProviderDirect(
                    sourceId = CatalogId(provider, sourceValue),
                    backgroundAllowed = false,
                )
            }
            else -> return null
        }
        return PlaybackQueueItem(
            entryId = mediaItem.mediaId.ifBlank { trackId },
            track = PlaybackTrack(
                id = trackId,
                title = metadata.title?.toString().orEmpty().ifBlank { "Untitled track" },
                artist = metadata.artist?.toString()?.takeIf { it.isNotBlank() },
                album = metadata.albumTitle?.toString()?.takeIf { it.isNotBlank() },
                durationMs = durationMs,
                origin = origin,
                sourceLabel = sourceLabel,
            ),
        )
    }

    fun isVerifiedBackgroundMediaItem(mediaItem: MediaItem): Boolean {
        val item = fromMediaItem(mediaItem) ?: return false
        return PlaybackPolicy.evaluate(item.track.origin) == PlaybackPolicyDecision.AllowBackground
    }
}

internal data class PlayerSnapshotInput(
    val queue: List<PlaybackQueueItem>,
    val currentIndex: Int,
    val playbackState: Int,
    val isPlaying: Boolean,
    val playWhenReady: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val bufferedPositionMs: Long,
    val isCurrentMediaItemSeekable: Boolean,
    val repeatMode: Int,
    val shuffleModeEnabled: Boolean,
    val playbackSuppressionReason: Int,
    val hasPreviousMediaItem: Boolean,
    val hasNextMediaItem: Boolean,
    val lifecycleMode: PlaybackLifecycleMode,
    val error: PlaybackError?,
    val pendingExternalHandoffUrl: String? = null,
)

internal object PlaybackStateMapper {
    fun map(input: PlayerSnapshotInput): PlaybackState {
        val validIndex = if (input.currentIndex in input.queue.indices) input.currentIndex else -1
        val currentItem = if (validIndex >= 0) input.queue[validIndex] else null
        val knownDuration = when {
            input.durationMs > 0L && input.durationMs != C.TIME_UNSET -> input.durationMs
            else -> currentItem?.track?.durationMs
        }
        val clampedPosition = input.positionMs.coerceAtLeast(0L).let { pos ->
            if (knownDuration != null) pos.coerceAtMost(knownDuration) else pos
        }
        val clampedBuffered = input.bufferedPositionMs.coerceAtLeast(0L).let { buf ->
            if (knownDuration != null) buf.coerceAtMost(knownDuration) else buf
        }
        val isBuffering = input.playbackState == Player.STATE_BUFFERING && input.error == null
        val status = when {
            input.error != null -> PlaybackStatus.ERROR
            input.queue.isEmpty() || input.playbackState == Player.STATE_IDLE -> PlaybackStatus.IDLE
            input.playbackState == Player.STATE_BUFFERING -> PlaybackStatus.BUFFERING
            input.playbackState == Player.STATE_ENDED -> PlaybackStatus.ENDED
            input.isPlaying -> PlaybackStatus.PLAYING
            input.playbackState == Player.STATE_READY -> PlaybackStatus.PAUSED
            else -> PlaybackStatus.IDLE
        }
        val repeat = fromMedia3RepeatMode(input.repeatMode)
        val audioFocusSuppressed =
            input.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
        val capabilities = PlaybackPolicy.capabilitiesFor(
            origin = currentItem?.track?.origin,
            canSeek = input.isCurrentMediaItemSeekable && knownDuration != null,
            canSkipPrevious = input.hasPreviousMediaItem || clampedPosition > 3_000L,
            canSkipNext = input.hasNextMediaItem,
        )

        return PlaybackState(
            currentItem = currentItem,
            currentIndex = validIndex,
            queue = input.queue,
            status = status,
            isPlaying = input.isPlaying,
            playWhenReady = input.playWhenReady,
            isBuffering = isBuffering,
            positionMs = clampedPosition,
            durationMs = knownDuration,
            bufferedPositionMs = clampedBuffered,
            isSeekable = capabilities.canSeek,
            repeatMode = repeat,
            shuffleEnabled = input.shuffleModeEnabled,
            lifecycleMode = if (input.queue.isEmpty()) PlaybackLifecycleMode.NONE else input.lifecycleMode,
            audioFocusSuppressed = audioFocusSuppressed,
            capabilities = capabilities,
            error = input.error,
            pendingExternalHandoffUrl = input.pendingExternalHandoffUrl,
        )
    }

    fun fromMedia3RepeatMode(repeatMode: Int): PlaybackRepeatMode = when (repeatMode) {
        Player.REPEAT_MODE_ONE -> PlaybackRepeatMode.ONE
        Player.REPEAT_MODE_ALL -> PlaybackRepeatMode.ALL
        else -> PlaybackRepeatMode.OFF
    }

    fun toMedia3RepeatMode(repeatMode: PlaybackRepeatMode): Int = when (repeatMode) {
        PlaybackRepeatMode.OFF -> Player.REPEAT_MODE_OFF
        PlaybackRepeatMode.ONE -> Player.REPEAT_MODE_ONE
        PlaybackRepeatMode.ALL -> Player.REPEAT_MODE_ALL
    }

    fun mapPlaybackException(error: PlaybackException): PlaybackError {
        val cause = error.cause
        if (cause is PlaybackSourceException) {
            return cause.playbackError
        }
        if (cause is SecurityException) {
            return PlaybackError.PermissionRevoked()
        }
        if (cause is FileNotFoundException) {
            return PlaybackError.InvalidLocalUri()
        }
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return when (cause.responseCode) {
                403, 410 -> PlaybackError.SourceExpired()
                else -> PlaybackError.HttpFailure(cause.responseCode)
            }
        }
        if (cause is HttpDataSource.InvalidContentTypeException) {
            return PlaybackError.UnsupportedFormat()
        }
        if (cause is SocketTimeoutException || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            return PlaybackError.Timeout()
        }
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            -> PlaybackError.Network()
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> PlaybackError.InvalidLocalUri()
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> PlaybackError.PermissionRevoked()
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            -> PlaybackError.UnsupportedFormat()
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            -> PlaybackError.DecodingFailed()
            else -> PlaybackError.Unexpected(
                "Playback error (${PlaybackException.getErrorCodeName(error.errorCode)}).",
            )
        }
    }
}
