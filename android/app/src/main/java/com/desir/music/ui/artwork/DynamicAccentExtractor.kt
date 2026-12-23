package com.desir.music.ui.artwork

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure Kotlin color contrast and hue/chroma-clamped artwork accent extractor.
 * Ensures derived colors never break WCAG AA foreground or non-text contrast in Dark or Light themes.
 */
internal data class ArtworkPalette(
    val darkAccent: Color,
    val lightAccent: Color,
    val darkAmbient: Color,
    val lightAmbient: Color,
)

internal object DynamicAccentExtractor {
    fun extractFromArgbPixels(
        pixels: IntArray,
        fallbackDarkAccent: Color,
        fallbackLightAccent: Color,
        darkSurface: Color,
        lightSurface: Color,
    ): ArtworkPalette {
        if (pixels.isEmpty()) {
            return defaultPalette(fallbackDarkAccent, fallbackLightAccent)
        }

        var weightedR = 0.0
        var weightedG = 0.0
        var weightedB = 0.0
        var totalWeight = 0.0

        for (argb in pixels) {
            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 128) continue
            val r = ((argb ushr 16) and 0xFF) / 255.0
            val g = ((argb ushr 8) and 0xFF) / 255.0
            val b = (argb and 0xFF) / 255.0
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val l = (maxC + minC) * 0.5
            val delta = maxC - minC
            val s = if (delta == 0.0) 0.0 else delta / (1.0 - abs(2.0 * l - 1.0))

            // Prefer chromatic mid-tone pixels over near-black, near-white, or pure grey borders.
            if (l in 0.10..0.90 && s >= 0.14) {
                val weight = s * (1.0 - abs(2.0 * l - 1.0) * 0.6)
                weightedR += r * weight
                weightedG += g * weight
                weightedB += b * weight
                totalWeight += weight
            }
        }

        if (totalWeight <= 0.001) {
            return defaultPalette(fallbackDarkAccent, fallbackLightAccent)
        }

        val avgR = (weightedR / totalWeight).coerceIn(0.0, 1.0)
        val avgG = (weightedG / totalWeight).coerceIn(0.0, 1.0)
        val avgB = (weightedB / totalWeight).coerceIn(0.0, 1.0)
        val (hue, sat, _) = rgbToHsl(avgR, avgG, avgB)
        val clampedSat = sat.coerceIn(0.38, 0.78)

        // Tune lightness independently for Dark and Light surfaces and verify WCAG AA contrast.
        val candidateDark = hslToColor(hue, clampedSat, 0.74)
        val safeDarkAccent = if (contrastRatio(candidateDark, darkSurface) >= 4.5) {
            candidateDark
        } else {
            fallbackDarkAccent
        }

        val candidateLight = hslToColor(hue, clampedSat.coerceAtMost(0.68), 0.34)
        val safeLightAccent = if (contrastRatio(candidateLight, lightSurface) >= 4.5) {
            candidateLight
        } else {
            fallbackLightAccent
        }

        val darkAmbient = hslToColor(hue, clampedSat * 0.75, 0.28)
        val lightAmbient = hslToColor(hue, clampedSat * 0.55, 0.86)

        return ArtworkPalette(
            darkAccent = safeDarkAccent,
            lightAccent = safeLightAccent,
            darkAmbient = darkAmbient,
            lightAmbient = lightAmbient,
        )
    }

    fun defaultPalette(fallbackDarkAccent: Color, fallbackLightAccent: Color): ArtworkPalette =
        ArtworkPalette(
            darkAccent = fallbackDarkAccent,
            lightAccent = fallbackLightAccent,
            darkAmbient = fallbackDarkAccent.copy(alpha = 0.22f),
            lightAmbient = fallbackLightAccent.copy(alpha = 0.14f),
        )

    fun contrastRatio(first: Color, second: Color): Double {
        val l1 = relativeLuminance(first)
        val l2 = relativeLuminance(second)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun relativeLuminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble().coerceIn(0.0, 1.0)
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun rgbToHsl(r: Double, g: Double, b: Double): Triple<Double, Double, Double> {
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val l = (maxC + minC) * 0.5
        val delta = maxC - minC
        if (delta == 0.0) return Triple(0.0, 0.0, l)
        val s = delta / (1.0 - abs(2.0 * l - 1.0))
        val rawHue = when (maxC) {
            r -> ((g - b) / delta) % 6.0
            g -> ((b - r) / delta) + 2.0
            else -> ((r - g) / delta) + 4.0
        }
        val h = ((rawHue * 60.0) + 360.0) % 360.0
        return Triple(h, s, l)
    }

    private fun hslToColor(h: Double, s: Double, l: Double): Color {
        val c = (1.0 - abs(2.0 * l - 1.0)) * s
        val x = c * (1.0 - abs(((h / 60.0) % 2.0) - 1.0))
        val m = l - c * 0.5
        val (r1, g1, b1) = when {
            h < 60.0 -> Triple(c, x, 0.0)
            h < 120.0 -> Triple(x, c, 0.0)
            h < 180.0 -> Triple(0.0, c, x)
            h < 240.0 -> Triple(0.0, x, c)
            h < 300.0 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        return Color(
            red = (r1 + m).toFloat().coerceIn(0f, 1f),
            green = (g1 + m).toFloat().coerceIn(0f, 1f),
            blue = (b1 + m).toFloat().coerceIn(0f, 1f),
            alpha = 1f,
        )
    }
}
