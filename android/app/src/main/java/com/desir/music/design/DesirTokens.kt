package com.desir.music.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.desir.music.R
import com.desir.music.ui.settings.GlassQualityTier

/**
 * Layer 1: Raw sRGB Obsidian-Iris primitives from docs/DESIGN_SYSTEM.md.
 * Reason: Dark Obsidian and Mist bases keep the canvas quiet so album artwork carries hue,
 * while a single Iris accent marks active transport and focus states at WCAG AA/AAA contrast.
 */
internal object DesirPrimitives {
    val Obsidian = Color(0xFF0C0D12)
    val ObsidianSurface = Color(0xFF1A1D29)
    val ObsidianElevated = Color(0xFF232737)
    val Chalk = Color(0xFFF5F6FA)
    val Fog = Color(0xFFB8BED3)
    val Iris = Color(0xFF899BFF)
    val DarkControlBorder = Color(0xFF6C7699) // 3.75:1 on #1A1D29 (WCAG 1.4.11 >= 3:1)
    val WarmRose = Color(0xFFFFB4AB)

    val Mist = Color(0xFFF5F7FD)
    val Porcelain = Color(0xFFFFFFFF)
    val MistElevated = Color(0xFFECF0FA)
    val Ink = Color(0xFF181C2B)
    val Slate = Color(0xFF465273)
    val DeepIris = Color(0xFF3749A5)
    val LightControlBorder = Color(0xFF6D7899) // 4.38:1 on #FFFFFF (WCAG 1.4.11 >= 3:1)
    val DeepRose = Color(0xFF922C29)

    val IceSpecular = Color(0xFFC6D9FF)
    val LightSpecular = Color(0xFF8E9FD9)
}

/**
 * Layer 2: Semantic role tokens, verified with WCAG 2.2 luminance math.
 */
@Immutable
internal data class DesirSemanticColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val ambientWash: Color,
    val controlBorder: Color,
    val glassTint: Color,
    val glassEdgeStart: Color,
    val glassEdgeEnd: Color,
    val scrimStrong: Color,
    val error: Color,
    val errorContainer: Color,
)

/**
 * Layer 3: Component & glass tier configuration.
 * Dose cap reason: Translucent glass is reserved for floating navigation, MiniPlayer,
 * search bar, and Now Playing transport pod so dense track rows stay flat and legible.
 */
@Immutable
internal data class DesirGlassSpec(
    val tier: GlassQualityTier,
    val surfaceAlpha: Float,
    val elevatedAlpha: Float,
    val specularStartAlpha: Float,
    val specularEndAlpha: Float,
    val allowNowPlayingArtworkBlur: Boolean,
    val artworkBlurRadius: Dp,
)

@Immutable
internal data class DesirMotionSpec(
    val reduceMotion: Boolean,
    val shortDurationMs: Int,
    val standardDurationMs: Int,
    val ambientDurationMs: Int,
)

@Immutable
internal object DesirSpacing {
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
    val xxl: Dp = 48.dp
    val minTouchTarget: Dp = 48.dp
}

/**
 * Distinct corner radii encode role hierarchy rather than uniform pills everywhere.
 */
@Immutable
internal object DesirShapes {
    val thumbnail: Shape = RoundedCornerShape(10.dp)
    val control: Shape = RoundedCornerShape(14.dp)
    val card: Shape = RoundedCornerShape(22.dp)
    val floatingBar: Shape = RoundedCornerShape(28.dp)
}

internal val ManropeFontFamily = FontFamily(
    Font(resId = R.font.manrope_regular, weight = FontWeight.Normal),
    Font(resId = R.font.manrope_medium, weight = FontWeight.Medium),
    Font(resId = R.font.manrope_semibold, weight = FontWeight.SemiBold),
    Font(resId = R.font.manrope_bold, weight = FontWeight.Bold),
)

internal val DesirTabularTimeStyle = TextStyle(
    fontFamily = ManropeFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontFeatureSettings = "tnum",
)

internal val LocalDesirColors = staticCompositionLocalOf<DesirSemanticColors> {
    error("LocalDesirColors not provided")
}

internal val LocalDesirGlass = staticCompositionLocalOf {
    DesirGlassSpec(
        tier = GlassQualityTier.STANDARD,
        surfaceAlpha = 0.86f,
        elevatedAlpha = 0.90f,
        specularStartAlpha = 0.24f,
        specularEndAlpha = 0.06f,
        allowNowPlayingArtworkBlur = false,
        artworkBlurRadius = 0.dp,
    )
}

internal val LocalDesirMotion = staticCompositionLocalOf {
    DesirMotionSpec(
        reduceMotion = false,
        shortDurationMs = 150,
        standardDurationMs = 220,
        ambientDurationMs = 420,
    )
}
