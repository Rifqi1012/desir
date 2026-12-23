package com.desir.music

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.desir.music.design.DesirIcons
import com.desir.music.design.DesirTheme
import com.desir.music.design.LocalDesirColors
import com.desir.music.design.LocalDesirMotion
import com.desir.music.nativecore.CatalogId
import com.desir.music.nativecore.CatalogProvider
import com.desir.music.playback.DesirPlaybackRuntime
import com.desir.music.playback.PlaybackAction
import com.desir.music.ui.DesirUiViewModel
import com.desir.music.ui.artwork.ArtworkLoader
import com.desir.music.ui.artwork.ArtworkPalette
import com.desir.music.ui.components.GlassNavigationBar
import com.desir.music.ui.components.MiniPlayer
import com.desir.music.ui.components.PrimaryNavDestination
import com.desir.music.ui.screens.AlbumDetailScreen
import com.desir.music.ui.screens.ArtistDetailScreen
import com.desir.music.ui.screens.HomeScreen
import com.desir.music.ui.screens.LibraryScreen
import com.desir.music.ui.screens.NowPlayingScreen
import com.desir.music.ui.screens.QueueScreen
import com.desir.music.ui.screens.SearchScreen
import com.desir.music.ui.screens.SettingsScreen
import com.desir.music.ui.settings.AppearancePreferencesRepository

internal object DesirRoutes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val NOW_PLAYING = "now_playing"
    const val QUEUE = "queue"
    const val SETTINGS = "settings"
    const val ARTIST_DETAIL = "artist/{provider}/{id}"
    const val ALBUM_DETAIL = "album/{provider}/{id}"

    fun artistDetail(id: CatalogId): String =
        "artist/${id.provider.name}/${Uri.encode(id.value)}"

    fun albumDetail(id: CatalogId): String =
        "album/${id.provider.name}/${Uri.encode(id.value)}"
}

private val PrimaryDestinations = listOf(
    PrimaryNavDestination(DesirRoutes.HOME, "Home", DesirIcons.Home),
    PrimaryNavDestination(DesirRoutes.SEARCH, "Search", DesirIcons.Search),
    PrimaryNavDestination(DesirRoutes.LIBRARY, "Library", DesirIcons.Library),
)

@Composable
fun DesirApp() {
    val context = LocalContext.current
    val app = context.applicationContext as? DesirApplication
    val playbackRuntime = remember(context) {
        app?.playbackRuntime ?: DesirPlaybackRuntime.getOrCreate(context)
    }
    val appearanceRepository = remember(context) {
        app?.appearanceRepository ?: AppearancePreferencesRepository(context)
    }
    val artworkLoader = remember(context) {
        app?.artworkLoader ?: ArtworkLoader(context)
    }

    val uiViewModel: DesirUiViewModel = viewModel(
        factory = DesirUiViewModel.factory(
            playbackController = playbackRuntime.controller,
            localAudioResolver = playbackRuntime.localAudioResolver,
            appearanceRepository = appearanceRepository,
            artworkLoader = artworkLoader,
        ),
    )

    val appearance by uiViewModel.appearance.collectAsStateWithLifecycle()
    val playbackState by playbackRuntime.controller.state.collectAsStateWithLifecycle()
    val systemReduceMotion = remember(context) { appearanceRepository.isSystemAnimatorReduced() }

    // Compute artwork accent once per active track ID off the main thread.
    val activeTrack = playbackState.currentItem?.track
    var activePalette by remember { mutableStateOf<ArtworkPalette?>(null) }
    LaunchedEffect(activeTrack?.id) {
        val track = activeTrack
        if (track == null) {
            activePalette = null
            return@LaunchedEffect
        }
        val source = artworkLoader.sourceForTrack(track)
        activePalette = if (source != null) {
            artworkLoader.load(source, maxDimensionPx = 360)?.palette
        } else {
            null
        }
    }

    LifecycleResumeEffect(playbackRuntime.controller) {
        playbackRuntime.controller.setProgressObservationActive(true)
        onPauseOrDispose {
            playbackRuntime.controller.setProgressObservationActive(false)
        }
    }

    LaunchedEffect(playbackState.pendingExternalHandoffUrl) {
        val handoffUrl = playbackState.pendingExternalHandoffUrl ?: return@LaunchedEffect
        playbackRuntime.controller.dispatch(PlaybackAction.ConsumeExternalHandoff)
        openExternalUrl(context, handoffUrl)
    }

    DesirTheme(
        appearance = appearance,
        artworkPalette = activePalette,
        systemReduceMotion = systemReduceMotion,
    ) {
        DesirAppShell(
            uiViewModel = uiViewModel,
            playbackRuntime = playbackRuntime,
            artworkLoader = artworkLoader,
        )
    }
}

@Composable
private fun DesirAppShell(
    uiViewModel: DesirUiViewModel,
    playbackRuntime: DesirPlaybackRuntime,
    artworkLoader: ArtworkLoader,
) {
    val context = LocalContext.current
    val colors = LocalDesirColors.current
    val motion = LocalDesirMotion.current
    val density = LocalDensity.current

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val homeState by uiViewModel.homeState.collectAsStateWithLifecycle()
    val searchState by uiViewModel.searchState.collectAsStateWithLifecycle()
    val libraryState by uiViewModel.libraryState.collectAsStateWithLifecycle()
    val artistDetailState by uiViewModel.artistDetailState.collectAsStateWithLifecycle()
    val albumDetailState by uiViewModel.albumDetailState.collectAsStateWithLifecycle()
    val appearance by uiViewModel.appearance.collectAsStateWithLifecycle()
    val playbackState by playbackRuntime.controller.state.collectAsStateWithLifecycle()

    var playImmediatelyOnPick by rememberSaveable { mutableStateOf(true) }
    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            uiViewModel.importLocalUris(uris, playImmediately = playImmediatelyOnPick)
        }
    }

    fun launchLocalFilePicker(playImmediately: Boolean) {
        playImmediatelyOnPick = playImmediately
        safLauncher.launch(arrayOf("audio/*"))
    }

    fun navigateToPrimaryTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val isPrimaryRoute = currentRoute in setOf(
        DesirRoutes.HOME,
        DesirRoutes.SEARCH,
        DesirRoutes.LIBRARY,
    )
    val showMiniPlayer = playbackState.currentItem != null &&
        currentRoute != DesirRoutes.NOW_PLAYING &&
        currentRoute != DesirRoutes.QUEUE

    var floatingChromeHeightPx by remember { mutableIntStateOf(0) }
    val systemNavBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dynamicBottomPadding = with(density) { floatingChromeHeightPx.toDp() }
        .coerceAtLeast(systemNavBottomPadding) + 20.dp

    val topSafeInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()

    val enterSpec = remember(motion.reduceMotion, motion.shortDurationMs) {
        if (motion.reduceMotion) EnterTransition.None else fadeIn(tween(motion.shortDurationMs))
    }
    val exitSpec = remember(motion.reduceMotion, motion.shortDurationMs) {
        if (motion.reduceMotion) ExitTransition.None else fadeOut(tween(motion.shortDurationMs))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        NavHost(
            navController = navController,
            startDestination = DesirRoutes.HOME,
            enterTransition = { enterSpec },
            exitTransition = { exitSpec },
            popEnterTransition = { enterSpec },
            popExitTransition = { exitSpec },
            modifier = Modifier.fillMaxSize(),
        ) {
            composable(DesirRoutes.HOME) {
                Box(modifier = Modifier.fillMaxSize().padding(topSafeInsets)) {
                    HomeScreen(
                        homeState = homeState,
                        libraryState = libraryState,
                        playbackState = playbackState,
                        artworkLoader = artworkLoader,
                        bottomContentPadding = dynamicBottomPadding,
                        onRefresh = uiViewModel::refreshHome,
                        onPickLocalFiles = { launchLocalFilePicker(playImmediately = true) },
                        onPlayLocalSession = uiViewModel::playLocalSessionTracks,
                        onPlayCatalogTracks = uiViewModel::playCatalogTracks,
                        onAddCatalogTrackToQueue = uiViewModel::addCatalogTrackToQueue,
                        onPlaybackAction = playbackRuntime.controller::dispatch,
                        onOpenArtist = { id -> navController.navigate(DesirRoutes.artistDetail(id)) },
                        onOpenAlbum = { id -> navController.navigate(DesirRoutes.albumDetail(id)) },
                        onOpenSettings = { navController.navigate(DesirRoutes.SETTINGS) },
                        onOpenExternalLink = { url -> openExternalUrl(context, url) },
                    )
                }
            }

            composable(DesirRoutes.SEARCH) {
                Box(modifier = Modifier.fillMaxSize().padding(topSafeInsets)) {
                    SearchScreen(
                        searchState = searchState,
                        playbackState = playbackState,
                        artworkLoader = artworkLoader,
                        bottomContentPadding = dynamicBottomPadding,
                        onQueryChange = uiViewModel::onSearchQueryChanged,
                        onSubmitSearch = uiViewModel::submitSearchNow,
                        onClearSearch = uiViewModel::clearSearch,
                        onSelectProvider = uiViewModel::selectSearchProvider,
                        onLoadMore = uiViewModel::loadMoreSearchResults,
                        onPlayCatalogTracks = uiViewModel::playCatalogTracks,
                        onAddCatalogTrackToQueue = uiViewModel::addCatalogTrackToQueue,
                        onPlaybackAction = playbackRuntime.controller::dispatch,
                        onOpenArtist = { id -> navController.navigate(DesirRoutes.artistDetail(id)) },
                        onOpenAlbum = { id -> navController.navigate(DesirRoutes.albumDetail(id)) },
                    )
                }
            }

            composable(DesirRoutes.LIBRARY) {
                Box(modifier = Modifier.fillMaxSize().padding(topSafeInsets)) {
                    LibraryScreen(
                        libraryState = libraryState,
                        playbackState = playbackState,
                        artworkLoader = artworkLoader,
                        bottomContentPadding = dynamicBottomPadding,
                        onPickAndPlayFiles = { launchLocalFilePicker(playImmediately = true) },
                        onAddFilesToSession = { launchLocalFilePicker(playImmediately = false) },
                        onPlaySessionTracks = uiViewModel::playLocalSessionTracks,
                        onPlaybackAction = playbackRuntime.controller::dispatch,
                        onClearError = uiViewModel::clearLibraryError,
                        onOpenSettings = { navController.navigate(DesirRoutes.SETTINGS) },
                    )
                }
            }

            composable(
                route = DesirRoutes.NOW_PLAYING,
                enterTransition = {
                    if (motion.reduceMotion) {
                        EnterTransition.None
                    } else {
                        slideInVertically(tween(motion.standardDurationMs)) { it / 3 } +
                            fadeIn(tween(motion.standardDurationMs))
                    }
                },
                exitTransition = {
                    if (motion.reduceMotion) {
                        ExitTransition.None
                    } else {
                        slideOutVertically(tween(motion.shortDurationMs)) { it / 3 } +
                            fadeOut(tween(motion.shortDurationMs))
                    }
                },
            ) {
                NowPlayingScreen(
                    state = playbackState,
                    artworkLoader = artworkLoader,
                    onAction = playbackRuntime.controller::dispatch,
                    onOpenQueue = { navController.navigate(DesirRoutes.QUEUE) },
                    onBack = { navController.popBackStack() },
                    onBrowseLocalFiles = {
                        navController.popBackStack()
                        navigateToPrimaryTab(DesirRoutes.LIBRARY)
                        launchLocalFilePicker(playImmediately = true)
                    },
                )
            }

            composable(DesirRoutes.QUEUE) {
                QueueScreen(
                    state = playbackState,
                    artworkLoader = artworkLoader,
                    onAction = playbackRuntime.controller::dispatch,
                    onBack = { navController.popBackStack() },
                    onBrowseLocalFiles = {
                        navController.popBackStack(DesirRoutes.HOME, inclusive = false)
                        navigateToPrimaryTab(DesirRoutes.LIBRARY)
                    },
                )
            }

            composable(DesirRoutes.SETTINGS) {
                Box(modifier = Modifier.fillMaxSize().padding(topSafeInsets)) {
                    SettingsScreen(
                        appearance = appearance,
                        bottomContentPadding = dynamicBottomPadding,
                        onBack = { navController.popBackStack() },
                        onSelectTheme = uiViewModel::setTheme,
                        onSelectGlassTier = uiViewModel::setGlassTier,
                        onToggleReduceTransparency = uiViewModel::setReduceTransparency,
                        onToggleReduceMotion = uiViewModel::setReduceMotion,
                        onOpenExternalLink = { url -> openExternalUrl(context, url) },
                    )
                }
            }

            composable(
                route = DesirRoutes.ARTIST_DETAIL,
                arguments = listOf(
                    navArgument("provider") { type = NavType.StringType },
                    navArgument("id") { type = NavType.StringType },
                ),
            ) { entry ->
                val providerRaw = entry.arguments?.getString("provider").orEmpty()
                val idValue = Uri.decode(entry.arguments?.getString("id").orEmpty())
                val provider = runCatching { CatalogProvider.valueOf(providerRaw) }
                    .getOrDefault(CatalogProvider.AUDIUS)
                val catalogId = remember(provider, idValue) { CatalogId(provider, idValue) }

                LaunchedEffect(catalogId) {
                    uiViewModel.loadArtistDetail(catalogId)
                }

                Box(modifier = Modifier.fillMaxSize().padding(topSafeInsets)) {
                    ArtistDetailScreen(
                        state = artistDetailState,
                        playbackState = playbackState,
                        artworkLoader = artworkLoader,
                        bottomContentPadding = dynamicBottomPadding,
                        onBack = { navController.popBackStack() },
                        onRetry = { uiViewModel.loadArtistDetail(catalogId) },
                        onPlayTracks = uiViewModel::playCatalogTracks,
                        onAddToQueue = uiViewModel::addCatalogTrackToQueue,
                        onPlaybackAction = playbackRuntime.controller::dispatch,
                    )
                }
            }

            composable(
                route = DesirRoutes.ALBUM_DETAIL,
                arguments = listOf(
                    navArgument("provider") { type = NavType.StringType },
                    navArgument("id") { type = NavType.StringType },
                ),
            ) { entry ->
                val providerRaw = entry.arguments?.getString("provider").orEmpty()
                val idValue = Uri.decode(entry.arguments?.getString("id").orEmpty())
                val provider = runCatching { CatalogProvider.valueOf(providerRaw) }
                    .getOrDefault(CatalogProvider.AUDIUS)
                val catalogId = remember(provider, idValue) { CatalogId(provider, idValue) }

                LaunchedEffect(catalogId) {
                    uiViewModel.loadAlbumDetail(catalogId)
                }

                Box(modifier = Modifier.fillMaxSize().padding(topSafeInsets)) {
                    AlbumDetailScreen(
                        state = albumDetailState,
                        playbackState = playbackState,
                        artworkLoader = artworkLoader,
                        bottomContentPadding = dynamicBottomPadding,
                        onBack = { navController.popBackStack() },
                        onRetry = { uiViewModel.loadAlbumDetail(catalogId) },
                        onPlayTracks = uiViewModel::playCatalogTracks,
                        onAddToQueue = uiViewModel::addCatalogTrackToQueue,
                        onPlaybackAction = playbackRuntime.controller::dispatch,
                        onOpenArtist = { artistId ->
                            navController.navigate(DesirRoutes.artistDetail(artistId))
                        },
                    )
                }
            }
        }

        // Floating MiniPlayer + GlassNavigationBar anchored at bottom with subtle ground scrim.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(
                    if (isPrimaryRoute || showMiniPlayer) {
                        Modifier.background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    colors.background.copy(alpha = 0.88f),
                                    colors.background,
                                ),
                            ),
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(top = if (isPrimaryRoute || showMiniPlayer) 10.dp else 0.dp)
                .onSizeChanged { size -> floatingChromeHeightPx = size.height },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnimatedVisibility(
                visible = showMiniPlayer,
                enter = if (motion.reduceMotion) {
                    EnterTransition.None
                } else {
                    slideInVertically(tween(motion.shortDurationMs)) { it / 2 } +
                        fadeIn(tween(motion.shortDurationMs))
                },
                exit = if (motion.reduceMotion) {
                    ExitTransition.None
                } else {
                    slideOutVertically(tween(motion.shortDurationMs)) { it / 2 } +
                        fadeOut(tween(motion.shortDurationMs))
                },
            ) {
                MiniPlayer(
                    state = playbackState,
                    artworkLoader = artworkLoader,
                    onOpenNowPlaying = {
                        if (currentRoute != DesirRoutes.NOW_PLAYING) {
                            navController.navigate(DesirRoutes.NOW_PLAYING) {
                                launchSingleTop = true
                            }
                        }
                    },
                    onAction = playbackRuntime.controller::dispatch,
                    modifier = if (!isPrimaryRoute) {
                        Modifier.padding(bottom = systemNavBottomPadding + 8.dp)
                    } else {
                        Modifier
                    },
                )
            }

            if (isPrimaryRoute) {
                GlassNavigationBar(
                    destinations = PrimaryDestinations,
                    currentRoute = currentRoute,
                    onSelect = ::navigateToPrimaryTab,
                )
            }
        }
    }
}

private fun openExternalUrl(context: Context, url: String): Boolean = try {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}
