package com.desir.music.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPolicyAndStateTest {
    private val localTrackA = PlaybackTrack(
        id = "local:a",
        title = "Track A",
        artist = "Artist A",
        album = "Album A",
        durationMs = 180_000L,
        origin = PlaybackOrigin.LocalAudio("content://com.android.providers.downloads/document/1", "audio/mpeg"),
        sourceLabel = "Local audio",
    )

    private val audiusTrack = PlaybackTrack(
        id = "audius:trk1",
        title = "Gold",
        artist = "Koven",
        album = null,
        durationMs = 210_000L,
        origin = PlaybackOrigin.ProviderDirect(
            sourceId = CatalogId(CatalogProvider.AUDIUS, "trk1"),
            // Even if a caller passes true, policy must keep Audius foreground-only.
            backgroundAllowed = true,
        ),
        sourceLabel = "Audius",
    )

    private val itunesTrack = PlaybackTrack(
        id = "itunes:1837433138",
        title = "Sedia Aku Sebelum Hujan",
        artist = "Idgitaf",
        album = null,
        durationMs = 205_000L,
        origin = PlaybackOrigin.ExternalListing(
            sourceId = CatalogId(CatalogProvider.ITUNES, "1837433138"),
            url = "https://music.apple.com/id/album/test/1?i=1837433138",
        ),
        sourceLabel = "iTunes",
    )

    @Test
    fun enforcesProviderSpecificPlaybackPolicy() {
        assertEquals(PlaybackPolicyDecision.AllowBackground, PlaybackPolicy.evaluate(localTrackA.origin))
        assertEquals(PlaybackPolicyDecision.AllowForegroundOnly, PlaybackPolicy.evaluate(audiusTrack.origin))
        assertTrue(PlaybackPolicy.evaluate(itunesTrack.origin) is PlaybackPolicyDecision.ExternalHandoff)

        // iTunes direct audio is never permitted.
        val invalidItunesDirect = PlaybackOrigin.ProviderDirect(
            sourceId = CatalogId(CatalogProvider.ITUNES, "123"),
            backgroundAllowed = true,
        )
        assertTrue(PlaybackPolicy.evaluate(invalidItunesDirect) is PlaybackPolicyDecision.Reject)

        // Restricted and unavailable items are rejected cleanly.
        assertTrue(
            (PlaybackPolicy.evaluate(PlaybackOrigin.Restricted()) as PlaybackPolicyDecision.Reject).error
                is PlaybackError.Restricted,
        )
        assertTrue(
            (PlaybackPolicy.evaluate(PlaybackOrigin.Unavailable()) as PlaybackPolicyDecision.Reject).error
                is PlaybackError.Unavailable,
        )

        // Invalid local URIs are rejected.
        val fileUri = PlaybackOrigin.LocalAudio("file:///sdcard/music.mp3")
        assertTrue(
            (PlaybackPolicy.evaluate(fileUri) as PlaybackPolicyDecision.Reject).error
                is PlaybackError.InvalidLocalUri,
        )
    }

    @Test
    fun enforcesBackgroundEligibilityAndLifecycleRestrictions() {
        val localQueue = listOf(PlaybackQueueItem(entryId = "e1", track = localTrackA))
        val mixedQueue = listOf(
            PlaybackQueueItem(entryId = "e1", track = localTrackA),
            PlaybackQueueItem(entryId = "e2", track = audiusTrack),
        )
        assertTrue(PlaybackPolicy.isBackgroundEligibleQueue(localQueue))
        assertFalse(PlaybackPolicy.isBackgroundEligibleQueue(mixedQueue))
        assertFalse(PlaybackPolicy.isBackgroundEligibleQueue(emptyList()))

        // Foreground-only sources are allowed in foreground and blocked in background.
        assertNull(PlaybackPolicy.lifecycleErrorFor(audiusTrack.origin, isAppInForeground = true))
        assertTrue(
            PlaybackPolicy.lifecycleErrorFor(audiusTrack.origin, isAppInForeground = false)
                is PlaybackError.ForegroundOnlyBlocked,
        )
        // Local audio is allowed in both foreground and background.
        assertNull(PlaybackPolicy.lifecycleErrorFor(localTrackA.origin, isAppInForeground = false))
    }

    @Test
    fun validatesHttpsStreamUrlsAndSingleAudiusRedirectAllowlist() {
        assertTrue(
            PlaybackPolicy.isApprovedDirectStreamUrl(
                CatalogProvider.AUDIUS,
                "https://creatornode.audius.co/v1/tracks/abc/stream",
            ),
        )
        assertFalse(
            PlaybackPolicy.isApprovedDirectStreamUrl(
                CatalogProvider.AUDIUS,
                "http://creatornode.audius.co/v1/tracks/abc/stream",
            ),
        )
        assertFalse(
            PlaybackPolicy.isApprovedDirectStreamUrl(
                CatalogProvider.AUDIUS,
                "https://untrusted.example.com/audio.mp3",
            ),
        )
        assertTrue(
            PlaybackPolicy.isApprovedRedirect(
                requestHost = PlaybackPolicy.AUDIUS_CREATOR_HOST,
                responseCode = 307,
                targetScheme = "https",
                targetPort = 443,
                targetHost = PlaybackPolicy.AUDIUS_VALIDATOR_HOST,
                hasCredentials = false,
            ),
        )
        assertFalse(
            PlaybackPolicy.isApprovedRedirect(
                requestHost = PlaybackPolicy.AUDIUS_CREATOR_HOST,
                responseCode = 302,
                targetScheme = "https",
                targetPort = 443,
                targetHost = PlaybackPolicy.AUDIUS_VALIDATOR_HOST,
                hasCredentials = false,
            ),
        )
        assertFalse(
            PlaybackPolicy.isApprovedRedirect(
                requestHost = PlaybackPolicy.AUDIUS_CREATOR_HOST,
                responseCode = 307,
                targetScheme = "https",
                targetPort = 443,
                targetHost = "evil.example.com",
                hasCredentials = false,
            ),
        )
    }

    @Test
    fun enforcesBoundedRetryPolicyWithoutInfiniteLoops() {
        // Transient network / 503 retries once, then stops.
        assertTrue(
            PlaybackPolicy.shouldRetryMediaLoad(
                errorCount = 1,
                httpStatus = 503,
                isPolicyOrSourceFailure = false,
                isLocalAccessFailure = false,
                canRefreshExpiredSource = false,
            ),
        )
        assertFalse(
            PlaybackPolicy.shouldRetryMediaLoad(
                errorCount = 2,
                httpStatus = 503,
                isPolicyOrSourceFailure = false,
                isLocalAccessFailure = false,
                canRefreshExpiredSource = false,
            ),
        )
        // Expired 403/410 retries once only when refresh is permitted.
        assertTrue(
            PlaybackPolicy.shouldRetryMediaLoad(
                errorCount = 1,
                httpStatus = 403,
                isPolicyOrSourceFailure = false,
                isLocalAccessFailure = false,
                canRefreshExpiredSource = true,
            ),
        )
        assertFalse(
            PlaybackPolicy.shouldRetryMediaLoad(
                errorCount = 1,
                httpStatus = 403,
                isPolicyOrSourceFailure = false,
                isLocalAccessFailure = false,
                canRefreshExpiredSource = false,
            ),
        )
        // Policy, local permission, and HTTP 404 never retry.
        assertFalse(
            PlaybackPolicy.shouldRetryMediaLoad(
                errorCount = 1,
                httpStatus = 404,
                isPolicyOrSourceFailure = false,
                isLocalAccessFailure = false,
                canRefreshExpiredSource = true,
            ),
        )
        assertFalse(
            PlaybackPolicy.shouldRetryMediaLoad(
                errorCount = 1,
                httpStatus = null,
                isPolicyOrSourceFailure = true,
                isLocalAccessFailure = false,
                canRefreshExpiredSource = true,
            ),
        )
        assertFalse(
            PlaybackPolicy.shouldRetryMediaLoad(
                errorCount = 1,
                httpStatus = null,
                isPolicyOrSourceFailure = false,
                isLocalAccessFailure = true,
                canRefreshExpiredSource = true,
            ),
        )
    }

    @Test
    fun mapsPlayerStateUnknownDurationAndNonSeekableMediaCorrectly() {
        val unknownDurationTrack = localTrackA.copy(durationMs = null)
        val queue = listOf(PlaybackQueueItem(entryId = "e1", track = unknownDurationTrack))
        val state = PlaybackStateMapper.map(
            PlayerSnapshotInput(
                queue = queue,
                currentIndex = 0,
                playbackState = Player.STATE_READY,
                isPlaying = true,
                playWhenReady = true,
                positionMs = 12_500L,
                durationMs = C.TIME_UNSET,
                bufferedPositionMs = 20_000L,
                isCurrentMediaItemSeekable = false,
                repeatMode = Player.REPEAT_MODE_ALL,
                shuffleModeEnabled = true,
                playbackSuppressionReason = Player.PLAYBACK_SUPPRESSION_REASON_NONE,
                hasPreviousMediaItem = false,
                hasNextMediaItem = false,
                lifecycleMode = PlaybackLifecycleMode.BACKGROUND_SESSION,
                error = null,
            ),
        )
        assertEquals(PlaybackStatus.PLAYING, state.status)
        assertNull(state.durationMs)
        assertFalse(state.isSeekable)
        assertEquals(12_500L, state.positionMs)
        assertEquals(PlaybackRepeatMode.ALL, state.repeatMode)
        assertTrue(state.shuffleEnabled)
        assertTrue(state.capabilities.backgroundAllowed)
        assertTrue(state.capabilities.lockScreenAllowed)
    }

    @Test
    fun cyclesRepeatModesAndValidatesQueueMovesAndMediaSessionAccess() {
        assertEquals(PlaybackRepeatMode.ALL, PlaybackPolicy.nextRepeatMode(PlaybackRepeatMode.OFF))
        assertEquals(PlaybackRepeatMode.ONE, PlaybackPolicy.nextRepeatMode(PlaybackRepeatMode.ALL))
        assertEquals(PlaybackRepeatMode.OFF, PlaybackPolicy.nextRepeatMode(PlaybackRepeatMode.ONE))

        assertTrue(PlaybackPolicy.isValidMove(size = 3, fromIndex = 0, toIndex = 2))
        assertFalse(PlaybackPolicy.isValidMove(size = 3, fromIndex = 1, toIndex = 1))
        assertFalse(PlaybackPolicy.isValidMove(size = 1, fromIndex = 0, toIndex = 0))
        assertFalse(PlaybackPolicy.isValidMove(size = 2, fromIndex = -1, toIndex = 1))

        assertEquals(
            MediaSessionControllerAccess.APP_FULL,
            MediaSessionAccessPolicy.evaluateController(
                appPackageName = "com.desir.music",
                controllerPackageName = "com.desir.music",
                isMediaNotificationController = false,
                isAutoCompanionController = false,
                isTrusted = true,
            ),
        )
        assertEquals(
            MediaSessionControllerAccess.EXTERNAL_TRANSPORT_ONLY,
            MediaSessionAccessPolicy.evaluateController(
                appPackageName = "com.desir.music",
                controllerPackageName = "com.android.systemui",
                isMediaNotificationController = true,
                isAutoCompanionController = false,
                isTrusted = true,
            ),
        )
        assertEquals(
            MediaSessionControllerAccess.REJECT,
            MediaSessionAccessPolicy.evaluateController(
                appPackageName = "com.desir.music",
                controllerPackageName = "com.unknown.app",
                isMediaNotificationController = false,
                isAutoCompanionController = false,
                isTrusted = false,
            ),
        )
        assertTrue(MediaSessionAccessPolicy.canMutateMediaItems("com.desir.music", "com.desir.music"))
        assertFalse(MediaSessionAccessPolicy.canMutateMediaItems("com.desir.music", "com.android.systemui"))
    }
}
