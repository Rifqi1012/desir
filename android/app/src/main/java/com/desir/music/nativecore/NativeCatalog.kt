package com.desir.music.nativecore

import com.desir.music.nativecore.generated.CoreException
import com.desir.music.nativecore.generated.CoreSession
import com.desir.music.nativecore.generated.InternalException
import com.desir.music.nativecore.generated.MusicAlbum
import com.desir.music.nativecore.generated.MusicArtist
import com.desir.music.nativecore.generated.MusicException
import com.desir.music.nativecore.generated.MusicPlaybackAvailability
import com.desir.music.nativecore.generated.MusicPlaybackSource
import com.desir.music.nativecore.generated.MusicProviderId
import com.desir.music.nativecore.generated.MusicRequest
import com.desir.music.nativecore.generated.MusicSourceId
import com.desir.music.nativecore.generated.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class CatalogProvider(val label: String) {
    AUDIUS("Audius"),
    ITUNES("iTunes Store · Indonesia"),
}

internal data class CatalogId(val provider: CatalogProvider, val value: String)
internal data class CatalogArtist(val id: CatalogId?, val name: String)
internal data class CatalogAlbum(
    val id: CatalogId?,
    val title: String,
    val artist: CatalogArtist?,
    val releaseDate: String?,
)

internal data class CatalogTrack(
    val id: CatalogId,
    val title: String,
    val artist: CatalogArtist?,
    val album: CatalogAlbum?,
    val artwork: String?,
    val releaseDate: String?,
    val durationMs: ULong?,
    val attribution: String?,
    val license: String?,
    val availability: CatalogAvailability,
)

internal enum class CatalogAvailability(val label: String) {
    DIRECT_ELIGIBLE("Eligible for direct audio · check access"),
    EXTERNAL_LISTING("Official store listing · account or purchase may apply"),
    RESTRICTED("Restricted"),
    UNAVAILABLE("Playback unavailable"),
}

internal data class CatalogPage(val tracks: List<CatalogTrack>, val next: String?)

internal data class CatalogCapabilities(
    val provider: CatalogProvider,
    val artist: Boolean,
    val album: Boolean,
    val trending: Boolean,
    val newReleases: Boolean,
    val directAudio: Boolean,
    val backgroundPlayback: Boolean,
    val externalListing: Boolean,
)

internal sealed interface CatalogPlayback {
    class DirectAudio(val url: String, val backgroundAllowed: Boolean) : CatalogPlayback
    class ExternalListing(val url: String) : CatalogPlayback
    data object Restricted : CatalogPlayback
    data object Unavailable : CatalogPlayback
}

internal enum class CatalogFailureKind {
    INVALID_INPUT,
    UNSUPPORTED,
    NOT_FOUND,
    ACCESS_DENIED,
    RATE_LIMITED,
    NETWORK,
    TIMEOUT,
    HTTP,
    INVALID_RESPONSE,
    CLOSED,
    RUNTIME,
}

internal class CatalogFailure(
    message: String,
    val kind: CatalogFailureKind = CatalogFailureKind.RUNTIME,
    val httpStatus: Int? = null,
    val retryAfterSeconds: Long? = null,
) : Exception(message)

internal interface CatalogPlaybackResolver {
    suspend fun resolvePlayback(id: CatalogId): CatalogPlayback
}

internal object NativeCatalog : CatalogPlaybackResolver {
    suspend fun capabilities(): List<CatalogCapabilities> = call {
        capabilities().map {
            CatalogCapabilities(
                provider = it.provider.toCatalog(),
                artist = it.artistDetails,
                album = it.albumDetails,
                trending = it.trending,
                newReleases = it.newReleases,
                directAudio = it.directAudio,
                backgroundPlayback = it.backgroundPlayback,
                externalListing = it.externalListing,
            )
        }
    }

    suspend fun search(provider: CatalogProvider, query: String, cursor: String?): CatalogPage = call {
        val page = search(provider.toNative(), query, cursor)
        CatalogPage(page.tracks.map(MusicTrack::toCatalog), page.next)
    }

    suspend fun track(id: CatalogId): CatalogTrack = call { track(id.toNative()).toCatalog() }
    suspend fun artist(id: CatalogId): CatalogArtist = call { artist(id.toNative()).toCatalog() }
    suspend fun album(id: CatalogId): CatalogAlbum = call { album(id.toNative()).toCatalog() }
    suspend fun trending(provider: CatalogProvider): List<CatalogTrack> = call {
        trending(provider.toNative()).map(MusicTrack::toCatalog)
    }

    suspend fun newReleases(provider: CatalogProvider): List<CatalogAlbum> = call {
        newReleases(provider.toNative()).map(MusicAlbum::toCatalog)
    }

    suspend fun artwork(url: String): ByteArray = call { artwork(url) }

    override suspend fun resolvePlayback(id: CatalogId): CatalogPlayback = playback(id)

    suspend fun playback(id: CatalogId): CatalogPlayback = call {
        when (val source = resolvePlayback(id.toNative())) {
            is MusicPlaybackSource.DirectAudio ->
                CatalogPlayback.DirectAudio(source.url, source.backgroundAllowed)
            is MusicPlaybackSource.ExternalListing ->
                CatalogPlayback.ExternalListing(source.url)
            MusicPlaybackSource.Restricted -> CatalogPlayback.Restricted
            MusicPlaybackSource.Unavailable -> CatalogPlayback.Unavailable
        }
    }

    private suspend fun <T> call(block: suspend MusicRequest.() -> T): T = withContext(Dispatchers.IO) {
        try {
            CoreSession.open().use { session ->
                try {
                    session.newCatalogRequest().use { request ->
                        try {
                            request.block()
                        } finally {
                            request.cancel()
                        }
                    }
                } finally {
                    session.shutdown()
                }
            }
        } catch (error: MusicException) {
            if (error is MusicException.Cancelled) throw CancellationException("Catalog request cancelled")
            throw error.toCatalogFailure()
        } catch (_: CoreException) {
            throw CatalogFailure("Native session unavailable.", CatalogFailureKind.RUNTIME)
        } catch (_: LinkageError) {
            throw CatalogFailure("Native library unavailable.", CatalogFailureKind.RUNTIME)
        } catch (_: InternalException) {
            throw CatalogFailure("Unexpected native bridge error.", CatalogFailureKind.RUNTIME)
        }
    }
}

private fun MusicException.toCatalogFailure(): CatalogFailure = when (this) {
    is MusicException.InvalidInput -> CatalogFailure(
        "Invalid request. Use a shorter search query or start a new search.",
        CatalogFailureKind.INVALID_INPUT,
    )
    is MusicException.Unsupported -> CatalogFailure(
        "This provider does not support that operation.",
        CatalogFailureKind.UNSUPPORTED,
    )
    is MusicException.NotFound -> CatalogFailure(
        "Item no longer found in this catalog.",
        CatalogFailureKind.NOT_FOUND,
    )
    is MusicException.AccessDenied -> CatalogFailure(
        "This provider denied access.",
        CatalogFailureKind.ACCESS_DENIED,
    )
    is MusicException.RateLimited -> CatalogFailure(
        retryAfterSeconds?.let { "Provider rate limit. Try again after $it seconds." }
            ?: "Provider rate limit. Try again later.",
        CatalogFailureKind.RATE_LIMITED,
        retryAfterSeconds = retryAfterSeconds?.toLong(),
    )
    is MusicException.Network -> CatalogFailure(
        "Could not connect securely. Check your connection and retry.",
        CatalogFailureKind.NETWORK,
    )
    is MusicException.Timeout -> CatalogFailure(
        "The request timed out. Try again.",
        CatalogFailureKind.TIMEOUT,
    )
    is MusicException.Http -> CatalogFailure(
        "Provider returned HTTP $status.",
        CatalogFailureKind.HTTP,
        httpStatus = status.toInt(),
    )
    is MusicException.InvalidResponse -> CatalogFailure(
        "Provider returned invalid or oversized data.",
        CatalogFailureKind.INVALID_RESPONSE,
    )
    is MusicException.Closed -> CatalogFailure(
        "Provider session closed.",
        CatalogFailureKind.CLOSED,
    )
    is MusicException.Cancelled -> CatalogFailure("Request cancelled.", CatalogFailureKind.RUNTIME)
    is MusicException.Runtime -> CatalogFailure(
        "Native provider request failed.",
        CatalogFailureKind.RUNTIME,
    )
}

private fun CatalogProvider.toNative(): MusicProviderId = when (this) {
    CatalogProvider.AUDIUS -> MusicProviderId.AUDIUS
    CatalogProvider.ITUNES -> MusicProviderId.ITUNES
}

private fun MusicProviderId.toCatalog(): CatalogProvider = when (this) {
    MusicProviderId.AUDIUS -> CatalogProvider.AUDIUS
    MusicProviderId.ITUNES -> CatalogProvider.ITUNES
}

private fun CatalogId.toNative() = MusicSourceId(provider.toNative(), value)
private fun MusicSourceId.toCatalog() = CatalogId(provider.toCatalog(), value)
private fun MusicArtist.toCatalog() = CatalogArtist(id?.toCatalog(), name)
private fun MusicAlbum.toCatalog() = CatalogAlbum(id?.toCatalog(), title, artist?.toCatalog(), releaseDate)

private fun MusicTrack.toCatalog() = CatalogTrack(
    id.toCatalog(),
    title,
    artist?.toCatalog(),
    album?.toCatalog(),
    artwork,
    releaseDate,
    durationMs,
    attributionUrl,
    license,
    when (availability) {
        MusicPlaybackAvailability.DIRECT_ELIGIBLE -> CatalogAvailability.DIRECT_ELIGIBLE
        MusicPlaybackAvailability.EXTERNAL_LISTING -> CatalogAvailability.EXTERNAL_LISTING
        MusicPlaybackAvailability.RESTRICTED -> CatalogAvailability.RESTRICTED
        MusicPlaybackAvailability.UNAVAILABLE -> CatalogAvailability.UNAVAILABLE
    },
)
