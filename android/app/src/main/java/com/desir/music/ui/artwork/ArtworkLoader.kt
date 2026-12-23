package com.desir.music.ui.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.desir.music.design.DesirDarkColors
import com.desir.music.design.DesirLightColors
import com.desir.music.nativecore.CatalogFailure
import com.desir.music.nativecore.NativeCatalog
import com.desir.music.playback.PlaybackOrigin
import com.desir.music.playback.PlaybackPolicy
import com.desir.music.playback.PlaybackTrack
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

internal sealed interface ArtworkSource {
    data class RemoteApproved(val url: String) : ArtworkSource
    data class LocalEmbedded(val contentUri: String) : ArtworkSource
}

internal data class LoadedArtwork(
    val bitmap: ImageBitmap,
    val byteCount: Int,
    val palette: ArtworkPalette,
)

/**
 * Rights-aware session-only artwork loader.
 *
 * - Provider artwork is fetched exclusively through [NativeCatalog.artwork] (HTTPS host allowlist)
 *   and cached only in volatile memory for the active session, never written to disk.
 * - Local SAF audio artwork is extracted from embedded tags via [MediaMetadataRetriever].
 * - iTunes tracks have no promotional artwork source and always render Desir's original fallback.
 * - Deduplicates concurrent requests, limits decoded dimensions, and computes contrast-safe accents
 *   once per image off the main thread.
 */
internal class ArtworkLoader(private val context: Context) {
    private val appContext = context.applicationContext
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<LoadedArtwork?>>()
    private val sessionTrackArtworkUrls = ConcurrentHashMap<String, String>()

    // 16 MiB bounded in-memory session cache; zero disk persistence.
    private val cache = object : LruCache<String, LoadedArtwork>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: LoadedArtwork): Int =
            value.byteCount.coerceAtLeast(1024)
    }

    fun registerSessionTrackArtwork(trackId: String, artworkUrl: String?) {
        if (!artworkUrl.isNullOrBlank()) {
            sessionTrackArtworkUrls[trackId] = artworkUrl
        }
    }

    fun sourceForTrack(track: PlaybackTrack, catalogArtworkUrl: String? = null): ArtworkSource? {
        return when (val origin = track.origin) {
            is PlaybackOrigin.LocalAudio -> ArtworkSource.LocalEmbedded(origin.contentUri)
            is PlaybackOrigin.ProviderDirect -> {
                val url = catalogArtworkUrl?.takeIf { it.isNotBlank() }
                    ?: sessionTrackArtworkUrls[track.id]
                url?.let(ArtworkSource::RemoteApproved)
            }
            is PlaybackOrigin.ExternalListing,
            is PlaybackOrigin.Restricted,
            is PlaybackOrigin.Unavailable,
            -> null
        }
    }

    fun getCached(source: ArtworkSource, maxDimensionPx: Int): LoadedArtwork? {
        val bucket = sizeBucket(maxDimensionPx)
        return cache.get(cacheKey(source, bucket))
    }

    suspend fun load(source: ArtworkSource, maxDimensionPx: Int = 320): LoadedArtwork? {
        val bucket = sizeBucket(maxDimensionPx)
        val key = cacheKey(source, bucket)
        cache.get(key)?.let { return it }

        val deferred = inFlight.computeIfAbsent(key) {
            loaderScope.async {
                try {
                    fetchAndDecode(source, bucket)?.also { loaded ->
                        cache.put(key, loaded)
                    }
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return withContext(Dispatchers.IO) { deferred.await() }
    }

    fun clearSessionCache() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        sessionTrackArtworkUrls.clear()
        cache.evictAll()
    }

    private suspend fun fetchAndDecode(source: ArtworkSource, targetPx: Int): LoadedArtwork? {
        val bytes = when (source) {
            is ArtworkSource.RemoteApproved -> {
                try {
                    NativeCatalog.artwork(source.url)
                } catch (_: CatalogFailure) {
                    null
                }
            }
            is ArtworkSource.LocalEmbedded -> extractEmbeddedBytes(source.contentUri)
        } ?: return null

        if (bytes.isEmpty() || bytes.size > MAX_ARTWORK_BYTES) return null
        val decoded = decodeDownsampled(bytes, targetPx) ?: return null
        val palette = extractPaletteFromBitmap(decoded)
        val byteCount = decoded.allocationByteCount
        return LoadedArtwork(
            bitmap = decoded.asImageBitmap(),
            byteCount = byteCount,
            palette = palette,
        )
    }

    private fun extractEmbeddedBytes(contentUri: String): ByteArray? {
        if (!PlaybackPolicy.isValidContentUri(contentUri)) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, Uri.parse(contentUri))
            retriever.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeDownsampled(bytes: ByteArray, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return null

        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > targetPx * 2 ||
            (bounds.outHeight / sampleSize) > targetPx * 2
        ) {
            sampleSize *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun extractPaletteFromBitmap(bitmap: Bitmap): ArtworkPalette {
        val scaled = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
        return try {
            val pixels = IntArray(24 * 24)
            scaled.getPixels(pixels, 0, 24, 0, 0, 24, 24)
            DynamicAccentExtractor.extractFromArgbPixels(
                pixels = pixels,
                fallbackDarkAccent = DesirDarkColors.primary,
                fallbackLightAccent = DesirLightColors.primary,
                darkSurface = DesirDarkColors.surface,
                lightSurface = DesirLightColors.surface,
            )
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private fun sizeBucket(px: Int): Int = when {
        px <= 160 -> 160
        px <= 360 -> 360
        else -> 640
    }

    private fun cacheKey(source: ArtworkSource, bucket: Int): String = when (source) {
        is ArtworkSource.RemoteApproved -> "remote:$bucket:${source.url}"
        is ArtworkSource.LocalEmbedded -> "local:$bucket:${source.contentUri}"
    }

    private companion object {
        const val MAX_ARTWORK_BYTES = 2 * 1024 * 1024
    }
}
