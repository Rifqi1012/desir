package com.desir.music.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommands
import com.desir.music.DesirApplication
import com.desir.music.MainActivity
import com.desir.music.R
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Policy decision helper for MediaSession controller authorization. Pure Kotlin for unit testing.
 */
internal enum class MediaSessionControllerAccess {
    APP_FULL,
    EXTERNAL_TRANSPORT_ONLY,
    REJECT,
}

internal object MediaSessionAccessPolicy {
    fun evaluateController(
        appPackageName: String,
        controllerPackageName: String,
        isMediaNotificationController: Boolean,
        isAutoCompanionController: Boolean,
        isTrusted: Boolean,
    ): MediaSessionControllerAccess = when {
        controllerPackageName == appPackageName -> MediaSessionControllerAccess.APP_FULL
        isMediaNotificationController || isAutoCompanionController || isTrusted ->
            MediaSessionControllerAccess.EXTERNAL_TRANSPORT_ONLY
        else -> MediaSessionControllerAccess.REJECT
    }

    fun canMutateMediaItems(
        appPackageName: String,
        controllerPackageName: String,
    ): Boolean = controllerPackageName == appPackageName
}

/**
 * Media3 MediaSessionService exclusively owning background-capable playback (local SAF audio).
 *
 * Foreground-only provider streams (such as experimental Audius) are strictly rejected here so
 * they can never appear in media notifications, lock screen controls, or external controller
 * resumption paths.
 */
@OptIn(UnstableApi::class)
class DesirPlaybackService : MediaSessionService() {
    private var rawPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val runtime = (applicationContext as? DesirApplication)?.playbackRuntime
            ?: DesirPlaybackRuntime.getOrCreate(applicationContext)

        val exoPlayer = DesirExoPlayerFactory.create(
            context = applicationContext,
            mediaHttpClient = runtime.mediaHttpClient,
            // Defense in depth: MediaSessionService loader never resolves foreground-only providers.
            allowProviderDirect = false,
        )
        rawPlayer = exoPlayer

        val guardedPlayer = BackgroundOnlyForwardingPlayer(exoPlayer)
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .build()
                .apply { setSmallIcon(R.drawable.desir_mark) },
        )

        mediaSession = MediaSession.Builder(this, guardedPlayer)
            .setId(SESSION_ID)
            .setSessionActivity(sessionActivity)
            .setCallback(DesirSessionCallback(packageName, guardedPlayer))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = rawPlayer
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.run {
            release()
        }
        mediaSession = null
        rawPlayer?.run {
            stop()
            clearMediaItems()
            release()
        }
        rawPlayer = null
        (applicationContext as? DesirApplication)?.playbackRuntime?.mediaHttpClient
            ?.evictIdleConnectionsOffMainThread()
        super.onDestroy()
    }

    /**
     * Enforces background playback eligibility on every player mutation and playback command,
     * independent of controller connection checks.
     */
    private class BackgroundOnlyForwardingPlayer(player: Player) : ForwardingPlayer(player) {
        private fun filterEligible(items: List<MediaItem>): List<MediaItem> =
            items.filter(PlaybackMediaItemMapper::isVerifiedBackgroundMediaItem)

        private fun hasEligibleCurrentItem(): Boolean {
            val current = currentMediaItem ?: return false
            return PlaybackMediaItemMapper.isVerifiedBackgroundMediaItem(current)
        }

        override fun setMediaItem(mediaItem: MediaItem) {
            if (PlaybackMediaItemMapper.isVerifiedBackgroundMediaItem(mediaItem)) {
                super.setMediaItem(mediaItem)
            }
        }

        override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
            if (PlaybackMediaItemMapper.isVerifiedBackgroundMediaItem(mediaItem)) {
                super.setMediaItem(mediaItem, startPositionMs)
            }
        }

        override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) {
            if (PlaybackMediaItemMapper.isVerifiedBackgroundMediaItem(mediaItem)) {
                super.setMediaItem(mediaItem, resetPosition)
            }
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
            val eligible = filterEligible(mediaItems)
            if (eligible.isNotEmpty()) {
                super.setMediaItems(eligible.toMutableList())
            } else {
                super.stop()
                super.clearMediaItems()
            }
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
            val eligible = filterEligible(mediaItems)
            if (eligible.isNotEmpty()) {
                super.setMediaItems(eligible.toMutableList(), resetPosition)
            } else {
                super.stop()
                super.clearMediaItems()
            }
        }

        override fun setMediaItems(
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ) {
            val eligible = filterEligible(mediaItems)
            if (eligible.isNotEmpty()) {
                val safeIndex = startIndex.coerceIn(0, eligible.lastIndex)
                super.setMediaItems(eligible.toMutableList(), safeIndex, startPositionMs)
            } else {
                super.stop()
                super.clearMediaItems()
            }
        }

        override fun addMediaItem(mediaItem: MediaItem) {
            if (PlaybackMediaItemMapper.isVerifiedBackgroundMediaItem(mediaItem)) {
                super.addMediaItem(mediaItem)
            }
        }

        override fun addMediaItem(index: Int, mediaItem: MediaItem) {
            if (PlaybackMediaItemMapper.isVerifiedBackgroundMediaItem(mediaItem)) {
                super.addMediaItem(index, mediaItem)
            }
        }

        override fun addMediaItems(mediaItems: MutableList<MediaItem>) {
            val eligible = filterEligible(mediaItems)
            if (eligible.isNotEmpty()) super.addMediaItems(eligible.toMutableList())
        }

        override fun addMediaItems(index: Int, mediaItems: MutableList<MediaItem>) {
            val eligible = filterEligible(mediaItems)
            if (eligible.isNotEmpty()) super.addMediaItems(index, eligible.toMutableList())
        }

        override fun play() {
            if (hasEligibleCurrentItem()) {
                super.play()
            } else {
                super.pause()
            }
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (!playWhenReady || hasEligibleCurrentItem()) {
                super.setPlayWhenReady(playWhenReady)
            } else {
                super.setPlayWhenReady(false)
            }
        }
    }

    private class DesirSessionCallback(
        private val appPackageName: String,
        private val player: Player,
    ) : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val access = MediaSessionAccessPolicy.evaluateController(
                appPackageName = appPackageName,
                controllerPackageName = controller.packageName,
                isMediaNotificationController = session.isMediaNotificationController(controller),
                isAutoCompanionController = session.isAutoCompanionController(controller),
                isTrusted = controller.isTrusted,
            )
            return when (access) {
                MediaSessionControllerAccess.APP_FULL ->
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()
                MediaSessionControllerAccess.EXTERNAL_TRANSPORT_ONLY -> {
                    val restrictedPlayerCommands = MediaSession.ConnectionResult
                        .DEFAULT_PLAYER_COMMANDS
                        .buildUpon()
                        .remove(Player.COMMAND_SET_MEDIA_ITEM)
                        .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                        .remove(Player.COMMAND_SET_PLAYLIST_METADATA)
                        .build()
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(SessionCommands.EMPTY)
                        .setAvailablePlayerCommands(restrictedPlayerCommands)
                        .build()
                }
                MediaSessionControllerAccess.REJECT -> MediaSession.ConnectionResult.reject()
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            if (!MediaSessionAccessPolicy.canMutateMediaItems(appPackageName, controller.packageName)) {
                return Futures.immediateFailedFuture(
                    SecurityException("External controllers cannot insert media items."),
                )
            }
            val eligible = mediaItems.filter(PlaybackMediaItemMapper::isVerifiedBackgroundMediaItem)
            if (eligible.isEmpty()) {
                return Futures.immediateFailedFuture(
                    IllegalArgumentException("No background-eligible media items supplied."),
                )
            }
            return Futures.immediateFuture(eligible.toMutableList())
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            if (!MediaSessionAccessPolicy.canMutateMediaItems(appPackageName, controller.packageName)) {
                return Futures.immediateFailedFuture(
                    SecurityException("External controllers cannot replace media items."),
                )
            }
            val eligible = mediaItems.filter(PlaybackMediaItemMapper::isVerifiedBackgroundMediaItem)
            if (eligible.isEmpty()) {
                return Futures.immediateFailedFuture(
                    IllegalArgumentException("No background-eligible media items supplied."),
                )
            }
            val safeIndex = startIndex.coerceIn(0, eligible.lastIndex)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(eligible, safeIndex, startPositionMs),
            )
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val currentItems = buildList {
                for (index in 0 until player.mediaItemCount) {
                    val item = player.getMediaItemAt(index)
                    if (PlaybackMediaItemMapper.isVerifiedBackgroundMediaItem(item)) {
                        add(item)
                    }
                }
            }
            if (currentItems.isEmpty()) {
                return Futures.immediateFailedFuture(
                    UnsupportedOperationException("No background-eligible queue available for resumption."),
                )
            }
            val safeIndex = player.currentMediaItemIndex.coerceIn(0, currentItems.lastIndex)
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    currentItems,
                    safeIndex,
                    player.currentPosition.coerceAtLeast(0L),
                ),
            )
        }
    }

    companion object {
        const val SESSION_ID = "desir_background_playback_session"
    }
}
