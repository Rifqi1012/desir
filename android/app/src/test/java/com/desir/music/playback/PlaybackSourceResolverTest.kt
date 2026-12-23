package com.desir.music.playback

import com.desir.music.nativecore.CatalogFailure
import com.desir.music.nativecore.CatalogFailureKind
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogPlayback
import com.desir.music.nativecore.CatalogPlaybackResolver
import com.desir.music.nativecore.CatalogProvider
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSourceResolverTest {
    @Test
    fun resolvesAndCachesVolatileDirectUrlThenAllowsSingleExpiryRefresh() {
        val foreground = AtomicBoolean(true)
        val calls = AtomicInteger(0)
        val fakeCatalog = object : CatalogPlaybackResolver {
            override suspend fun resolvePlayback(id: CatalogId): CatalogPlayback {
                val n = calls.incrementAndGet()
                return CatalogPlayback.DirectAudio(
                    url = "https://creatornode.audius.co/v1/tracks/${id.value}/stream?sig=$n",
                    backgroundAllowed = false,
                )
            }
        }
        val resolver = PlaybackSourceResolver(fakeCatalog, foreground::get)
        val uri = resolver.buildResolveUri("entry-1", CatalogId(CatalogProvider.AUDIUS, "track42"))

        // First resolution calls provider and caches volatile URL for Range reads/seeks.
        val first = resolver.resolveBlockingForMediaLoader(uri)
        assertEquals("https://creatornode.audius.co/v1/tracks/track42/stream?sig=1", first)
        assertEquals(1, calls.get())

        // Second open reuses volatile URL without hitting provider again.
        val second = resolver.resolveBlockingForMediaLoader(uri)
        assertEquals(first, second)
        assertEquals(1, calls.get())

        // Simulated 403/410 expiry invalidates once and allows exactly one fresh re-resolve.
        assertTrue(resolver.canRefreshByResolvedUrl(first))
        assertTrue(resolver.invalidateExpiredByResolvedUrl(first))
        val refreshed = resolver.resolveBlockingForMediaLoader(uri)
        assertEquals("https://creatornode.audius.co/v1/tracks/track42/stream?sig=2", refreshed)
        assertEquals(2, calls.get())

        // Second expiry cannot refresh again (prevents infinite loops).
        assertFalse(resolver.canRefreshByResolvedUrl(refreshed))
        assertFalse(resolver.invalidateExpiredByResolvedUrl(refreshed))

        // Clearing volatile store wipes transient URLs.
        resolver.clearVolatileUrls()
        val afterClear = resolver.resolveBlockingForMediaLoader(uri)
        assertEquals("https://creatornode.audius.co/v1/tracks/track42/stream?sig=3", afterClear)
    }

    @Test
    fun blocksForegroundOnlyResolutionWhenBackgrounded() {
        val foreground = AtomicBoolean(false)
        val calls = AtomicInteger(0)
        val fakeCatalog = object : CatalogPlaybackResolver {
            override suspend fun resolvePlayback(id: CatalogId): CatalogPlayback {
                calls.incrementAndGet()
                return CatalogPlayback.DirectAudio(
                    url = "https://creatornode.audius.co/v1/tracks/${id.value}/stream",
                    backgroundAllowed = false,
                )
            }
        }
        val resolver = PlaybackSourceResolver(fakeCatalog, foreground::get)
        val uri = resolver.buildResolveUri("entry-bg", CatalogId(CatalogProvider.AUDIUS, "track99"))

        val error = assertThrows(PlaybackSourceException::class.java) {
            resolver.resolveBlockingForMediaLoader(uri)
        }
        assertTrue(error.playbackError is PlaybackError.ForegroundOnlyBlocked)
        assertEquals(0, calls.get())
    }

    @Test
    fun mapsRestrictedUnavailableExternalAndNetworkFailures() {
        val foreground = AtomicBoolean(true)

        val restrictedResolver = PlaybackSourceResolver(
            catalogResolver = object : CatalogPlaybackResolver {
                override suspend fun resolvePlayback(id: CatalogId) = CatalogPlayback.Restricted
            },
            isForegroundProvider = foreground::get,
        )
        val uri = restrictedResolver.buildResolveUri("e1", CatalogId(CatalogProvider.AUDIUS, "r1"))
        val restrictedError = assertThrows(PlaybackSourceException::class.java) {
            restrictedResolver.resolveBlockingForMediaLoader(uri)
        }
        assertTrue(restrictedError.playbackError is PlaybackError.Restricted)

        val timeoutResolver = PlaybackSourceResolver(
            catalogResolver = object : CatalogPlaybackResolver {
                override suspend fun resolvePlayback(id: CatalogId): CatalogPlayback {
                    throw CatalogFailure("Timed out", CatalogFailureKind.TIMEOUT)
                }
            },
            isForegroundProvider = foreground::get,
        )
        val timeoutError = assertThrows(PlaybackSourceException::class.java) {
            timeoutResolver.resolveBlockingForMediaLoader(uri)
        }
        assertTrue(timeoutError.playbackError is PlaybackError.Timeout)

        // Rejects unapproved direct stream host even if returned by a faulty provider.
        val unapprovedHostResolver = PlaybackSourceResolver(
            catalogResolver = object : CatalogPlaybackResolver {
                override suspend fun resolvePlayback(id: CatalogId) =
                    CatalogPlayback.DirectAudio("https://evil.example.com/track.mp3", false)
            },
            isForegroundProvider = foreground::get,
        )
        val hostError = assertThrows(PlaybackSourceException::class.java) {
            unapprovedHostResolver.resolveBlockingForMediaLoader(uri)
        }
        assertTrue(hostError.playbackError is PlaybackError.Unavailable)
    }
}
