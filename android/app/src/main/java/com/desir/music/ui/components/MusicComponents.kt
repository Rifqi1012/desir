package com.desir.music.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desir.music.R
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirShapes
import com.desir.music.design.DesirSpacing
import com.desir.music.design.DesirTabularTimeStyle
import com.desir.music.design.LocalDesirColors
import com.desir.music.nativecore.CatalogAlbum
import com.desir.music.nativecore.CatalogArtist
import com.desir.music.nativecore.CatalogAvailability
import com.desir.music.playback.PlaybackOrigin
import com.desir.music.playback.PlaybackTrack
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.artwork.ArtworkSource
import com.desir.music.ui.artwork.LoadedArtwork

/**
 * Reserves exact aspect geometry to prevent layout shifts and renders an original Desir
 * Obsidian-Iris geometric emblem whenever artwork is missing, failed, or disallowed by policy.
 */
@Composable
internal fun DesirArtwork(
    source: ArtworkSource?,
    artworkLoader: ArtworkLoader,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = DesirShapes.thumbnail,
    maxDimensionPx: Int = 240,
    onLoaded: ((LoadedArtwork?) -> Unit)? = null,
) {
    val colors = LocalDesirColors.current
    var loaded by remember(source, maxDimensionPx) {
        mutableStateOf(source?.let { artworkLoader.getCached(it, maxDimensionPx) })
    }

    LaunchedEffect(source, maxDimensionPx) {
        if (source == null) {
            loaded = null
            onLoaded?.invoke(null)
            return@LaunchedEffect
        }
        val cached = artworkLoader.getCached(source, maxDimensionPx)
        if (cached != null) {
            loaded = cached
            onLoaded?.invoke(cached)
        } else {
            val fetched = artworkLoader.load(source, maxDimensionPx)
            loaded = fetched
            onLoaded?.invoke(fetched)
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        colors.surfaceElevated,
                        colors.accent.copy(alpha = if (colors.isDark) 0.18f else 0.12f),
                        colors.surface,
                    ),
                ),
            )
            .border(1.dp, colors.controlBorder.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val current = loaded
        if (current != null) {
            Image(
                bitmap = current.bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(R.drawable.desir_mark),
                contentDescription = contentDescription,
                colorFilter = ColorFilter.tint(colors.accent.copy(alpha = 0.85f)),
                modifier = Modifier.fillMaxSize(0.46f),
            )
        }
    }
}

@Composable
internal fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalDesirColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = DesirSpacing.minTouchTarget),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                )
            }
        }
    }
}

/**
 * Color-independent provenance/status pill. Always uses clear text so meaning never relies on hue alone.
 */
@Composable
internal fun PolicyTag(
    label: String,
    emphasized: Boolean = false,
    isWarning: Boolean = false,
) {
    val colors = LocalDesirColors.current
    val borderColor = when {
        isWarning -> colors.error
        emphasized -> colors.accent
        else -> colors.controlBorder.copy(alpha = 0.7f)
    }
    val textColor = when {
        isWarning -> colors.error
        emphasized -> colors.accent
        else -> colors.onSurfaceMuted
    }
    val bgColor = when {
        isWarning -> colors.errorContainer.copy(alpha = 0.65f)
        emphasized -> colors.accent.copy(alpha = if (colors.isDark) 0.16f else 0.10f)
        else -> colors.surfaceElevated.copy(alpha = 0.7f)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Flat, legible track row. Intentionally avoids per-row glass blur to preserve contrast and 60 FPS scrolling.
 */
@Composable
internal fun TrackListItem(
    track: PlaybackTrack,
    artworkSource: ArtworkSource?,
    artworkLoader: ArtworkLoader,
    isActive: Boolean,
    isPlaying: Boolean,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    onAddToQueue: (() -> Unit)? = null,
    onOpenArtist: (() -> Unit)? = null,
) {
    val colors = LocalDesirColors.current
    val origin = track.origin
    val isExternal = origin is PlaybackOrigin.ExternalListing
    val isPlayableNative = origin is PlaybackOrigin.LocalAudio || origin is PlaybackOrigin.ProviderDirect

    val rowShape = RoundedCornerShape(16.dp)
    val rowBg = if (isActive) {
        colors.accent.copy(alpha = if (colors.isDark) 0.12f else 0.08f)
    } else {
        colors.surface.copy(alpha = 0.65f)
    }
    val rowBorder = if (isActive) {
        BorderStroke(1.5.dp, colors.accent)
    } else {
        BorderStroke(1.dp, colors.controlBorder.copy(alpha = 0.32f))
    }

    val statusText = if (isActive) {
        if (isPlaying) "Playing" else "Paused"
    } else {
        when (origin) {
            is PlaybackOrigin.LocalAudio -> "Local · background"
            is PlaybackOrigin.ProviderDirect -> "Foreground only"
            is PlaybackOrigin.ExternalListing -> "Official store link"
            is PlaybackOrigin.Restricted -> "Restricted"
            is PlaybackOrigin.Unavailable -> "Unavailable"
        }
    }

    Surface(
        shape = rowShape,
        color = rowBg,
        border = rowBorder,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isPlayableNative || isExternal) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClick = onPrimaryAction,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DesirArtwork(
                source = artworkSource,
                artworkLoader = artworkLoader,
                contentDescription = null,
                maxDimensionPx = 160,
                modifier = Modifier.size(52.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val artistName = track.artist ?: "Unknown artist"
                    if (onOpenArtist != null && track.artist != null) {
                        Text(
                            text = artistName,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.accent,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenArtist)
                                .padding(vertical = 2.dp),
                        )
                    } else {
                        Text(
                            text = artistName,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    track.durationMs?.let { ms ->
                        Text(
                            text = "· ${formatTrackTime(ms)}",
                            style = DesirTabularTimeStyle,
                            color = colors.onSurfaceMuted,
                        )
                    }
                }
                PolicyTag(
                    label = statusText,
                    emphasized = isActive,
                    isWarning = !isPlayableNative && !isExternal,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isPlayableNative && onAddToQueue != null) {
                    GlassIconButton(
                        icon = DesirIcons.Queue,
                        contentDescription = "Add ${track.title} to queue",
                        onClick = onAddToQueue,
                    )
                }
                when {
                    isExternal -> {
                        GlassIconButton(
                            icon = DesirIcons.ExternalLink,
                            contentDescription = "Open official listing for ${track.title}",
                            onClick = onPrimaryAction,
                        )
                    }
                    isPlayableNative -> {
                        GlassIconButton(
                            icon = if (isActive && isPlaying) DesirIcons.Pause else DesirIcons.Play,
                            contentDescription = if (isActive && isPlaying) {
                                "Pause ${track.title}"
                            } else {
                                "Play ${track.title}"
                            },
                            active = isActive,
                            onClick = onPrimaryAction,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AlbumCard(
    album: CatalogAlbum,
    artworkSource: ArtworkSource?,
    artworkLoader: ArtworkLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 160.dp,
) {
    val colors = LocalDesirColors.current
    GlassCard(
        onClick = onClick,
        contentDescriptionLabel = "Album ${album.title}",
        contentPadding = PaddingValues(12.dp),
        modifier = modifier.width(width),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DesirArtwork(
                source = artworkSource,
                artworkLoader = artworkLoader,
                contentDescription = null,
                shape = RoundedCornerShape(14.dp),
                maxDimensionPx = 320,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(album.artist?.name ?: "Audius release")
                    album.releaseDate?.take(4)?.takeIf { it.isNotBlank() }?.let { year ->
                        append(" · ")
                        append(year)
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ArtistCard(
    artist: CatalogArtist,
    providerLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDesirColors.current
    GlassCard(
        onClick = onClick,
        contentDescriptionLabel = "$providerLabel ${artist.name}",
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.accent.copy(alpha = if (colors.isDark) 0.20f else 0.14f))
                    .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = artist.name.trim().firstOrNull()?.uppercase() ?: "D",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.accent,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = providerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun LoadingSkeleton(
    label: String,
    modifier: Modifier = Modifier,
    rows: Int = 3,
) {
    val colors = LocalDesirColors.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        repeat(rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceElevated.copy(alpha = 0.65f))
                    .border(1.dp, colors.controlBorder.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(DesirShapes.thumbnail)
                        .background(colors.controlBorder.copy(alpha = 0.25f)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.controlBorder.copy(alpha = 0.28f)),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.controlBorder.copy(alpha = 0.20f)),
                    )
                }
            }
        }
    }
}

@Composable
internal fun EmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalDesirColors.current
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                GlassButton(
                    text = actionLabel,
                    icon = actionIcon,
                    primary = true,
                    onClick = onAction,
                )
            }
        }
    }
}

@Composable
internal fun ErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    retryLabel: String = "Try again",
    onRetry: (() -> Unit)? = null,
) {
    val colors = LocalDesirColors.current
    Surface(
        shape = DesirShapes.card,
        color = colors.errorContainer.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, colors.error),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.error,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (onRetry != null) {
                Spacer(modifier = Modifier.height(4.dp))
                GlassButton(
                    text = retryLabel,
                    icon = DesirIcons.Refresh,
                    onClick = onRetry,
                )
            }
        }
    }
}

internal fun CatalogAvailability.shortPolicyLabel(): String = when (this) {
    CatalogAvailability.DIRECT_ELIGIBLE -> "Foreground stream"
    CatalogAvailability.EXTERNAL_LISTING -> "Official store link"
    CatalogAvailability.RESTRICTED -> "Restricted"
    CatalogAvailability.UNAVAILABLE -> "Unavailable"
}

internal fun formatTrackTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
