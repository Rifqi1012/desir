package com.desir.music.nativecore

import com.desir.music.nativecore.generated.CoreException
import com.desir.music.nativecore.generated.CoreSession
import com.desir.music.nativecore.generated.InternalException
import com.desir.music.nativecore.generated.coreVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class CoreInfo(val version: String, val bridgeRevision: UInt, val workerThreads: UInt)

internal sealed class NativeCoreException(message: String, cause: Throwable) :
    Exception(message, cause) {
    class InvalidValue(val maximum: Int, cause: Throwable) :
        NativeCoreException("Demo value must be between 0 and $maximum.", cause)

    class InvalidDelay(val maximumMs: UInt, cause: Throwable) :
        NativeCoreException("Demo delay must be at most $maximumMs ms.", cause)

    class Closed(cause: Throwable) : NativeCoreException("The native core session is closed.", cause)

    class Unavailable(cause: Throwable) :
        NativeCoreException("Could not initialize the native core. Check the APK and device ABI.", cause)

    class Unexpected(cause: Throwable) : NativeCoreException("The native core call failed.", cause)
}

internal object NativeCore {
    suspend fun version(): String = nativeCall { coreVersion() }

    // Creation and disposal stay on the same side of the dispatcher boundary, even
    // if cancellation arrives before withContext would deliver a returned handle.
    suspend fun <T> withSession(block: suspend NativeCoreSession.() -> T): T = nativeCall {
        CoreSession.open().use { core ->
            try {
                block(NativeCoreSession(core))
            } finally {
                core.shutdown()
            }
        }
    }
}

internal class NativeCoreSession internal constructor(private val core: CoreSession) {
    suspend fun info(): CoreInfo = nativeCall {
        val info = core.info()
        CoreInfo(info.version, info.bridgeRevision, info.workerThreads)
    }

    suspend fun demoBasisPoints(value: Int): UInt = nativeCall { core.demoBasisPoints(value) }

    suspend fun demoAsync(value: Int, delayMs: UInt): UInt = nativeCall {
        core.newDemoRequest().use { request ->
            try {
                request.run(value, delayMs)
            } finally {
                // The generated suspend wrapper frees its native future on cancellation.
                // The request independently signals any associated Tokio work to stop.
                request.cancel()
            }
        }
    }

    suspend fun shutdown(): Unit = nativeCall { core.shutdown() }
}

private suspend fun <T> nativeCall(block: suspend () -> T): T = withContext(Dispatchers.IO) {
    try {
        block()
    } catch (error: CoreException) {
        throw when (error) {
            is CoreException.InvalidDemoValue -> NativeCoreException.InvalidValue(error.maximum, error)
            is CoreException.InvalidDelay -> NativeCoreException.InvalidDelay(error.maximumMs, error)
            is CoreException.Closed -> NativeCoreException.Closed(error)
            is CoreException.RuntimeUnavailable -> NativeCoreException.Unavailable(error)
            is CoreException.Cancelled -> CancellationException("Native request cancelled").apply {
                initCause(error)
            }
            is CoreException.TaskFailed -> NativeCoreException.Unexpected(error)
        }
    } catch (error: LinkageError) {
        throw NativeCoreException.Unavailable(error)
    } catch (error: InternalException) {
        throw NativeCoreException.Unexpected(error)
    }
}
