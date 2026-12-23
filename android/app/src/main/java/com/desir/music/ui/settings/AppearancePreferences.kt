package com.desir.music.ui.settings

import android.content.Context
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

internal enum class ThemePreference(val label: String) {
    SYSTEM("System default"),
    DARK("Dark (Obsidian)"),
    LIGHT("Light (Mist)"),
}

internal enum class GlassQualityTier(val label: String, val summary: String) {
    HIGH(
        label = "High",
        summary = "Ambient artwork blur on Now Playing (Android 12+) and specular glass chrome.",
    ),
    STANDARD(
        label = "Standard",
        summary = "Balanced translucent glass surfaces and ambient color wash without live blur.",
    ),
    REDUCED(
        label = "Reduced",
        summary = "Opaque high-contrast surfaces with minimal rendering cost.",
    ),
}

internal data class AppearanceSettings(
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val glassTier: GlassQualityTier = GlassQualityTier.STANDARD,
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false,
) {
    val effectiveGlassTier: GlassQualityTier
        get() = if (reduceTransparency) GlassQualityTier.REDUCED else glassTier
}

private val Context.appearanceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "desir_appearance_preferences",
)

/**
 * Stores local platform appearance preferences only. Never stores music catalog or library records.
 */
internal class AppearancePreferencesRepository(private val context: Context) {
    private val dataStore = context.applicationContext.appearanceDataStore

    val settings: Flow<AppearanceSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            AppearanceSettings(
                theme = prefs[KEY_THEME]
                    ?.let { raw -> runCatching { ThemePreference.valueOf(raw) }.getOrNull() }
                    ?: ThemePreference.SYSTEM,
                glassTier = prefs[KEY_GLASS_TIER]
                    ?.let { raw -> runCatching { GlassQualityTier.valueOf(raw) }.getOrNull() }
                    ?: GlassQualityTier.STANDARD,
                reduceTransparency = prefs[KEY_REDUCE_TRANSPARENCY] ?: false,
                reduceMotion = prefs[KEY_REDUCE_MOTION] ?: false,
            )
        }

    suspend fun setTheme(theme: ThemePreference) {
        dataStore.edit { it[KEY_THEME] = theme.name }
    }

    suspend fun setGlassTier(tier: GlassQualityTier) {
        dataStore.edit { it[KEY_GLASS_TIER] = tier.name }
    }

    suspend fun setReduceTransparency(enabled: Boolean) {
        dataStore.edit { it[KEY_REDUCE_TRANSPARENCY] = enabled }
    }

    suspend fun setReduceMotion(enabled: Boolean) {
        dataStore.edit { it[KEY_REDUCE_MOTION] = enabled }
    }

    fun isSystemAnimatorReduced(): Boolean = runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        scale <= 0.05f
    }.getOrDefault(false)

    private companion object {
        val KEY_THEME = stringPreferencesKey("theme_preference")
        val KEY_GLASS_TIER = stringPreferencesKey("glass_quality_tier")
        val KEY_REDUCE_TRANSPARENCY = booleanPreferencesKey("reduce_transparency")
        val KEY_REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
    }
}
