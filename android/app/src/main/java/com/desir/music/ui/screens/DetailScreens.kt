package com.desir.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirSpacing
import com.desir.music.design.LocalDesirColors
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogTrack
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackState
import com.desir.music.playback.PlaybackTrack
import com.desir.music.ui.AlbumDetailUiState
import com.desir.music.ui.ArtistDetailUiState
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.artwork.ArtworkSource
import com.desir.music.ui.components.DesirArtwork
import com.desir.music.ui.components.EmptyState
import com.desir.music.ui.components.ErrorState
import com.desir.music.ui.components.GlassButton
import com.desir.music.ui.components.GlassCard
import com.desir.music.ui.components.GlassIconButton
import com.desir.music.ui.components.LoadingSkeleton
import com.desir.music.ui.components.PolicyTag
import com.desir.music.ui.components.SectionHeader
import com.desir.music.ui.components.TrackListItem

@Composable
internal fun ArtistDetailScreen(
    state: ArtistDetailUiState,
    playbackState: PlaybackState,
    artworkLoader: ArtworkLoader,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayTracks: (List<CatalogTrack>, Int) -> Unit,
    onAddToQueue: (CatalogTrack) -> Unit,
    onPlaybackAction: (PlaybackAction) -> Unit,
) {
    val colors = LocalDesirColors.current
    val activeTrackId = playbackState.currentItem?.track?.id

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = DesirSpacing.md,
                    end = DesirSpacing.md,
                    top = DesirSpacing.sm,
                    bottom = DesirSpacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(
                icon = DesirIcons.Back,
                contentDescription = "Navigate back",
                onClick = onBack,
            )
            Text(
                text = "Creator profile",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = DesirSpacing.md,
                end = DesirSpacing.md,
                top = DesirSpacing.sm,
                bottom = bottomContentPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(DesirSpacing.md),
        ) {

        when (state) {
            ArtistDetailUiState.Loading -> {
                item(key = "artist_loading") {
                    LoadingSkeleton(label = "Loading profile details...", rows = 3)
                }
            }
            is ArtistDetailUiState.Error -> {
                item(key = "artist_error") {
                    ErrorState(
                        title = "Profile unavailable",
                        message = state.message,
                        onRetry = onRetry,
                    )
                }
            }
            is ArtistDetailUiState.Ready -> {
                item(key = "artist_header_card") {
                    GlassCard(contentPadding = PaddingValues(20.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PolicyTag(label = "Audius uploader profile · Experimental", emphasized = true)
                            Text(
                                text = state.artist.name,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                text = "Catalog attribution: Public profile on Audius. Eligible tracks stream in the foreground only.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceMuted,
                            )
                            if (state.tracks.isNotEmpty()) {
                                GlassButton(
                                    text = "Play available tracks",
                                    icon = DesirIcons.Play,
                                    primary = true,
                                    onClick = { onPlayTracks(state.tracks, 0) },
                                )
                            }
                        }
                    }
                }

                if (state.tracks.isEmpty()) {
                    item(key = "artist_no_tracks") {
                        EmptyState(
                            title = "No verified tracks loaded",
                            description = "No public tracks matching this exact Audius profile ID were returned in the current query.",
                        )
                    }
                } else {
                    item(key = "artist_tracks_header") {
                        SectionHeader(
                            title = "Tracks (${state.tracks.size})",
                            subtitle = "Matched by verified provider profile ID",
                        )
                    }
                    itemsIndexed(
                        items = state.tracks,
                        key = { _, t -> "${t.id.provider}:${t.id.value}" },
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
                                if (isCurrent) {
                                    onPlaybackAction(PlaybackAction.TogglePlayPause)
                                } else {
                                    onPlayTracks(state.tracks, index)
                                }
                            },
                            onAddToQueue = { onAddToQueue(catalogTrack) },
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
internal fun AlbumDetailScreen(
    state: AlbumDetailUiState,
    playbackState: PlaybackState,
    artworkLoader: ArtworkLoader,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayTracks: (List<CatalogTrack>, Int) -> Unit,
    onAddToQueue: (CatalogTrack) -> Unit,
    onPlaybackAction: (PlaybackAction) -> Unit,
    onOpenArtist: (CatalogId) -> Unit,
) {
    val colors = LocalDesirColors.current
    val activeTrackId = playbackState.currentItem?.track?.id

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = DesirSpacing.md,
                    end = DesirSpacing.md,
                    top = DesirSpacing.sm,
                    bottom = DesirSpacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(
                icon = DesirIcons.Back,
                contentDescription = "Navigate back",
                onClick = onBack,
            )
            Text(
                text = "Album details",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = DesirSpacing.md,
                end = DesirSpacing.md,
                top = DesirSpacing.sm,
                bottom = bottomContentPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(DesirSpacing.md),
        ) {

        when (state) {
            AlbumDetailUiState.Loading -> {
                item(key = "album_loading") {
                    LoadingSkeleton(label = "Loading album release...", rows = 3)
                }
            }
            is AlbumDetailUiState.Error -> {
                item(key = "album_error") {
                    ErrorState(
                        title = "Album unavailable",
                        message = state.message,
                        onRetry = onRetry,
                    )
                }
            }
            is AlbumDetailUiState.Ready -> {
                item(key = "album_header_card") {
                    val artworkSource = remember(state.coverUrl) {
                        state.coverUrl?.let(ArtworkSource::RemoteApproved)
                    }
                    GlassCard(contentPadding = PaddingValues(20.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DesirArtwork(
                                    source = artworkSource,
                                    artworkLoader = artworkLoader,
                                    contentDescription = "Cover for ${state.album.title}",
                                    shape = RoundedCornerShape(16.dp),
                                    maxDimensionPx = 360,
                                    modifier = Modifier.size(92.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    PolicyTag(label = "Audius album · Experimental", emphasized = true)
                                    Text(
                                        text = state.album.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface,
                                        modifier = Modifier.semantics { heading() },
                                    )
                                    state.album.artist?.let { artist ->
                                        Text(
                                            text = artist.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurfaceMuted,
                                        )
                                    }
                                    state.album.releaseDate?.take(10)?.takeIf { it.isNotBlank() }?.let { date ->
                                        Text(
                                            text = "Released $date",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceMuted,
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (state.tracks.isNotEmpty()) {
                                    GlassButton(
                                        text = "Play album tracks",
                                        icon = DesirIcons.Play,
                                        primary = true,
                                        onClick = { onPlayTracks(state.tracks, 0) },
                                    )
                                }
                                state.album.artist?.id?.let { artistId ->
                                    GlassButton(
                                        text = "View creator",
                                        onClick = { onOpenArtist(artistId) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.tracks.isEmpty()) {
                    item(key = "album_no_tracks") {
                        EmptyState(
                            title = "Track list not exposed in summary",
                            description = "The current provider port returned verified album metadata without individual track entries for this release ID.",
                        )
                    }
                } else {
                    item(key = "album_tracks_header") {
                        SectionHeader(
                            title = "Album tracks (${state.tracks.size})",
                            subtitle = "Verified against this release ID",
                        )
                    }
                    itemsIndexed(
                        items = state.tracks,
                        key = { _, t -> "${t.id.provider}:${t.id.value}" },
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
                                if (isCurrent) {
                                    onPlaybackAction(PlaybackAction.TogglePlayPause)
                                } else {
                                    onPlayTracks(state.tracks, index)
                                }
                            },
                            onAddToQueue = { onAddToQueue(catalogTrack) },
                        )
                    }
                }
            }
        }
        }
    }
}
