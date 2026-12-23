package com.desir.music

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import com.desir.music.playback.DesirPlaybackRuntime
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.settings.AppearancePreferencesRepository

class DesirApplication : Application() {
    internal lateinit var playbackRuntime: DesirPlaybackRuntime
        private set
    internal lateinit var appearanceRepository: AppearancePreferencesRepository
        private set
    internal lateinit var artworkLoader: ArtworkLoader
        private set

    private var startedActivityCount = 0

    override fun onCreate() {
        super.onCreate()
        playbackRuntime = DesirPlaybackRuntime.getOrCreate(this)
        appearanceRepository = AppearancePreferencesRepository(this)
        artworkLoader = ArtworkLoader(this)
        registerActivityLifecycleCallbacks(lifecycleCallbacks)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && ::artworkLoader.isInitialized) {
            artworkLoader.clearSessionCache()
        }
    }

    private val lifecycleCallbacks = object : ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            startedActivityCount += 1
            if (startedActivityCount > 0) {
                playbackRuntime.controller.onAppForegrounded()
            }
        }

        override fun onActivityStopped(activity: Activity) {
            startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
            if (startedActivityCount == 0 && !activity.isChangingConfigurations) {
                playbackRuntime.controller.onAppBackgrounded()
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
