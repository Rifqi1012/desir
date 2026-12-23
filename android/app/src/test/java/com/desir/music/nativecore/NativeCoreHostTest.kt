package com.desir.music.nativecore

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.system.measureNanoTime

class NativeCoreHostTest {
    @Test
    fun loadsHostLibraryAndConvertsRecordsAndSyncResults() = runBlocking {
        val version = NativeCore.version()
        NativeCore.withSession {
            assertEquals(CoreInfo(version, 1u, 2u), info())
            val calls = 200
            val elapsedNs = measureNanoTime {
                repeat(calls) { assertEquals(3_700u, demoBasisPoints(37)) }
            }
            println("Host diagnostic round trip (JNA + adapter): ${elapsedNs / calls} ns/call")
        }
    }

    @Test
    fun convertsTypedSyncAndAsyncErrors() {
        val sync = assertThrows(NativeCoreException.InvalidValue::class.java) {
            runBlocking { NativeCore.withSession { demoBasisPoints(-1) } }
        }
        val async = assertThrows(NativeCoreException.InvalidValue::class.java) {
            runBlocking { NativeCore.withSession { demoAsync(101, 20u) } }
        }
        assertEquals(100, sync.maximum)
        assertEquals(100, async.maximum)
    }

    @Test
    fun deliversAsyncResultAndRecoversAfterCancellationAndShutdown() {
        runBlocking {
            NativeCore.withSession {
                assertNull(withTimeoutOrNull(500) { demoAsync(12, 5_000u) })
                assertEquals(4_200u, demoAsync(42, 20u))
                shutdown()
            }
            NativeCore.withSession { assertEquals(100u, demoAsync(1, 1u)) }
        }

        assertThrows(NativeCoreException.Closed::class.java) {
            runBlocking { NativeCore.withSession { shutdown(); info() } }
        }
    }
}
