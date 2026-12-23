package com.desir.music.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Foreground-scoped Media3 ExoPlayer host used exclusively for foreground-only sources
 * (such as experimental Audius direct audio).
 *
 * Intentionally detached from MediaSessionService so foreground-only tracks never publish
 * media notifications, lock screen controls, or external controller resumption entry points.
 */
@OptIn(UnstableApi::class)
internal class ForegroundPlayerHost(
    private val context: Context,
    private val mediaHttpClient: MediaHttpClient,
    private val sourceResolver: PlaybackSourceResolver,
    private val onScreenOff: () -> Unit,
) {
    private var exoPlayer: ExoPlayer? = null
    private var activeListener: Player.Listener? = null
    private var screenOffReceiverRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                onScreenOff()
            }
        }
    }

    val player: Player?
        get() = exoPlayer

    fun acquire(listener: Player.Listener): ExoPlayer {
        val existing = exoPlayer
        if (existing != null) {
            if (activeListener !== listener) {
                activeListener?.let(existing::removeListener)
                existing.addListener(listener)
                activeListener = listener
            }
            return existing
        }
        val created = DesirExoPlayerFactory.create(
            context = context.applicationContext,
            mediaHttpClient = mediaHttpClient,
            allowProviderDirect = true,
        )
        created.addListener(listener)
        activeListener = listener
        exoPlayer = created
        registerScreenOffReceiver()
        return created
    }

    fun release() {
        unregisterScreenOffReceiver()
        sourceResolver.clearVolatileUrls()
        val existing = exoPlayer
        exoPlayer = null
        activeListener?.let { listener -> existing?.removeListener(listener) }
        activeListener = null
        existing?.run {
            stop()
            clearMediaItems()
            release()
        }
        mediaHttpClient.evictIdleConnectionsOffMainThread()
    }

    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        runCatching {
            context.applicationContext.registerReceiver(
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
            )
            screenOffReceiverRegistered = true
        }
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenOffReceiverRegistered) return
        screenOffReceiverRegistered = false
        runCatching {
            context.applicationContext.unregisterReceiver(screenOffReceiver)
        }
    }
}
