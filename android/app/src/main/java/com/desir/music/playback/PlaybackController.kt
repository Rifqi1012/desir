package com.desir.music.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal interface PlaybackController {
    val state: StateFlow<PlaybackState>
    fun dispatch(action: PlaybackAction)
    fun setProgressObservationActive(active: Boolean)
    fun onAppForegrounded()
    fun onAppBackgrounded()
}

/**
 * Single playback coordinator for Desir.
 *
 * Guarantees at most one active Media3 ExoPlayer at any time:
 * - Background-capable queues (LocalAudio) run in [DesirPlaybackService] (MediaSessionService).
 * - Foreground-only queues (e.g. Audius) run in [ForegroundPlayerHost], detached from MediaSession
 *   so they can never surface in media notifications, lock screen controls, or external resumption.
 * - External listings (e.g. iTunes) never enter ExoPlayer and emit an explicit handoff URL.
 */
internal class PlaybackCoordinator(
    private val context: Context,
    private val mediaHttpClient: MediaHttpClient,
    private val sourceResolver: PlaybackSourceResolver,
    private val foregroundFlag: AtomicBoolean,
) : PlaybackController {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val foregroundHost = ForegroundPlayerHost(
        context = appContext,
        mediaHttpClient = mediaHttpClient,
        sourceResolver = sourceResolver,
        onScreenOff = { scope.launch { enforceForegroundRestriction() } },
    )

    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var activeMode: PlaybackLifecycleMode = PlaybackLifecycleMode.NONE
    private var activeError: PlaybackError? = null
    private var pendingExternalHandoffUrl: String? = null
    private var retainedForegroundQueue: List<PlaybackQueueItem> = emptyList()
    private var retainedForegroundIndex: Int = 0
    private var retainedRepeatMode: PlaybackRepeatMode = PlaybackRepeatMode.OFF
    private var retainedShuffleEnabled: Boolean = false

    private var progressObserverCount: Int = 0
    private var progressJob: Job? = null
    private var operationJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player !== activePlayer()) return
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) ||
                events.contains(Player.EVENT_IS_PLAYING_CHANGED)
            ) {
                if (player.playerError == null && player.playbackState != Player.STATE_IDLE) {
                    activeError = null
                }
            }
            if (activeMode == PlaybackLifecycleMode.FOREGROUND_ONLY && !foregroundFlag.get()) {
                enforceForegroundRestriction()
                return
            }
            refreshStateFromActivePlayer()
        }

        override fun onPlayerError(error: PlaybackException) {
            activeError = PlaybackStateMapper.mapPlaybackException(error)
            refreshStateFromActivePlayer()
        }
    }

    override fun dispatch(action: PlaybackAction) {
        scope.launch {
            handleAction(action)
        }
    }

    override fun setProgressObservationActive(active: Boolean) {
        scope.launch {
            progressObserverCount = (progressObserverCount + if (active) 1 else -1).coerceAtLeast(0)
            syncProgressTicker()
        }
    }

    override fun onAppForegrounded() {
        foregroundFlag.set(true)
    }

    override fun onAppBackgrounded() {
        foregroundFlag.set(false)
        scope.launch {
            enforceForegroundRestriction()
        }
    }

    private suspend fun handleAction(action: PlaybackAction) {
        when (action) {
            PlaybackAction.Play -> handlePlay()
            PlaybackAction.Pause -> activePlayer()?.pause()
            PlaybackAction.TogglePlayPause -> {
                val player = activePlayer()
                if (player != null && player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
                    player.pause()
                } else {
                    handlePlay()
                }
            }
            PlaybackAction.Stop -> handleStop()
            PlaybackAction.Next -> handleNext()
            PlaybackAction.Previous -> handlePrevious()
            is PlaybackAction.SeekTo -> handleSeekTo(action.positionMs)
            is PlaybackAction.ReplaceQueue -> handleReplaceQueue(action)
            is PlaybackAction.AddToQueue -> handleAddToQueue(action.track)
            is PlaybackAction.RemoveFromQueue -> handleRemoveFromQueue(action.entryId)
            is PlaybackAction.MoveQueueItem -> handleMoveQueueItem(action.fromIndex, action.toIndex)
            is PlaybackAction.SkipToQueueItem -> handleSkipToQueueItem(action.entryId)
            is PlaybackAction.SetRepeatMode -> handleSetRepeatMode(action.mode)
            PlaybackAction.CycleRepeatMode -> {
                val next = PlaybackPolicy.nextRepeatMode(_state.value.repeatMode)
                handleSetRepeatMode(next)
            }
            PlaybackAction.ToggleShuffle -> handleToggleShuffle()
            PlaybackAction.ClearError -> {
                activeError = null
                refreshStateFromActivePlayer()
            }
            PlaybackAction.ConsumeExternalHandoff -> {
                pendingExternalHandoffUrl = null
                refreshStateFromActivePlayer()
            }
            PlaybackAction.Release -> handleRelease()
        }
    }

    private suspend fun handlePlay() {
        val player = activePlayer()
        if (player == null) {
            if (retainedForegroundQueue.isNotEmpty()) {
                if (!foregroundFlag.get()) {
                    activeError = PlaybackError.ForegroundOnlyBlocked()
                    refreshStateFromActivePlayer()
                    return
                }
                startForegroundQueue(
                    items = retainedForegroundQueue,
                    startIndex = retainedForegroundIndex.coerceIn(0, retainedForegroundQueue.lastIndex),
                    startPositionMs = 0L,
                    autoPlay = true,
                    repeatMode = retainedRepeatMode,
                    shuffleEnabled = retainedShuffleEnabled,
                )
            }
            return
        }
        if (activeMode == PlaybackLifecycleMode.FOREGROUND_ONLY && !foregroundFlag.get()) {
            enforceForegroundRestriction()
            return
        }
        activeError = null
        if (player.playbackState == Player.STATE_ENDED) {
            val targetIndex = if (player.currentMediaItemIndex >= player.mediaItemCount - 1) {
                0
            } else {
                player.currentMediaItemIndex
            }
            player.seekTo(targetIndex, 0L)
            player.prepare()
            player.play()
        } else if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
            player.prepare()
            player.play()
        } else {
            player.play()
        }
        refreshStateFromActivePlayer()
    }

    private fun handleStop() {
        operationJob?.cancel()
        activeError = null
        retainedForegroundQueue = emptyList()
        retainedForegroundIndex = 0
        when (activeMode) {
            PlaybackLifecycleMode.FOREGROUND_ONLY -> foregroundHost.release()
            PlaybackLifecycleMode.BACKGROUND_SESSION -> stopAndClearBackgroundService()
            PlaybackLifecycleMode.NONE -> Unit
        }
        activeMode = PlaybackLifecycleMode.NONE
        refreshStateFromActivePlayer()
    }

    private fun handleRelease() {
        operationJob?.cancel()
        activeError = null
        pendingExternalHandoffUrl = null
        retainedForegroundQueue = emptyList()
        retainedForegroundIndex = 0
        foregroundHost.release()
        stopAndDisconnectBackgroundService()
        activeMode = PlaybackLifecycleMode.NONE
        refreshStateFromActivePlayer()
    }

    private fun handleNext() {
        val player = activePlayer() ?: return
        if (activeMode == PlaybackLifecycleMode.FOREGROUND_ONLY && !foregroundFlag.get()) {
            enforceForegroundRestriction()
            return
        }
        if (player.hasNextMediaItem()) {
            activeError = null
            player.seekToNextMediaItem()
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
        }
        refreshStateFromActivePlayer()
    }

    private fun handlePrevious() {
        val player = activePlayer() ?: return
        if (activeMode == PlaybackLifecycleMode.FOREGROUND_ONLY && !foregroundFlag.get()) {
            enforceForegroundRestriction()
            return
        }
        activeError = null
        player.seekToPrevious()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        refreshStateFromActivePlayer()
    }

    private fun handleSeekTo(positionMs: Long) {
        val player = activePlayer() ?: return
        if (!player.isCurrentMediaItemSeekable) return
        val duration = player.duration
        val clamped = if (duration > 0L && duration != C.TIME_UNSET) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        player.seekTo(clamped)
        refreshStateFromActivePlayer()
    }

    private suspend fun handleReplaceQueue(action: PlaybackAction.ReplaceQueue) {
        if (action.tracks.isEmpty()) {
            handleStop()
            return
        }

        // Single external-listing track triggers an explicit handoff without mutating native playback.
        if (action.tracks.size == 1) {
            when (val decision = PlaybackPolicy.evaluate(action.tracks.first().origin)) {
                is PlaybackPolicyDecision.ExternalHandoff -> {
                    pendingExternalHandoffUrl = decision.url
                    activeError = null
                    refreshStateFromActivePlayer()
                    return
                }
                is PlaybackPolicyDecision.Reject -> {
                    activeError = decision.error
                    refreshStateFromActivePlayer()
                    return
                }
                PlaybackPolicyDecision.AllowBackground,
                PlaybackPolicyDecision.AllowForegroundOnly,
                -> Unit
            }
        }

        val items = mutableListOf<PlaybackQueueItem>()
        var rejectedError: PlaybackError? = null
        var handoffUrl: String? = null
        for (track in action.tracks) {
            when (val decision = PlaybackPolicy.evaluate(track.origin)) {
                PlaybackPolicyDecision.AllowBackground,
                PlaybackPolicyDecision.AllowForegroundOnly,
                -> items += PlaybackQueueItem(track = track)
                is PlaybackPolicyDecision.ExternalHandoff -> if (handoffUrl == null) handoffUrl = decision.url
                is PlaybackPolicyDecision.Reject -> if (rejectedError == null) rejectedError = decision.error
            }
        }

        if (items.isEmpty()) {
            if (handoffUrl != null) {
                pendingExternalHandoffUrl = handoffUrl
            } else {
                activeError = rejectedError ?: PlaybackError.Unavailable()
            }
            refreshStateFromActivePlayer()
            return
        }

        val safeStartIndex = action.startIndex.coerceIn(0, items.lastIndex)
        val currentRepeat = _state.value.repeatMode
        val currentShuffle = _state.value.shuffleEnabled
        activeError = null
        pendingExternalHandoffUrl = null

        if (PlaybackPolicy.isBackgroundEligibleQueue(items)) {
            startBackgroundQueue(
                items = items,
                startIndex = safeStartIndex,
                startPositionMs = 0L,
                autoPlay = action.autoPlay,
                repeatMode = currentRepeat,
                shuffleEnabled = currentShuffle,
            )
        } else {
            if (!foregroundFlag.get()) {
                activeError = PlaybackError.ForegroundOnlyBlocked()
                refreshStateFromActivePlayer()
                return
            }
            startForegroundQueue(
                items = items,
                startIndex = safeStartIndex,
                startPositionMs = 0L,
                autoPlay = action.autoPlay,
                repeatMode = currentRepeat,
                shuffleEnabled = currentShuffle,
            )
        }
    }

    private suspend fun handleAddToQueue(track: PlaybackTrack) {
        when (val decision = PlaybackPolicy.evaluate(track.origin)) {
            is PlaybackPolicyDecision.ExternalHandoff -> {
                pendingExternalHandoffUrl = decision.url
                refreshStateFromActivePlayer()
                return
            }
            is PlaybackPolicyDecision.Reject -> {
                activeError = decision.error
                refreshStateFromActivePlayer()
                return
            }
            PlaybackPolicyDecision.AllowBackground,
            PlaybackPolicyDecision.AllowForegroundOnly,
            -> Unit
        }

        val currentPlayer = activePlayer()
        if (currentPlayer == null || currentPlayer.mediaItemCount == 0) {
            handleReplaceQueue(PlaybackAction.ReplaceQueue(listOf(track), startIndex = 0, autoPlay = true))
            return
        }

        val newItem = PlaybackQueueItem(track = track)
        val mediaItem = PlaybackMediaItemMapper.toMediaItem(newItem, sourceResolver) ?: run {
            activeError = PlaybackError.Unavailable()
            refreshStateFromActivePlayer()
            return
        }

        val newDecision = PlaybackPolicy.evaluate(track.origin)
        if (activeMode == PlaybackLifecycleMode.BACKGROUND_SESSION &&
            newDecision == PlaybackPolicyDecision.AllowForegroundOnly
        ) {
            if (!foregroundFlag.get()) {
                activeError = PlaybackError.ForegroundOnlyBlocked()
                refreshStateFromActivePlayer()
                return
            }
            // Migrate the active queue into ForegroundPlayerHost so a foreground-only item
            // never enters MediaSessionService.
            val existingQueue = readQueue(currentPlayer)
            val currentIndex = currentPlayer.currentMediaItemIndex.coerceIn(0, existingQueue.lastIndex)
            val currentPosition = currentPlayer.currentPosition.coerceAtLeast(0L)
            val shouldPlay = currentPlayer.playWhenReady
            val repeatMode = PlaybackStateMapper.fromMedia3RepeatMode(currentPlayer.repeatMode)
            val shuffle = currentPlayer.shuffleModeEnabled
            startForegroundQueue(
                items = existingQueue + newItem,
                startIndex = currentIndex,
                startPositionMs = currentPosition,
                autoPlay = shouldPlay,
                repeatMode = repeatMode,
                shuffleEnabled = shuffle,
            )
            return
        }

        if (activeMode == PlaybackLifecycleMode.FOREGROUND_ONLY && !foregroundFlag.get()) {
            activeError = PlaybackError.ForegroundOnlyBlocked()
            refreshStateFromActivePlayer()
            return
        }

        currentPlayer.addMediaItem(mediaItem)
        refreshStateFromActivePlayer()
    }

    private fun handleRemoveFromQueue(entryId: String) {
        val player = activePlayer() ?: return
        val index = (0 until player.mediaItemCount).firstOrNull {
            player.getMediaItemAt(it).mediaId == entryId
        } ?: return

        if (player.mediaItemCount <= 1) {
            handleStop()
            return
        }
        player.removeMediaItem(index)
        refreshStateFromActivePlayer()
    }

    private fun handleMoveQueueItem(fromIndex: Int, toIndex: Int) {
        val player = activePlayer() ?: return
        if (!PlaybackPolicy.isValidMove(player.mediaItemCount, fromIndex, toIndex)) return
        player.moveMediaItem(fromIndex, toIndex)
        refreshStateFromActivePlayer()
    }

    private fun handleSkipToQueueItem(entryId: String) {
        val player = activePlayer() ?: return
        if (activeMode == PlaybackLifecycleMode.FOREGROUND_ONLY && !foregroundFlag.get()) {
            enforceForegroundRestriction()
            return
        }
        val index = (0 until player.mediaItemCount).firstOrNull {
            player.getMediaItemAt(it).mediaId == entryId
        } ?: return
        activeError = null
        player.seekToDefaultPosition(index)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
        refreshStateFromActivePlayer()
    }

    private fun handleSetRepeatMode(mode: PlaybackRepeatMode) {
        retainedRepeatMode = mode
        val player = activePlayer()
        if (player != null) {
            player.repeatMode = PlaybackStateMapper.toMedia3RepeatMode(mode)
        }
        refreshStateFromActivePlayer()
    }

    private fun handleToggleShuffle() {
        val next = !_state.value.shuffleEnabled
        retainedShuffleEnabled = next
        val player = activePlayer()
        if (player != null) {
            player.shuffleModeEnabled = next
        }
        refreshStateFromActivePlayer()
    }

    private suspend fun startBackgroundQueue(
        items: List<PlaybackQueueItem>,
        startIndex: Int,
        startPositionMs: Long,
        autoPlay: Boolean,
        repeatMode: PlaybackRepeatMode,
        shuffleEnabled: Boolean,
    ) {
        // Mutual exclusion: release foreground-only player before activating MediaSessionService.
        foregroundHost.release()
        retainedForegroundQueue = emptyList()
        retainedForegroundIndex = 0

        val mediaItems = items.mapNotNull { PlaybackMediaItemMapper.toMediaItem(it, sourceResolver) }
        if (mediaItems.isEmpty()) {
            activeError = PlaybackError.Unavailable()
            activeMode = PlaybackLifecycleMode.NONE
            refreshStateFromActivePlayer()
            return
        }

        val controller = ensureMediaController()
        if (controller == null) {
            activeError = PlaybackError.ControllerUnavailable()
            activeMode = PlaybackLifecycleMode.NONE
            refreshStateFromActivePlayer()
            return
        }

        activeMode = PlaybackLifecycleMode.BACKGROUND_SESSION
        controller.repeatMode = PlaybackStateMapper.toMedia3RepeatMode(repeatMode)
        controller.shuffleModeEnabled = shuffleEnabled
        controller.setMediaItems(mediaItems, startIndex.coerceIn(0, mediaItems.lastIndex), startPositionMs)
        controller.prepare()
        controller.playWhenReady = autoPlay
        refreshStateFromActivePlayer()
    }

    private fun startForegroundQueue(
        items: List<PlaybackQueueItem>,
        startIndex: Int,
        startPositionMs: Long,
        autoPlay: Boolean,
        repeatMode: PlaybackRepeatMode,
        shuffleEnabled: Boolean,
    ) {
        if (!foregroundFlag.get()) {
            activeError = PlaybackError.ForegroundOnlyBlocked()
            refreshStateFromActivePlayer()
            return
        }

        // Mutual exclusion: stop and clear MediaSessionService so no media notification or
        // lock-screen entry remains active during foreground-only playback.
        stopAndDisconnectBackgroundService()

        val mediaItems = items.mapNotNull { PlaybackMediaItemMapper.toMediaItem(it, sourceResolver) }
        if (mediaItems.isEmpty()) {
            activeError = PlaybackError.Unavailable()
            activeMode = PlaybackLifecycleMode.NONE
            refreshStateFromActivePlayer()
            return
        }

        retainedForegroundQueue = items
        retainedForegroundIndex = startIndex.coerceIn(0, items.lastIndex)
        retainedRepeatMode = repeatMode
        retainedShuffleEnabled = shuffleEnabled

        val exoPlayer = foregroundHost.acquire(playerListener)
        activeMode = PlaybackLifecycleMode.FOREGROUND_ONLY
        exoPlayer.repeatMode = PlaybackStateMapper.toMedia3RepeatMode(repeatMode)
        exoPlayer.shuffleModeEnabled = shuffleEnabled
        exoPlayer.setMediaItems(mediaItems, startIndex.coerceIn(0, mediaItems.lastIndex), startPositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = autoPlay
        refreshStateFromActivePlayer()
    }

    private fun enforceForegroundRestriction() {
        if (activeMode != PlaybackLifecycleMode.FOREGROUND_ONLY) return
        val existingPlayer = foregroundHost.player
        if (existingPlayer != null) {
            val queue = readQueue(existingPlayer)
            if (queue.isNotEmpty()) {
                retainedForegroundQueue = queue
                retainedForegroundIndex = existingPlayer.currentMediaItemIndex.coerceIn(0, queue.lastIndex)
                retainedRepeatMode = PlaybackStateMapper.fromMedia3RepeatMode(existingPlayer.repeatMode)
                retainedShuffleEnabled = existingPlayer.shuffleModeEnabled
            }
        }
        foregroundHost.release()
        activeMode = PlaybackLifecycleMode.NONE
        activeError = PlaybackError.ForegroundOnlyBlocked()
        refreshStateFromActivePlayer()
    }

    private suspend fun ensureMediaController(): MediaController? {
        mediaController?.takeIf { it.isConnected }?.let { return it }
        releaseMediaControllerReference()
        val token = SessionToken(
            appContext,
            ComponentName(appContext, DesirPlaybackService::class.java),
        )
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        return try {
            val controller = future.awaitOnMain(appContext)
            controller.addListener(playerListener)
            mediaController = controller
            controller
        } catch (cancelled: CancellationException) {
            MediaController.releaseFuture(future)
            if (controllerFuture === future) controllerFuture = null
            throw cancelled
        } catch (_: Exception) {
            MediaController.releaseFuture(future)
            if (controllerFuture === future) controllerFuture = null
            null
        }
    }

    private fun stopAndClearBackgroundService() {
        mediaController?.run {
            stop()
            clearMediaItems()
        }
        runCatching {
            appContext.stopService(Intent(appContext, DesirPlaybackService::class.java))
        }
    }

    private fun stopAndDisconnectBackgroundService() {
        stopAndClearBackgroundService()
        releaseMediaControllerReference()
    }

    private fun releaseMediaControllerReference() {
        mediaController?.removeListener(playerListener)
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    private fun activePlayer(): Player? = when (activeMode) {
        PlaybackLifecycleMode.BACKGROUND_SESSION -> mediaController?.takeIf { it.isConnected }
        PlaybackLifecycleMode.FOREGROUND_ONLY -> foregroundHost.player
        PlaybackLifecycleMode.NONE -> null
    }

    private fun readQueue(player: Player): List<PlaybackQueueItem> = buildList {
        for (index in 0 until player.mediaItemCount) {
            PlaybackMediaItemMapper.fromMediaItem(player.getMediaItemAt(index))?.let(::add)
        }
    }

    private fun refreshStateFromActivePlayer() {
        val player = activePlayer()
        if (player == null) {
            val fallbackQueue = retainedForegroundQueue
            val fallbackIndex = if (fallbackQueue.isNotEmpty()) {
                retainedForegroundIndex.coerceIn(0, fallbackQueue.lastIndex)
            } else {
                -1
            }
            val currentItem = if (fallbackIndex >= 0) fallbackQueue[fallbackIndex] else null
            _state.value = PlaybackState(
                currentItem = currentItem,
                currentIndex = fallbackIndex,
                queue = fallbackQueue,
                status = if (activeError != null) PlaybackStatus.ERROR else PlaybackStatus.IDLE,
                isPlaying = false,
                playWhenReady = false,
                isBuffering = false,
                positionMs = 0L,
                durationMs = currentItem?.track?.durationMs,
                bufferedPositionMs = 0L,
                isSeekable = false,
                repeatMode = retainedRepeatMode,
                shuffleEnabled = retainedShuffleEnabled,
                lifecycleMode = PlaybackLifecycleMode.NONE,
                audioFocusSuppressed = false,
                capabilities = PlaybackPolicy.capabilitiesFor(currentItem?.track?.origin),
                error = activeError,
                pendingExternalHandoffUrl = pendingExternalHandoffUrl,
            )
            syncProgressTicker()
            return
        }

        val queue = readQueue(player)
        val mappedError = player.playerError?.let(PlaybackStateMapper::mapPlaybackException) ?: activeError
        val snapshot = PlayerSnapshotInput(
            queue = queue,
            currentIndex = player.currentMediaItemIndex,
            playbackState = player.playbackState,
            isPlaying = player.isPlaying,
            playWhenReady = player.playWhenReady,
            positionMs = player.currentPosition,
            durationMs = player.duration,
            bufferedPositionMs = player.bufferedPosition,
            isCurrentMediaItemSeekable = player.isCurrentMediaItemSeekable,
            repeatMode = player.repeatMode,
            shuffleModeEnabled = player.shuffleModeEnabled,
            playbackSuppressionReason = player.playbackSuppressionReason,
            hasPreviousMediaItem = player.hasPreviousMediaItem(),
            hasNextMediaItem = player.hasNextMediaItem(),
            lifecycleMode = activeMode,
            error = mappedError,
            pendingExternalHandoffUrl = pendingExternalHandoffUrl,
        )
        _state.value = PlaybackStateMapper.map(snapshot)
        syncProgressTicker()
    }

    private fun syncProgressTicker() {
        val shouldTick = progressObserverCount > 0 && _state.value.isPlaying && activePlayer() != null
        if (shouldTick) {
            if (progressJob?.isActive != true) {
                progressJob = scope.launch {
                    while (progressObserverCount > 0) {
                        delay(500L)
                        val player = activePlayer() ?: break
                        if (!player.isPlaying) break
                        refreshStateFromActivePlayer()
                    }
                }
            }
        } else {
            progressJob?.cancel()
            progressJob = null
        }
    }
}

private suspend fun <T> ListenableFuture<T>.awaitOnMain(context: Context): T =
    suspendCancellableCoroutine { continuation ->
        addListener(
            {
                if (isCancelled) {
                    continuation.cancel()
                    return@addListener
                }
                try {
                    continuation.resume(get())
                } catch (error: Throwable) {
                    continuation.resumeWithException(error.cause ?: error)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        continuation.invokeOnCancellation {
            cancel(false)
        }
    }
