package com.desir.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirShapes
import com.desir.music.design.DesirSpacing
import com.desir.music.design.LocalDesirColors
import com.desir.music.design.LocalDesirGlass
import com.desir.music.design.LocalDesirMotion
import com.desir.music.ui.settings.GlassQualityTier

/**
 * Hardware-aware Liquid Glass container.
 * Uses drawWithCache to avoid per-frame brush allocation and switches cleanly to opaque
 * high-contrast surfaces when Reduced tier or Reduce Transparency is active.
 */
@Composable
internal fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = DesirShapes.card,
    elevated: Boolean = false,
    accentTinted: Boolean = false,
    focused: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalDesirColors.current
    val glass = LocalDesirGlass.current

    val baseColor = if (elevated) colors.surfaceElevated else colors.surface
    val alpha = if (elevated) glass.elevatedAlpha else glass.surfaceAlpha
    val tintColor = if (accentTinted) colors.accent else colors.glassTint

    val borderBrush = remember(colors, glass, focused) {
        if (focused) {
            SolidColor(colors.accent)
        } else if (glass.tier == GlassQualityTier.REDUCED) {
            SolidColor(colors.controlBorder)
        } else {
            Brush.linearGradient(
                colors = listOf(
                    colors.glassEdgeStart.copy(alpha = glass.specularStartAlpha),
                    colors.controlBorder.copy(alpha = 0.55f),
                    colors.glassEdgeEnd.copy(alpha = glass.specularEndAlpha),
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                val fill = baseColor.copy(alpha = alpha)
                val sheen = if (glass.tier == GlassQualityTier.REDUCED) {
                    null
                } else {
                    Brush.linearGradient(
                        colors = listOf(
                            tintColor.copy(alpha = if (colors.isDark) 0.12f else 0.09f),
                            tintColor.copy(alpha = if (colors.isDark) 0.03f else 0.02f),
                            Color.Transparent,
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                }
                onDrawBehind {
                    drawRect(color = fill)
                    sheen?.let { drawRect(brush = it) }
                }
            }
            .border(
                width = if (focused) 2.dp else 1.dp,
                brush = borderBrush,
                shape = shape,
            ),
        content = content,
    )
}

@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentDescriptionLabel: String? = null,
    elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(DesirSpacing.md),
    content: @Composable BoxScope.() -> Unit,
) {
    val motion = LocalDesirMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val scale by animateFloatAsState(
        targetValue = if (onClick != null && isPressed && !motion.reduceMotion) 0.985f else 1f,
        animationSpec = tween(durationMillis = motion.shortDurationMs),
        label = "glassCardScale",
    )

    val interactiveModifier = if (onClick != null) {
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(DesirShapes.card)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                if (contentDescriptionLabel != null) {
                    contentDescription = contentDescriptionLabel
                }
            }
    } else {
        Modifier
    }

    GlassSurface(
        modifier = modifier.then(interactiveModifier),
        shape = DesirShapes.card,
        elevated = elevated,
        focused = isFocused,
    ) {
        Box(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
internal fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = LocalDesirColors.current
    val motion = LocalDesirMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !motion.reduceMotion) 0.97f else 1f,
        animationSpec = tween(durationMillis = motion.shortDurationMs),
        label = "glassButtonScale",
    )

    val backgroundColor = when {
        !enabled -> colors.surfaceElevated.copy(alpha = 0.55f)
        primary -> if (isPressed) colors.accent.copy(alpha = 0.86f) else colors.accent
        else -> if (isPressed) colors.surfaceElevated else colors.surface.copy(alpha = 0.90f)
    }

    val contentColor = when {
        !enabled -> colors.onSurfaceMuted.copy(alpha = 0.65f)
        primary -> colors.onAccent
        else -> colors.onSurface
    }

    val borderStroke = when {
        isFocused -> BorderStroke(2.dp, if (primary) colors.onSurface else colors.accent)
        !enabled -> BorderStroke(1.dp, colors.controlBorder.copy(alpha = 0.45f))
        primary -> null
        else -> BorderStroke(1.dp, colors.controlBorder)
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = DesirShapes.control,
        color = backgroundColor,
        contentColor = contentColor,
        border = borderStroke,
        interactionSource = interactionSource,
        modifier = modifier
            .defaultMinSize(
                minWidth = DesirSpacing.minTouchTarget,
                minHeight = DesirSpacing.minTouchTarget,
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = DesirSpacing.md, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(DesirSpacing.xs, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = contentColor,
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    prominent: Boolean = false,
) {
    val colors = LocalDesirColors.current
    val motion = LocalDesirMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !motion.reduceMotion) 0.94f else 1f,
        animationSpec = tween(durationMillis = motion.shortDurationMs),
        label = "glassIconScale",
    )

    val containerSize = if (prominent) 64.dp else DesirSpacing.minTouchTarget
    val shape = RoundedCornerShape(if (prominent) 22.dp else 14.dp)

    val containerColor = when {
        !enabled -> colors.surfaceElevated.copy(alpha = 0.45f)
        prominent -> if (isPressed) colors.accent.copy(alpha = 0.86f) else colors.accent
        active -> colors.accent.copy(alpha = if (colors.isDark) 0.22f else 0.16f)
        isPressed -> colors.surfaceElevated
        else -> colors.surface.copy(alpha = 0.75f)
    }

    val iconTint = when {
        !enabled -> colors.onSurfaceMuted.copy(alpha = 0.55f)
        prominent -> colors.onAccent
        active -> colors.accent
        else -> colors.onSurface
    }

    val borderStroke = when {
        isFocused -> BorderStroke(2.dp, if (prominent) colors.onSurface else colors.accent)
        prominent -> null
        active -> BorderStroke(1.5.dp, colors.accent)
        !enabled -> BorderStroke(1.dp, colors.controlBorder.copy(alpha = 0.35f))
        else -> BorderStroke(1.dp, colors.controlBorder.copy(alpha = 0.75f))
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = containerColor,
        contentColor = iconTint,
        border = borderStroke,
        interactionSource = interactionSource,
        modifier = modifier
            .sizeIn(minWidth = containerSize, minHeight = containerSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Box(
            modifier = Modifier.size(containerSize),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(if (prominent) 28.dp else 22.dp),
            )
        }
    }
}

@Composable
internal fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    placeholder: String,
    loading: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDesirColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        elevated = true,
        focused = isFocused,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .padding(horizontal = DesirSpacing.md, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesirSpacing.sm),
        ) {
            Icon(
                imageVector = DesirIcons.Search,
                contentDescription = null,
                tint = if (isFocused) colors.accent else colors.onSurfaceMuted,
                modifier = Modifier.size(20.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { onQueryChange(it.take(240)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.accent),
                    interactionSource = interactionSource,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = placeholder },
                )
            }
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = colors.accent,
                )
            } else if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(DesirSpacing.minTouchTarget)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onClear),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = DesirIcons.Close,
                        contentDescription = "Clear search query",
                        tint = colors.onSurfaceMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

internal data class PrimaryNavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

@Composable
internal fun GlassNavigationBar(
    destinations: List<PrimaryNavDestination>,
    currentRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDesirColors.current
    val useStackedLabels = LocalDensity.current.fontScale >= 1.2f

    GlassSurface(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = DesirSpacing.md, vertical = DesirSpacing.xs)
            .fillMaxWidth(),
        shape = DesirShapes.floatingBar,
        elevated = true,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            destinations.forEach { destination ->
                val isSelected = currentRoute == destination.route
                val interactionSource = remember { MutableInteractionSource() }
                val isFocused by interactionSource.collectIsFocusedAsState()

                val indicatorColor = if (isSelected) {
                    colors.accent.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                } else {
                    Color.Transparent
                }
                val itemShape = RoundedCornerShape(22.dp)
                val itemModifier = Modifier
                    .weight(1f)
                    .heightIn(min = DesirSpacing.minTouchTarget)
                    .clip(itemShape)
                    .background(indicatorColor, itemShape)
                    .then(
                        if (isFocused) {
                            Modifier.border(2.dp, colors.accent, itemShape)
                        } else if (isSelected) {
                            Modifier.border(1.dp, colors.accent.copy(alpha = 0.65f), itemShape)
                        } else {
                            Modifier
                        },
                    )
                    .focusable(interactionSource = interactionSource)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { onSelect(destination.route) },
                    )
                    .semantics {
                        role = Role.Tab
                        selected = isSelected
                    }

                if (useStackedLabels) {
                    Column(
                        modifier = itemModifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = null,
                            tint = if (isSelected) colors.accent else colors.onSurfaceMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = destination.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        modifier = itemModifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = null,
                            tint = if (isSelected) colors.accent else colors.onSurfaceMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = destination.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
