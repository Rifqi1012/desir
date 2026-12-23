package com.desir.music.nativecore

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogDeviceTest {
    @Test
    fun convertsProviderCapabilitiesAndTypedErrors() = runBlocking {
        val providers = NativeCatalog.capabilities()
        assertEquals(setOf(CatalogProvider.AUDIUS, CatalogProvider.ITUNES), providers.map { it.provider }.toSet())
        assertFalse(providers.single { it.provider == CatalogProvider.ITUNES }.trending)
        try {
            NativeCatalog.search(CatalogProvider.AUDIUS, " ", null)
            fail("Expected typed invalid query error")
        } catch (error: CatalogFailure) {
            assertTrue(error.message.orEmpty().startsWith("Invalid request"))
        }
    }

    // Opt-in: the default suite never sends requests to a provider.
    @Test
    fun liveItunesSearchLookupHandoffAndCancellation() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveItunes") == "true")
        val statuses = BundleMetrics()
        val page = statuses.measure("search_ms") {
            NativeCatalog.search(CatalogProvider.ITUNES, "Idgitaf Sedia Aku Sebelum Hujan", null)
        }
        val result = page.tracks.first { it.title == "Sedia Aku Sebelum Hujan" && it.artist?.name == "Idgitaf" }
        val detail = statuses.measure("lookup_ms_including_quota_pacing") { NativeCatalog.track(result.id) }
        assertEquals(result.id, detail.id)
        assertEquals(CatalogAvailability.EXTERNAL_LISTING, detail.availability)
        val source = statuses.measure("resolve_ms_including_quota_pacing") { NativeCatalog.playback(detail.id) }
        assertTrue(source is CatalogPlayback.ExternalListing)

        // The previous request leaves the next Apple read waiting for the quota interval.
        val next = async(start = CoroutineStart.UNDISPATCHED) {
            NativeCatalog.search(CatalogProvider.ITUNES, "Tulus Monokrom", null)
        }
        delay(150)
        assertFalse(next.isCompleted)
        statuses.measure("cancel_ms") { next.cancelAndJoin() }
        assertTrue(next.isCancelled)
        statuses.send()
    }

    @Test
    fun offlineItunesReturnsNetworkFailure() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("offlineItunes") == "true")
        try {
            NativeCatalog.search(CatalogProvider.ITUNES, "Tulus Monokrom", null)
            fail("Expected a network error while no transport was available")
        } catch (error: CatalogFailure) {
            assertTrue(error.message.orEmpty().startsWith("Could not connect securely"))
        }
    }

    private class BundleMetrics {
        private val metrics = android.os.Bundle()

        suspend fun <T> measure(key: String, operation: suspend () -> T): T {
            val start = SystemClock.elapsedRealtime()
            return operation().also { metrics.putLong(key, SystemClock.elapsedRealtime() - start) }
        }

        fun send() {
            InstrumentationRegistry.getInstrumentation().sendStatus(0, metrics)
        }
    }
}
