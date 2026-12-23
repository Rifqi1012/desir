package com.desir.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirSpacing
import com.desir.music.design.LocalDesirColors
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackLifecycleMode
import com.desir.music.playback.PlaybackRepeatMode
import com.desir.music.playback.PlaybackState
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.components.EmptyState
import com.desir.music.ui.components.GlassButton
import com.desir.music.ui.components.GlassCard
import com.desir.music.ui.components.GlassIconButton
import com.desir.music.ui.components.PolicyTag
import com.desir.music.ui.components.QueueItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QueueScreen(
    state: PlaybackState,
    artworkLoader: ArtworkLoader,
    onAction: (PlaybackAction) -> Unit,
    onBack: () -> Unit,
    onBrowseLocalFiles: () -> Unit,
) {
    val colors = LocalDesirColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = DesirSpacing.md,
                    end = DesirSpacing.md,
                    top = DesirSpacing.sm,
                    bottom = DesirSpacing.xs,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassIconButton(
                    icon = DesirIcons.Back,
                    contentDescription = "Navigate back",
                    onClick = onBack,
                )
                Column {
                    Text(
                        text = "Queue",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "${state.queue.size} item(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
            if (state.queue.isNotEmpty()) {
                GlassButton(
                    text = "Clear queue",
                    onClick = { onAction(PlaybackAction.Stop) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(DesirSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DesirSpacing.sm),
        ) {

        if (state.lifecycleMode == PlaybackLifecycleMode.FOREGROUND_ONLY) {
            item(key = "queue_foreground_notice") {
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PolicyTag(label = "Foreground-only queue", emphasized = true)
                        Text(
                            text = "This queue includes experimental provider streaming and cannot continue in the background or on the lock screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceMuted,
                        )
                    }
                }
            }
        }

        if (state.queue.isNotEmpty()) {
            item(key = "queue_playback_modes") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val repeatLabel = when (state.repeatMode) {
                        PlaybackRepeatMode.OFF -> "Repeat: Off"
                        PlaybackRepeatMode.ALL -> "Repeat: All"
                        PlaybackRepeatMode.ONE -> "Repeat: One"
                    }
                    GlassButton(
                        text = repeatLabel,
                        icon = DesirIcons.Repeat,
                        primary = state.repeatMode != PlaybackRepeatMode.OFF,
                        onClick = { onAction(PlaybackAction.CycleRepeatMode) },
                    )
                    GlassButton(
                        text = if (state.shuffleEnabled) "Shuffle: On" else "Shuffle: Off",
                        icon = DesirIcons.Shuffle,
                        primary = state.shuffleEnabled,
                        onClick = { onAction(PlaybackAction.ToggleShuffle) },
                    )
                }
            }
        }

        if (state.queue.isEmpty()) {
            item(key = "queue_empty") {
                EmptyState(
                    title = "Your queue is empty",
                    description = "Play a local file or add tracks from Home and Search to build your active queue.",
                    actionLabel = "Choose local files",
                    actionIcon = DesirIcons.FolderAudio,
                    onAction = onBrowseLocalFiles,
                )
            }
        } else {
            itemsIndexed(
                items = state.queue,
                key = { _, item -> item.entryId },
            ) { index, item ->
                val isCurrent = index == state.currentIndex
                QueueItem(
                    item = item,
                    index = index,
                    totalCount = state.queue.size,
                    isCurrent = isCurrent,
                    isPlaying = state.isPlaying,
                    artworkLoader = artworkLoader,
                    onSkipTo = { onAction(PlaybackAction.SkipToQueueItem(item.entryId)) },
                    onMoveUp = {
                        if (index > 0) {
                            onAction(PlaybackAction.MoveQueueItem(index, index - 1))
                        }
                    },
                    onMoveDown = {
                        if (index < state.queue.lastIndex) {
                            onAction(PlaybackAction.MoveQueueItem(index, index + 1))
                        }
                    },
                    onRemove = { onAction(PlaybackAction.RemoveFromQueue(item.entryId)) },
                )
            }
        }
        }
    }
}
