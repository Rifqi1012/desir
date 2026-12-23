package com.desir.music.ui

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.desir.music.DesirApplication
import com.desir.music.MainActivity
import com.desir.music.playback.DesirPlaybackRuntime
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackLifecycleMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DesirNavigationUiTest {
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
    fun navigatesPrimaryTabsSettingsNowPlayingAndQueueWithoutInterruptingPlayback() {
        // 1. Home renders Desir branding and primary tabs.
        composeRule.onNodeWithText("Desir").assertIsDisplayed()
        composeRule.onNodeWithText("Feel every sound.").assertIsDisplayed()

        // 2. Navigate to Search and verify empty search prompt.
        composeRule.onNodeWithText("Search").performClick()
        composeRule.onNodeWithText("Search by song or artist").assertIsDisplayed()

        // 3. Navigate to Library and verify session SAF scope state.
        composeRule.onNodeWithText("Library").performClick()
        composeRule.onNodeWithText("Session-scoped SAF access").assertIsDisplayed()

        // 4. Open Settings from Library and toggle appearance controls.
        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithText("Liquid Glass quality").assertIsDisplayed()
        composeRule.onNodeWithText("Reduce transparency").performClick()
        composeRule.onNodeWithText("Reduce transparency").performClick()
        composeRule.onNodeWithContentDescription("Navigate back").performClick()

        // 5. Start real local playback and confirm MiniPlayer + NowPlaying + Queue stay live across tabs.
        val app = composeRule.activity.applicationContext as? DesirApplication
        val runtime = app?.playbackRuntime ?: DesirPlaybackRuntime.getOrCreate(composeRule.activity)
        val wavUri = createTestWav("desir_ui_nav_tone.wav")
        val resolved = kotlinx.coroutines.runBlocking {
            runtime.localAudioResolver.resolveAll(listOf(wavUri)).first
        }
        assertTrue(resolved.isNotEmpty())

        runtime.controller.dispatch(
            PlaybackAction.ReplaceQueue(resolved, startIndex = 0, autoPlay = true),
        )

        composeRule.waitUntil(timeoutMillis = 8_000L) {
            runtime.controller.state.value.isPlaying &&
                composeRule.onAllNodesWithText("desir_ui_nav_tone", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }

        // Navigate back to Home: playback must continue uninterrupted.
        composeRule.onNodeWithText("Home").performClick()
        assertTrue(runtime.controller.state.value.isPlaying)
        assertEqualsMode(PlaybackLifecycleMode.BACKGROUND_SESSION, runtime)

        // Expand MiniPlayer to Now Playing, then open Queue.
        composeRule.onNodeWithContentDescription(
            "Now playing: desir_ui_nav_tone by Unknown artist. Tap to expand player.",
        ).performClick()
        composeRule.onNodeWithText("Queue (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Queue (1)").performClick()
        composeRule.onNodeWithText("Clear queue").assertIsDisplayed()

        // Collapse back to Home and verify playback remained uninterrupted.
        composeRule.onNodeWithContentDescription("Navigate back").performClick()
        composeRule.onNodeWithContentDescription("Collapse player").performClick()
        assertTrue(runtime.controller.state.value.isPlaying)
    }

    private fun assertEqualsMode(expected: PlaybackLifecycleMode, runtime: DesirPlaybackRuntime) {
        assertTrue(
            "Expected $expected, got ${runtime.controller.state.value.lifecycleMode}",
            runtime.controller.state.value.lifecycleMode == expected,
        )
    }

    private fun createTestWav(displayName: String): Uri {
        val resolver = composeRule.activity.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/DesirUiTest")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values))
        createdUris += uri
        resolver.openOutputStream(uri)?.use { out ->
            val sampleRate = 44_100
            val numSamples = sampleRate * 5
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
                val sample = (sin(2.0 * PI * 440.0 * i / sampleRate) * 4_500.0).toInt().toShort()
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
