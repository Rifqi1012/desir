package com.desir.music.ui

import com.desir.music.design.DesirPrimitives
import com.desir.music.nativecore.CatalogAlbum
import com.desir.music.nativecore.CatalogArtist
import com.desir.music.nativecore.CatalogAvailability
import com.desir.music.nativecore.CatalogCapabilities
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogPage
import com.desir.music.nativecore.CatalogProvider
import com.desir.music.nativecore.CatalogTrack
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackController
import com.desir.music.playback.PlaybackState
import com.desir.music.ui.artwork.DynamicAccentExtractor
import com.desir.music.ui.settings.AppearanceSettings
import com.desir.music.ui.settings.GlassQualityTier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesirDesignAndViewModelTest {

    @Test
    fun obsidianIrisTokensAndDerivedArtworkAccentsPassWcagContrast() {
        // Verify core dark and light text pairings >= 4.5:1
        assertTrue(
            DynamicAccentExtractor.contrastRatio(DesirPrimitives.Chalk, DesirPrimitives.Obsidian) >= 15.0,
        )
        assertTrue(
            DynamicAccentExtractor.contrastRatio(DesirPrimitives.Chalk, DesirPrimitives.ObsidianSurface) >= 15.0,
        )
        assertTrue(
            DynamicAccentExtractor.contrastRatio(DesirPrimitives.Fog, DesirPrimitives.ObsidianSurface) >= 4.5,
        )
        assertTrue(
            DynamicAccentExtractor.contrastRatio(DesirPrimitives.Ink, DesirPrimitives.Porcelain) >= 15.0,
        )
        assertTrue(
            DynamicAccentExtractor.contrastRatio(DesirPrimitives.Slate, DesirPrimitives.Porcelain) >= 4.5,
        )

        // Verify non-text control borders >= 3.0:1 (WCAG 1.4.11)
        assertTrue(
            DynamicAccentExtractor.contrastRatio(
                DesirPrimitives.DarkControlBorder,
                DesirPrimitives.ObsidianSurface,
            ) >= 3.0,
        )
        assertTrue(
            DynamicAccentExtractor.contrastRatio(
                DesirPrimitives.LightControlBorder,
                DesirPrimitives.Porcelain,
            ) >= 3.0,
        )

        // Worst-case artwork pixels (pure white, pure black, neon yellow, crimson, cyan)
        val samples = listOf(
            IntArray(64) { 0xFFFFFFFF.toInt() },
            IntArray(64) { 0xFF000000.toInt() },
            IntArray(64) { 0xFFFFFF00.toInt() },
            IntArray(64) { 0xFFCC2244.toInt() },
            IntArray(64) { 0xFF00E5FF.toInt() },
        )
        for (pixels in samples) {
            val palette = DynamicAccentExtractor.extractFromArgbPixels(
                pixels = pixels,
                fallbackDarkAccent = DesirPrimitives.Iris,
                fallbackLightAccent = DesirPrimitives.DeepIris,
                darkSurface = DesirPrimitives.ObsidianSurface,
                lightSurface = DesirPrimitives.Porcelain,
            )
            assertTrue(
                "Dark accent must meet 4.5:1 on dark surface",
                DynamicAccentExtractor.contrastRatio(palette.darkAccent, DesirPrimitives.ObsidianSurface) >= 4.5,
            )
            assertTrue(
                "Light accent must meet 4.5:1 on light surface",
                DynamicAccentExtractor.contrastRatio(palette.lightAccent, DesirPrimitives.Porcelain) >= 4.5,
            )
        }
    }

    @Test
    fun reduceTransparencyOverridesEffectiveGlassTierToReduced() {
        val high = AppearanceSettings(glassTier = GlassQualityTier.HIGH, reduceTransparency = false)
        assertEquals(GlassQualityTier.HIGH, high.effectiveGlassTier)

        val overridden = AppearanceSettings(glassTier = GlassQualityTier.HIGH, reduceTransparency = true)
        assertEquals(GlassQualityTier.REDUCED, overridden.effectiveGlassTier)
    }

    @Test
    fun viewModelPreventsStaleSearchOverwriteAndEnforcesExactDetailIdMatching() = runBlocking {
        val slowFirstQueryGate = CompletableDeferred<CatalogPage>()
        val artistA = CatalogArtist(CatalogId(CatalogProvider.AUDIUS, "artist-1"), "Koven")
        val artistSameNameDifferentId = CatalogArtist(CatalogId(CatalogProvider.AUDIUS, "artist-999"), "Koven")

        val track1 = sampleTrack(
            provider = CatalogProvider.AUDIUS,
            id = "t1",
            title = "Gold",
            artist = artistA,
        )
        val trackImpostor = sampleTrack(
            provider = CatalogProvider.AUDIUS,
            id = "t2",
            title = "Unrelated",
            artist = artistSameNameDifferentId,
        )

        val fakeGateway = object : CatalogGateway {
            override suspend fun capabilities() = listOf(
                CatalogCapabilities(
                    provider = CatalogProvider.AUDIUS,
                    artist = true,
                    album = true,
                    trending = true,
                    newReleases = true,
                    directAudio = true,
                    backgroundPlayback = false,
                    externalListing = false,
                ),
            )

            override suspend fun trending(provider: CatalogProvider) = listOf(track1)
            override suspend fun newReleases(provider: CatalogProvider) = emptyList<CatalogAlbum>()
            override suspend fun search(
                provider: CatalogProvider,
                query: String,
                cursor: String?,
            ): CatalogPage = when (query) {
                "old" -> slowFirstQueryGate.await()
                "new" -> CatalogPage(listOf(track1), next = "cursor-2")
                "Koven" -> CatalogPage(listOf(track1, trackImpostor), next = null)
                else -> CatalogPage(emptyList(), next = null)
            }

            override suspend fun artist(id: CatalogId): CatalogArtist = artistA
            override suspend fun album(id: CatalogId): CatalogAlbum =
                CatalogAlbum(id, "Butterfly Effect", artistA, "2020-03-13")
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = DesirUiViewModel(
                catalog = fakeGateway,
                playbackController = NoOpPlaybackController(),
                localAudioResolver = null,
                appearanceRepository = null,
                artworkLoader = null,
                overrideScope = scope,
            )

            // Dispatch slow "old" query immediately, then supersede with "new" query.
            vm.onSearchQueryChanged("old")
            vm.submitSearchNow()

            vm.onSearchQueryChanged("new")
            vm.submitSearchNow()
            assertEquals("new", vm.searchState.value.query)
            assertEquals(listOf(track1), vm.searchState.value.tracks)

            // Complete the stale "old" response after "new" already landed; it must be ignored.
            slowFirstQueryGate.complete(CatalogPage(listOf(trackImpostor), next = null))
            assertEquals(listOf(track1), vm.searchState.value.tracks)

            // Load artist detail for artist-1: must exclude artist-999 even though names match.
            vm.loadArtistDetail(artistA.id!!)
            val detail = vm.artistDetailState.value as ArtistDetailUiState.Ready
            assertEquals(listOf(track1), detail.tracks)
        } finally {
            scope.cancel()
        }
    }

    private fun sampleTrack(
        provider: CatalogProvider,
        id: String,
        title: String,
        artist: CatalogArtist?,
    ) = CatalogTrack(
        id = CatalogId(provider, id),
        title = title,
        artist = artist,
        album = null,
        artwork = null,
        releaseDate = null,
        durationMs = 180_000uL,
        attribution = null,
        license = null,
        availability = CatalogAvailability.DIRECT_ELIGIBLE,
    )

    private class NoOpPlaybackController : PlaybackController {
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        override fun dispatch(action: PlaybackAction) = Unit
        override fun setProgressObservationActive(active: Boolean) = Unit
        override fun onAppForegrounded() = Unit
        override fun onAppBackgrounded() = Unit
    }
}
