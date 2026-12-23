package com.desir.music.playback

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.desir.music.DesirApplication
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackEngineDeviceTest {
    private lateinit var resolver: ContentResolver
    private lateinit var runtime: DesirPlaybackRuntime
    private lateinit var controller: PlaybackController
    private val createdUris = mutableListOf<Uri>()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        resolver = context.contentResolver
        runtime = (context as? DesirApplication)?.playbackRuntime
            ?: DesirPlaybackRuntime.getOrCreate(context)
        controller = runtime.controller
        controller.onAppForegrounded()
        controller.dispatch(PlaybackAction.Release)
        runBlocking {
            waitFor(timeoutMs = 5_000L) {
                controller.state.value.lifecycleMode == PlaybackLifecycleMode.NONE &&
                    controller.state.value.queue.isEmpty()
            }
        }
    }

    @After
    fun tearDown() {
        controller.dispatch(PlaybackAction.Release)
        runBlocking {
            waitFor(timeoutMs = 5_000L) {
                controller.state.value.lifecycleMode == PlaybackLifecycleMode.NONE
            }
        }
        createdUris.forEach { uri -> runCatching { resolver.delete(uri, null, null) } }
        createdUris.clear()
    }

    @Test
    fun localAudioResolverValidatesSupportedUnsupportedRevokedAndMissingUris() {
        val validUri = insertSyntheticWav("desir_fixture_a.wav", frequencyHz = 440.0, durationSeconds = 4)
        val valid = runtime.localAudioResolver.resolveSingle(validUri)
        assertTrue("Expected Ready, got $valid", valid is LocalAudioResolution.Ready)
        val track = (valid as LocalAudioResolution.Ready).track
        assertTrue(track.title.isNotBlank())
        assertTrue((track.durationMs ?: 0L) >= 3_500L)

        val unsupportedUri = insertTextDownload("desir_fixture_not_audio.txt")
        val unsupported = runtime.localAudioResolver.resolveSingle(unsupportedUri)
        assertTrue("Expected Failed, got $unsupported", unsupported is LocalAudioResolution.Failed)
        assertTrue((unsupported as LocalAudioResolution.Failed).error is PlaybackError.UnsupportedFormat)

        val missing = runtime.localAudioResolver.resolveSingle(
            Uri.parse("content://media/external/audio/media/999999999"),
        )
        assertTrue(missing is LocalAudioResolution.Failed)
        assertTrue((missing as LocalAudioResolution.Failed).error is PlaybackError.InvalidLocalUri)

        // Ungranted SAF document URI triggers real Android SecurityException -> PermissionRevoked.
        val ungranted = runtime.localAudioResolver.resolveSingle(
            Uri.parse("content://com.android.providers.downloads.documents/document/1"),
        )
        assertTrue(ungranted is LocalAudioResolution.Failed)
        assertTrue(
            "Expected PermissionRevoked or InvalidLocalUri, got $ungranted",
            (ungranted as LocalAudioResolution.Failed).error is PlaybackError.PermissionRevoked ||
                ungranted.error is PlaybackError.InvalidLocalUri,
        )

        val invalidScheme = runtime.localAudioResolver.resolveSingle(Uri.parse("file:///sdcard/nope.wav"))
        assertTrue(invalidScheme is LocalAudioResolution.Failed)
        assertTrue((invalidScheme as LocalAudioResolution.Failed).error is PlaybackError.InvalidLocalUri)
    }

    @Test
    fun playsLocalQueueControlsSeekReorderRepeatShuffleBackgroundAndReleaseCycles() = runBlocking {
        val uriA = insertSyntheticWav("desir_queue_a.wav", frequencyHz = 440.0, durationSeconds = 5)
        val uriB = insertSyntheticWav("desir_queue_b.wav", frequencyHz = 523.25, durationSeconds = 5)
        val uriC = insertSyntheticWav("desir_queue_c.wav", frequencyHz = 659.25, durationSeconds = 5)

        val (tracks, error) = runtime.localAudioResolver.resolveAll(listOf(uriA, uriB, uriC))
        assertNull(error)
        assertEquals(3, tracks.size)

        // Start playback in background-capable MediaSessionService.
        controller.dispatch(PlaybackAction.ReplaceQueue(tracks, startIndex = 0, autoPlay = true))
        waitFor(timeoutMs = 10_000L) {
            val s = controller.state.value
            s.lifecycleMode == PlaybackLifecycleMode.BACKGROUND_SESSION &&
                s.isPlaying &&
                s.queue.size == 3 &&
                s.currentIndex == 0
        }
        assertTrue(controller.state.value.capabilities.backgroundAllowed)
        assertTrue(controller.state.value.capabilities.mediaNotificationAllowed)
        assertTrue(controller.state.value.capabilities.lockScreenAllowed)
        assertTrue(controller.state.value.isSeekable)

        // Seek within track.
        controller.dispatch(PlaybackAction.SeekTo(1_500L))
        waitFor(timeoutMs = 5_000L) { controller.state.value.positionMs >= 1_200L }

        // Pause and verify paused state.
        controller.dispatch(PlaybackAction.Pause)
        waitFor(timeoutMs = 5_000L) {
            !controller.state.value.isPlaying && controller.state.value.status == PlaybackStatus.PAUSED
        }

        // Resume and verify background transition keeps local audio playing.
        controller.dispatch(PlaybackAction.Play)
        waitFor(timeoutMs = 5_000L) { controller.state.value.isPlaying }
        controller.onAppBackgrounded()
        delay(400L)
        assertEquals(PlaybackLifecycleMode.BACKGROUND_SESSION, controller.state.value.lifecycleMode)
        assertTrue("Local audio must continue playing when backgrounded", controller.state.value.isPlaying)
        controller.onAppForegrounded()

        // Next and previous track.
        controller.dispatch(PlaybackAction.Next)
        waitFor(timeoutMs = 5_000L) { controller.state.value.currentIndex == 1 }
        controller.dispatch(PlaybackAction.Previous)
        waitFor(timeoutMs = 5_000L) { controller.state.value.currentIndex == 0 }

        // Queue reorder: move index 2 to index 1.
        val thirdEntryId = controller.state.value.queue[2].entryId
        controller.dispatch(PlaybackAction.MoveQueueItem(fromIndex = 2, toIndex = 1))
        waitFor(timeoutMs = 5_000L) { controller.state.value.queue[1].entryId == thirdEntryId }

        // Remove queue item.
        controller.dispatch(PlaybackAction.RemoveFromQueue(thirdEntryId))
        waitFor(timeoutMs = 5_000L) { controller.state.value.queue.size == 2 }

        // Repeat and shuffle toggles.
        controller.dispatch(PlaybackAction.SetRepeatMode(PlaybackRepeatMode.ONE))
        waitFor(timeoutMs = 3_000L) { controller.state.value.repeatMode == PlaybackRepeatMode.ONE }
        controller.dispatch(PlaybackAction.SetRepeatMode(PlaybackRepeatMode.ALL))
        waitFor(timeoutMs = 3_000L) { controller.state.value.repeatMode == PlaybackRepeatMode.ALL }
        controller.dispatch(PlaybackAction.ToggleShuffle)
        waitFor(timeoutMs = 3_000L) { controller.state.value.shuffleEnabled }

        // Repeated stop/play/release cycles must succeed cleanly without crashes or stale state.
        repeat(2) {
            controller.dispatch(PlaybackAction.Stop)
            waitFor(timeoutMs = 5_000L) {
                controller.state.value.lifecycleMode == PlaybackLifecycleMode.NONE &&
                    controller.state.value.queue.isEmpty()
            }
            controller.dispatch(PlaybackAction.ReplaceQueue(listOf(tracks.first()), startIndex = 0, autoPlay = true))
            waitFor(timeoutMs = 10_000L) { controller.state.value.isPlaying }
        }

        controller.dispatch(PlaybackAction.Release)
        waitFor(timeoutMs = 5_000L) {
            controller.state.value.lifecycleMode == PlaybackLifecycleMode.NONE &&
                !controller.state.value.isPlaying
        }
    }

    @Test
    fun enforcesExternalHandoffAndForegroundOnlyRestrictions() = runBlocking {
        // 1. iTunes external listing emits handoff URL and never activates native playback.
        val itunesTrack = PlaybackTrack(
            id = "itunes:1837433138",
            title = "Sedia Aku Sebelum Hujan",
            artist = "Idgitaf",
            album = null,
            durationMs = 200_000L,
            origin = PlaybackOrigin.ExternalListing(
                sourceId = CatalogId(CatalogProvider.ITUNES, "1837433138"),
                url = "https://music.apple.com/id/album/test/1?i=1837433138",
            ),
            sourceLabel = "iTunes",
        )
        controller.dispatch(PlaybackAction.ReplaceQueue(listOf(itunesTrack)))
        waitFor(timeoutMs = 3_000L) {
            controller.state.value.pendingExternalHandoffUrl == "https://music.apple.com/id/album/test/1?i=1837433138"
        }
        assertEquals(PlaybackLifecycleMode.NONE, controller.state.value.lifecycleMode)
        assertFalse(controller.state.value.isPlaying)
        controller.dispatch(PlaybackAction.ConsumeExternalHandoff)
        waitFor(timeoutMs = 3_000L) { controller.state.value.pendingExternalHandoffUrl == null }

        // 2. Foreground-only provider track is blocked when app is backgrounded.
        val audiusTrack = PlaybackTrack(
            id = "audius:test-foreground",
            title = "Foreground Track",
            artist = "Experimental",
            album = null,
            durationMs = null,
            origin = PlaybackOrigin.ProviderDirect(
                sourceId = CatalogId(CatalogProvider.AUDIUS, "test123"),
                backgroundAllowed = false,
            ),
            sourceLabel = "Audius",
        )
        controller.onAppBackgrounded()
        controller.dispatch(PlaybackAction.ReplaceQueue(listOf(audiusTrack), autoPlay = true))
        waitFor(timeoutMs = 3_000L) {
            controller.state.value.error is PlaybackError.ForegroundOnlyBlocked
        }
        assertEquals(PlaybackLifecycleMode.NONE, controller.state.value.lifecycleMode)
        assertFalse(controller.state.value.isPlaying)

        // 3. When started in foreground, foreground-only enters FOREGROUND_ONLY (never BACKGROUND_SESSION)
        // and immediately stops and releases on background transition.
        controller.onAppForegrounded()
        controller.dispatch(PlaybackAction.ReplaceQueue(listOf(audiusTrack), autoPlay = false))
        waitFor(timeoutMs = 5_000L) {
            controller.state.value.lifecycleMode == PlaybackLifecycleMode.FOREGROUND_ONLY
        }
        assertFalse(controller.state.value.capabilities.backgroundAllowed)
        assertFalse(controller.state.value.capabilities.mediaNotificationAllowed)
        assertFalse(controller.state.value.capabilities.lockScreenAllowed)

        controller.onAppBackgrounded()
        waitFor(timeoutMs = 5_000L) {
            controller.state.value.lifecycleMode == PlaybackLifecycleMode.NONE &&
                controller.state.value.error is PlaybackError.ForegroundOnlyBlocked
        }
        assertNotNull(controller.state.value.error)
        controller.onAppForegrounded()
    }

    private fun insertSyntheticWav(displayName: String, frequencyHz: Double, durationSeconds: Int): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/DesirTest")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values))
        createdUris += uri
        resolver.openOutputStream(uri)?.use { out ->
            val sampleRate = 44_100
            val numSamples = sampleRate * durationSeconds
            val dataSize = numSamples * 2
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + dataSize)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(sampleRate)
                putInt(sampleRate * 2)
                putShort(2)
                putShort(16)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataSize)
            }
            val pcm = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until numSamples) {
                val sample = (sin(2.0 * PI * frequencyHz * i / sampleRate) * 6_000.0).toInt().toShort()
                pcm.putShort(sample)
            }
            out.write(header.array())
            out.write(pcm.array())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        }
        return uri
    }

    private fun insertTextDownload(displayName: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/DesirTest")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        createdUris += uri
        resolver.openOutputStream(uri)?.use { it.write("not audio".toByteArray()) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        }
        return uri
    }

    private suspend fun waitFor(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(50L)
        }
        assertTrue("Condition not met within ${timeoutMs}ms; state=${controller.state.value}", predicate())
    }
}
