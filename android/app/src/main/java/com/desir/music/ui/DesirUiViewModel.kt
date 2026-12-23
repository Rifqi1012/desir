package com.desir.music.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.desir.music.nativecore.CatalogAlbum
import com.desir.music.nativecore.CatalogArtist
import com.desir.music.nativecore.CatalogCapabilities
import com.desir.music.nativecore.CatalogFailure
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogPage
import com.desir.music.nativecore.CatalogProvider
import com.desir.music.nativecore.CatalogTrack
import com.desir.music.nativecore.NativeCatalog
import com.desir.music.playback.LocalAudioResolver
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackController
import com.desir.music.playback.PlaybackError
import com.desir.music.playback.PlaybackTrack
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.settings.AppearancePreferencesRepository
import com.desir.music.ui.settings.AppearanceSettings
import com.desir.music.ui.settings.GlassQualityTier
import com.desir.music.ui.settings.ThemePreference
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal interface CatalogGateway {
    suspend fun capabilities(): List<CatalogCapabilities>
    suspend fun trending(provider: CatalogProvider): List<CatalogTrack>
    suspend fun newReleases(provider: CatalogProvider): List<CatalogAlbum>
    suspend fun search(provider: CatalogProvider, query: String, cursor: String?): CatalogPage
    suspend fun artist(id: CatalogId): CatalogArtist
    suspend fun album(id: CatalogId): CatalogAlbum
}

internal object NativeCatalogGateway : CatalogGateway {
    override suspend fun capabilities(): List<CatalogCapabilities> = NativeCatalog.capabilities()
    override suspend fun trending(provider: CatalogProvider): List<CatalogTrack> =
        NativeCatalog.trending(provider)
    override suspend fun newReleases(provider: CatalogProvider): List<CatalogAlbum> =
        NativeCatalog.newReleases(provider)
    override suspend fun search(
        provider: CatalogProvider,
        query: String,
        cursor: String?,
    ): CatalogPage = NativeCatalog.search(provider, query, cursor)
    override suspend fun artist(id: CatalogId): CatalogArtist = NativeCatalog.artist(id)
    override suspend fun album(id: CatalogId): CatalogAlbum = NativeCatalog.album(id)
}

internal sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Ready(
        val trendingTracks: List<CatalogTrack>,
        val newReleases: List<CatalogAlbum>,
        val featuredArtists: List<CatalogArtist>,
    ) : HomeUiState
    data object Empty : HomeUiState
    data class Error(val message: String) : HomeUiState
}

internal data class SearchUiState(
    val query: String = "",
    val provider: CatalogProvider = CatalogProvider.AUDIUS,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasSearched: Boolean = false,
    val tracks: List<CatalogTrack> = emptyList(),
    val matchingArtists: List<CatalogArtist> = emptyList(),
    val matchingAlbums: List<CatalogAlbum> = emptyList(),
    val nextCursor: String? = null,
    val errorMessage: String? = null,
)

internal sealed interface ArtistDetailUiState {
    data object Loading : ArtistDetailUiState
    data class Ready(
        val artist: CatalogArtist,
        val tracks: List<CatalogTrack>,
    ) : ArtistDetailUiState
    data class Error(val message: String) : ArtistDetailUiState
}

internal sealed interface AlbumDetailUiState {
    data object Loading : AlbumDetailUiState
    data class Ready(
        val album: CatalogAlbum,
        val tracks: List<CatalogTrack>,
        val coverUrl: String?,
    ) : AlbumDetailUiState
    data class Error(val message: String) : AlbumDetailUiState
}

internal data class LibraryUiState(
    val sessionTracks: List<PlaybackTrack> = emptyList(),
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
)

internal class DesirUiViewModel(
    private val catalog: CatalogGateway,
    private val playbackController: PlaybackController,
    private val localAudioResolver: LocalAudioResolver?,
    private val appearanceRepository: AppearancePreferencesRepository?,
    private val artworkLoader: ArtworkLoader?,
    overrideScope: CoroutineScope? = null,
) : ViewModel() {

    private val uiScope: CoroutineScope = overrideScope ?: viewModelScope

    val appearance: StateFlow<AppearanceSettings> = appearanceRepository?.settings
        ?.stateIn(uiScope, SharingStarted.WhileSubscribed(5_000L), AppearanceSettings())
        ?: MutableStateFlow(AppearanceSettings()).asStateFlow()

    private val _homeState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _artistDetailState = MutableStateFlow<ArtistDetailUiState>(ArtistDetailUiState.Loading)
    val artistDetailState: StateFlow<ArtistDetailUiState> = _artistDetailState.asStateFlow()

    private val _albumDetailState = MutableStateFlow<AlbumDetailUiState>(AlbumDetailUiState.Loading)
    val albumDetailState: StateFlow<AlbumDetailUiState> = _albumDetailState.asStateFlow()

    private val _libraryState = MutableStateFlow(LibraryUiState())
    val libraryState: StateFlow<LibraryUiState> = _libraryState.asStateFlow()

    // Session-only cache of observed catalog tracks for verified ID matching on detail pages.
    private val observedSessionTracks = ConcurrentHashMap<CatalogId, CatalogTrack>()

    private var homeJob: Job? = null
    private var searchJob: Job? = null
    private var searchGeneration: Long = 0L
    private var detailJob: Job? = null

    init {
        refreshHome()
    }

    fun refreshHome() {
        homeJob?.cancel()
        _homeState.value = HomeUiState.Loading
        homeJob = uiScope.launch {
            try {
                val capabilities = catalog.capabilities()
                val audiusCaps = capabilities.firstOrNull { it.provider == CatalogProvider.AUDIUS }
                if (audiusCaps == null) {
                    _homeState.value = HomeUiState.Empty
                    return@launch
                }
                val trendingDeferred = async {
                    if (audiusCaps.trending) catalog.trending(CatalogProvider.AUDIUS) else emptyList()
                }
                val releasesDeferred = async {
                    if (audiusCaps.newReleases) catalog.newReleases(CatalogProvider.AUDIUS) else emptyList()
                }
                val trending = trendingDeferred.await()
                val releases = releasesDeferred.await()
                recordSessionTracks(trending)

                val artists = buildList {
                    trending.mapNotNull { it.artist }.forEach { artist ->
                        if (artist.id != null) add(artist)
                    }
                    releases.mapNotNull { it.artist }.forEach { artist ->
                        if (artist.id != null) add(artist)
                    }
                }.distinctBy { it.id }

                if (trending.isEmpty() && releases.isEmpty()) {
                    _homeState.value = HomeUiState.Empty
                } else {
                    _homeState.value = HomeUiState.Ready(
                        trendingTracks = trending,
                        newReleases = releases,
                        featuredArtists = artists.take(8),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: CatalogFailure) {
                _homeState.value = HomeUiState.Error(
                    failure.message ?: "Could not load discovery catalog.",
                )
            }
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        val sanitized = newQuery.take(240)
        val current = _searchState.value
        if (sanitized == current.query) return

        searchJob?.cancel()
        searchGeneration += 1L
        val generation = searchGeneration

        if (sanitized.isBlank()) {
            _searchState.value = SearchUiState(
                query = sanitized,
                provider = current.provider,
            )
            return
        }

        _searchState.value = current.copy(
            query = sanitized,
            isLoading = true,
            isLoadingMore = false,
            errorMessage = null,
        )

        searchJob = uiScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            executeSearch(
                provider = _searchState.value.provider,
                query = sanitized.trim(),
                cursor = null,
                append = false,
                generation = generation,
            )
        }
    }

    fun submitSearchNow() {
        val current = _searchState.value
        val trimmed = current.query.trim()
        if (trimmed.isEmpty()) return
        searchJob?.cancel()
        searchGeneration += 1L
        val generation = searchGeneration
        _searchState.value = current.copy(
            isLoading = true,
            isLoadingMore = false,
            errorMessage = null,
        )
        searchJob = uiScope.launch {
            executeSearch(
                provider = current.provider,
                query = trimmed,
                cursor = null,
                append = false,
                generation = generation,
            )
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchGeneration += 1L
        _searchState.value = SearchUiState(provider = _searchState.value.provider)
    }

    fun selectSearchProvider(provider: CatalogProvider) {
        val current = _searchState.value
        if (current.provider == provider) return
        searchJob?.cancel()
        searchGeneration += 1L
        val generation = searchGeneration
        val trimmed = current.query.trim()

        if (trimmed.isEmpty()) {
            _searchState.value = SearchUiState(provider = provider)
            return
        }

        _searchState.value = SearchUiState(
            query = current.query,
            provider = provider,
            isLoading = true,
        )
        searchJob = uiScope.launch {
            executeSearch(
                provider = provider,
                query = trimmed,
                cursor = null,
                append = false,
                generation = generation,
            )
        }
    }

    fun loadMoreSearchResults() {
        val current = _searchState.value
        val cursor = current.nextCursor ?: return
        if (current.isLoading || current.isLoadingMore) return
        val trimmed = current.query.trim()
        if (trimmed.isEmpty()) return

        val generation = searchGeneration
        _searchState.value = current.copy(isLoadingMore = true, errorMessage = null)
        searchJob = uiScope.launch {
            executeSearch(
                provider = current.provider,
                query = trimmed,
                cursor = cursor,
                append = true,
                generation = generation,
            )
        }
    }

    private suspend fun executeSearch(
        provider: CatalogProvider,
        query: String,
        cursor: String?,
        append: Boolean,
        generation: Long,
    ) {
        try {
            val page = catalog.search(provider, query, cursor)
            if (generation != searchGeneration) return
            recordSessionTracks(page.tracks)

            val combinedTracks = if (append) {
                (_searchState.value.tracks + page.tracks).distinctBy { it.id }
            } else {
                page.tracks.distinctBy { it.id }
            }

            val supportsDetails = provider == CatalogProvider.AUDIUS
            val artists = if (supportsDetails) {
                combinedTracks.mapNotNull { it.artist }.filter { it.id != null }.distinctBy { it.id }.take(6)
            } else {
                emptyList()
            }
            val albums = if (supportsDetails) {
                combinedTracks.mapNotNull { it.album }.filter { it.id != null }.distinctBy { it.id }.take(6)
            } else {
                emptyList()
            }

            _searchState.value = _searchState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                hasSearched = true,
                tracks = combinedTracks,
                matchingArtists = artists,
                matchingAlbums = albums,
                nextCursor = page.next,
                errorMessage = null,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: CatalogFailure) {
            if (generation != searchGeneration) return
            _searchState.value = _searchState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                hasSearched = true,
                errorMessage = failure.message ?: "Search failed. Check your connection and try again.",
            )
        }
    }

    fun loadArtistDetail(id: CatalogId) {
        detailJob?.cancel()
        _artistDetailState.value = ArtistDetailUiState.Loading
        detailJob = uiScope.launch {
            try {
                val artist = catalog.artist(id)
                val searched = if (artist.name.isNotBlank()) {
                    runCatching { catalog.search(id.provider, artist.name, null).tracks }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                recordSessionTracks(searched)
                // Strict provider-scoped ID match only; never merge or guess by artist name.
                val matching = observedSessionTracks.values
                    .filter { it.artist?.id == id }
                    .distinctBy { it.id }
                _artistDetailState.value = ArtistDetailUiState.Ready(
                    artist = artist,
                    tracks = matching,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: CatalogFailure) {
                _artistDetailState.value = ArtistDetailUiState.Error(
                    failure.message ?: "Could not load artist details.",
                )
            }
        }
    }

    fun loadAlbumDetail(id: CatalogId) {
        detailJob?.cancel()
        _albumDetailState.value = AlbumDetailUiState.Loading
        detailJob = uiScope.launch {
            try {
                val album = catalog.album(id)
                val searchSeed = listOfNotNull(album.artist?.name, album.title)
                    .joinToString(" ")
                    .trim()
                val searched = if (searchSeed.isNotBlank()) {
                    runCatching { catalog.search(id.provider, searchSeed.take(240), null).tracks }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                recordSessionTracks(searched)
                // Strict provider-scoped album ID match only.
                val matching = observedSessionTracks.values
                    .filter { it.album?.id == id }
                    .distinctBy { it.id }
                val coverUrl = matching.firstNotNullOfOrNull { it.artwork }
                _albumDetailState.value = AlbumDetailUiState.Ready(
                    album = album,
                    tracks = matching,
                    coverUrl = coverUrl,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: CatalogFailure) {
                _albumDetailState.value = AlbumDetailUiState.Error(
                    failure.message ?: "Could not load album details.",
                )
            }
        }
    }

    fun importLocalUris(uris: List<Uri>, playImmediately: Boolean) {
        val resolver = localAudioResolver ?: return
        if (uris.isEmpty()) return
        _libraryState.value = _libraryState.value.copy(isImporting = true, errorMessage = null)
        uiScope.launch {
            val (resolved, error) = resolver.resolveAll(uris)
            val merged = (_libraryState.value.sessionTracks + resolved).distinctBy { it.id }
            _libraryState.value = LibraryUiState(
                sessionTracks = merged,
                isImporting = false,
                errorMessage = error?.message,
            )
            if (resolved.isNotEmpty()) {
                if (playImmediately) {
                    playbackController.dispatch(
                        PlaybackAction.ReplaceQueue(
                            tracks = resolved,
                            startIndex = 0,
                            autoPlay = true,
                        ),
                    )
                } else {
                    resolved.forEach { track ->
                        playbackController.dispatch(PlaybackAction.AddToQueue(track))
                    }
                }
            }
        }
    }

    fun clearLibraryError() {
        _libraryState.value = _libraryState.value.copy(errorMessage = null)
    }

    fun removeSessionLocalTrack(trackId: String) {
        _libraryState.value = _libraryState.value.copy(
            sessionTracks = _libraryState.value.sessionTracks.filterNot { it.id == trackId },
        )
    }

    fun playCatalogTracks(tracks: List<CatalogTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        recordSessionTracks(tracks)
        val mapped = tracks.map(PlaybackTrack::fromCatalogTrack)
        playbackController.dispatch(
            PlaybackAction.ReplaceQueue(
                tracks = mapped,
                startIndex = startIndex.coerceIn(0, mapped.lastIndex),
                autoPlay = true,
            ),
        )
    }

    fun addCatalogTrackToQueue(track: CatalogTrack) {
        recordSessionTracks(listOf(track))
        playbackController.dispatch(
            PlaybackAction.AddToQueue(PlaybackTrack.fromCatalogTrack(track)),
        )
    }

    fun playLocalSessionTracks(startIndex: Int = 0) {
        val tracks = _libraryState.value.sessionTracks
        if (tracks.isEmpty()) return
        playbackController.dispatch(
            PlaybackAction.ReplaceQueue(
                tracks = tracks,
                startIndex = startIndex.coerceIn(0, tracks.lastIndex),
                autoPlay = true,
            ),
        )
    }

    fun setTheme(theme: ThemePreference) {
        uiScope.launch { appearanceRepository?.setTheme(theme) }
    }

    fun setGlassTier(tier: GlassQualityTier) {
        uiScope.launch { appearanceRepository?.setGlassTier(tier) }
    }

    fun setReduceTransparency(enabled: Boolean) {
        uiScope.launch { appearanceRepository?.setReduceTransparency(enabled) }
    }

    fun setReduceMotion(enabled: Boolean) {
        uiScope.launch { appearanceRepository?.setReduceMotion(enabled) }
    }

    private fun recordSessionTracks(tracks: List<CatalogTrack>) {
        tracks.forEach { track ->
            observedSessionTracks[track.id] = track
            artworkLoader?.registerSessionTrackArtwork(
                trackId = "${track.id.provider.name.lowercase()}:${track.id.value}",
                artworkUrl = track.artwork,
            )
        }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MS = 300L

        fun factory(
            playbackController: PlaybackController,
            localAudioResolver: LocalAudioResolver,
            appearanceRepository: AppearancePreferencesRepository,
            artworkLoader: ArtworkLoader,
            catalog: CatalogGateway = NativeCatalogGateway,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DesirUiViewModel(
                    catalog = catalog,
                    playbackController = playbackController,
                    localAudioResolver = localAudioResolver,
                    appearanceRepository = appearanceRepository,
                    artworkLoader = artworkLoader,
                ) as T
            }
        }
    }
}
