package com.desir.music.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirShapes
import com.desir.music.design.DesirSpacing
import com.desir.music.design.DesirTabularTimeStyle
import com.desir.music.design.LocalDesirColors
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackLifecycleMode
import com.desir.music.playback.PlaybackQueueItem
import com.desir.music.playback.PlaybackRepeatMode
import com.desir.music.playback.PlaybackState
import com.desir.music.ui.artwork.ArtworkLoader
import kotlin.math.abs

/**
 * Floating MiniPlayer bound directly to [PlaybackState].
 * Never renders when no track is loaded in the production player.
 */
@Composable
internal fun MiniPlayer(
    state: PlaybackState,
    artworkLoader: ArtworkLoader,
    onOpenNowPlaying: () -> Unit,
    onAction: (PlaybackAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentItem = state.currentItem ?: return
    val track = currentItem.track
    val colors = LocalDesirColors.current
    val artworkSource = remember(track.id) { artworkLoader.sourceForTrack(track) }

    GlassSurface(
        modifier = modifier
            .padding(horizontal = DesirSpacing.md)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                role = Role.Button,
                onClick = onOpenNowPlaying,
            )
            .semantics {
                contentDescription = "Now playing: ${track.title} by ${track.artist ?: "Unknown artist"}. Tap to expand player."
            },
        shape = RoundedCornerShape(22.dp),
        elevated = true,
        accentTinted = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DesirArtwork(
                    source = artworkSource,
                    artworkLoader = artworkLoader,
                    contentDescription = null,
                    maxDimensionPx = 160,
                    modifier = Modifier.size(46.dp),
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(track.artist ?: "Unknown artist")
                            append(" · ")
                            append(
                                if (state.lifecycleMode == PlaybackLifecycleMode.FOREGROUND_ONLY) {
                                    "Foreground only"
                                } else {
                                    "Local"
                                },
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (state.isBuffering) {
                    Box(
                        modifier = Modifier.size(DesirSpacing.minTouchTarget),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                    }
                } else {
                    GlassIconButton(
                        icon = if (state.isPlaying) DesirIcons.Pause else DesirIcons.Play,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        active = state.isPlaying,
                        onClick = { onAction(PlaybackAction.TogglePlayPause) },
                    )
                }

                if (state.capabilities.canSkipNext) {
                    GlassIconButton(
                        icon = DesirIcons.SkipNext,
                        contentDescription = "Next track",
                        onClick = { onAction(PlaybackAction.Next) },
                    )
                }
            }

            MiniPlayerProgressBar(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
            )
        }
    }
}

@Composable
private fun MiniPlayerProgressBar(
    positionMs: Long,
    durationMs: Long?,
) {
    val colors = LocalDesirColors.current
    val fraction = if (durationMs != null && durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .background(colors.controlBorder.copy(alpha = 0.25f)),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(2.5.dp)
                    .background(colors.accent),
            )
        }
    }
}

/**
 * Isolated playback seek bar that prevents visual snap-back during scrubbing and handles
 * non-seekable or unknown-duration streams cleanly.
 */
@Composable
internal fun PlaybackSeekBar(
    positionMs: Long,
    bufferedPositionMs: Long,
    durationMs: Long?,
    isSeekable: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDesirColors.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var committedTargetMs by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(positionMs) {
        val target = committedTargetMs ?: return@LaunchedEffect
        if (abs(positionMs - target) <= 1_200L) {
            committedTargetMs = null
        }
    }

    val effectivePositionMs = when {
        isScrubbing && durationMs != null -> scrubValue.toLong()
        committedTargetMs != null -> committedTargetMs!!
        else -> positionMs
    }

    val canScrub = isSeekable && durationMs != null && durationMs > 0L
    val sliderMax = (durationMs ?: 1L).coerceAtLeast(1L).toFloat()
    val sliderCurrent = if (canScrub) {
        effectivePositionMs.coerceIn(0L, durationMs!!).toFloat()
    } else {
        0f
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Slider(
            value = sliderCurrent,
            onValueChange = { next ->
                isScrubbing = true
                scrubValue = next
            },
            onValueChangeFinished = {
                val target = scrubValue.toLong()
                isScrubbing = false
                committedTargetMs = target
                onSeekTo(target)
            },
            valueRange = 0f..sliderMax,
            enabled = canScrub,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.controlBorder.copy(alpha = 0.35f),
                disabledThumbColor = colors.onSurfaceMuted.copy(alpha = 0.45f),
                disabledActiveTrackColor = colors.onSurfaceMuted.copy(alpha = 0.35f),
                disabledInactiveTrackColor = colors.controlBorder.copy(alpha = 0.22f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = if (canScrub) {
                        "Playback position"
                    } else {
                        "Playback position, seeking unavailable"
                    }
                },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatTrackTime(effectivePositionMs),
                style = DesirTabularTimeStyle,
                color = colors.onSurfaceMuted,
            )
            if (bufferedPositionMs > effectivePositionMs && durationMs != null) {
                Text(
                    text = "Buffered ${formatTrackTime(bufferedPositionMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceMuted.copy(alpha = 0.8f),
                )
            }
            Text(
                text = durationMs?.let(::formatTrackTime) ?: "--:--",
                style = DesirTabularTimeStyle,
                color = colors.onSurfaceMuted,
            )
        }
    }
}

@Composable
internal fun PlaybackControls(
    state: PlaybackState,
    onAction: (PlaybackAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDesirColors.current
    val hasQueue = state.queue.isNotEmpty()
    val repeatStateText = when (state.repeatMode) {
        PlaybackRepeatMode.OFF -> "Off"
        PlaybackRepeatMode.ALL -> "All tracks"
        PlaybackRepeatMode.ONE -> "Single track"
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            icon = DesirIcons.Shuffle,
            contentDescription = "Shuffle",
            active = state.shuffleEnabled,
            enabled = hasQueue,
            onClick = { onAction(PlaybackAction.ToggleShuffle) },
            modifier = Modifier.semantics {
                stateDescription = if (state.shuffleEnabled) "On" else "Off"
            },
        )

        GlassIconButton(
            icon = DesirIcons.SkipPrevious,
            contentDescription = "Previous track",
            enabled = state.currentItem != null,
            onClick = { onAction(PlaybackAction.Previous) },
        )

        Box(contentAlignment = Alignment.Center) {
            GlassIconButton(
                icon = if (state.isPlaying || (state.playWhenReady && state.isBuffering)) {
                    DesirIcons.Pause
                } else {
                    DesirIcons.Play
                },
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                enabled = hasQueue,
                prominent = true,
                onClick = { onAction(PlaybackAction.TogglePlayPause) },
            )
            if (state.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(72.dp),
                    strokeWidth = 2.dp,
                    color = colors.onSurface,
                )
            }
        }

        GlassIconButton(
            icon = DesirIcons.SkipNext,
            contentDescription = "Next track",
            enabled = state.capabilities.canSkipNext,
            onClick = { onAction(PlaybackAction.Next) },
        )

        Box(contentAlignment = Alignment.TopEnd) {
            GlassIconButton(
                icon = DesirIcons.Repeat,
                contentDescription = "Repeat mode",
                active = state.repeatMode != PlaybackRepeatMode.OFF,
                enabled = hasQueue,
                onClick = { onAction(PlaybackAction.CycleRepeatMode) },
                modifier = Modifier.semantics {
                    stateDescription = repeatStateText
                },
            )
            if (state.repeatMode == PlaybackRepeatMode.ONE) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colors.accent,
                    modifier = Modifier.padding(2.dp),
                ) {
                    Text(
                        text = "1",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onAccent,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun QueueItem(
    item: PlaybackQueueItem,
    index: Int,
    totalCount: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    artworkLoader: ArtworkLoader,
    onSkipTo: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDesirColors.current
    val track = item.track
    val artworkSource = remember(track.id) { artworkLoader.sourceForTrack(track) }

    Surface(
        shape = DesirShapes.control,
        color = if (isCurrent) {
            colors.accent.copy(alpha = if (colors.isDark) 0.14f else 0.09f)
        } else {
            colors.surface.copy(alpha = 0.72f)
        },
        border = BorderStroke(
            width = if (isCurrent) 1.5.dp else 1.dp,
            color = if (isCurrent) colors.accent else colors.controlBorder.copy(alpha = 0.35f),
        ),
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onSkipTo),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DesirArtwork(
                source = artworkSource,
                artworkLoader = artworkLoader,
                contentDescription = null,
                maxDimensionPx = 160,
                modifier = Modifier.size(44.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${index + 1}. ${track.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(track.artist ?: "Unknown artist")
                        if (isCurrent) {
                            append(if (isPlaying) " · Playing" else " · Paused")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isCurrent) colors.accent else colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = DesirIcons.MoveUp,
                    contentDescription = "Move ${track.title} up",
                    enabled = index > 0,
                    onClick = onMoveUp,
                )
                GlassIconButton(
                    icon = DesirIcons.MoveDown,
                    contentDescription = "Move ${track.title} down",
                    enabled = index < totalCount - 1,
                    onClick = onMoveDown,
                )
                GlassIconButton(
                    icon = DesirIcons.Close,
                    contentDescription = "Remove ${track.title} from queue",
                    onClick = onRemove,
                )
            }
        }
    }
}
