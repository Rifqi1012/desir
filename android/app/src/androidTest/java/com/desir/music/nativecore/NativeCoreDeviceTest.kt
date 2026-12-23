package com.desir.music.nativecore

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeCoreDeviceTest {
    @Test
    fun invokesPackagedRustAndConvertsRecordsAndErrors() {
        runBlocking {
            val version = NativeCore.version()
            NativeCore.withSession {
                assertEquals(CoreInfo(version, 1u, 2u), info())
                assertEquals(3_700u, demoBasisPoints(37))
                assertEquals(4_200u, demoAsync(42, 25u))
            }
        }
        val error = assertThrows(NativeCoreException.InvalidValue::class.java) {
            runBlocking { NativeCore.withSession { demoAsync(101, 20u) } }
        }
        assertEquals(100, error.maximum)
    }

    @Test
    fun dispatchesOffMainAndCanCancelAndOpenAnotherSession() = runBlocking {
        NativeCore.withSession {
            withContext(Dispatchers.Main) {
                val request = async(start = CoroutineStart.UNDISPATCHED) { demoAsync(25, 5_000u) }
                assertFalse("The request should suspend before returning to the main thread", request.isCompleted)
                request.cancelAndJoin()
            }
        }
        NativeCore.withSession { assertEquals(100u, demoAsync(1, 1u)) }
    }
}
