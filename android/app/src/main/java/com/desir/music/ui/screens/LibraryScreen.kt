package com.desir.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackOrigin
import com.desir.music.playback.PlaybackState
import com.desir.music.ui.LibraryUiState
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.artwork.ArtworkSource
import com.desir.music.ui.components.EmptyState
import com.desir.music.ui.components.ErrorState
import com.desir.music.ui.components.GlassButton
import com.desir.music.ui.components.GlassCard
import com.desir.music.ui.components.GlassIconButton
import com.desir.music.ui.components.LoadingSkeleton
import com.desir.music.ui.components.PolicyTag
import com.desir.music.ui.components.SectionHeader
import com.desir.music.ui.components.TrackListItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryScreen(
    libraryState: LibraryUiState,
    playbackState: PlaybackState,
    artworkLoader: ArtworkLoader,
    bottomContentPadding: Dp,
    onPickAndPlayFiles: () -> Unit,
    onAddFilesToSession: () -> Unit,
    onPlaySessionTracks: (Int) -> Unit,
    onPlaybackAction: (PlaybackAction) -> Unit,
    onClearError: () -> Unit,
    onOpenSettings: () -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(DesirSpacing.md),
    ) {
        item(key = "library_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Library",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "Local audio files · Current session",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                }
                GlassIconButton(
                    icon = DesirIcons.Settings,
                    contentDescription = "Settings",
                    onClick = onOpenSettings,
                )
            }
        }

        item(key = "library_scope_card") {
            GlassCard(contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PolicyTag(label = "Session-scoped SAF access", emphasized = true)
                    Text(
                        text = "Choose audio files from your device using the Android document picker. Desir requests access only to the files you pick, supports full background and lock screen playback, and keeps them in memory for this session. Persistent playlists, favorites, and history arrive in Phase 6.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassButton(
                            text = "Pick & play files",
                            icon = DesirIcons.FolderAudio,
                            primary = true,
                            enabled = !libraryState.isImporting,
                            onClick = onPickAndPlayFiles,
                        )
                        GlassButton(
                            text = "Add files to queue",
                            icon = DesirIcons.Queue,
                            enabled = !libraryState.isImporting,
                            onClick = onAddFilesToSession,
                        )
                    }
                }
            }
        }

        if (libraryState.errorMessage != null) {
            item(key = "library_error") {
                ErrorState(
                    title = "Could not open audio file",
                    message = libraryState.errorMessage,
                    retryLabel = "Choose another file",
                    onRetry = {
                        onClearError()
                        onPickAndPlayFiles()
                    },
                )
            }
        }

        if (libraryState.isImporting) {
            item(key = "library_importing") {
                LoadingSkeleton(
                    label = "Reading selected audio metadata...",
                    rows = 2,
                )
            }
        }

        if (libraryState.sessionTracks.isEmpty() && !libraryState.isImporting) {
            item(key = "library_empty") {
                EmptyState(
                    title = "No local files selected yet",
                    description = "Pick MP3, FLAC, WAV, AAC, or OGG files stored on your phone to play offline and with the screen locked.",
                    actionLabel = "Choose audio files",
                    actionIcon = DesirIcons.FolderAudio,
                    onAction = onPickAndPlayFiles,
                )
            }
        } else if (libraryState.sessionTracks.isNotEmpty()) {
            item(key = "library_tracks_header") {
                SectionHeader(
                    title = "Session files (${libraryState.sessionTracks.size})",
                    subtitle = "Available until you close Desir",
                    actionLabel = "Play all",
                    onAction = { onPlaySessionTracks(0) },
                )
            }

            itemsIndexed(
                items = libraryState.sessionTracks,
                key = { _, track -> track.id },
            ) { index, track ->
                val isCurrent = activeTrackId == track.id
                val artworkSource = remember(track.id) {
                    (track.origin as? PlaybackOrigin.LocalAudio)?.let {
                        ArtworkSource.LocalEmbedded(it.contentUri)
                    }
                }
                TrackListItem(
                    track = track,
                    artworkSource = artworkSource,
                    artworkLoader = artworkLoader,
                    isActive = isCurrent,
                    isPlaying = playbackState.isPlaying,
                    onPrimaryAction = {
                        if (isCurrent) {
                            onPlaybackAction(PlaybackAction.TogglePlayPause)
                        } else {
                            onPlaySessionTracks(index)
                        }
                    },
                    onAddToQueue = {
                        onPlaybackAction(PlaybackAction.AddToQueue(track))
                    },
                )
            }
        }
    }
}
