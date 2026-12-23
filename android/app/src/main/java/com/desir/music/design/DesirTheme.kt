package com.desir.music.design

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.desir.music.ui.artwork.ArtworkPalette
import com.desir.music.ui.settings.AppearanceSettings
import com.desir.music.ui.settings.GlassQualityTier
import com.desir.music.ui.settings.ThemePreference

internal val DesirLightColors = lightColorScheme(
    primary = DesirPrimitives.DeepIris,
    onPrimary = DesirPrimitives.Porcelain,
    background = DesirPrimitives.Mist,
    onBackground = DesirPrimitives.Ink,
    surface = DesirPrimitives.Porcelain,
    surfaceVariant = DesirPrimitives.MistElevated,
    onSurface = DesirPrimitives.Ink,
    onSurfaceVariant = DesirPrimitives.Slate,
    outline = DesirPrimitives.LightControlBorder,
    error = DesirPrimitives.DeepRose,
)

internal val DesirDarkColors = darkColorScheme(
    primary = DesirPrimitives.Iris,
    onPrimary = DesirPrimitives.Obsidian,
    background = DesirPrimitives.Obsidian,
    onBackground = DesirPrimitives.Chalk,
    surface = DesirPrimitives.ObsidianSurface,
    surfaceVariant = DesirPrimitives.ObsidianElevated,
    onSurface = DesirPrimitives.Chalk,
    onSurfaceVariant = DesirPrimitives.Fog,
    outline = DesirPrimitives.DarkControlBorder,
    error = DesirPrimitives.WarmRose,
)

internal val DesirTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = ManropeFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    ),
)

@Composable
internal fun DesirTheme(
    appearance: AppearanceSettings = AppearanceSettings(),
    artworkPalette: ArtworkPalette? = null,
    systemReduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (appearance.theme) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
    }

    val accent = if (useDark) {
        artworkPalette?.darkAccent ?: DesirPrimitives.Iris
    } else {
        artworkPalette?.lightAccent ?: DesirPrimitives.DeepIris
    }

    val ambientWash = if (useDark) {
        artworkPalette?.darkAmbient ?: DesirPrimitives.Iris.copy(alpha = 0.16f)
    } else {
        artworkPalette?.lightAmbient ?: DesirPrimitives.DeepIris.copy(alpha = 0.10f)
    }

    val semanticColors = remember(useDark, accent, ambientWash) {
        if (useDark) {
            DesirSemanticColors(
                isDark = true,
                background = DesirPrimitives.Obsidian,
                surface = DesirPrimitives.ObsidianSurface,
                surfaceElevated = DesirPrimitives.ObsidianElevated,
                onSurface = DesirPrimitives.Chalk,
                onSurfaceMuted = DesirPrimitives.Fog,
                accent = accent,
                onAccent = DesirPrimitives.Obsidian,
                ambientWash = ambientWash,
                controlBorder = DesirPrimitives.DarkControlBorder,
                glassTint = DesirPrimitives.IceSpecular,
                glassEdgeStart = DesirPrimitives.IceSpecular,
                glassEdgeEnd = DesirPrimitives.DarkControlBorder,
                scrimStrong = DesirPrimitives.Obsidian.copy(alpha = 0.82f),
                error = DesirPrimitives.WarmRose,
                errorContainer = Color(0xFF3A1819),
            )
        } else {
            DesirSemanticColors(
                isDark = false,
                background = DesirPrimitives.Mist,
                surface = DesirPrimitives.Porcelain,
                surfaceElevated = DesirPrimitives.MistElevated,
                onSurface = DesirPrimitives.Ink,
                onSurfaceMuted = DesirPrimitives.Slate,
                accent = accent,
                onAccent = DesirPrimitives.Porcelain,
                ambientWash = ambientWash,
                controlBorder = DesirPrimitives.LightControlBorder,
                glassTint = DesirPrimitives.IceSpecular,
                glassEdgeStart = DesirPrimitives.LightSpecular,
                glassEdgeEnd = DesirPrimitives.LightControlBorder,
                scrimStrong = DesirPrimitives.Mist.copy(alpha = 0.88f),
                error = DesirPrimitives.DeepRose,
                errorContainer = Color(0xFFFCE8E6),
            )
        }
    }

    val effectiveTier = appearance.effectiveGlassTier
    val glassSpec = remember(effectiveTier, useDark) {
        when (effectiveTier) {
            GlassQualityTier.HIGH -> DesirGlassSpec(
                tier = GlassQualityTier.HIGH,
                surfaceAlpha = if (useDark) 0.78f else 0.84f,
                elevatedAlpha = if (useDark) 0.84f else 0.90f,
                specularStartAlpha = if (useDark) 0.34f else 0.42f,
                specularEndAlpha = if (useDark) 0.12f else 0.18f,
                allowNowPlayingArtworkBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                artworkBlurRadius = 26.dp,
            )
            GlassQualityTier.STANDARD -> DesirGlassSpec(
                tier = GlassQualityTier.STANDARD,
                surfaceAlpha = if (useDark) 0.86f else 0.90f,
                elevatedAlpha = if (useDark) 0.90f else 0.94f,
                specularStartAlpha = if (useDark) 0.24f else 0.32f,
                specularEndAlpha = if (useDark) 0.08f else 0.14f,
                allowNowPlayingArtworkBlur = false,
                artworkBlurRadius = 0.dp,
            )
            GlassQualityTier.REDUCED -> DesirGlassSpec(
                tier = GlassQualityTier.REDUCED,
                surfaceAlpha = 1f,
                elevatedAlpha = 1f,
                specularStartAlpha = 1f,
                specularEndAlpha = 1f,
                allowNowPlayingArtworkBlur = false,
                artworkBlurRadius = 0.dp,
            )
        }
    }

    val reduceMotion = appearance.reduceMotion || systemReduceMotion
    val motionSpec = remember(reduceMotion) {
        if (reduceMotion) {
            DesirMotionSpec(
                reduceMotion = true,
                shortDurationMs = 0,
                standardDurationMs = 0,
                ambientDurationMs = 0,
            )
        } else {
            DesirMotionSpec(
                reduceMotion = false,
                shortDurationMs = 150,
                standardDurationMs = 220,
                ambientDurationMs = 420,
            )
        }
    }

    val materialScheme = remember(useDark, accent) {
        if (useDark) {
            DesirDarkColors.copy(primary = accent)
        } else {
            DesirLightColors.copy(primary = accent)
        }
    }

    CompositionLocalProvider(
        LocalDesirColors provides semanticColors,
        LocalDesirGlass provides glassSpec,
        LocalDesirMotion provides motionSpec,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = DesirTypography,
            content = content,
        )
    }
}
