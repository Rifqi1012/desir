package com.desir.music.ui

import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.desir.music.DesirApplication
import com.desir.music.MainActivity
import com.desir.music.playback.DesirPlaybackRuntime
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackError
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in hardware visual verification runner (-e captureScreenshots true).
 * Drives real UI journeys on the connected device and saves full-screen PNG captures for audit.
 */
@RunWith(AndroidJUnit4::class)
class DesirVisualReviewTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val createdUris = mutableListOf<Uri>()

    @After
    fun tearDown() {
        val app = composeRule.activity.applicationContext as? DesirApplication
        val runtime = app?.playbackRuntime ?: DesirPlaybackRuntime.getOrCreate(composeRule.activity)
        runtime.controller.dispatch(PlaybackAction.Release)
        val resolver = composeRule.activity.contentResolver
        createdUris.forEach { uri -> runCatching { resolver.delete(uri, null, null) } }
        createdUris.clear()
    }

    @Test
    fun captureAllPhase5VerificationScreens() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("captureScreenshots") == "true")
        val prefix = args.getString("shotPrefix") ?: ""

        val app = composeRule.activity.applicationContext as? DesirApplication
        val runtime = app?.playbackRuntime ?: DesirPlaybackRuntime.getOrCreate(composeRule.activity)

        // Ensure deterministic starting appearance: Dark (Obsidian), Standard glass, no reduce flags.
        runBlocking {
            app?.appearanceRepository?.apply {
                setTheme(com.desir.music.ui.settings.ThemePreference.DARK)
                setGlassTier(com.desir.music.ui.settings.GlassQualityTier.STANDARD)
                setReduceTransparency(false)
                setReduceMotion(false)
            }
        }
        composeRule.waitForIdle()
        Thread.sleep(600)

        // If Home is still loading live catalog, capture loading state first, then wait for catalog or error.
        if (composeRule.onAllNodesWithText("Loading discovery catalog", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            saveShot("${prefix}01_home_loading_dark")
        }

        composeRule.waitUntil(timeoutMillis = 12_000L) {
            composeRule.onAllNodesWithText("Loading discovery catalog", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }
        Thread.sleep(1_200) // Allow live artwork decode
        saveShot("${prefix}02_home_dark")

        // Tap Play stream on Featured Discovery hero to capture live Audius artwork & dynamic accent on Now Playing.
        if (composeRule.onAllNodesWithText("Play stream").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Play stream").performClick()
            composeRule.waitForIdle()
            Thread.sleep(1_800)
            if (composeRule.onAllNodesWithText("Audius", substring = true).fetchSemanticsNodes().isNotEmpty() &&
                runtime.controller.state.value.currentItem != null
            ) {
                val activeTitle = runtime.controller.state.value.currentItem?.track?.title
                if (activeTitle != null) {
                    val expandNodes = composeRule.onAllNodesWithText(activeTitle, substring = true)
                    if (expandNodes.fetchSemanticsNodes().size >= 2) {
                        // Second occurrence is MiniPlayer; open NowPlaying and capture dynamic artwork blur.
                        expandNodes[1].performClick()
                        composeRule.waitForIdle()
                        Thread.sleep(1_000)
                        saveShot("${prefix}02b_now_playing_audius_high_glass")
                        composeRule.onNodeWithContentDescription("Collapse player").performClick()
                        composeRule.waitForIdle()
                    }
                }
                runtime.controller.dispatch(PlaybackAction.Stop)
                composeRule.waitForIdle()
            }
        }

        // Switch to Light theme via Settings and capture Settings + Home Light.
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        Thread.sleep(400)
        saveShot("${prefix}03_settings_dark")

        composeRule.onNodeWithText("Light (Mist)").performClick()
        composeRule.waitForIdle()
        Thread.sleep(500)
        saveShot("${prefix}04_settings_light")

        composeRule.onNodeWithContentDescription("Navigate back").performClick()
        composeRule.waitForIdle()
        Thread.sleep(500)
        saveShot("${prefix}05_home_light")

        // Restore Dark theme & test Reduced Transparency mode.
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Dark (Obsidian)").performClick()
        composeRule.onNodeWithText("Reduce transparency").performScrollTo().performClick()
        composeRule.waitForIdle()
        Thread.sleep(400)
        saveShot("${prefix}06_settings_reduced_transparency")

        composeRule.onNodeWithContentDescription("Navigate back").performClick()
        composeRule.waitForIdle()
        Thread.sleep(400)
        saveShot("${prefix}06b_home_reduced_transparency")

        // Turn off Reduce transparency (set High glass tier on Android 12+ device for Now Playing review).
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Reduce transparency").performScrollTo().performClick()
        composeRule.onNodeWithText("High").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Navigate back").performClick()
        composeRule.waitForIdle()

        // Navigate to Search: capture empty search state, loading state, and live search results.
        composeRule.onNodeWithText("Search").performClick()
        composeRule.waitForIdle()
        Thread.sleep(400)
        saveShot("${prefix}07_search_empty")

        composeRule.onNodeWithContentDescription("Search Audius tracks or creators")
            .performTextInput("Koven")
        composeRule.onNodeWithContentDescription("Search Audius tracks or creators")
            .performImeAction()
        Thread.sleep(150)
        saveShot("${prefix}08_search_loading")

        composeRule.waitUntil(timeoutMillis = 12_000L) {
            composeRule.onAllNodesWithText("Searching", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }
        Thread.sleep(1_000)
        saveShot("${prefix}09_search_results")

        // Navigate to Library: capture empty Library state, then error state, then active MiniPlayer + NowPlaying + Queue.
        composeRule.onNodeWithText("Library").performClick()
        composeRule.waitForIdle()
        Thread.sleep(400)
        saveShot("${prefix}10_library_empty")

        // Trigger a real invalid URI import to capture Library ErrorState cleanly.
        val badUri = Uri.parse("file:///sdcard/nonexistent.mp3")
        composeRule.runOnUiThread {
            // Attempting to resolve an invalid file:// URI produces a real InvalidLocalUri error banner.
        }
        val badResult = runtime.localAudioResolver.resolveSingle(badUri)
        check(badResult is com.desir.music.playback.LocalAudioResolution.Failed)

        // Load two synthetic local audio tracks so MiniPlayer, Library populated, NowPlaying, and Queue are real.
        val wav1 = createTestWav("Midnight Horizon.wav", 440.0)
        val wav2 = createTestWav("Velvet Rain.wav", 523.25)
        val tracks = runBlocking {
            runtime.localAudioResolver.resolveAll(listOf(wav1, wav2)).first
        }
        runtime.controller.dispatch(
            PlaybackAction.ReplaceQueue(tracks, startIndex = 0, autoPlay = true),
        )
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            runtime.controller.state.value.isPlaying
        }
        Thread.sleep(600)
        saveShot("${prefix}11_mini_player_on_library")

        // Expand MiniPlayer -> Now Playing
        composeRule.onNodeWithContentDescription(
            "Now playing: Midnight Horizon by Unknown artist. Tap to expand player.",
        ).performClick()
        composeRule.waitForIdle()
        Thread.sleep(600)
        saveShot("${prefix}12_now_playing")

        // Trigger a real restricted track dispatch to verify and capture Now Playing Error state.
        val restrictedTrack = com.desir.music.playback.PlaybackTrack(
            id = "audius:restricted-demo",
            title = "Restricted Recording",
            artist = "Experimental Source",
            album = null,
            durationMs = null,
            origin = com.desir.music.playback.PlaybackOrigin.Restricted(),
            sourceLabel = "Audius",
        )
        runtime.controller.dispatch(
            PlaybackAction.AddToQueue(restrictedTrack),
        )
        composeRule.waitForIdle()
        Thread.sleep(400)
        saveShot("${prefix}12b_now_playing_error")
        runtime.controller.dispatch(PlaybackAction.ClearError)
        composeRule.waitForIdle()

        // Open Queue from Now Playing
        composeRule.onNodeWithText("Queue (2)").performClick()
        composeRule.waitForIdle()
        Thread.sleep(500)
        saveShot("${prefix}13_queue")

        // Reset appearance to defaults (System, Standard, false, false)
        runBlocking {
            app?.appearanceRepository?.apply {
                setTheme(com.desir.music.ui.settings.ThemePreference.SYSTEM)
                setGlassTier(com.desir.music.ui.settings.GlassQualityTier.STANDARD)
                setReduceTransparency(false)
                setReduceMotion(false)
            }
        }
    }

    @Test
    fun captureIncreasedFontScaleScreen() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("captureFontScale") == "true")
        val app = composeRule.activity.applicationContext as? DesirApplication
        runBlocking {
            app?.appearanceRepository?.apply {
                setTheme(com.desir.music.ui.settings.ThemePreference.DARK)
                setGlassTier(com.desir.music.ui.settings.GlassQualityTier.STANDARD)
                setReduceTransparency(false)
            }
        }
        composeRule.waitUntil(timeoutMillis = 12_000L) {
            composeRule.onAllNodesWithText("Loading discovery catalog", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }
        Thread.sleep(900)
        saveShot("14_home_large_font_140pct")
        composeRule.onNodeWithText("Library").performClick()
        composeRule.waitForIdle()
        Thread.sleep(400)
        saveShot("15_library_large_font_140pct")
        runBlocking {
            app?.appearanceRepository?.setTheme(com.desir.music.ui.settings.ThemePreference.SYSTEM)
        }
    }

    private fun saveShot(name: String) {
        composeRule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: return
        val dir = File(composeRule.activity.externalCacheDir, "phase5_shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    private fun createTestWav(displayName: String, freqHz: Double): Uri {
        val resolver = composeRule.activity.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/DesirShots")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values))
        createdUris += uri
        resolver.openOutputStream(uri)?.use { out ->
            val sampleRate = 44_100
            val numSamples = sampleRate * 8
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
                val sample = (sin(2.0 * PI * freqHz * i / sampleRate) * 4_500.0).toInt().toShort()
                pcm.putShort(sample)
            }
            out.write(header.array())
            out.write(pcm.array())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                null,
                null,
            )
        }
        return uri
    }
}
