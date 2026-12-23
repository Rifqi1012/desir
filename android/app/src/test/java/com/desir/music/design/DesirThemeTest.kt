package com.desir.music.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class DesirThemeTest {
    @Test
    fun launchTextMeetsContrastInBothThemes() {
        for (colors in listOf(DesirLightColors, DesirDarkColors)) {
            assertTrue(contrast(colors.onSurface, colors.surface) >= 4.5f)
            assertTrue(contrast(colors.onSurfaceVariant, colors.surface) >= 4.5f)
        }
    }

    private fun contrast(foreground: Color, background: Color): Float {
        val foregroundLuminance = foreground.luminance()
        val backgroundLuminance = background.luminance()
        return (max(foregroundLuminance, backgroundLuminance) + 0.05f) /
            (min(foregroundLuminance, backgroundLuminance) + 0.05f)
    }
}
