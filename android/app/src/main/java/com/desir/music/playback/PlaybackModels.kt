package com.desir.music.playback

import com.desir.music.nativecore.CatalogAvailability
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogProvider
import com.desir.music.nativecore.CatalogTrack
import java.util.UUID

internal sealed interface PlaybackOrigin {
    data class LocalAudio(val contentUri: String, val mimeType: String? = null) : PlaybackOrigin
    data class ProviderDirect(
        val sourceId: CatalogId,
        val backgroundAllowed: Boolean = false,
    ) : PlaybackOrigin

    data class ExternalListing(
        val sourceId: CatalogId,
        val url: String,
    ) : PlaybackOrigin

    data class Restricted(val sourceId: CatalogId? = null) : PlaybackOrigin
    data class Unavailable(val sourceId: CatalogId? = null) : PlaybackOrigin
}

internal data class PlaybackTrack(
    val id: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val origin: PlaybackOrigin,
    val sourceLabel: String,
) {
    companion object {
        fun fromCatalogTrack(track: CatalogTrack): PlaybackTrack {
            val origin = when (track.availability) {
                CatalogAvailability.DIRECT_ELIGIBLE -> PlaybackOrigin.ProviderDirect(
                    sourceId = track.id,
                    backgroundAllowed = false,
                )
                CatalogAvailability.EXTERNAL_LISTING -> {
                    val url = track.attribution
                    if (url != null) {
                        PlaybackOrigin.ExternalListing(track.id, url)
                    } else {
                        PlaybackOrigin.Unavailable(track.id)
                    }
                }
                CatalogAvailability.RESTRICTED -> PlaybackOrigin.Restricted(track.id)
                CatalogAvailability.UNAVAILABLE -> PlaybackOrigin.Unavailable(track.id)
            }
            val label = when (track.id.provider) {
                CatalogProvider.AUDIUS -> "Audius · foreground only"
                CatalogProvider.ITUNES -> "iTunes Store · official link"
            }
            return PlaybackTrack(
                id = "${track.id.provider.name.lowercase()}:${track.id.value}",
                title = track.title,
                artist = track.artist?.name,
                album = track.album?.title,
                durationMs = track.durationMs?.takeIf { it <= Long.MAX_VALUE.toULong() }?.toLong(),
                origin = origin,
                sourceLabel = label,
            )
        }
    }
}

internal data class PlaybackQueueItem(
    val entryId: String = UUID.randomUUID().toString(),
    val track: PlaybackTrack,
)

internal enum class PlaybackStatus {
    IDLE,
    RESOLVING,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR,
}

internal enum class PlaybackRepeatMode {
    OFF,
    ONE,
    ALL,
}

internal enum class PlaybackLifecycleMode {
    NONE,
    BACKGROUND_SESSION,
    FOREGROUND_ONLY,
}

internal data class PlaybackCapabilities(
    val canPlayNative: Boolean = false,
    val backgroundAllowed: Boolean = false,
    val mediaNotificationAllowed: Boolean = false,
    val lockScreenAllowed: Boolean = false,
    val foregroundOnly: Boolean = false,
    val externalHandoffOnly: Boolean = false,
    val canSeek: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
)

internal sealed class PlaybackError(
    val message: String,
    val retryable: Boolean = false,
) {
    class Network(message: String = "Network connection failed during playback.") :
        PlaybackError(message, retryable = true)

    class Timeout(message: String = "Playback connection timed out.") :
        PlaybackError(message, retryable = true)

    class HttpFailure(val statusCode: Int, message: String = "Media source returned HTTP $statusCode.") :
        PlaybackError(message, retryable = statusCode in 500..599 || statusCode == 408)

    class SourceExpired(message: String = "Playback link expired and could not be refreshed.") :
        PlaybackError(message, retryable = false)

    class Restricted(message: String = "This provider restricts playback for this track.") :
        PlaybackError(message, retryable = false)

    class Unavailable(message: String = "No authorized playback source is available.") :
        PlaybackError(message, retryable = false)

    class ForegroundOnlyBlocked(
        message: String = "Foreground-only playback is paused when Desir leaves the foreground.",
    ) : PlaybackError(message, retryable = false)

    class ExternalHandoffRequired(
        val url: String,
        message: String = "This track is only available via its official external listing.",
    ) : PlaybackError(message, retryable = false)

    class UnsupportedFormat(message: String = "This audio format is not supported on this device.") :
        PlaybackError(message, retryable = false)

    class InvalidLocalUri(message: String = "The selected local audio file could not be accessed.") :
        PlaybackError(message, retryable = false)

    class PermissionRevoked(
        message: String = "File access permission was revoked. Please select the audio file again.",
    ) : PlaybackError(message, retryable = false)

    class DecodingFailed(message: String = "Audio decoding failed for this media source.") :
        PlaybackError(message, retryable = false)

    class ControllerUnavailable(message: String = "Playback service is temporarily unavailable.") :
        PlaybackError(message, retryable = true)

    class Unexpected(message: String = "Playback could not continue.") :
        PlaybackError(message, retryable = false)
}

internal data class PlaybackState(
    val currentItem: PlaybackQueueItem? = null,
    val currentIndex: Int = -1,
    val queue: List<PlaybackQueueItem> = emptyList(),
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long? = null,
    val bufferedPositionMs: Long = 0L,
    val isSeekable: Boolean = false,
    val repeatMode: PlaybackRepeatMode = PlaybackRepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val lifecycleMode: PlaybackLifecycleMode = PlaybackLifecycleMode.NONE,
    val audioFocusSuppressed: Boolean = false,
    val capabilities: PlaybackCapabilities = PlaybackCapabilities(),
    val error: PlaybackError? = null,
    val pendingExternalHandoffUrl: String? = null,
)

internal sealed interface PlaybackAction {
    data object Play : PlaybackAction
    data object Pause : PlaybackAction
    data object TogglePlayPause : PlaybackAction
    data object Stop : PlaybackAction
    data object Next : PlaybackAction
    data object Previous : PlaybackAction
    data class SeekTo(val positionMs: Long) : PlaybackAction
    data class ReplaceQueue(
        val tracks: List<PlaybackTrack>,
        val startIndex: Int = 0,
        val autoPlay: Boolean = true,
    ) : PlaybackAction

    data class AddToQueue(val track: PlaybackTrack) : PlaybackAction
    data class RemoveFromQueue(val entryId: String) : PlaybackAction
    data class MoveQueueItem(val fromIndex: Int, val toIndex: Int) : PlaybackAction
    data class SkipToQueueItem(val entryId: String) : PlaybackAction
    data class SetRepeatMode(val mode: PlaybackRepeatMode) : PlaybackAction
    data object CycleRepeatMode : PlaybackAction
    data object ToggleShuffle : PlaybackAction
    data object ClearError : PlaybackAction
    data object ConsumeExternalHandoff : PlaybackAction
    data object Release : PlaybackAction
}
