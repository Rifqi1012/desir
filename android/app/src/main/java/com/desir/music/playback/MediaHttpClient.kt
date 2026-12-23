package com.desir.music.playback

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/**
 * Shared OkHttp and Media3 DataSource factory for Desir playback.
 *
 * Preserves Phase 3 HTTPS and single Range-preserving Audius validator redirect behavior,
 * avoids persistent media caching, and ensures network/TLS resource cleanup stays off the UI thread.
 */
@OptIn(UnstableApi::class)
internal class MediaHttpClient(
    private val context: Context,
    private val sourceResolver: PlaybackSourceResolver,
    private val localAudioResolver: LocalAudioResolver,
) {
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        // Regression-tested setting from Phase 3: loaders close their own sockets off the main
        // thread without retaining idle TLS sockets. Explicit eviction also runs on Dispatchers.IO.
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            val target = response.header("Location")?.let(request.url::resolve)
            if (target != null && PlaybackPolicy.isApprovedRedirect(
                    requestHost = request.url.host,
                    responseCode = response.code,
                    targetScheme = target.scheme,
                    targetPort = target.port,
                    targetHost = target.host,
                    hasCredentials = target.username.isNotEmpty() || target.password.isNotEmpty(),
                )
            ) {
                response.close()
                chain.proceed(request.newBuilder().url(target).build())
            } else {
                response
            }
        }
        .build()

    private val okHttpDataSourceFactory: OkHttpDataSource.Factory =
        OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("Desir/0.1.0")
            .setContentTypePredicate { contentType ->
                PlaybackPolicy.isAllowedAudioContentType(contentType)
            }

    private val baseDataSourceFactory: DefaultDataSource.Factory =
        DefaultDataSource.Factory(context.applicationContext, okHttpDataSourceFactory)

    fun createDataSourceFactory(allowProviderDirect: Boolean): DataSource.Factory {
        return ResolvingDataSource.Factory(
            baseDataSourceFactory,
            object : ResolvingDataSource.Resolver {
                override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                    check(Looper.myLooper() != Looper.getMainLooper()) {
                        "Playback source resolution must never run on the Android main thread."
                    }
                    val uri = dataSpec.uri
                    val uriText = uri.toString()
                    return when {
                        sourceResolver.isResolveUri(uriText) -> {
                            if (!allowProviderDirect) {
                                throw PlaybackSourceException(PlaybackError.ForegroundOnlyBlocked())
                            }
                            val resolvedHttpsUrl = sourceResolver.resolveBlockingForMediaLoader(uriText)
                            dataSpec.withUri(Uri.parse(resolvedHttpsUrl))
                        }
                        PlaybackPolicy.isValidContentUri(uriText) -> {
                            localAudioResolver.verifyReadable(uri)?.let { error ->
                                throw PlaybackSourceException(error)
                            }
                            dataSpec
                        }
                        else -> throw PlaybackSourceException(PlaybackError.Unavailable())
                    }
                }
            },
        )
    }

    fun createLoadErrorHandlingPolicy(): LoadErrorHandlingPolicy =
        DesirLoadErrorHandlingPolicy(sourceResolver)

    fun evictIdleConnectionsOffMainThread() {
        cleanupScope.launch {
            runCatching { okHttpClient.connectionPool.evictAll() }
        }
    }
}

@OptIn(UnstableApi::class)
internal class DesirLoadErrorHandlingPolicy(
    private val sourceResolver: PlaybackSourceResolver,
) : DefaultLoadErrorHandlingPolicy(PlaybackPolicy.MAX_TRANSIENT_RETRIES) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val exception = loadErrorInfo.exception
        val isPolicyFailure = exception is PlaybackSourceException
        val isLocalFailure = exception is SecurityException || exception is FileNotFoundException
        val httpException = exception as? HttpDataSource.InvalidResponseCodeException
        val httpStatus = httpException?.responseCode
        val resolvedUrl = loadErrorInfo.loadEventInfo.dataSpec.uri.toString()

        val canRefresh = if (httpStatus == 403 || httpStatus == 410) {
            sourceResolver.canRefreshByResolvedUrl(resolvedUrl)
        } else {
            false
        }

        val retry = PlaybackPolicy.shouldRetryMediaLoad(
            errorCount = loadErrorInfo.errorCount,
            httpStatus = httpStatus,
            isPolicyOrSourceFailure = isPolicyFailure,
            isLocalAccessFailure = isLocalFailure,
            canRefreshExpiredSource = canRefresh,
        )
        if (!retry) {
            return C.TIME_UNSET
        }
        if ((httpStatus == 403 || httpStatus == 410) && canRefresh) {
            sourceResolver.invalidateExpiredByResolvedUrl(resolvedUrl)
        }
        return 500L
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int =
        PlaybackPolicy.MAX_TRANSIENT_RETRIES
}

@OptIn(UnstableApi::class)
internal object DesirExoPlayerFactory {
    fun create(
        context: Context,
        mediaHttpClient: MediaHttpClient,
        allowProviderDirect: Boolean,
    ): ExoPlayer {
        // Prevent Media3 from logging transient resolved provider URLs.
        Log.setLogLevel(Log.LOG_LEVEL_OFF)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1_500, 15_000, 500, 1_000)
            .build()
        val mediaSourceFactory = DefaultMediaSourceFactory(
            mediaHttpClient.createDataSourceFactory(allowProviderDirect = allowProviderDirect),
        ).setLoadErrorHandlingPolicy(mediaHttpClient.createLoadErrorHandlingPolicy())

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
}
