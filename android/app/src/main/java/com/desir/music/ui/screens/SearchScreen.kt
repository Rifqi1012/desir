package com.desir.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirSpacing
import com.desir.music.design.LocalDesirColors
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogProvider
import com.desir.music.nativecore.CatalogTrack
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackState
import com.desir.music.playback.PlaybackTrack
import com.desir.music.ui.SearchUiState
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.artwork.ArtworkSource
import com.desir.music.ui.components.AlbumCard
import com.desir.music.ui.components.ArtistCard
import com.desir.music.ui.components.EmptyState
import com.desir.music.ui.components.ErrorState
import com.desir.music.ui.components.GlassButton
import com.desir.music.ui.components.GlassSearchBar
import com.desir.music.ui.components.LoadingSkeleton
import com.desir.music.ui.components.SectionHeader
import com.desir.music.ui.components.TrackListItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchScreen(
    searchState: SearchUiState,
    playbackState: PlaybackState,
    artworkLoader: ArtworkLoader,
    bottomContentPadding: Dp,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onSelectProvider: (CatalogProvider) -> Unit,
    onLoadMore: () -> Unit,
    onPlayCatalogTracks: (List<CatalogTrack>, Int) -> Unit,
    onAddCatalogTrackToQueue: (CatalogTrack) -> Unit,
    onPlaybackAction: (PlaybackAction) -> Unit,
    onOpenArtist: (CatalogId) -> Unit,
    onOpenAlbum: (CatalogId) -> Unit,
) {
    val colors = LocalDesirColors.current
    val focusManager = LocalFocusManager.current
    val activeTrackId = playbackState.currentItem?.track?.id

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(
            start = DesirSpacing.md,
            end = DesirSpacing.md,
            top = DesirSpacing.md,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(DesirSpacing.md),
    ) {
        item(key = "search_header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    modifier = Modifier.semantics { heading() },
                )

                GlassSearchBar(
                    query = searchState.query,
                    onQueryChange = onQueryChange,
                    onSubmit = {
                        focusManager.clearFocus()
                        onSubmitSearch()
                    },
                    onClear = onClearSearch,
                    placeholder = if (searchState.provider == CatalogProvider.AUDIUS) {
                        "Search Audius tracks or creators"
                    } else {
                        "Search iTunes Store Indonesia songs"
                    },
                    loading = searchState.isLoading,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = searchState.provider == CatalogProvider.AUDIUS,
                        onClick = { onSelectProvider(CatalogProvider.AUDIUS) },
                        label = { Text("Audius · Experimental stream") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.accent.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
                            selectedLabelColor = colors.onSurface,
                        ),
                        modifier = Modifier.heightIn(min = DesirSpacing.minTouchTarget),
                    )
                    FilterChip(
                        selected = searchState.provider == CatalogProvider.ITUNES,
                        onClick = { onSelectProvider(CatalogProvider.ITUNES) },
                        label = { Text("iTunes ID · Official links") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.accent.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
                            selectedLabelColor = colors.onSurface,
                        ),
                        modifier = Modifier.heightIn(min = DesirSpacing.minTouchTarget),
                    )
                }

                Text(
                    text = if (searchState.provider == CatalogProvider.AUDIUS) {
                        "Eligible Audius tracks stream in the foreground only. Background playback is disabled until provider rights are confirmed."
                    } else {
                        "Indonesian iTunes Store discovery provides song metadata and official store links only, without in-app streaming or promotional artwork."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted,
                )
            }
        }

        when {
            searchState.query.isBlank() -> {
                item(key = "search_idle") {
                    EmptyState(
                        title = "Search by song or artist",
                        description = if (searchState.provider == CatalogProvider.AUDIUS) {
                            "Enter a track or creator name to search the public Audius catalog."
                        } else {
                            "Enter an Indonesian or international artist or song title to find official iTunes Store listings."
                        },
                    )
                }
            }
            searchState.isLoading && searchState.tracks.isEmpty() -> {
                item(key = "search_loading") {
                    LoadingSkeleton(
                        label = "Searching ${searchState.provider.label}...",
                        rows = 4,
                    )
                }
            }
            searchState.errorMessage != null && searchState.tracks.isEmpty() -> {
                item(key = "search_error") {
                    ErrorState(
                        title = "Search could not complete",
                        message = searchState.errorMessage,
                        retryLabel = "Retry search",
                        onRetry = onSubmitSearch,
                    )
                }
            }
            searchState.hasSearched && searchState.tracks.isEmpty() -> {
                item(key = "search_no_results") {
                    EmptyState(
                        title = "No matches for \"${searchState.query.trim()}\"",
                        description = "Check the spelling or switch catalog source above.",
                    )
                }
            }
            else -> {
                if (searchState.matchingArtists.isNotEmpty()) {
                    item(key = "search_artists_rail") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader(title = "Profiles")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(
                                    items = searchState.matchingArtists,
                                    key = { "${it.id?.provider}:${it.id?.value}" },
                                ) { artist ->
                                    ArtistCard(
                                        artist = artist,
                                        providerLabel = "Audius profile",
                                        onClick = { artist.id?.let(onOpenArtist) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (searchState.matchingAlbums.isNotEmpty()) {
                    item(key = "search_albums_rail") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader(title = "Albums")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(
                                    items = searchState.matchingAlbums,
                                    key = { "${it.id?.provider}:${it.id?.value}" },
                                ) { album ->
                                    AlbumCard(
                                        album = album,
                                        artworkSource = null,
                                        artworkLoader = artworkLoader,
                                        onClick = { album.id?.let(onOpenAlbum) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (searchState.tracks.isNotEmpty()) {
                    item(key = "search_tracks_header") {
                        SectionHeader(
                            title = if (searchState.provider == CatalogProvider.ITUNES) {
                                "Official store listings"
                            } else {
                                "Tracks"
                            },
                            subtitle = "${searchState.tracks.size} result(s) from ${searchState.provider.label}",
                        )
                    }

                    itemsIndexed(
                        items = searchState.tracks,
                        key = { _, track -> "${track.id.provider}:${track.id.value}" },
                    ) { index, catalogTrack ->
                        val playbackTrack = remember(catalogTrack) {
                            PlaybackTrack.fromCatalogTrack(catalogTrack)
                        }
                        val isCurrent = activeTrackId == playbackTrack.id
                        val artworkSource = remember(catalogTrack.artwork) {
                            catalogTrack.artwork?.let(ArtworkSource::RemoteApproved)
                        }
                        TrackListItem(
                            track = playbackTrack,
                            artworkSource = artworkSource,
                            artworkLoader = artworkLoader,
                            isActive = isCurrent,
                            isPlaying = playbackState.isPlaying,
                            onPrimaryAction = {
                                if (searchState.provider == CatalogProvider.ITUNES) {
                                    // Dispatches external handoff without starting ExoPlayer.
                                    onPlayCatalogTracks(listOf(catalogTrack), 0)
                                } else if (isCurrent) {
                                    onPlaybackAction(PlaybackAction.TogglePlayPause)
                                } else {
                                    onPlayCatalogTracks(searchState.tracks, index)
                                }
                            },
                            onAddToQueue = if (searchState.provider == CatalogProvider.AUDIUS) {
                                { onAddCatalogTrackToQueue(catalogTrack) }
                            } else {
                                null
                            },
                            onOpenArtist = catalogTrack.artist?.id?.takeIf {
                                searchState.provider == CatalogProvider.AUDIUS
                            }?.let { id -> { onOpenArtist(id) } },
                        )
                    }
                }

                if (searchState.errorMessage != null) {
                    item(key = "search_pagination_error") {
                        ErrorState(
                            title = "Could not load additional results",
                            message = searchState.errorMessage,
                            retryLabel = "Retry loading more",
                            onRetry = onLoadMore,
                        )
                    }
                }

                if (searchState.nextCursor != null) {
                    item(key = "search_load_more") {
                        GlassButton(
                            text = if (searchState.isLoadingMore) "Loading more..." else "Load more results",
                            icon = DesirIcons.Refresh,
                            enabled = !searchState.isLoadingMore,
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
