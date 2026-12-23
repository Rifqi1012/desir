package com.desir.music.playback

import com.desir.music.nativecore.CatalogFailure
import com.desir.music.nativecore.CatalogFailureKind
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogPlayback
import com.desir.music.nativecore.CatalogPlaybackResolver
import com.desir.music.nativecore.CatalogProvider
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking

internal class PlaybackSourceException(
    val playbackError: PlaybackError,
    cause: Throwable? = null,
) : IOException(playbackError.message, cause)

/**
 * Holds resolved transient provider stream URLs strictly in volatile memory for
 * the active playback session. Never written to disk or MediaItem metadata.
 */
internal class VolatileStreamUrlStore {
    private data class Entry(
        val url: String,
        val refreshCount: Int,
    )

    private val urls = ConcurrentHashMap<String, Entry>()
    private val refreshAttempts = ConcurrentHashMap<String, Int>()

    fun get(key: String): String? = urls[key]?.url

    fun put(key: String, url: String) {
        val attempts = refreshAttempts[key] ?: 0
        urls[key] = Entry(url, attempts)
    }

    fun invalidateForExpiry(key: String): Boolean {
        urls.remove(key)
        val next = (refreshAttempts[key] ?: 0) + 1
        refreshAttempts[key] = next
        return next <= PlaybackPolicy.MAX_TRANSIENT_RETRIES
    }

    fun canRefresh(key: String): Boolean =
        (refreshAttempts[key] ?: 0) < PlaybackPolicy.MAX_TRANSIENT_RETRIES

    fun invalidateByUrl(url: String): Boolean {
        val key = urls.entries.firstOrNull { it.value.url == url }?.key ?: return false
        return invalidateForExpiry(key)
    }

    fun canRefreshByUrl(url: String): Boolean {
        val key = urls.entries.firstOrNull { it.value.url == url }?.key ?: return false
        return canRefresh(key)
    }

    fun remove(key: String) {
        urls.remove(key)
        refreshAttempts.remove(key)
    }

    fun clear() {
        urls.clear()
        refreshAttempts.clear()
    }
}

/**
 * Lazily resolves provider playback URIs off the player looper when Media3 is
 * about to open a track, while enforcing provider capability and lifecycle policy.
 */
internal class PlaybackSourceResolver(
    private val catalogResolver: CatalogPlaybackResolver,
    private val isForegroundProvider: () -> Boolean,
    private val volatileStore: VolatileStreamUrlStore = VolatileStreamUrlStore(),
) {
    private val activeJob = AtomicReference<Job?>(null)

    fun buildResolveUri(entryId: String, sourceId: CatalogId): String {
        val encodedId = URLEncoder.encode(sourceId.value, StandardCharsets.UTF_8.name())
        val encodedEntry = URLEncoder.encode(entryId, StandardCharsets.UTF_8.name())
        return "$RESOLVE_SCHEME://${sourceId.provider.name.lowercase()}/$encodedId?entry=$encodedEntry"
    }

    fun isResolveUri(uri: String?): Boolean =
        uri != null && uri.startsWith("$RESOLVE_SCHEME://")

    fun parseResolveKey(uri: String): ResolveRequest? {
        if (!isResolveUri(uri)) return null
        val parsed = runCatching { URI(uri) }.getOrNull() ?: return null
        val provider = when (parsed.host?.lowercase()) {
            "audius" -> CatalogProvider.AUDIUS
            "itunes" -> CatalogProvider.ITUNES
            else -> return null
        }
        val rawPath = parsed.rawPath?.trimStart('/') ?: return null
        val sourceSegment = rawPath.substringBefore('/').takeIf { it.isNotBlank() } ?: return null
        val sourceValue = URLDecoder.decode(sourceSegment, StandardCharsets.UTF_8.name())
            .takeIf { it.isNotBlank() } ?: return null
        val entryId = parsed.rawQuery
            ?.split('&')
            ?.firstNotNullOfOrNull { param ->
                val parts = param.split('=', limit = 2)
                if (parts.size == 2 && parts[0] == "entry") {
                    URLDecoder.decode(parts[1], StandardCharsets.UTF_8.name())
                } else {
                    null
                }
            }
            ?.takeIf { it.isNotBlank() }
            ?: sourceValue
        return ResolveRequest(
            cacheKey = "$entryId:${provider.name}:$sourceValue",
            sourceId = CatalogId(provider, sourceValue),
        )
    }

    fun invalidateExpiredUri(uri: String): Boolean {
        val request = parseResolveKey(uri) ?: return false
        return volatileStore.invalidateForExpiry(request.cacheKey)
    }

    fun canRefreshExpiredUri(uri: String): Boolean {
        val request = parseResolveKey(uri) ?: return false
        return volatileStore.canRefresh(request.cacheKey)
    }

    fun invalidateExpiredByResolvedUrl(url: String): Boolean =
        volatileStore.invalidateByUrl(url)

    fun canRefreshByResolvedUrl(url: String): Boolean =
        volatileStore.canRefreshByUrl(url)

    fun clearVolatileUrls() {
        cancelActiveResolution()
        volatileStore.clear()
    }

    fun cancelActiveResolution() {
        activeJob.getAndSet(null)?.cancel()
    }

    @Throws(IOException::class)
    fun resolveBlockingForMediaLoader(uri: String): String {
        val request = parseResolveKey(uri)
            ?: throw PlaybackSourceException(PlaybackError.Unavailable())

        val initialOrigin = PlaybackOrigin.ProviderDirect(
            sourceId = request.sourceId,
            backgroundAllowed = false,
        )
        PlaybackPolicy.lifecycleErrorFor(initialOrigin, isForegroundProvider())?.let { error ->
            throw PlaybackSourceException(error)
        }

        volatileStore.get(request.cacheKey)?.let { cachedUrl ->
            if (PlaybackPolicy.isApprovedDirectStreamUrl(request.sourceId.provider, cachedUrl)) {
                return cachedUrl
            }
            volatileStore.remove(request.cacheKey)
        }

        return try {
            runBlocking {
                val job = coroutineContext[Job]
                activeJob.getAndSet(job)?.cancel()
                try {
                    resolveSuspend(request)
                } finally {
                    activeJob.compareAndSet(job, null)
                }
            }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Playback source resolution interrupted.", interrupted)
        } catch (cancelled: CancellationException) {
            throw IOException("Playback source resolution cancelled.", cancelled)
        }
    }

    suspend fun resolveSuspend(request: ResolveRequest): String {
        val initialOrigin = PlaybackOrigin.ProviderDirect(
            sourceId = request.sourceId,
            backgroundAllowed = false,
        )
        PlaybackPolicy.lifecycleErrorFor(initialOrigin, isForegroundProvider())?.let { error ->
            throw PlaybackSourceException(error)
        }

        val resolved = try {
            catalogResolver.resolvePlayback(request.sourceId)
        } catch (failure: CatalogFailure) {
            throw PlaybackSourceException(failure.toPlaybackError(), failure)
        }

        return when (resolved) {
            is CatalogPlayback.DirectAudio -> {
                val resolvedOrigin = PlaybackOrigin.ProviderDirect(
                    sourceId = request.sourceId,
                    backgroundAllowed = resolved.backgroundAllowed,
                )
                PlaybackPolicy.lifecycleErrorFor(resolvedOrigin, isForegroundProvider())?.let { error ->
                    throw PlaybackSourceException(error)
                }
                if (!PlaybackPolicy.isApprovedDirectStreamUrl(request.sourceId.provider, resolved.url)) {
                    throw PlaybackSourceException(PlaybackError.Unavailable())
                }
                volatileStore.put(request.cacheKey, resolved.url)
                resolved.url
            }
            is CatalogPlayback.ExternalListing -> throw PlaybackSourceException(
                PlaybackError.ExternalHandoffRequired(resolved.url),
            )
            CatalogPlayback.Restricted -> throw PlaybackSourceException(PlaybackError.Restricted())
            CatalogPlayback.Unavailable -> throw PlaybackSourceException(PlaybackError.Unavailable())
        }
    }

    data class ResolveRequest(
        val cacheKey: String,
        val sourceId: CatalogId,
    )

    companion object {
        const val RESOLVE_SCHEME = "desir-resolve"
    }
}

internal fun CatalogFailure.toPlaybackError(): PlaybackError = when (kind) {
    CatalogFailureKind.NETWORK -> PlaybackError.Network(message.orEmpty())
    CatalogFailureKind.TIMEOUT -> PlaybackError.Timeout(message.orEmpty())
    CatalogFailureKind.HTTP -> PlaybackError.HttpFailure(httpStatus ?: 0, message.orEmpty())
    CatalogFailureKind.ACCESS_DENIED -> PlaybackError.Restricted(message.orEmpty())
    CatalogFailureKind.NOT_FOUND, CatalogFailureKind.UNSUPPORTED ->
        PlaybackError.Unavailable(message.orEmpty())
    CatalogFailureKind.RATE_LIMITED -> PlaybackError.HttpFailure(429, message.orEmpty())
    CatalogFailureKind.INVALID_INPUT,
    CatalogFailureKind.INVALID_RESPONSE,
    CatalogFailureKind.CLOSED,
    CatalogFailureKind.RUNTIME,
    -> PlaybackError.Unexpected(message.orEmpty())
}
