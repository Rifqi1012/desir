package com.desir.music

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.desir.music.design.DesirTheme
import com.desir.music.nativecore.CatalogAlbum
import com.desir.music.nativecore.CatalogCapabilities
import com.desir.music.nativecore.CatalogFailure
import com.desir.music.nativecore.CatalogPlayback
import com.desir.music.nativecore.CatalogProvider
import com.desir.music.nativecore.CatalogTrack
import com.desir.music.nativecore.NativeCatalog
import com.desir.music.playback.DesirPlaybackRuntime
import com.desir.music.playback.PlaybackAction
import com.desir.music.playback.PlaybackController
import com.desir.music.playback.PlaybackLifecycleMode
import com.desir.music.playback.PlaybackStatus
import com.desir.music.playback.PlaybackTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ProviderDiagnosticsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val runtime = (applicationContext as? DesirApplication)?.playbackRuntime
            ?: DesirPlaybackRuntime.getOrCreate(applicationContext)
        setContent {
            DesirTheme {
                Surface(Modifier.fillMaxSize()) {
                    ProviderDiagnostics(runtime.controller, ::openOfficialLink, ::finish)
                }
            }
        }
    }

    private fun openOfficialLink(url: String): Boolean = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private class ProviderDiagnosticsState(private val scope: CoroutineScope) {
    var providers by mutableStateOf(emptyList<CatalogCapabilities>())
    var selected by mutableStateOf<CatalogCapabilities?>(null)
    var query by mutableStateOf("")
    var submittedQuery by mutableStateOf("")
    var tracks by mutableStateOf(emptyList<CatalogTrack>())
    var releases by mutableStateOf(emptyList<CatalogAlbum>())
    var next by mutableStateOf<String?>(null)
    var detail by mutableStateOf<CatalogTrack?>(null)
    var artwork by mutableStateOf<ImageBitmap?>(null)
    var artworkFailed by mutableStateOf(false)
    var source by mutableStateOf<CatalogPlayback?>(null)
    var metadata by mutableStateOf<String?>(null)
    var status by mutableStateOf<String?>(null)
    var failed by mutableStateOf(false)
    var active by mutableStateOf(false)
    var loading by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun run(block: suspend () -> Unit) {
        if (loading || !active) return
        loading = true
        status = null
        failed = false
        val request = scope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (error: CatalogFailure) {
                status = error.message
                failed = true
            } finally {
                if (job === currentCoroutineContext()[Job]) {
                    job = null
                    loading = false
                }
            }
        }
        job = request
        request.start()
    }

    fun cancel() {
        job?.cancel()
        job = null
        loading = false
    }

    fun clearDetail() {
        detail = null
        artwork = null
        artworkFailed = false
        source = null
        metadata = null
    }

    fun clearResults() {
        clearDetail()
        tracks = emptyList()
        releases = emptyList()
        next = null
    }

    fun search(more: Boolean = false) {
        val provider = selected?.provider ?: return
        val term = if (more) submittedQuery else query.trim()
        val cursor = if (more) next ?: return else null
        run {
            if (!more) {
                clearResults()
                submittedQuery = term
            }
            val page = NativeCatalog.search(provider, term, cursor)
            tracks = (tracks + page.tracks).distinctBy(CatalogTrack::id)
            next = page.next
            status = if (tracks.isEmpty()) "No tracks found." else "${tracks.size} results"
        }
    }

    fun open(track: CatalogTrack) {
        run {
            clearDetail()
            detail = track
            val loaded = NativeCatalog.track(track.id)
            detail = loaded
            loaded.artwork?.let { address ->
                artwork = try {
                    decodeArtwork(NativeCatalog.artwork(address))
                } catch (_: CatalogFailure) {
                    null
                }
                artworkFailed = artwork == null
            }
        }
    }
}

@Composable
private fun ProviderDiagnostics(
    playbackController: PlaybackController,
    openOfficialLink: (String) -> Boolean,
    close: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { ProviderDiagnosticsState(scope) }
    val playbackState by playbackController.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    LifecycleResumeEffect(state, playbackController) {
        state.active = true
        playbackController.setProgressObservationActive(true)
        onPauseOrDispose {
            state.active = false
            state.cancel()
            state.clearResults()
            state.query = ""
            state.submittedQuery = ""
            state.status = null
            state.failed = false
            playbackController.setProgressObservationActive(false)
            if (playbackController.state.value.lifecycleMode == PlaybackLifecycleMode.FOREGROUND_ONLY) {
                playbackController.dispatch(PlaybackAction.Stop)
            }
        }
    }
    LaunchedEffect(state.active) {
        if (state.active && state.providers.isEmpty()) {
            state.run {
                state.providers = NativeCatalog.capabilities()
                state.selected = state.providers.firstOrNull()
            }
        }
    }

    fun openLink(url: String) {
        if (!openOfficialLink(url)) {
            state.status = "No app can open the official link."
            state.failed = true
        }
    }

    val detail = state.detail
    val provider = state.selected
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = close) { Text("Close diagnostics") }
            Text(
                "Provider Diagnostics",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text("Development only · uses the shared playback engine; foreground-only results clear when you leave.")
        }
        if (detail == null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (candidate in state.providers) {
                        FilterChip(
                            selected = provider == candidate,
                            enabled = !state.loading,
                            onClick = {
                                state.selected = candidate
                                state.clearResults()
                                state.status = null
                                state.failed = false
                            },
                            label = { Text(candidate.provider.label) },
                        )
                    }
                    if (state.providers.isEmpty() && state.failed) {
                        TextButton(onClick = {
                            state.run {
                                state.providers = NativeCatalog.capabilities()
                                state.selected = state.providers.firstOrNull()
                            }
                        }) { Text("Retry provider setup") }
                    }
                }
            }
            if (provider != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (provider.provider == CatalogProvider.AUDIUS) {
                            Text("Audius is experimental. Only eligible public tracks can play here (foreground only).")
                            TextButton(onClick = { openLink("https://audius.co/documents/ApiTerms.pdf") }) {
                                Text("Audius API Terms")
                            }
                            TextButton(onClick = { openLink("https://audius.co/legal/privacy-policy") }) {
                                Text("Audius Privacy Policy")
                            }
                        } else {
                            Text("iTunes Search API metadata. Full playback depends on the official service.")
                        }
                        val canSearch = !state.loading && state.query.isNotBlank()
                        val search = { focus.clearFocus(); state.search() }
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = { state.query = it.take(240) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.loading,
                            label = { Text("Track or artist") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { if (canSearch) search() }),
                        )
                        Button(enabled = canSearch, onClick = search) { Text("Search") }
                        if (provider.trending) {
                            TextButton(enabled = !state.loading, onClick = {
                                focus.clearFocus()
                                state.run {
                                    state.clearResults()
                                    state.tracks = NativeCatalog.trending(provider.provider)
                                    if (state.tracks.isEmpty()) state.status = "No trending tracks returned."
                                }
                            }) { Text("Trending") }
                        }
                        if (provider.newReleases) {
                            TextButton(enabled = !state.loading, onClick = {
                                focus.clearFocus()
                                state.run {
                                    state.clearResults()
                                    state.releases = NativeCatalog.newReleases(provider.provider)
                                    if (state.releases.isEmpty()) state.status = "No newly released albums returned."
                                }
                            }) { Text("New albums") }
                        }
                    }
                }
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        state.cancel()
                        state.clearDetail()
                        state.status = null
                        state.failed = false
                        if (playbackController.state.value.lifecycleMode == PlaybackLifecycleMode.FOREGROUND_ONLY) {
                            playbackController.dispatch(PlaybackAction.Stop)
                        }
                    }) { Text("Back to results") }
                    TrackSummary(detail)
                    detail.album?.let { Text("Album: ${it.title}") }
                    detail.releaseDate?.let { Text("Release date: ${it.take(10)}") }
                    detail.durationMs?.let { Text("Duration: ${it / 1000uL} s") }
                    detail.license?.let { Text("Source license: $it") }
                    state.artwork?.let { Image(it, "Artwork for ${detail.title}", Modifier.size(88.dp)) }
                    if (state.artworkFailed) Text("Artwork could not be loaded.")
                    if (provider?.artist == true) {
                        detail.artist?.id?.let { id ->
                            TextButton(enabled = !state.loading, onClick = {
                                state.run { state.metadata = "Audius profile: ${NativeCatalog.artist(id).name}" }
                            }) { Text("Artist profile") }
                        }
                    }
                    if (provider?.album == true) {
                        detail.album?.id?.let { id ->
                            TextButton(enabled = !state.loading, onClick = {
                                state.run { state.metadata = "Audius album: ${NativeCatalog.album(id).title}" }
                            }) { Text("Album details") }
                        }
                    }
                    state.metadata?.let { Text(it) }
                    Button(enabled = !state.loading, onClick = {
                        if (playbackController.state.value.lifecycleMode == PlaybackLifecycleMode.FOREGROUND_ONLY) {
                            playbackController.dispatch(PlaybackAction.Stop)
                        }
                        state.source = null
                        state.run { state.source = NativeCatalog.playback(detail.id) }
                    }) { Text("Check playback") }
                    when (val source = state.source) {
                        is CatalogPlayback.DirectAudio -> {
                            Text("Authorized direct audio · foreground only")
                            val track = remember(detail) { PlaybackTrack.fromCatalogTrack(detail) }
                            val isActiveTrack = playbackState.currentItem?.track?.id == track.id &&
                                playbackState.lifecycleMode == PlaybackLifecycleMode.FOREGROUND_ONLY
                            if (!isActiveTrack) {
                                Button(onClick = {
                                    playbackController.dispatch(
                                        PlaybackAction.ReplaceQueue(
                                            tracks = listOf(track),
                                            startIndex = 0,
                                            autoPlay = true,
                                        ),
                                    )
                                }) { Text("Play test track") }
                            } else {
                                val statusText = playbackState.error?.message
                                    ?: when (playbackState.status) {
                                        PlaybackStatus.BUFFERING -> "Buffering…"
                                        PlaybackStatus.PLAYING -> "Playing at ${playbackState.positionMs / 1000L} s"
                                        PlaybackStatus.PAUSED -> "Paused at ${playbackState.positionMs / 1000L} s"
                                        PlaybackStatus.ENDED -> "Playback ended"
                                        else -> playbackState.status.name
                                    }
                                Text(statusText, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                                if (playbackState.error == null && playbackState.status != PlaybackStatus.ENDED) {
                                    Button(onClick = {
                                        playbackController.dispatch(PlaybackAction.TogglePlayPause)
                                    }) { Text(if (playbackState.playWhenReady) "Pause" else "Play") }
                                }
                                TextButton(onClick = {
                                    playbackController.dispatch(PlaybackAction.Stop)
                                }) { Text("Release player") }
                            }
                        }
                        is CatalogPlayback.ExternalListing ->
                            TextButton(onClick = { openLink(source.url) }) { Text("Open official store listing") }
                        CatalogPlayback.Restricted -> Text("The provider restricts this recording.")
                        CatalogPlayback.Unavailable -> Text("No authorized playback source is available.")
                        null -> Unit
                    }
                    if (detail.id.provider == CatalogProvider.AUDIUS) detail.attribution?.let { link ->
                        TextButton(onClick = { openLink(link) }) { Text("View on Audius") }
                    }
                }
            }
        }
        item {
            if (state.loading) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text("Loading from provider…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                TextButton(onClick = {
                    state.cancel()
                    state.status = "Request cancelled."
                }) { Text("Cancel request") }
            }
            state.status?.let {
                Text(
                    it,
                    color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        if (detail == null) {
            items(state.tracks, key = { "${it.id.provider}:${it.id.value}" }) { track ->
                HorizontalDivider()
                TrackSummary(track)
                TextButton(enabled = !state.loading, onClick = { state.open(track) }) {
                    Text("Details: ${track.title}")
                }
            }
            items(state.releases) { release ->
                Text(release.title, style = MaterialTheme.typography.titleMedium)
                release.artist?.let { Text("Uploader: ${it.name}") }
                release.releaseDate?.let { Text(it.take(10)) }
            }
            if (state.next != null) item {
                TextButton(enabled = !state.loading, onClick = { state.search(more = true) }) { Text("Load more") }
            }
        }
    }
}

@Composable
private fun TrackSummary(track: CatalogTrack) {
    Text(track.title, style = MaterialTheme.typography.titleMedium)
    val credit = if (track.id.provider == CatalogProvider.AUDIUS) "Audius profile" else "Artist"
    track.artist?.let { Text("$credit: ${it.name}") }
    Text("${track.id.provider.label} · ${track.availability.label}", style = MaterialTheme.typography.bodySmall)
}

private suspend fun decodeArtwork(bytes: ByteArray): ImageBitmap? = withContext(Dispatchers.IO) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048) return@withContext null
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}
