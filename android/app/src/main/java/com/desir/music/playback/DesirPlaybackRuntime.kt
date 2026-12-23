package com.desir.music.playback

import android.content.Context
import com.desir.music.nativecore.NativeCatalog
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manual process-level composition root for Desir's playback engine.
 * Keeps one coordinator, one HTTP/DataSource factory, and one source resolver per app process.
 */
internal class DesirPlaybackRuntime private constructor(appContext: Context) {
    val isAppInForeground = AtomicBoolean(true)
    val localAudioResolver = LocalAudioResolver(appContext)
    val sourceResolver = PlaybackSourceResolver(
        catalogResolver = NativeCatalog,
        isForegroundProvider = isAppInForeground::get,
    )
    val mediaHttpClient = MediaHttpClient(
        context = appContext,
        sourceResolver = sourceResolver,
        localAudioResolver = localAudioResolver,
    )
    val controller: PlaybackController = PlaybackCoordinator(
        context = appContext,
        mediaHttpClient = mediaHttpClient,
        sourceResolver = sourceResolver,
        foregroundFlag = isAppInForeground,
    )

    companion object {
        @Volatile
        private var instance: DesirPlaybackRuntime? = null

        fun getOrCreate(context: Context): DesirPlaybackRuntime =
            instance ?: synchronized(this) {
                instance ?: DesirPlaybackRuntime(context.applicationContext).also { instance = it }
            }
    }
}
