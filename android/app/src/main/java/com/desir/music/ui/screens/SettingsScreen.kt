package com.desir.music.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.desir.music.NativeDiagnostics
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirSpacing
import com.desir.music.design.LocalDesirColors
import com.desir.music.ui.components.GlassButton
import com.desir.music.ui.components.GlassCard
import com.desir.music.ui.components.GlassIconButton
import com.desir.music.ui.components.SectionHeader
import com.desir.music.ui.settings.AppearanceSettings
import com.desir.music.ui.settings.GlassQualityTier
import com.desir.music.ui.settings.ThemePreference

@Composable
internal fun SettingsScreen(
    appearance: AppearanceSettings,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onSelectGlassTier: (GlassQualityTier) -> Unit,
    onToggleReduceTransparency: (Boolean) -> Unit,
    onToggleReduceMotion: (Boolean) -> Unit,
    onOpenExternalLink: (String) -> Unit,
) {
    val colors = LocalDesirColors.current
    val supportsRenderEffectBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = DesirSpacing.md,
                    end = DesirSpacing.md,
                    top = DesirSpacing.sm,
                    bottom = DesirSpacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(
                icon = DesirIcons.Back,
                contentDescription = "Navigate back",
                onClick = onBack,
            )
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = DesirSpacing.md,
                end = DesirSpacing.md,
                top = DesirSpacing.sm,
                bottom = bottomContentPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(DesirSpacing.lg),
        ) {

        item(key = "theme_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Theme",
                    subtitle = "Choose how Desir adapts to light and dark environments",
                )
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThemePreference.entries.forEach { option ->
                            val selected = appearance.theme == option
                            OptionRadioRow(
                                title = option.label,
                                subtitle = null,
                                selected = selected,
                                onClick = { onSelectTheme(option) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "glass_quality_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Liquid Glass quality",
                    subtitle = if (appearance.reduceTransparency) {
                        "Overridden to Reduced while Reduce transparency is enabled"
                    } else if (!supportsRenderEffectBlur) {
                        "This Android version uses non-blurred glass fallback automatically"
                    } else {
                        "Controls translucent depth and Now Playing ambient blur"
                    },
                )
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassQualityTier.entries.forEach { tier ->
                            val selected = appearance.glassTier == tier
                            OptionRadioRow(
                                title = tier.label,
                                subtitle = tier.summary,
                                selected = selected,
                                enabled = !appearance.reduceTransparency,
                                onClick = { onSelectGlassTier(tier) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "accessibility_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Accessibility",
                    subtitle = "Improve contrast and calm visual motion",
                )
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleSettingRow(
                            title = "Reduce transparency",
                            subtitle = "Replaces translucent glass surfaces with solid high-contrast panels.",
                            checked = appearance.reduceTransparency,
                            onCheckedChange = onToggleReduceTransparency,
                        )
                        ToggleSettingRow(
                            title = "Reduce motion",
                            subtitle = "Replaces spatial transitions and scale feedback with immediate updates.",
                            checked = appearance.reduceMotion,
                            onCheckedChange = onToggleReduceMotion,
                        )
                    }
                }
            }
        }

        item(key = "sources_and_rights_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Sources and rights",
                    subtitle = "How Desir handles catalog policies and playback",
                )
                GlassCard(contentPadding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Desir is built for authorized listening in Indonesia without a mandatory account or backend. Local files selected through Android's document picker play offline and in the background. Audius is an experimental session-only source restricted to foreground playback. iTunes Store Indonesia results open official external store pages.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceMuted,
                        )
                        Text(
                            text = "Typography: Manrope licensed under SIL Open Font License 1.1.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceMuted,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlassButton(
                                text = "Audius API Terms",
                                icon = DesirIcons.ExternalLink,
                                onClick = {
                                    onOpenExternalLink("https://audius.co/documents/ApiTerms.pdf")
                                },
                                modifier = Modifier.weight(1f),
                            )
                            GlassButton(
                                text = "Audius Privacy",
                                icon = DesirIcons.ExternalLink,
                                onClick = {
                                    onOpenExternalLink("https://audius.co/legal/privacy-policy")
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        item(key = "debug_diagnostics_slot") {
            // Renders only in debug builds; compiles to Unit in release builds.
            NativeDiagnostics()
        }
        }
    }
}

@Composable
private fun OptionRadioRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalDesirColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            colors.accent.copy(alpha = if (colors.isDark) 0.14f else 0.09f)
        } else {
            colors.surface.copy(alpha = 0.4f)
        },
        border = if (selected) BorderStroke(1.dp, colors.accent) else null,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DesirSpacing.minTouchTarget)
            .clickable(
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled,
                colors = RadioButtonDefaults.colors(
                    selectedColor = colors.accent,
                    unselectedColor = colors.onSurfaceMuted,
                ),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (enabled) colors.onSurface else colors.onSurfaceMuted.copy(alpha = 0.6f),
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalDesirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.onSurfaceMuted,
                uncheckedTrackColor = colors.surfaceElevated,
                uncheckedBorderColor = colors.controlBorder,
            ),
        )
    }
}
