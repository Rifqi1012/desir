package com.desir.music.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desir.music.R
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirSpacing
import com.desir.music.design.LocalDesirColors
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogTrack
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackState
import com.desir.music.playback.PlaybackTrack
import com.desir.music.ui.HomeUiState
import com.desir.music.ui.LibraryUiState
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.artwork.ArtworkSource
import com.desir.music.ui.components.AlbumCard
import com.desir.music.ui.components.ArtistCard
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
import com.desir.music.ui.components.shortPolicyLabel

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreen(
    homeState: HomeUiState,
    libraryState: LibraryUiState,
    playbackState: PlaybackState,
    artworkLoader: ArtworkLoader,
    bottomContentPadding: Dp,
    onRefresh: () -> Unit,
    onPickLocalFiles: () -> Unit,
    onPlayLocalSession: (Int) -> Unit,
    onPlayCatalogTracks: (List<CatalogTrack>, Int) -> Unit,
    onAddCatalogTrackToQueue: (CatalogTrack) -> Unit,
    onPlaybackAction: (PlaybackAction) -> Unit,
    onOpenArtist: (CatalogId) -> Unit,
    onOpenAlbum: (CatalogId) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExternalLink: (String) -> Unit,
) {
    val colors = LocalDesirColors.current
    val activeTrackId = playbackState.currentItem?.track?.id

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = DesirSpacing.md,
            end = DesirSpacing.md,
            top = DesirSpacing.md,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(DesirSpacing.lg),
    ) {
        item(key = "brand_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.desir_mark),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colors.accent),
                        modifier = Modifier.size(34.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceMuted,
                        )
                    }
                }
                GlassIconButton(
                    icon = DesirIcons.Settings,
                    contentDescription = "Settings",
                    onClick = onOpenSettings,
                )
            }
        }

        item(key = "local_device_strip") {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "On this device",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                text = if (libraryState.sessionTracks.isEmpty()) {
                                    "Play your own audio files offline with full background and lock screen controls."
                                } else {
                                    "${libraryState.sessionTracks.size} file(s) ready in this session · background playback enabled."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceMuted,
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassButton(
                            text = if (libraryState.sessionTracks.isEmpty()) {
                                "Choose audio files"
                            } else {
                                "Add more files"
                            },
                            icon = DesirIcons.FolderAudio,
                            primary = libraryState.sessionTracks.isEmpty(),
                            onClick = onPickLocalFiles,
                        )
                        if (libraryState.sessionTracks.isNotEmpty()) {
                            GlassButton(
                                text = "Play session files",
                                icon = DesirIcons.Play,
                                primary = true,
                                onClick = { onPlayLocalSession(0) },
                            )
                        }
                    }
                }
            }
        }

        when (homeState) {
            HomeUiState.Loading -> {
                item(key = "home_loading") {
                    LoadingSkeleton(
                        label = "Loading discovery catalog from experimental Audius feed...",
                        rows = 4,
                    )
                }
            }
            is HomeUiState.Error -> {
                item(key = "home_error") {
                    ErrorState(
                        title = "Discovery feed unavailable",
                        message = homeState.message,
                        retryLabel = "Reload discovery",
                        onRetry = onRefresh,
                    )
                }
            }
            HomeUiState.Empty -> {
                item(key = "home_empty") {
                    EmptyState(
                        title = "No catalog items returned",
                        description = "The experimental discovery feed returned no public tracks right now. You can retry or play local files from your device.",
                        actionLabel = "Reload discovery",
                        actionIcon = DesirIcons.Refresh,
                        onAction = onRefresh,
                    )
                }
            }
            is HomeUiState.Ready -> {
                val heroTrack = homeState.trendingTracks.firstOrNull()
                if (heroTrack != null) {
                    item(key = "featured_hero_${heroTrack.id.value}") {
                        FeaturedDiscoveryCard(
                            track = heroTrack,
                            isActive = activeTrackId == "audius:${heroTrack.id.value}",
                            isPlaying = playbackState.isPlaying,
                            artworkLoader = artworkLoader,
                            onPlayToggle = {
                                val expectedId = "audius:${heroTrack.id.value}"
                                if (activeTrackId == expectedId) {
                                    onPlaybackAction(PlaybackAction.TogglePlayPause)
                                } else {
                                    onPlayCatalogTracks(homeState.trendingTracks, 0)
                                }
                            },
                            onQueue = { onAddCatalogTrackToQueue(heroTrack) },
                            onOpenArtist = heroTrack.artist?.id?.let { id -> { onOpenArtist(id) } },
                        )
                    }
                }

                if (homeState.newReleases.isNotEmpty()) {
                    item(key = "new_releases_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Recent album releases",
                                subtitle = "Audius public release feed · experimental catalog",
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(
                                    items = homeState.newReleases,
                                    key = { "${it.id?.provider}:${it.id?.value ?: it.title}" },
                                ) { album ->
                                    AlbumCard(
                                        album = album,
                                        artworkSource = null,
                                        artworkLoader = artworkLoader,
                                        onClick = {
                                            album.id?.let(onOpenAlbum)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (homeState.featuredArtists.isNotEmpty()) {
                    item(key = "featured_artists_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader(
                                title = "Featured uploader profiles",
                                subtitle = "Verified profiles from current discovery results",
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(
                                    items = homeState.featuredArtists,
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

                if (homeState.trendingTracks.size > 1) {
                    item(key = "trending_header") {
                        SectionHeader(
                            title = "Trending tracks",
                            subtitle = "Experimental Audius · foreground-only streaming",
                        )
                    }

                    itemsIndexed(
                        items = homeState.trendingTracks.drop(1),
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
                                if (isCurrent) {
                                    onPlaybackAction(PlaybackAction.TogglePlayPause)
                                } else {
                                    onPlayCatalogTracks(homeState.trendingTracks, index + 1)
                                }
                            },
                            onAddToQueue = { onAddCatalogTrackToQueue(catalogTrack) },
                            onOpenArtist = catalogTrack.artist?.id?.let { id -> { onOpenArtist(id) } },
                        )
                    }
                }

                item(key = "provider_attribution_footer") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Catalog attribution: Public discovery items are served live from Audius under the Audius API Terms and Open Music License. Mainstream Indonesian streaming remains an open integration decision.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceMuted,
                        )
                        TextButton(
                            onClick = { onOpenExternalLink("https://audius.co") },
                        ) {
                            Text("Open audius.co", color = colors.accent)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeaturedDiscoveryCard(
    track: CatalogTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onPlayToggle: () -> Unit,
    onQueue: () -> Unit,
    onOpenArtist: (() -> Unit)?,
) {
    val colors = LocalDesirColors.current
    val artworkSource = remember(track.artwork) {
        track.artwork?.let(ArtworkSource::RemoteApproved)
    }

    GlassCard(
        elevated = true,
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesirArtwork(
                    source = artworkSource,
                    artworkLoader = artworkLoader,
                    contentDescription = "Artwork for ${track.title}",
                    shape = RoundedCornerShape(16.dp),
                    maxDimensionPx = 360,
                    modifier = Modifier.size(96.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PolicyTag(
                        label = "Audius · ${track.availability.shortPolicyLabel()}",
                        emphasized = true,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val uploader = track.artist?.name ?: "Audius creator"
                    Text(
                        text = uploader,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassButton(
                    text = if (isActive && isPlaying) "Pause stream" else "Play stream",
                    icon = if (isActive && isPlaying) DesirIcons.Pause else DesirIcons.Play,
                    primary = true,
                    onClick = onPlayToggle,
                )
                GlassButton(
                    text = "Add to queue",
                    icon = DesirIcons.Queue,
                    onClick = onQueue,
                )
                if (onOpenArtist != null) {
                    GlassButton(
                        text = "View profile",
                        onClick = onOpenArtist,
                    )
                }
            }
        }
    }
}
