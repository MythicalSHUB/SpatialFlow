@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.player

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import android.app.Activity
import android.content.ContextWrapper
import android.view.Window
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.chrisbanes.haze.HazeState
import com.codetrio.spatialflow.ui.theme.spatialHazeSource
import com.codetrio.spatialflow.ui.theme.stableStatusBarsPadding
import com.codetrio.spatialflow.ui.player.video.SpatialVideoPlayer
import androidx.compose.foundation.layout.heightIn

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.delay
import kotlin.math.abs
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.components.LiquidGlassActionButton
import com.codetrio.spatialflow.ui.components.LiquidGlassConfig
import com.codetrio.spatialflow.ui.components.rememberDefaultLiquidGlassConfig
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codetrio.spatialflow.MainActivity
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.player.queue.SlidingQueueDrawer
import com.codetrio.spatialflow.ui.components.LiquidGlassActionPill
import com.codetrio.spatialflow.ui.components.LiquidGlassPillIconButton
import com.codetrio.spatialflow.ui.components.rememberThrottledBackdrop
import com.codetrio.spatialflow.ui.player.metrics.LocalScreenMetrics
import com.codetrio.spatialflow.ui.player.metrics.computeScreenMetrics
import com.codetrio.spatialflow.ui.player.share.ShareFlightSource
import com.codetrio.spatialflow.ui.theme.observeKey
import com.codetrio.spatialflow.viewmodel.PlayerSharedViewModel
import kotlinx.coroutines.launch

/**
 * Stateful wrapper for the FullPlayer UI component.
 * Decouples the UI component from ViewModel, Activity, and direct permission handling.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    activity: MainActivity,
    viewModel: PlayerSharedViewModel,
    uiState: PlayerUiState,
    songList: List<SongItem>,
    accentColor: Color,
    context: Context,
    onCollapse: () -> Unit,
    dragModifier: Modifier = Modifier,
    lyricsArtworkAnim: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    isPreparingLyrics: Boolean = false,
    allowCanvas: Boolean = true,
    allowRealtimeUpdates: Boolean = true,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val hapticManager = viewModel.hapticManager
    val isLyricsModeEnabled by viewModel.isLyricsModeEnabled.collectAsStateWithLifecycle()
    val syncedLyrics by viewModel.syncedLyrics.collectAsStateWithLifecycle()
    val plainLyrics by viewModel.plainLyrics.collectAsStateWithLifecycle()
    val isLyricsLoading by viewModel.isLyricsLoading.collectAsStateWithLifecycle()
    val lyricsError by viewModel.lyricsError.collectAsStateWithLifecycle()
    val providerResults by viewModel.providerResults.collectAsStateWithLifecycle()
    val selectedProvider by viewModel.selectedProvider.collectAsStateWithLifecycle()
    val isAutoplayEnabled by viewModel.isAutoplayEnabled.collectAsStateWithLifecycle()

    // Handle back button when lyrics mode is enabled
    BackHandler(enabled = isLyricsModeEnabled) {
        viewModel.setLyricsModeEnabled(false)
    }

    // Auto-hide the Android Status Bar while the user is using FullPlayer
    val isPlayerExpanded by viewModel.isPlayerExpanded.collectAsStateWithLifecycle()
    val window = activity.window ?: context.findActivity()?.window
    val isDarkTheme = androidx.compose.foundation.isSystemInDarkTheme()
    DisposableEffect(window, view, isPlayerExpanded, isDarkTheme) {
        val insetsController = if (window != null) WindowInsetsControllerCompat(window, view) else null
        if (isPlayerExpanded) {
            insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController?.isAppearanceLightStatusBars = false // High contrast white icons over FullPlayer backdrop
            insetsController?.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            insetsController?.isAppearanceLightStatusBars = !isDarkTheme
            insetsController?.show(WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            insetsController?.isAppearanceLightStatusBars = !isDarkTheme
            insetsController?.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    // Dynamically register the active Compose view hosting FullPlayer inside PlayerHapticManager.
    DisposableEffect(view, hapticManager) {
        hapticManager?.attachView(view)
        onDispose {
            hapticManager?.detachView()
        }
    }

    val recordAudioLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            com.codetrio.spatialflow.service.AudioPlaybackService.currentInstance?.syncVisualizerTap()
        }
    }

    val localPlaylists by viewModel.localPlaylistsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var onlinePlaylists by remember {
        mutableStateOf<List<com.codetrio.spatialflow.data.innertube.OnlinePlaylist>>(
            emptyList()
        )
    }
    val isLoggedIn = remember(context) { com.codetrio.spatialflow.data.innertube.AccountManager.isLoggedIn(context) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showCreateQueuePlaylistDialog by remember { mutableStateOf(false) }
    var queueSongsToSave by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    var createIsOnline by remember { mutableStateOf(false) }

    LaunchedEffect(isLoggedIn, showAddToPlaylistDialog, showSaveQueueDialog) {
        if (isLoggedIn && (showAddToPlaylistDialog || showSaveQueueDialog)) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.codetrio.spatialflow.data.innertube.YouTubeMusic.libraryPlaylists().onSuccess { playlists ->
                    onlinePlaylists = playlists
                }
            }
        }
    }

    if (showSaveQueueDialog) {
        val songsFromCurrent = remember(songList, uiState.currentSongIndex) {
            if (uiState.currentSongIndex in songList.indices) songList.subList(
                uiState.currentSongIndex,
                songList.size
            ) else songList
        }

        com.codetrio.spatialflow.ui.dialogs.AddToPlaylistBottomSheet(
            songs = songList,
            songsFromCurrentIndex = songsFromCurrent,
            localPlaylists = localPlaylists,
            onlinePlaylists = onlinePlaylists,
            isLoggedIn = isLoggedIn,
            onCreateNewLocalWithSongs = { targetSongs ->
                createIsOnline = false
                queueSongsToSave = targetSongs
                showCreateQueuePlaylistDialog = true
                showSaveQueueDialog = false
            },
            onCreateNewOnlineWithSongs = { targetSongs ->
                createIsOnline = true
                queueSongsToSave = targetSongs
                showCreateQueuePlaylistDialog = true
                showSaveQueueDialog = false
            },
            onSelectLocalPlaylistWithSongs = { playlist, targetSongs ->
                viewModel.addSongsToLocalPlaylist(playlist.id, targetSongs)
                com.codetrio.spatialflow.ui.SnackbarController.showMessage("Added ${targetSongs.size} tracks to '${playlist.title}'")
                showSaveQueueDialog = false
            },
            onSelectOnlinePlaylistWithSongs = { onlinePlaylist, targetSongs ->
                com.codetrio.spatialflow.ui.SnackbarController.showMessage("Saving ${targetSongs.size} tracks to YouTube Music...")
                viewModel.addSongsToYouTubePlaylist(onlinePlaylist.playlistId, targetSongs) { success, msg ->
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage(msg)
                }
                showSaveQueueDialog = false
            },
            onDismiss = { showSaveQueueDialog = false }
        )
    }

    if (showCreateQueuePlaylistDialog) {
        com.codetrio.spatialflow.ui.dialogs.CreatePlaylistDialog(
            isOnline = createIsOnline,
            onConfirm = { name ->
                if (!createIsOnline) {
                    viewModel.createLocalPlaylistWithSongs(name, queueSongsToSave)
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("Saved playlist '$name' with ${queueSongsToSave.size} tracks")
                } else {
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("Creating YouTube Music playlist...")
                    viewModel.createYouTubePlaylistWithSongs(name, queueSongsToSave) { success, playlistId ->
                        if (success) {
                            com.codetrio.spatialflow.ui.SnackbarController.showMessage("Created YouTube playlist '$name'")
                        } else {
                            com.codetrio.spatialflow.ui.SnackbarController.showMessage("Failed to create YouTube playlist")
                        }
                    }
                }
                showCreateQueuePlaylistDialog = false
            },
            onDismiss = { showCreateQueuePlaylistDialog = false }
        )
    }

    if (showAddToPlaylistDialog) {
        com.codetrio.spatialflow.ui.dialogs.AddToPlaylistDialog(
            song = uiState.currentSong,
            localPlaylists = localPlaylists,
            onlinePlaylists = onlinePlaylists,
            isLoggedIn = isLoggedIn,
            onCreateNewLocal = {
                createIsOnline = false
                showCreatePlaylistDialog = true
                showAddToPlaylistDialog = false
            },
            onCreateNewOnline = {
                createIsOnline = true
                showCreatePlaylistDialog = true
                showAddToPlaylistDialog = false
            },
            onSelectLocalPlaylist = { playlist ->
                val currentSong = uiState.currentSong
                if (currentSong != null) {
                    viewModel.addSongToLocalPlaylist(playlist.id, currentSong)
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("Added to playlist: ${playlist.title}")
                }
                showAddToPlaylistDialog = false
            },
            onSelectOnlinePlaylist = { onlinePlaylist ->
                val currentSong = uiState.currentSong
                if (currentSong != null) {
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("Adding to YouTube Music...")
                    viewModel.addSongToYouTubePlaylist(onlinePlaylist.playlistId, currentSong) { success, msg ->
                        com.codetrio.spatialflow.ui.SnackbarController.showMessage(msg)
                    }
                }
                showAddToPlaylistDialog = false
            },
            onDismiss = { showAddToPlaylistDialog = false }
        )
    }

    if (showCreatePlaylistDialog) {
        com.codetrio.spatialflow.ui.dialogs.CreatePlaylistDialog(
            isOnline = createIsOnline,
            onConfirm = { name ->
                if (!createIsOnline) {
                    viewModel.createLocalPlaylist(name)
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("Created local playlist '$name'")
                } else {
                    com.codetrio.spatialflow.ui.SnackbarController.showMessage("Creating YouTube Music playlist...")
                    viewModel.createYouTubePlaylist(name, uiState.currentSong) { success, _ ->
                        if (success) {
                            com.codetrio.spatialflow.ui.SnackbarController.showMessage("Created YouTube playlist '$name'")
                        } else {
                            com.codetrio.spatialflow.ui.SnackbarController.showMessage("Failed to create YouTube playlist")
                        }
                    }
                }
                showCreatePlaylistDialog = false
                showAddToPlaylistDialog = true
            },
            onDismiss = {
                showCreatePlaylistDialog = false
                showAddToPlaylistDialog = true
            }
        )
    }

    FullPlayer(
        viewModel = viewModel,
        uiState = uiState,
        songList = songList,
        accentColor = accentColor,
        isLyricsModeEnabled = isLyricsModeEnabled,
        syncedLyrics = syncedLyrics,
        plainLyrics = plainLyrics,
        isLyricsLoading = isLyricsLoading,
        lyricsError = lyricsError,
        providerResults = providerResults,
        selectedProvider = selectedProvider,
        onProviderSelected = remember(viewModel) { { viewModel.selectLyricsProvider(it) } },
        currentPositionProvider = remember(viewModel) { { viewModel.currentPosition.value } },
        isAutoplayEnabled = isAutoplayEnabled,
        onAutoplayToggle = remember(viewModel) { { viewModel.setAutoplayEnabled(!viewModel.isAutoplayEnabled.value) } },
        onCollapse = onCollapse,
        onPlayPauseClick = remember(viewModel) {
            { if (viewModel.isPlaying.value) viewModel.pauseAudio() else viewModel.playAudio() }
        },
        onRetryClick = remember(viewModel) { { viewModel.retryPlayback() } },
        onPreviousClick = remember(viewModel) { { viewModel.playPreviousSong() } },
        onNextClick = remember(viewModel) { { viewModel.playNextSong(force = true, fromUser = true) } },
        onHapticChipClick = remember(viewModel, context, recordAudioLauncher) {
            {
                val enabling = !viewModel.isHapticsEnabled.value
                viewModel.setHapticsEnabled(enabling)
                if (enabling &&
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.RECORD_AUDIO
                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    recordAudioLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                }
            }
        },
        onLyricsModeChanged = remember(viewModel) { { enabled: Boolean -> viewModel.setLyricsModeEnabled(enabled) } },
        onFetchLyrics = remember(viewModel) { { viewModel.fetchLyricsForCurrentSong() } },
        onRetryLyrics = remember(viewModel) { { viewModel.retryLyrics() } },
        onSeekTo = remember(viewModel) { { position: Int -> viewModel.seekTo(position) } },
        onFavoriteClick = remember(viewModel) { { viewModel.toggleFavorite() } },
        onDislikeClick = remember(viewModel) { { viewModel.toggleDislike() } },
        onSaveClick = remember { { showAddToPlaylistDialog = true } },
        onSaveQueueClick = remember { { showSaveQueueDialog = true } },
        onClearUpcomingClick = remember(viewModel) {
            {
                viewModel.clearUpcomingQueue()
                com.codetrio.spatialflow.ui.SnackbarController.showMessage("Cleared upcoming queue")
            }
        },
        onClearAllClick = remember(viewModel) {
            {
                viewModel.clearAllExceptCurrent()
                com.codetrio.spatialflow.ui.SnackbarController.showMessage("Cleared queue except current track")
            }
        },
        onArtistClick = remember(activity, onCollapse) {
            { artistId: String?, artistName: String ->
                onCollapse()
                activity.showArtistPage(artistId, artistName)
            }
        },
        onAlbumClick = remember(activity, onCollapse, viewModel) {
            { albumId: String?, albumTitle: String ->
                onCollapse()
                val song = viewModel.currentSong.value
                activity.showAlbumPage(
                    albumId = albumId,
                    albumTitle = albumTitle,
                    artistName = song?.artist,
                    albumName = song?.albumName,
                    videoId = song?.videoId
                )
            }
        },
        dragModifier = dragModifier,
        lyricsArtworkAnim = lyricsArtworkAnim,
        isPreparingLyrics = isPreparingLyrics,
        allowCanvas = allowCanvas,
        allowRealtimeUpdates = allowRealtimeUpdates,
        modifier = modifier
    )
}

/**
 * Purely stateless UI representation of the Full Player.
 * Does not depend on ViewModels or Activities, ensuring great previewability and testability.
 */
@RequiresApi(Build.VERSION_CODES.Q)
@OptIn(
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3Api::class
)
@Composable
fun FullPlayer(
    viewModel: PlayerSharedViewModel,
    uiState: PlayerUiState,
    songList: List<SongItem>,
    accentColor: Color,
    isLyricsModeEnabled: Boolean,
    syncedLyrics: List<LyricLine>?,
    plainLyrics: String?,
    isLyricsLoading: Boolean,
    lyricsError: Throwable?,
    currentPositionProvider: () -> Int,
    onCollapse: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onRetryClick: () -> Unit = {},
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onHapticChipClick: () -> Unit,
    onLyricsModeChanged: (Boolean) -> Unit,
    onFetchLyrics: () -> Unit,
    onRetryLyrics: () -> Unit,
    onSeekTo: (Int) -> Unit,
    onFavoriteClick: () -> Unit,
    onDislikeClick: () -> Unit,
    onSaveClick: () -> Unit,
    onSaveQueueClick: () -> Unit = {},
    onClearUpcomingClick: () -> Unit = {},
    onClearAllClick: () -> Unit = {},
    providerResults: Map<String, LyricsResult>,
    selectedProvider: String?,
    onProviderSelected: (String) -> Unit,
    isAutoplayEnabled: Boolean,
    onAutoplayToggle: (Boolean) -> Unit,
    onArtistClick: (String?, String) -> Unit = { _, _ -> },
    onAlbumClick: (String?, String) -> Unit = { _, _ -> },
    dragModifier: Modifier = Modifier,
    lyricsArtworkAnim: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    isPreparingLyrics: Boolean = false,
    allowCanvas: Boolean = true,
    allowRealtimeUpdates: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val canvasArtwork by viewModel.canvasArtwork.collectAsStateWithLifecycle()
    val isForegroundCanvasReady by viewModel.isForegroundCanvasReady.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }
    val showAnimatedArt by prefs.observeKey("show_animated_art", true)
    val artworkDisplayStyle by prefs.observeKey("artwork_display_style", "canvas_only")
    val playerTheme by prefs.observeKey("player_theme", "fluid")
    val isStatic = playerTheme == "static"
    val isCanvasAllowed = remember(context) {
        com.codetrio.spatialflow.util.QualityModeSelector.isCanvasVideoAllowed(context)
    }
    val hasImmersiveArt = remember(
        artworkDisplayStyle,
        showAnimatedArt,
        isStatic,
        isCanvasAllowed,
        canvasArtwork,
        uiState.currentSong,
        isForegroundCanvasReady,
    ) {
        resolveArtworkPresentation(
            artworkDisplayStyle = artworkDisplayStyle,
            showAnimatedArt = showAnimatedArt,
            isStaticTheme = isStatic,
            isCanvasAllowed = isCanvasAllowed,
            canvasArtwork = canvasArtwork,
            hasSong = uiState.currentSong != null,
            isCanvasReady = isForegroundCanvasReady,
        ).hasImmersiveArt
    }

    val vibrant by PlayerPaletteState.animatedVibrantColor()
    val darkVibrant by PlayerPaletteState.animatedDarkVibrantColor()
    val darkMuted by PlayerPaletteState.animatedDarkMutedColor()
    val topRegionLuminance by PlayerPaletteState.animatedTopRegionLuminance()
    val topLeftLuminance by PlayerPaletteState.animatedTopLeftLuminance()
    val lowerRegionLuminance by PlayerPaletteState.animatedLowerRegionLuminance()
    val lowerRegionColor by PlayerPaletteState.animatedLowerRegionColor()

    val targetEffectiveAccent = remember(hasImmersiveArt, vibrant, accentColor) {
        if (hasImmersiveArt && vibrant != Color.Black) vibrant else accentColor
    }
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val effectiveAccent by animateColorAsState(
        targetValue = targetEffectiveAccent,
        animationSpec = effectsSpec,
        label = "fullPlayerAccent"
    )

    val targetPlayerBackgroundColor =
        remember(uiState.playerBackgroundColor, isStatic, vibrant, darkVibrant, darkMuted, hasImmersiveArt) {
            if (hasImmersiveArt && darkMuted != Color.Black) {
                darkMuted
            } else {
                resolvePlayerBackgroundColor(
                    storedBackgroundColor = uiState.playerBackgroundColor,
                    isStatic = isStatic,
                    vibrant = vibrant,
                    darkVibrant = darkVibrant,
                    darkMuted = darkMuted
                )
            }
        }
    val playerBackgroundColor by animateColorAsState(
        targetValue = targetPlayerBackgroundColor,
        animationSpec = effectsSpec,
        label = "fullPlayerBgColor"
    )

    val bgLuminance = remember(playerBackgroundColor) {
        androidx.core.graphics.ColorUtils.calculateLuminance(playerBackgroundColor.toArgb())
    }
    val (rawLyricsContentColor, rawLyricsSecondaryColor) = remember(bgLuminance) {
        resolveContentColors(bgLuminance)
    }
    val lyricsContentColor by animateColorAsState(
        targetValue = rawLyricsContentColor,
        animationSpec = effectsSpec,
        label = "fullPlayerLyricsContentColor"
    )
    val lyricsSecondaryColor by animateColorAsState(
        targetValue = rawLyricsSecondaryColor,
        animationSpec = effectsSpec,
        label = "fullPlayerLyricsSecondaryColor"
    )
    val rawLyricsAccentColor = remember(effectiveAccent, bgLuminance) {
        resolveDynamicAccentColor(effectiveAccent, bgLuminance > 0.45)
    }
    val lyricsAccentColor by animateColorAsState(
        targetValue = rawLyricsAccentColor,
        animationSpec = effectsSpec,
        label = "fullPlayerLyricsAccentColor"
    )

    val targetTokens = remember(
        playerBackgroundColor,
        effectiveAccent,
        hasImmersiveArt,
        isStatic,
        topRegionLuminance,
        topLeftLuminance,
        lowerRegionLuminance,
        lowerRegionColor
    ) {
        resolvePlayerComponentColors(
            playerBackgroundColor = playerBackgroundColor,
            effectiveAccent = effectiveAccent,
            hasImmersiveArt = hasImmersiveArt,
            topRegionLuminance = topRegionLuminance,
            topLeftLuminance = topLeftLuminance,
            lowerRegionLuminance = lowerRegionLuminance,
            isStaticTheme = isStatic,
            lowerRegionColor = lowerRegionColor
        )
    }

    val headerContentColor by animateColorAsState(
        targetValue = targetTokens.headerContentColor,
        animationSpec = effectsSpec,
        label = "fullPlayerHeaderContentColor"
    )
    val headerSecondaryColor by animateColorAsState(
        targetValue = targetTokens.headerSecondaryColor,
        animationSpec = effectsSpec,
        label = "fullPlayerHeaderSecondaryColor"
    )
    val headerSurfaceColor by animateColorAsState(
        targetValue = targetTokens.headerSurfaceColor,
        animationSpec = effectsSpec,
        label = "fullPlayerHeaderSurfaceColor"
    )
    val landscapeLeftContentColor by animateColorAsState(
        targetValue = targetTokens.landscapeLeftContentColor,
        animationSpec = effectsSpec,
        label = "fullPlayerLandscapeLeftContentColor"
    )
    val landscapeLeftSurfaceColor by animateColorAsState(
        targetValue = targetTokens.landscapeLeftSurfaceColor,
        animationSpec = effectsSpec,
        label = "fullPlayerLandscapeLeftSurfaceColor"
    )
    val contentColor by animateColorAsState(
        targetValue = targetTokens.bodyContentColor,
        animationSpec = effectsSpec,
        label = "fullPlayerContentColor"
    )
    val contentSecondary by animateColorAsState(
        targetValue = targetTokens.bodySecondaryColor,
        animationSpec = effectsSpec,
        label = "fullPlayerContentSecondary"
    )
    val dynamicAccentColor by animateColorAsState(
        targetValue = targetTokens.dynamicAccentColor,
        animationSpec = effectsSpec,
        label = "fullPlayerDynamicAccentColor"
    )
    val controlContainerColor by animateColorAsState(
        targetValue = targetTokens.controlContainerColor,
        animationSpec = effectsSpec,
        label = "fullPlayerControlContainerColor"
    )
    val activeChipContainerColor by animateColorAsState(
        targetValue = targetTokens.activeChipContainerColor,
        animationSpec = effectsSpec,
        label = "fullPlayerActiveChipContainerColor"
    )
    val activeChipContentColor by animateColorAsState(
        targetValue = targetTokens.activeChipContentColor,
        animationSpec = effectsSpec,
        label = "fullPlayerActiveChipContentColor"
    )
    val formatPillContainerColor by animateColorAsState(
        targetValue = targetTokens.formatPillContainerColor,
        animationSpec = effectsSpec,
        label = "fullPlayerFormatPillContainerColor"
    )

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val hasLyrics = !syncedLyrics.isNullOrEmpty() || !plainLyrics.isNullOrBlank()
    val isVideoModeEnabled by viewModel.isVideoModeEnabled.collectAsStateWithLifecycle()
    val castState by com.codetrio.spatialflow.service.cast.CastManager.liveState.collectAsStateWithLifecycle()
    val isCastingVideoToTv = castState.isConnected &&
        castState.hasVideoOutCapability &&
        isVideoModeEnabled &&
        (uiState.currentSong?.hasRealVideo == true)

    // Sliding Queue Drawer State
    val isQueueExpanded by viewModel.isQueueExpanded.collectAsStateWithLifecycle()
    val isShuffleEnabled by viewModel.isShuffleEnabled.collectAsStateWithLifecycle()
    val repeatMode by viewModel.repeatMode.collectAsStateWithLifecycle()
    val currentSongIndex by viewModel.currentSongIndex.collectAsStateWithLifecycle()
    val queuePeekOffset = remember { mutableStateOf(0f) }
    val animatedPeekOffset = animateFloatAsState(
        targetValue = if (isQueueExpanded) 0f else queuePeekOffset.value,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "queuePeekAnimation"
    )
    LaunchedEffect(isQueueExpanded) {
        if (!isQueueExpanded) {
            queuePeekOffset.value = 0f
            viewModel.setQueuePeeking(false)
        }
    }
    val queueOpenFraction by animateFloatAsState(
        targetValue = if (isQueueExpanded) 1f else (queuePeekOffset.value / 300f).coerceIn(0f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "queueOpenFraction"
    )
    val queuePeekOffsetProvider = remember(queuePeekOffset, animatedPeekOffset) {
        { animatedPeekOffset.value }
    }

    // Unify BackHandler to collapse the sliding Queue drawer first
    BackHandler(enabled = isLyricsModeEnabled || isQueueExpanded) {
        if (isLyricsModeEnabled) {
            onLyricsModeChanged(false)
        } else if (isQueueExpanded) {
            viewModel.setQueueExpanded(false)
        }
    }

    // Sleep Timer & Bottom Sheets State
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showPlayerOptionsSheet by remember { mutableStateOf(false) }
    var showCastBottomSheet by remember { mutableStateOf(false) }
    var showLyricsOptionsSheet by remember { mutableStateOf(false) }
    var syncOffsetMs by remember { mutableStateOf(0L) }
    var selectedLyricForShare by remember { mutableStateOf<LyricLine?>(null) }
    var flightSourceForShare by remember { mutableStateOf<ShareFlightSource?>(null) }
    val sleepTimerMode by viewModel.sleepTimerMode.collectAsStateWithLifecycle()
    val sleepTimerEndTime by viewModel.sleepTimerEndTime.collectAsStateWithLifecycle()

    val onShowPlayerOptions = remember { { showPlayerOptionsSheet = true } }
    val onShowLyricsOptions = remember { { showLyricsOptionsSheet = true } }
    val onLineLongClick = remember { { line: LyricLine -> selectedLyricForShare = line } }
    val onShareLine = remember { { line: LyricLine, source: ShareFlightSource? ->
        selectedLyricForShare = line
        flightSourceForShare = source
    } }
    val onQueueExpandedChange = remember(viewModel) { { expanded: Boolean -> viewModel.setQueueExpanded(expanded) } }
    val onReorderQueue = remember(viewModel) { { from: Int, to: Int -> viewModel.reorderQueue(from, to) } }
    val onPlaySongAtIndex = remember(viewModel) { { index: Int -> viewModel.playSongAtIndex(index) } }
    val onRemoveSongAtIndex = remember(viewModel) { { index: Int -> viewModel.removeSongAtIndex(index) } }
    val onToggleShuffle = remember(viewModel) { { viewModel.toggleShuffle() } }
    val onToggleLoopMode = remember(viewModel) { { viewModel.toggleLoopMode() } }
    val onShowSleepTimerDialog = remember { { showSleepTimerDialog = true } }

    val lyricsProgressAnim = lyricsArtworkAnim

    val effectivePositionProvider = remember(currentPositionProvider, syncOffsetMs) {
        { (currentPositionProvider() + syncOffsetMs).toInt().coerceAtLeast(0) }
    }

    val liveVideoPositionProvider = remember(viewModel) {
        { viewModel.getLivePositionMs().toInt() }
    }

    val artworkKey =
        remember(uiState.currentSong?.id, uiState.currentSong?.thumbnailUrl, uiState.currentSong?.videoId) {
            uiState.currentSong?.let { song ->
                song.getAlbumArtUri()?.toString()
                    ?: song.thumbnailUrl
                    ?: song.videoId?.let { "yt_$it" }
            }
        }

    PlayerPaletteEffect(
        artworkKey = artworkKey,
        currentSong = uiState.currentSong,
        canvasArtwork = canvasArtwork,
        context = context
    )

    val metrics = computeScreenMetrics()
    val twoPane = metrics.isLandscape
    val albumArtSize = metrics.albumArtSize

    val playerBackdrop = rememberThrottledBackdrop(Color.Transparent)
    val playerHazeState = remember { HazeState() }

    val density = LocalDensity.current
    var playerRootTopY by remember { mutableFloatStateOf(0f) }
    var titleTopInRootY by remember { mutableStateOf<Float?>(null) }
    val sharpStageHeight: Dp? = remember(titleTopInRootY, playerRootTopY, density) {
        titleTopInRootY?.let { top ->
            with(density) { (top - playerRootTopY).coerceAtLeast(0f).toDp() }
        }
    }

    AppleMusicBackground(
        song = uiState.currentSong,
        canvasArtwork = canvasArtwork,
        isPlaying = uiState.isPlaying && allowCanvas,
        isLyricsModeEnabled = isLyricsModeEnabled,
        isVideoModeEnabled = isVideoModeEnabled && !isCastingVideoToTv,
        isQueueExpanded = isQueueExpanded,
        allowCanvas = allowCanvas,
        allowImmersiveForeground = !isQueueExpanded && (queuePeekOffset.value < 10f),
        backdrop = playerBackdrop,
        hazeState = playerHazeState,
        stageHeight = sharpStageHeight,
        onCanvasPlaybackReadyChanged = viewModel::setForegroundCanvasReady,
        modifier = modifier
            .fillMaxSize()
            .onPlaced { coords ->
                if (allowRealtimeUpdates) {
                    val y = coords.positionInRoot().y
                    if (abs(y - playerRootTopY) > 1f) {
                        playerRootTopY = y
                    }
                }
            }
            .then(if (isQueueExpanded || isLyricsModeEnabled) Modifier else dragModifier)
            .pointerInput(isQueueExpanded, isLyricsModeEnabled) {
                if (isQueueExpanded || isLyricsModeEnabled) {
                    return@pointerInput
                }
                val queueDragActivationThresholdPx = 18.dp.toPx()
                val minFlingTravelPx = 32.dp.toPx()
                val dragThresholdPx = 48.dp.toPx()
                val quickFlickVelocityThreshold = -520f
                val queueGestureBottomExclusionPx = 220.dp.toPx()

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val bottomGestureBoundaryY =
                        (size.height.toFloat() - queueGestureBottomExclusionPx).coerceAtLeast(0f)
                    if (down.position.y >= bottomGestureBoundaryY) {
                        // Let transport controls, seekbar, and bottom controls handle all touches cleanly
                        return@awaitEachGesture
                    }

                    var dragConsumedByQueue = false
                    val velocityTracker = VelocityTracker()
                    var totalDrag = 0f
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    drag(down.id) { change ->
                        val dragAmount = change.positionChange().y
                        totalDrag += dragAmount
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val isDraggingUp = totalDrag < -queueDragActivationThresholdPx

                        if (isDraggingUp && !dragConsumedByQueue) {
                            dragConsumedByQueue = true
                            viewModel.setQueuePeeking(true)
                        }

                        if (dragConsumedByQueue) {
                            change.consume()
                            val targetPeekOffset = (-totalDrag).coerceAtLeast(0f).coerceAtMost(300f)
                            queuePeekOffset.value = targetPeekOffset
                        }
                    }

                    val velocity = velocityTracker.calculateVelocity().y
                    val isFastUpward = velocity < quickFlickVelocityThreshold
                    val hasMeaningfulUpwardTravel = totalDrag < -minFlingTravelPx
                    val hasQuickUpwardTravel = totalDrag < -(minFlingTravelPx * 0.35f)
                    val shouldExpandFromQuickFling =
                        isFastUpward && (hasMeaningfulUpwardTravel || hasQuickUpwardTravel)
                    val shouldExpand = shouldExpandFromQuickFling || (totalDrag < -dragThresholdPx)

                    if (shouldExpand) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.setQueueExpanded(true)
                        viewModel.setQueuePeeking(false)
                    } else if (queuePeekOffset.value > 0f) {
                        queuePeekOffset.value = 0f
                        viewModel.setQueuePeeking(false)
                    } else {
                        viewModel.setQueuePeeking(false)
                    }
                }
            }
    ) {

        CompositionLocalProvider(LocalScreenMetrics provides metrics) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                val dimens = com.codetrio.spatialflow.ui.theme.LocalDimens.current

            // Standard vs lyrics cross-fade drivers (shared by both layouts).
            // Animation progress is consumed purely in graphicsLayer draw-phase to eliminate per-frame recomposition lag.
            val isLyricsAnimRunning = lyricsProgressAnim.isRunning
            val showStandardContent = !isLyricsModeEnabled || isLyricsAnimRunning
            val showLyricsContent = isLyricsModeEnabled || isPreparingLyrics || isLyricsAnimRunning

            // --- Apple Music-style lyrics controls auto hide & show ---
            var controlsRevealToken by remember { mutableIntStateOf(0) }
            var controlsHiddenByTimeout by remember { mutableStateOf(false) }

            val pokeLyricsControls: () -> Unit = remember { { controlsRevealToken++ } }

            // 3-second auto-hide countdown; cancels and restarts every time controlsRevealToken updates
            LaunchedEffect(uiState.currentSong?.id, isLyricsModeEnabled, controlsRevealToken) {
                controlsHiddenByTimeout = false
                if (!isLyricsModeEnabled) return@LaunchedEffect
                delay(3000L)
                controlsHiddenByTimeout = true
            }

            val controlsVisible = !isLyricsModeEnabled || !controlsHiddenByTimeout

            val controlsFadeDurationMs = 260
            val controlsFadeInSpec = remember { tween<Float>(durationMillis = controlsFadeDurationMs, easing = FastOutSlowInEasing) }
            val controlsFadeOutSpec = remember { tween<Float>(durationMillis = controlsFadeDurationMs, easing = FastOutSlowInEasing) }
            val controlsExpandSpec = remember { tween<IntSize>(durationMillis = controlsFadeDurationMs, easing = FastOutSlowInEasing) }
            val controlsShrinkSpec = remember { tween<IntSize>(durationMillis = controlsFadeDurationMs, easing = FastOutSlowInEasing) }

            val lyricsScrollConnection = remember(isLyricsModeEnabled) {
                var lastScrollPokeMs = 0L
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        // Only trigger on explicit user touch scroll gestures; song auto-advancing line by line does NOT trigger this
                        if (isLyricsModeEnabled && source == NestedScrollSource.UserInput && abs(available.y) > 0.5f) {
                            val now = System.currentTimeMillis()
                            if (now - lastScrollPokeMs > 80L) {
                                lastScrollPokeMs = now
                                pokeLyricsControls()
                            }
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (isLyricsModeEnabled) {
                            pokeLyricsControls()
                        }
                        return super.onPostFling(consumed, available)
                    }
                }
            }

            // Bottom transport controls (seek bar + prev / play-pause / next). Defined once and
            // placed per layout: under the right (metadata) pane in two-pane, full width in portrait.
            val transportControls: @Composable () -> Unit = {
                val errMsg = uiState.playbackError
                if (!errMsg.isNullOrBlank() && !uiState.isProcessing && !uiState.isPlaying) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = metrics.marginHorizontal, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    pokeLyricsControls()
                                    onRetryClick()
                                },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier.heightIn(min = 48.dp),
                                shapes = ExpressiveButtonTokens.shapes()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                }
                PlayerTransportControls(
                    currentPositionProvider = currentPositionProvider,
                    duration = uiState.duration,
                    isPlaying = uiState.isPlaying,
                    isProcessing = uiState.isProcessing,
                    playbackFormat = uiState.playbackFormat,
                    contentColor = contentColor,
                    contentSecondary = contentSecondary,
                    dynamicAccentColor = dynamicAccentColor,
                    isDark = !targetTokens.isBodyLightBackdrop,
                    metrics = metrics,
                    onSeekTo = { pos ->
                        pokeLyricsControls()
                        onSeekTo(pos)
                    },
                    onPreviousClick = {
                        pokeLyricsControls()
                        onPreviousClick()
                    },
                    onPlayPauseClick = {
                        pokeLyricsControls()
                        onPlayPauseClick()
                    },
                    onNextClick = {
                        pokeLyricsControls()
                        onNextClick()
                    },
                    currentPositionFlow = viewModel.currentPosition,
                    allowRealtimeUpdates = allowRealtimeUpdates,
                    controlContainerColor = controlContainerColor,
                    controlBorderColor = targetTokens.controlBorderColor,
                    playButtonContentColorOverride = targetTokens.playButtonContentColor,
                    seekbarActiveTrackColor = targetTokens.seekbarActiveTrackColor,
                    seekbarInactiveTrackColor = targetTokens.seekbarInactiveTrackColor,
                    seekbarThumbColor = targetTokens.seekbarThumbColor,
                    formatPillContainerColor = formatPillContainerColor,
                    formatPillContentColor = targetTokens.formatPillContentColor
                )
            }

            val songInfo: @Composable () -> Unit = {
                PlayerSongInfo(
                    currentSong = uiState.currentSong,
                    contentColor = contentColor,
                    metrics = metrics,
                    onAlbumClick = onAlbumClick,
                    onArtistClick = onArtistClick
                )
            }

            val pillGroup: @Composable () -> Unit = {
                PlayerPillGroup(
                    currentSong = uiState.currentSong,
                    isCurrentSongFavorite = uiState.isCurrentSongFavorite,
                    isCurrentSongDisliked = uiState.isCurrentSongDisliked,
                    likesCount = uiState.likesCount,
                    isHapticsEnabled = uiState.isHapticsEnabled,
                    isLyricsModeEnabled = isLyricsModeEnabled,
                    hasLyrics = hasLyrics,
                    isLyricsLoading = isLyricsLoading,
                    isCurrentSongDownloaded = uiState.isCurrentSongDownloaded,
                    currentSongDownloadProgress = uiState.currentSongDownloadProgress,
                    contentColor = contentColor,
                    dynamicAccentColor = dynamicAccentColor,
                    isDark = !targetTokens.isBodyLightBackdrop,
                    onFavoriteClick = onFavoriteClick,
                    onDislikeClick = onDislikeClick,
                    onHapticChipClick = onHapticChipClick,
                    onLyricsModeChanged = onLyricsModeChanged,
                    onFetchLyrics = onFetchLyrics,
                    onSaveClick = onSaveClick,
                    onDownloadClick = {},
                    chipSpacing = metrics.chipSpacing,
                    controlContainerColor = controlContainerColor,
                    controlBorderColor = targetTokens.controlBorderColor,
                    activeChipContainerColor = activeChipContainerColor,
                    activeChipContentColor = activeChipContentColor
                )
            }

            val metadataChips: @Composable () -> Unit = {
                PlayerMetadataChips(
                    currentSong = uiState.currentSong,
                    isCurrentSongFavorite = uiState.isCurrentSongFavorite,
                    isCurrentSongDisliked = uiState.isCurrentSongDisliked,
                    likesCount = uiState.likesCount,
                    isHapticsEnabled = uiState.isHapticsEnabled,
                    isLyricsModeEnabled = isLyricsModeEnabled,
                    hasLyrics = hasLyrics,
                    isLyricsLoading = isLyricsLoading,
                    isCurrentSongDownloaded = uiState.isCurrentSongDownloaded,
                    currentSongDownloadProgress = uiState.currentSongDownloadProgress,
                    contentColor = contentColor,
                    dynamicAccentColor = dynamicAccentColor,
                    isDark = !targetTokens.isBodyLightBackdrop,
                    metrics = metrics,
                    onFavoriteClick = onFavoriteClick,
                    onDislikeClick = onDislikeClick,
                    onHapticChipClick = onHapticChipClick,
                    onLyricsModeChanged = onLyricsModeChanged,
                    onFetchLyrics = onFetchLyrics,
                    onSaveClick = onSaveClick,
                    onDownloadClick = {},
                    onAlbumClick = onAlbumClick,
                    onArtistClick = onArtistClick,
                    controlContainerColor = controlContainerColor,
                    controlBorderColor = targetTokens.controlBorderColor,
                    activeChipContainerColor = activeChipContainerColor,
                    activeChipContentColor = activeChipContentColor,
                    modifier = Modifier.onPlaced { coords ->
                        titleTopInRootY = coords.positionInRoot().y
                    }
                )
            }

            val lyricsView: @Composable () -> Unit = {
                PlayerLyricsView(
                    syncedLyrics = syncedLyrics,
                    plainLyrics = plainLyrics,
                    isLyricsLoading = isLyricsLoading,
                    lyricsError = lyricsError,
                    providerResults = providerResults,
                    selectedProvider = selectedProvider,
                    currentSong = uiState.currentSong,
                    contentColor = lyricsContentColor,
                    dynamicAccentColor = lyricsAccentColor,
                    isPlaying = uiState.isPlaying,
                    effectivePositionProvider = effectivePositionProvider,
                    onSeekTo = onSeekTo,
                    onRetryLyrics = onRetryLyrics,
                    onFetchLyrics = onFetchLyrics,
                    onLineLongClick = onLineLongClick,
                    onShareLine = onShareLine,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Fades the standard (metadata) content out and up as lyrics take over.
            val standardFade: Modifier = Modifier.graphicsLayer {
                val progress = lyricsProgressAnim.value
                alpha = (1f - progress).coerceIn(0f, 1f)
                translationY = -24.dp.toPx() * progress
                scaleX = 1f - 0.04f * progress
                scaleY = 1f - 0.04f * progress
            }
            // Fades the lyrics content in and up from below.
            val lyricsFade: Modifier = Modifier.graphicsLayer {
                val progress = lyricsProgressAnim.value
                alpha = progress.coerceIn(0f, 1f)
                translationY = 24.dp.toPx() * (1f - progress)
                scaleX = 0.96f + 0.04f * progress
                scaleY = 0.96f + 0.04f * progress
            }

            // ── Primary Controls Surface (Fades smoothly out on queue open to eliminate text bleed) ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (isQueueExpanded) 0f else (1f - queueOpenFraction).coerceIn(0f, 1f)
                    }
            ) {
                if (twoPane) {
                // TWO-PANE (landscape / tablet): Header removed so player covers the entire area.
                // Album art lives in the LEFT pane and STAYS there even in lyrics mode.
                // The RIGHT pane cross-fades metadata <-> lyrics on top, with transport controls pinned below.
                // Minimize player button and 3-dots options button float at the top corners without the "NOW PLAYING" header.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .stableStatusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = dimens.screenMargin, vertical = dimens.smallPadding)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // LEFT: artwork stage (SpatialVideoPlayer if video mode active, else placeholder)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            val hasVideo = uiState.currentSong?.hasRealVideo == true
                            PlayerVideoOrCastStage(
                                song = uiState.currentSong,
                                isVideoModeEnabled = isVideoModeEnabled,
                                hasVideo = hasVideo,
                                isCastingVideoToTv = isCastingVideoToTv,
                                castDeviceName = castState.connectedDeviceName,
                                isPlaying = uiState.isPlaying && allowCanvas,
                                isVisible = allowCanvas,
                                liveVideoPositionProvider = liveVideoPositionProvider,
                                durationMs = uiState.duration,
                                onSeekTo = onSeekTo,
                                onNextClick = onNextClick,
                                onPreviousClick = onPreviousClick,
                                onPlayPauseClick = onPlayPauseClick,
                                playerBackdrop = playerBackdrop,
                                playerHazeState = playerHazeState,
                                artworkDisplayStyle = artworkDisplayStyle,
                                playerTheme = playerTheme,
                                syncedLyrics = syncedLyrics,
                                plainLyrics = plainLyrics,
                                providerResults = providerResults,
                                selectedProvider = selectedProvider,
                                onProviderSelected = onProviderSelected,
                                onOpenCastSheet = { showCastBottomSheet = true },
                                placeholderSize = albumArtSize,
                                videoModifier = Modifier
                                    .widthIn(max = albumArtSize)
                                    .heightIn(max = albumArtSize)
                            )
                        }

                        // RIGHT: metadata/lyrics area (weight) + controls (wrap) below it.
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                if (showStandardContent) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(standardFade),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            songInfo()
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                    }
                                }
                                if (showLyricsContent) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(lyricsFade)
                                            .nestedScroll(lyricsScrollConnection)
                                            .pointerInput(Unit) {
                                                detectTapGestures(
                                                    onTap = { pokeLyricsControls() }
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        lyricsView()
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = controlsVisible,
                                enter = fadeIn(animationSpec = controlsFadeInSpec) + expandVertically(
                                    animationSpec = controlsExpandSpec,
                                    expandFrom = Alignment.Bottom
                                ),
                                exit = fadeOut(animationSpec = controlsFadeOutSpec) + shrinkVertically(
                                    animationSpec = controlsShrinkSpec,
                                    shrinkTowards = Alignment.Bottom
                                ),
                                label = "lyrics-playback-controls-landscape"
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // In landscape, pill group is ALWAYS on top of the seekbar (just like Portrait)
                                    pillGroup()

                                    transportControls()

                                    AudioOutputIndicator(
                                        contentColor = contentColor,
                                        highlightColor = targetTokens.audioOutputHighlightColor,
                                        secondaryColor = contentSecondary,
                                        onOpenCastSheet = { showCastBottomSheet = true },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 2.dp, bottom = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Floating top controls with Liquid Glass adapted independently per edge luminance
                    val leftCornerButtonConfig = remember(
                        landscapeLeftContentColor,
                        landscapeLeftSurfaceColor,
                        targetTokens.landscapeLeftBorderStartColor,
                        targetTokens.landscapeLeftBorderEndColor
                    ) {
                        LiquidGlassConfig(
                            blurRadius = 16.dp,
                            glassBodyColor = landscapeLeftSurfaceColor,
                            tintColor = if (landscapeLeftContentColor == Color.White) {
                                Color.White.copy(alpha = 0.10f)
                            } else {
                                Color.Black.copy(alpha = 0.08f)
                            },
                            contentColor = landscapeLeftContentColor,
                            shape = CircleShape,
                            borderWidth = 0.dp,
                            borderBrush = null
                        )
                    }
                    val rightCornerButtonConfig = remember(
                        headerContentColor,
                        headerSurfaceColor,
                        targetTokens.headerTintColor,
                        targetTokens.headerBorderStartColor,
                        targetTokens.headerBorderEndColor
                    ) {
                        LiquidGlassConfig(
                            blurRadius = 16.dp,
                            glassBodyColor = headerSurfaceColor,
                            tintColor = targetTokens.headerTintColor,
                            contentColor = headerContentColor,
                            shape = CircleShape,
                            borderWidth = 0.dp,
                            borderBrush = null
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassActionButton(
                            onClick = onCollapse,
                            icon = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Collapse Player",
                            size = 42.dp,
                            iconSize = 24.dp,
                            hazeState = playerHazeState,
                            backdrop = playerBackdrop,
                            config = leftCornerButtonConfig
                        )

                        LiquidGlassActionButton(
                            onClick = {
                                if (isLyricsModeEnabled) onShowLyricsOptions() else onShowPlayerOptions()
                            },
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = if (isLyricsModeEnabled) "Lyrics Options" else "Player Options",
                            size = 42.dp,
                            iconSize = 22.dp,
                            hazeState = playerHazeState,
                            backdrop = playerBackdrop,
                            config = rightCornerButtonConfig
                        )
                    }
                }
            } else {
                // PORTRAIT: single column with PlayerHeaderBar ("NOW PLAYING", minimize, 3 dots),
                // artwork + metadata, with lyrics overlaying the full area; controls pinned below.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .stableStatusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = dimens.screenMargin, vertical = dimens.smallPadding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(if (metrics.isHeightConstrained) 6.dp else 16.dp))

                    PlayerHeaderBar(
                        isLyricsModeEnabled = isLyricsModeEnabled,
                        hasImmersiveArt = hasImmersiveArt,
                        currentSong = uiState.currentSong,
                        lyricsProgressAnim = lyricsProgressAnim,
                        contentColor = if (isLyricsModeEnabled) lyricsContentColor else headerContentColor,
                        contentSecondary = if (isLyricsModeEnabled) lyricsSecondaryColor else headerSecondaryColor,
                        onCollapse = onCollapse,
                        onLyricsModeChanged = onLyricsModeChanged,
                        onShowPlayerOptions = onShowPlayerOptions,
                        onShowLyricsOptions = onShowLyricsOptions,
                        isVideoModeEnabled = isVideoModeEnabled,
                        onVideoModeChanged = { enabled -> viewModel.setVideoModeEnabled(enabled) },
                        backdrop = playerBackdrop,
                        hazeState = playerHazeState,
                        surfaceColor = headerSurfaceColor,
                        tintColor = targetTokens.headerTintColor,
                        borderStartColor = targetTokens.headerBorderStartColor,
                        borderEndColor = targetTokens.headerBorderEndColor
                    )

                    val hasVideo = uiState.currentSong?.hasRealVideo == true
                    val showAnimatedVideoStage = isVideoModeEnabled && hasVideo && !isCastingVideoToTv && uiState.currentSong != null

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (showStandardContent) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(standardFade),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Spacer(modifier = Modifier.weight(1f))

                                    PlayerVideoOrCastStage(
                                        song = uiState.currentSong,
                                        isVideoModeEnabled = if (showAnimatedVideoStage) false else isVideoModeEnabled,
                                        hasVideo = hasVideo,
                                        isCastingVideoToTv = isCastingVideoToTv,
                                        castDeviceName = castState.connectedDeviceName,
                                        isPlaying = uiState.isPlaying,
                                        liveVideoPositionProvider = liveVideoPositionProvider,
                                        durationMs = uiState.duration,
                                        onSeekTo = onSeekTo,
                                        onNextClick = onNextClick,
                                        onPreviousClick = onPreviousClick,
                                        onPlayPauseClick = onPlayPauseClick,
                                        playerBackdrop = playerBackdrop,
                                        playerHazeState = playerHazeState,
                                        artworkDisplayStyle = artworkDisplayStyle,
                                        playerTheme = playerTheme,
                                        syncedLyrics = syncedLyrics,
                                        plainLyrics = plainLyrics,
                                        providerResults = providerResults,
                                        selectedProvider = selectedProvider,
                                        onProviderSelected = onProviderSelected,
                                        onOpenCastSheet = { showCastBottomSheet = true },
                                        placeholderSize = albumArtSize,
                                        videoModifier = Modifier.fillMaxSize()
                                    )

                                    Spacer(modifier = Modifier.height(16.dp))

                                    metadataChips()
                                }
                            }
                        }

                        if (showLyricsContent) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .layout { measurable, constraints ->
                                        val topPad = if (showAnimatedVideoStage) {
                                            val cinemaH = ((constraints.maxWidth * 9f / 16f).toInt())
                                                .coerceAtMost((constraints.maxHeight * 0.36f).toInt())
                                            cinemaH + 4.dp.roundToPx()
                                        } else 0
                                        val availH = (constraints.maxHeight - topPad).coerceAtLeast(0)
                                        val placeable = measurable.measure(
                                            constraints.copy(minHeight = 0, maxHeight = availH)
                                        )
                                        layout(constraints.maxWidth, constraints.maxHeight) {
                                            placeable.placeRelative(0, topPad)
                                        }
                                    }
                                    .then(lyricsFade)
                                    .nestedScroll(lyricsScrollConnection)
                                    .pointerInput(Unit) {
                                        detectTapGestures(
                                            onTap = { pokeLyricsControls() }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                lyricsView()
                            }
                        }

                        if (showAnimatedVideoStage) {
                            val activeSong = uiState.currentSong
                            if (activeSong != null) {
                                key(activeSong.id) {
                                    SpatialVideoPlayer(
                                        song = activeSong,
                                        isPlaying = uiState.isPlaying && allowCanvas,
                                        currentPositionProvider = liveVideoPositionProvider,
                                        durationMs = uiState.duration,
                                        onSeekTo = onSeekTo,
                                        onNext = onNextClick,
                                        onPrevious = onPreviousClick,
                                        onTogglePlay = onPlayPauseClick,
                                        backdrop = playerBackdrop,
                                        hazeState = playerHazeState,
                                        artworkDisplayStyle = artworkDisplayStyle,
                                        playerTheme = playerTheme,
                                        lyrics = syncedLyrics,
                                        plainLyrics = plainLyrics,
                                        providerResults = providerResults,
                                        availableLyricsProviders = providerResults.keys.toList(),
                                        selectedLyricsProvider = selectedProvider,
                                        onSelectLyricsProvider = onProviderSelected,
                                        isVisible = allowCanvas,
                                        modifier = Modifier
                                            .zIndex(2f)
                                            .layout { measurable, constraints ->
                                                val t = lyricsProgressAnim.value.coerceIn(0f, 1f)
                                                val containerW = constraints.maxWidth
                                                val containerH = constraints.maxHeight
                                                val artPx = albumArtSize.roundToPx()
                                                val cinemaH = ((containerW * 9f / 16f).toInt())
                                                    .coerceAtMost((containerH * 0.36f).toInt())
                                                val w = androidx.compose.ui.util.lerp(artPx, containerW, t)
                                                val h = androidx.compose.ui.util.lerp(artPx, cinemaH, t)
                                                val standardContentH = (containerH - 124.dp.roundToPx()).coerceAtLeast(artPx)
                                                val startY = ((standardContentH - artPx) / 2).coerceAtLeast(0)
                                                val y = androidx.compose.ui.util.lerp(startY, 0, t)
                                                val placeable = measurable.measure(
                                                    androidx.compose.ui.unit.Constraints(
                                                        minWidth = 0,
                                                        maxWidth = w,
                                                        minHeight = 0,
                                                        maxHeight = h
                                                    )
                                                )
                                                val placedX = (containerW - placeable.width) / 2
                                                val placedY = y + (h - placeable.height) / 2
                                                layout(containerW, containerH) {
                                                    placeable.placeRelative(placedX, placedY)
                                                }
                                            }
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = controlsVisible,
                        enter = fadeIn(animationSpec = controlsFadeInSpec) + expandVertically(
                            animationSpec = controlsExpandSpec,
                            expandFrom = Alignment.Bottom
                        ),
                        exit = fadeOut(animationSpec = controlsFadeOutSpec) + shrinkVertically(
                            animationSpec = controlsShrinkSpec,
                            shrinkTowards = Alignment.Bottom
                        ),
                        label = "lyrics-playback-controls"
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            transportControls()

                            AudioOutputIndicator(
                                contentColor = contentColor,
                                highlightColor = targetTokens.audioOutputHighlightColor,
                                secondaryColor = contentSecondary,
                                onOpenCastSheet = { showCastBottomSheet = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 8.dp)
                            )

                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
            }
            }

            // --- CUSTOM EMBEDDED SLIDING PLAY QUEUE ---
            if (!isLyricsModeEnabled) {
                SlidingQueueDrawer(
                    modifier = Modifier.zIndex(5f),
                    isQueueExpanded = isQueueExpanded,
                    onQueueExpandedChange = onQueueExpandedChange,
                    songList = songList,
                    currentSongIndex = currentSongIndex,
                    isShuffleEnabled = isShuffleEnabled,
                    repeatMode = repeatMode,
                    sleepTimerMode = sleepTimerMode,
                    onReorderQueue = onReorderQueue,
                    onPlaySongAtIndex = onPlaySongAtIndex,
                    onRemoveSongAtIndex = onRemoveSongAtIndex,
                    onToggleShuffle = onToggleShuffle,
                    onToggleLoopMode = onToggleLoopMode,
                    onShowSleepTimerDialog = onShowSleepTimerDialog,
                    playerBackgroundColor = playerBackgroundColor.toArgb(),
                    dynamicAccentColor = dynamicAccentColor,
                    isDark = isDark,
                    isAutoplayEnabled = isAutoplayEnabled,
                    onAutoplayToggle = onAutoplayToggle,
                    queueTitle = viewModel.currentQueue?.currentTitle,
                    onSaveQueueClick = onSaveQueueClick,
                    onClearUpcomingClick = onClearUpcomingClick,
                    onClearAllClick = onClearAllClick,
                    peekOffsetPxProvider = queuePeekOffsetProvider,
                    backdrop = null,
                    hazeState = playerHazeState
                )
            }

            // --- Lyrics Options Bottom Sheet ---
            if (showLyricsOptionsSheet) {
                val lyricsSheetState =
                    androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
                androidx.compose.material3.ModalBottomSheet(
                    onDismissRequest = { showLyricsOptionsSheet = false },
                    sheetState = lyricsSheetState,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() },
                    scrimColor = Color.Black.copy(alpha = 0.3f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 12.dp)
                    ) {
                        UnifiedLyricsBottomSheetContent(
                            providerResults = providerResults,
                            selectedProvider = selectedProvider,
                            syncOffsetMs = syncOffsetMs,
                            onSyncOffsetChange = { syncOffsetMs = it },
                            onProviderSelected = onProviderSelected,
                            onRefindClick = onRetryLyrics,
                            accentColor = lyricsAccentColor,
                            contentColor = lyricsContentColor,
                            onUpdateCustomLyrics = { viewModel.updateCustomLyrics(it) },
                            currentLyricsText = remember(syncedLyrics, plainLyrics) {
                                if (!syncedLyrics.isNullOrEmpty()) {
                                    syncedLyrics.joinToString("\n") { line ->
                                        val min = line.startTimeMs / 60000
                                        val sec = (line.startTimeMs % 60000) / 1000
                                        val csec = (line.startTimeMs % 1000) / 10
                                        val mTen = min / 10
                                        val mOne = min % 10
                                        val sTen = sec / 10
                                        val sOne = sec % 10
                                        val cTen = csec / 10
                                        val cOne = csec % 10
                                        "[$mTen$mOne:$sTen$sOne.$cTen$cOne]${line.content}"
                                    }
                                } else {
                                    plainLyrics ?: ""
                                }
                            },
                            songTitle = uiState.currentSong?.title ?: "Current Song",
                            syncedLyrics = syncedLyrics,
                            plainLyricsRaw = plainLyrics,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // --- Lyrics Share Bottom Sheet ---
            if (selectedLyricForShare != null) {
                LyricShareBottomSheet(
                    currentSong = uiState.currentSong,
                    allLyrics = syncedLyrics ?: emptyList(),
                    initialLine = selectedLyricForShare!!,
                    canvasArtwork = canvasArtwork,
                    flightSource = flightSourceForShare,
                    isVideoModeActive = isVideoModeEnabled,
                    onDismiss = {
                        selectedLyricForShare = null
                        flightSourceForShare = null
                    }
                )
            }

            // --- Standalone Sleep Timer Bottom Sheet ---
            if (showSleepTimerDialog) {
                SleepTimerBottomSheet(
                    onDismissRequest = { showSleepTimerDialog = false },
                    sleepTimerEndTime = sleepTimerEndTime,
                    sleepTimerMode = sleepTimerMode,
                    onStartTimer = { mins ->
                        viewModel.startCustomSleepTimer(mins)
                    },
                    onCancelTimer = {
                        viewModel.cancelSleepTimer()
                    },
                    onSetEndOfSong = { enable ->
                        if (enable) viewModel.setSleepTimerMode(PlayerSharedViewModel.SleepTimerMode.END_OF_SONG)
                        else viewModel.cancelSleepTimer()
                    },
                    onSetSleepTimerMode = { mode ->
                        viewModel.setSleepTimerMode(mode)
                    }
                )
            }

            // --- Single Consolidated Player Options Bottom Sheet ---
            if (showPlayerOptionsSheet) {
                PlayerOptionsBottomSheet(
                    currentSong = uiState.currentSong,
                    playbackFormat = uiState.playbackFormat,
                    playbackProvider = uiState.playbackProvider,
                    viewModel = viewModel,
                    onDismissRequest = { showPlayerOptionsSheet = false },
                    onArtistClick = { artistId, artistName ->
                        onArtistClick(artistId, artistName)
                    },
                    onAlbumClick = {
                        val song = uiState.currentSong
                        if (song != null) {
                            onAlbumClick(song.albumId.toString(), song.title)
                        }
                    },
                    onOpenEqualizer = {
                        onCollapse()
                        (context as? MainActivity)?.navigateToEffects()
                    },
                    onSaveClick = {
                        onSaveClick()
                    },
                    onSleepTimerClick = {
                        showPlayerOptionsSheet = false
                        showSleepTimerDialog = true
                    },
                    onCastClick = {
                        showPlayerOptionsSheet = false
                        showCastBottomSheet = true
                    }
                )
            }

            // --- Material 3 Expressive Google Cast Bottom Sheet ---
            if (showCastBottomSheet) {
                CastBottomSheet(
                    currentSong = uiState.currentSong,
                    viewModel = viewModel,
                    onDismissRequest = { showCastBottomSheet = false }
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Unified stage helper shared by portrait and landscape layouts:
 *  - Shows [SpatialVideoPlayer] locally or synced to speaker Cast when video is on phone
 *  - Shows an interactive Cast Video pill over the artwork when video is actively casting to a TV
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerVideoOrCastStage(
    song: SongItem?,
    isVideoModeEnabled: Boolean,
    hasVideo: Boolean,
    isCastingVideoToTv: Boolean,
    castDeviceName: String?,
    isPlaying: Boolean,
    isVisible: Boolean = true,
    liveVideoPositionProvider: () -> Int,
    durationMs: Int,
    onSeekTo: (Int) -> Unit,
    onNextClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    playerBackdrop: com.shashwat.liquidass.Backdrop,
    playerHazeState: HazeState,
    artworkDisplayStyle: String,
    playerTheme: String,
    syncedLyrics: List<LyricLine>?,
    plainLyrics: String?,
    providerResults: Map<String, LyricsResult>,
    selectedProvider: String?,
    onProviderSelected: (String) -> Unit,
    onOpenCastSheet: () -> Unit,
    placeholderSize: Dp,
    videoModifier: Modifier
) {
    when {
        isCastingVideoToTv -> {
            Box(
                modifier = Modifier.size(placeholderSize),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    onClick = onOpenCastSheet,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(bottom = 14.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CastConnected,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Casting video to ${castDeviceName ?: "TV"}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        isVideoModeEnabled && hasVideo && song != null -> {
            Box(
                modifier = Modifier.size(placeholderSize),
                contentAlignment = Alignment.Center
            ) {
                key(song.id) {
                    SpatialVideoPlayer(
                        song = song,
                        isPlaying = isPlaying,
                        currentPositionProvider = liveVideoPositionProvider,
                        durationMs = durationMs,
                        onSeekTo = onSeekTo,
                        onNext = onNextClick,
                        onPrevious = onPreviousClick,
                        onTogglePlay = onPlayPauseClick,
                        backdrop = playerBackdrop,
                        hazeState = playerHazeState,
                        artworkDisplayStyle = artworkDisplayStyle,
                        playerTheme = playerTheme,
                        lyrics = syncedLyrics,
                        plainLyrics = plainLyrics,
                        providerResults = providerResults,
                        availableLyricsProviders = providerResults.keys.toList(),
                        selectedLyricsProvider = selectedProvider,
                        onSelectLyricsProvider = onProviderSelected,
                        isVisible = isVisible,
                        modifier = videoModifier
                    )
                }
            }
        }
        else -> {
            Box(modifier = Modifier.size(placeholderSize))
        }
    }
}
