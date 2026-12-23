package com.desir.music.playback

import com.desir.music.nativecore.CatalogProvider
import java.net.URI

internal sealed interface PlaybackPolicyDecision {
    data object AllowBackground : PlaybackPolicyDecision
    data object AllowForegroundOnly : PlaybackPolicyDecision
    data class ExternalHandoff(val url: String) : PlaybackPolicyDecision
    data class Reject(val error: PlaybackError) : PlaybackPolicyDecision
}

internal object PlaybackPolicy {
    const val MAX_TRANSIENT_RETRIES = 1
    const val AUDIUS_CREATOR_HOST = "creatornode.audius.co"
    const val AUDIUS_VALIDATOR_HOST =
        "validator.eeba4a6ca56a0d87af802270217c2a51.r2.cloudflarestorage.com"

    fun evaluate(origin: PlaybackOrigin): PlaybackPolicyDecision = when (origin) {
        is PlaybackOrigin.LocalAudio -> {
            if (isValidContentUri(origin.contentUri)) {
                PlaybackPolicyDecision.AllowBackground
            } else {
                PlaybackPolicyDecision.Reject(PlaybackError.InvalidLocalUri())
            }
        }
        is PlaybackOrigin.ProviderDirect -> {
            if (origin.sourceId.value.isBlank()) {
                PlaybackPolicyDecision.Reject(PlaybackError.Unavailable())
            } else {
                when (origin.sourceId.provider) {
                    // Audius remains strictly foreground-only until background playback
                    // rights are explicitly confirmed, regardless of caller flags.
                    CatalogProvider.AUDIUS -> PlaybackPolicyDecision.AllowForegroundOnly
                    // iTunes Search API does not provide authorized native direct audio.
                    CatalogProvider.ITUNES -> PlaybackPolicyDecision.Reject(PlaybackError.Unavailable())
                }
            }
        }
        is PlaybackOrigin.ExternalListing -> {
            if (isSafeHttpsUrl(origin.url)) {
                PlaybackPolicyDecision.ExternalHandoff(origin.url)
            } else {
                PlaybackPolicyDecision.Reject(PlaybackError.Unavailable())
            }
        }
        is PlaybackOrigin.Restricted -> PlaybackPolicyDecision.Reject(PlaybackError.Restricted())
        is PlaybackOrigin.Unavailable -> PlaybackPolicyDecision.Reject(PlaybackError.Unavailable())
    }

    fun capabilitiesFor(
        origin: PlaybackOrigin?,
        canSeek: Boolean = false,
        canSkipPrevious: Boolean = false,
        canSkipNext: Boolean = false,
    ): PlaybackCapabilities {
        if (origin == null) return PlaybackCapabilities()
        return when (evaluate(origin)) {
            PlaybackPolicyDecision.AllowBackground -> PlaybackCapabilities(
                canPlayNative = true,
                backgroundAllowed = true,
                mediaNotificationAllowed = true,
                lockScreenAllowed = true,
                foregroundOnly = false,
                externalHandoffOnly = false,
                canSeek = canSeek,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
            )
            PlaybackPolicyDecision.AllowForegroundOnly -> PlaybackCapabilities(
                canPlayNative = true,
                backgroundAllowed = false,
                mediaNotificationAllowed = false,
                lockScreenAllowed = false,
                foregroundOnly = true,
                externalHandoffOnly = false,
                canSeek = canSeek,
                canSkipPrevious = canSkipPrevious,
                canSkipNext = canSkipNext,
            )
            is PlaybackPolicyDecision.ExternalHandoff -> PlaybackCapabilities(
                canPlayNative = false,
                backgroundAllowed = false,
                mediaNotificationAllowed = false,
                lockScreenAllowed = false,
                foregroundOnly = false,
                externalHandoffOnly = true,
            )
            is PlaybackPolicyDecision.Reject -> PlaybackCapabilities()
        }
    }

    fun isBackgroundEligibleQueue(items: List<PlaybackQueueItem>): Boolean =
        items.isNotEmpty() && items.all { evaluate(it.track.origin) == PlaybackPolicyDecision.AllowBackground }

    fun lifecycleErrorFor(origin: PlaybackOrigin, isAppInForeground: Boolean): PlaybackError? {
        return when (val decision = evaluate(origin)) {
            PlaybackPolicyDecision.AllowBackground -> null
            PlaybackPolicyDecision.AllowForegroundOnly ->
                if (isAppInForeground) null else PlaybackError.ForegroundOnlyBlocked()
            is PlaybackPolicyDecision.ExternalHandoff ->
                PlaybackError.ExternalHandoffRequired(decision.url)
            is PlaybackPolicyDecision.Reject -> decision.error
        }
    }

    fun isValidContentUri(uri: String): Boolean {
        if (uri.isBlank() || uri.length > 2048 || uri.any { it.isISOControl() }) return false
        return uri.startsWith("content://") && uri.length > "content://".length
    }

    fun isSafeHttpsUrl(url: String): Boolean {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return false
        return parsed.scheme.equals("https", ignoreCase = true) &&
            !parsed.host.isNullOrBlank() &&
            parsed.userInfo == null &&
            (parsed.port == -1 || parsed.port == 443)
    }

    fun isApprovedDirectStreamUrl(provider: CatalogProvider, url: String): Boolean {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false
        if (parsed.userInfo != null) return false
        if (parsed.port != -1 && parsed.port != 443) return false
        val host = parsed.host?.lowercase() ?: return false
        return when (provider) {
            CatalogProvider.AUDIUS ->
                host == AUDIUS_CREATOR_HOST ||
                    host.endsWith(".mainnet.audiusindex.org") ||
                    host == "v.monophonic.digital"
            CatalogProvider.ITUNES -> false
        }
    }

    fun isApprovedRedirect(
        requestHost: String,
        responseCode: Int,
        targetScheme: String?,
        targetPort: Int,
        targetHost: String?,
        hasCredentials: Boolean,
    ): Boolean {
        return responseCode in listOf(307, 308) &&
            requestHost.equals(AUDIUS_CREATOR_HOST, ignoreCase = true) &&
            targetScheme.equals("https", ignoreCase = true) &&
            targetPort == 443 &&
            !hasCredentials &&
            targetHost.equals(AUDIUS_VALIDATOR_HOST, ignoreCase = true)
    }

    fun isAllowedAudioContentType(contentType: String?): Boolean {
        val normalized = contentType?.substringBefore(';')?.trim()?.lowercase() ?: return false
        return normalized in setOf(
            "audio/mpeg",
            "audio/mp3",
            "audio/mp4",
            "audio/aac",
            "audio/ogg",
            "audio/flac",
            "audio/wav",
            "audio/x-wav",
            "audio/webm",
            "application/octet-stream",
        )
    }

    fun shouldRetryMediaLoad(
        errorCount: Int,
        httpStatus: Int?,
        isPolicyOrSourceFailure: Boolean,
        isLocalAccessFailure: Boolean,
        canRefreshExpiredSource: Boolean,
    ): Boolean {
        if (errorCount > MAX_TRANSIENT_RETRIES) return false
        if (isPolicyOrSourceFailure || isLocalAccessFailure) return false
        if (httpStatus != null) {
            return when {
                httpStatus in 500..599 || httpStatus == 408 -> true
                (httpStatus == 403 || httpStatus == 410) && canRefreshExpiredSource -> true
                else -> false
            }
        }
        return true
    }

    fun nextRepeatMode(current: PlaybackRepeatMode): PlaybackRepeatMode = when (current) {
        PlaybackRepeatMode.OFF -> PlaybackRepeatMode.ALL
        PlaybackRepeatMode.ALL -> PlaybackRepeatMode.ONE
        PlaybackRepeatMode.ONE -> PlaybackRepeatMode.OFF
    }

    fun isValidMove(size: Int, fromIndex: Int, toIndex: Int): Boolean =
        size > 1 && fromIndex in 0 until size && toIndex in 0 until size && fromIndex != toIndex
}
