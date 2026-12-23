package com.desir.music.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirShapes
import com.desir.music.design.DesirSpacing
import com.desir.music.design.LocalDesirColors
import com.desir.music.design.LocalDesirGlass
import com.desir.music.design.LocalDesirMotion
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackLifecycleMode
import com.desir.music.playback.PlaybackState
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.artwork.LoadedArtwork
import com.desir.music.ui.components.DesirArtwork
import com.desir.music.ui.components.EmptyState
import com.desir.music.ui.components.GlassButton
import com.desir.music.ui.components.GlassIconButton
import com.desir.music.ui.components.GlassSurface
import com.desir.music.ui.components.PlaybackControls
import com.desir.music.ui.components.PlaybackSeekBar
import com.desir.music.ui.components.PolicyTag
import com.desir.music.ui.settings.GlassQualityTier

@Composable
internal fun NowPlayingScreen(
    state: PlaybackState,
    artworkLoader: ArtworkLoader,
    onAction: (PlaybackAction) -> Unit,
    onOpenQueue: () -> Unit,
    onBack: () -> Unit,
    onBrowseLocalFiles: () -> Unit,
) {
    val colors = LocalDesirColors.current
    val glass = LocalDesirGlass.current
    val motion = LocalDesirMotion.current
    val currentItem = state.currentItem
    val currentTrack = currentItem?.track

    var heroArtwork by remember(currentTrack?.id) { mutableStateOf<LoadedArtwork?>(null) }
    val artworkSource = remember(currentTrack?.id) {
        currentTrack?.let { artworkLoader.sourceForTrack(it) }
    }

    val artworkScale by animateFloatAsState(
        targetValue = if (state.isPlaying || motion.reduceMotion) 1f else 0.955f,
        animationSpec = tween(durationMillis = motion.standardDurationMs),
        label = "heroArtworkScale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Controlled ambient background layer with guaranteed contrast-protecting scrim.
        if (glass.tier == GlassQualityTier.HIGH &&
            glass.allowNowPlayingArtworkBlur &&
            heroArtwork != null
        ) {
            Image(
                bitmap = heroArtwork!!.bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (colors.isDark) 0.42f else 0.24f }
                    .blur(glass.artworkBlurRadius),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colors.scrimStrong.copy(alpha = if (colors.isDark) 0.68f else 0.78f),
                                colors.scrimStrong,
                                colors.background,
                            ),
                        ),
                    ),
            )
        } else if (glass.tier != GlassQualityTier.REDUCED) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colors.ambientWash.copy(alpha = if (colors.isDark) 0.45f else 0.35f),
                                colors.background.copy(alpha = 0.94f),
                                colors.background,
                            ),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = DesirSpacing.md, vertical = DesirSpacing.sm),
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = DesirIcons.ChevronDown,
                    contentDescription = "Collapse player",
                    onClick = onBack,
                )

                val modeLabel = when (state.lifecycleMode) {
                    PlaybackLifecycleMode.BACKGROUND_SESSION -> "Local · Background enabled"
                    PlaybackLifecycleMode.FOREGROUND_ONLY -> "Audius · Foreground only"
                    PlaybackLifecycleMode.NONE -> "Player idle"
                }
                PolicyTag(
                    label = modeLabel,
                    emphasized = state.lifecycleMode != PlaybackLifecycleMode.NONE,
                )

                GlassButton(
                    text = "Queue (${state.queue.size})",
                    icon = DesirIcons.Queue,
                    onClick = onOpenQueue,
                )
            }

            if (currentTrack == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = DesirSpacing.xl),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = "Nothing playing right now",
                        description = "Choose a local audio file or start an eligible track from Home or Search.",
                        actionLabel = "Choose local files",
                        actionIcon = DesirIcons.FolderAudio,
                        onAction = onBrowseLocalFiles,
                    )
                }
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = DesirSpacing.sm),
                ) {
                    val isWideLandscape = maxWidth > maxHeight && maxWidth >= 560.dp

                    if (isWideLandscape) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(DesirSpacing.lg),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(0.9f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center,
                            ) {
                                DesirArtwork(
                                    source = artworkSource,
                                    artworkLoader = artworkLoader,
                                    contentDescription = "Album artwork for ${currentTrack.title}",
                                    shape = RoundedCornerShape(26.dp),
                                    maxDimensionPx = 640,
                                    onLoaded = { heroArtwork = it },
                                    modifier = Modifier
                                        .sizeIn(maxWidth = 280.dp, maxHeight = 280.dp)
                                        .aspectRatio(1f)
                                        .graphicsLayer {
                                            scaleX = artworkScale
                                            scaleY = artworkScale
                                        },
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1.1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(DesirSpacing.md),
                            ) {
                                NowPlayingDetailsAndControls(
                                    state = state,
                                    onAction = onAction,
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Spacer(modifier = Modifier.height(DesirSpacing.xs))

                            DesirArtwork(
                                source = artworkSource,
                                artworkLoader = artworkLoader,
                                contentDescription = "Album artwork for ${currentTrack.title}",
                                shape = RoundedCornerShape(26.dp),
                                maxDimensionPx = 640,
                                onLoaded = { heroArtwork = it },
                                modifier = Modifier
                                    .widthIn(max = 330.dp)
                                    .fillMaxWidth(0.86f)
                                    .aspectRatio(1f)
                                    .graphicsLayer {
                                        scaleX = artworkScale
                                        scaleY = artworkScale
                                    },
                            )

                            Spacer(modifier = Modifier.height(DesirSpacing.md))

                            NowPlayingDetailsAndControls(
                                state = state,
                                onAction = onAction,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingDetailsAndControls(
    state: PlaybackState,
    onAction: (PlaybackAction) -> Unit,
) {
    val colors = LocalDesirColors.current
    val currentTrack = state.currentItem?.track ?: return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesirSpacing.md),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = currentTrack.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = currentTrack.artist ?: "Unknown artist",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurfaceMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            currentTrack.album?.takeIf { it.isNotBlank() }?.let { albumTitle ->
                Text(
                    text = albumTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (state.audioFocusSuppressed) {
            PolicyTag(
                label = "Paused while another app uses audio focus",
                emphasized = true,
            )
        }

        state.error?.let { playbackError ->
            Surface(
                shape = DesirShapes.control,
                color = colors.errorContainer,
                border = BorderStroke(1.dp, colors.error),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = playbackError.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    TextButton(onClick = { onAction(PlaybackAction.ClearError) }) {
                        Text("Dismiss", color = colors.error)
                    }
                }
            }
        }

        GlassSurface(
            shape = DesirShapes.card,
            elevated = true,
            accentTinted = true,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = DesirSpacing.md,
                    vertical = DesirSpacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(DesirSpacing.sm),
            ) {
                PlaybackSeekBar(
                    positionMs = state.positionMs,
                    bufferedPositionMs = state.bufferedPositionMs,
                    durationMs = state.durationMs,
                    isSeekable = state.isSeekable,
                    onSeekTo = { target -> onAction(PlaybackAction.SeekTo(target)) },
                )

                PlaybackControls(
                    state = state,
                    onAction = onAction,
                )
            }
        }
    }
}
