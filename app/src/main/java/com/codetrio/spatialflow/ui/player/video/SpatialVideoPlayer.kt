@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.codetrio.spatialflow.ui.player.video

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import com.codetrio.spatialflow.service.video.VideoQuality
import com.codetrio.spatialflow.service.video.VideoStreams
import com.codetrio.spatialflow.service.video.VideoSurface
import com.codetrio.spatialflow.service.video.VideoTrack
import com.codetrio.spatialflow.service.video.YouTubeVideoSession
import com.codetrio.spatialflow.service.video.rememberYouTubeVideoSession
import com.codetrio.spatialflow.data.innertube.VideoCaptionTrack
import com.codetrio.spatialflow.data.innertube.VideoStreamInfo
import com.codetrio.spatialflow.data.innertube.VideoStreamResolver
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.data.lyrics.LyricsResult
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.player.formatDuration
import com.codetrio.spatialflow.ui.settings.ExpressiveConnectedButtonGroup
import com.codetrio.spatialflow.util.QualityModeSelector
import com.shashwat.liquidass.Backdrop
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Spatial Video Player Engine with Dual-Player Audio/Video Synchronization.
 *
 * Master audio is owned and kept in full fidelity by the main app audio player.
 * Video is rendered via a secondary muted ExoPlayer, continuously locked to the
 * master audio position using an adaptive drift correction loop:
 * - Drift < 60ms: in lock, normal speed.
 * - Drift 60ms..2000ms: micro-adjustment factor (0.8x .. 1.2x) seamlessly eliminates drift.
 * - Drift 2000ms..5000ms: soft seek.
 * - Drift > 5000ms: hard resync.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SpatialVideoPlayer(
    song: SongItem,
    isPlaying: Boolean,
    currentPositionProvider: () -> Int,
    durationMs: Int,
    onSeekTo: (Int) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
    artworkDisplayStyle: String = "canvas_only",
    playerTheme: String = "fluid",
    lyrics: List<LyricLine>? = null,
    plainLyrics: String? = null,
    providerResults: Map<String, LyricsResult> = emptyMap(),
    availableLyricsProviders: List<String> = emptyList(),
    selectedLyricsProvider: String? = null,
    onSelectLyricsProvider: ((String) -> Unit)? = null,
    isVisible: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current

    // Keep screen awake while video player is active and visible
    val localView = LocalView.current
    DisposableEffect(localView, isVisible) {
        val window = context.findActivity()?.window
        if (isVisible) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            localView.keepScreenOn = true
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            localView.keepScreenOn = false
        }
    }

    // Stream and playback state
    var streamInfo by remember(song.id, song.videoId) { mutableStateOf<VideoStreamInfo?>(null) }
    var preferredHeight by rememberSaveable {
        mutableStateOf(QualityModeSelector.getVideoQualityPreference(context))
    }
    var isResolvingUrl by remember(song.id, song.videoId) { mutableStateOf(true) }
    var hasPlaybackFailed by remember(song.id, song.videoId) { mutableStateOf(false) }
    var useProgressive by remember(song.id, song.videoId) { mutableStateOf(false) }
    var loadedProgressive by remember(song.id, song.videoId) { mutableStateOf(false) }
    var selectedCaption by remember { mutableStateOf<VideoCaptionTrack?>(null) }
    var currentCaptionText by remember { mutableStateOf<String?>(null) }
    var videoAudioSyncOffsetMs by rememberSaveable { mutableLongStateOf(0L) }

    val videoId = song.videoId.orEmpty()
    val videoSession = rememberYouTubeVideoSession(videoId)

    val isVideoReady = videoSession.hasFrame
    val isBuffering = videoSession.isStalled
    val videoAspectRatio = if (videoSession.aspect > 0f) videoSession.aspect else 16f / 9f

    val isVideoAvailable = !hasPlaybackFailed && (isResolvingUrl || streamInfo != null)

    val targetAspectRatio = if (isVideoAvailable) videoAspectRatio else 1f
    val animatedAspectRatio by animateFloatAsState(
        targetValue = targetAspectRatio.coerceIn(0.5f, 2.4f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "videoAspectRatio"
    )

    // Fullscreen Cinema mode
    var isFullscreen by remember { mutableStateOf(false) }
    var resizeModeIndex by remember { mutableStateOf(0) } // 0: Fit, 1: Crop/Zoom, 2: Fill
    val contentScale = when (resizeModeIndex) {
        1 -> ContentScale.Crop
        2 -> ContentScale.FillBounds
        else -> ContentScale.Fit
    }

    // Automatically enter fullscreen when rotating to landscape
    LaunchedEffect(configuration.orientation) {
        if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            isFullscreen = true
        }
    }

    // Quality Bottom Sheet
    val qualitySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showQualitySheet by remember { mutableStateOf(false) }

    // 1. Resolve adaptive video streams (Dynamic DASH + High-Bitrate Chunks) with progressive fallback
    LaunchedEffect(videoSession.failures) {
        if (videoSession.failures > 0) {
            if (!loadedProgressive) {
                useProgressive = true
            } else {
                hasPlaybackFailed = true
            }
        }
    }

    LaunchedEffect(song.id, song.videoId, preferredHeight, useProgressive) {
        val vid = song.videoId ?: return@LaunchedEffect
        isResolvingUrl = true
        hasPlaybackFailed = false
        val adaptive = if (!useProgressive) VideoStreamResolver.resolveAdaptiveVideoStreams(vid) else null
        if (adaptive != null) {
            loadedProgressive = false
            isResolvingUrl = false
            val startPos = (currentPositionProvider().toLong() + videoAudioSyncOffsetMs).coerceAtLeast(0L)
            videoSession.load(
                streams = adaptive,
                quality = VideoQuality.AUTO,
                autoCap = preferredHeight ?: 1080,
                startMs = startPos
            )
            val heights = adaptive.sizes.sorted()
            val chosenHeight = preferredHeight ?: heights.lastOrNull() ?: 1080
            streamInfo = VideoStreamInfo(
                videoId = vid,
                streamUrl = adaptive.tracks.firstOrNull()?.url.orEmpty(),
                availableHeights = heights,
                selectedHeight = chosenHeight
            )
        } else {
            loadedProgressive = true
            val result = VideoStreamResolver.resolveVideoStream(vid, preferredHeight)
            isResolvingUrl = false
            when (result) {
                is com.codetrio.spatialflow.domain.error.Result.Success -> {
                    streamInfo = result.data
                    val track = VideoTrack(
                        itag = 0,
                        url = result.data.streamUrl,
                        mimeType = result.data.mimeType,
                        codecs = "",
                        width = 1920,
                        height = result.data.selectedHeight ?: 1080,
                        fps = 30,
                        bitrate = 2000000,
                        initRange = null,
                        indexRange = null,
                        contentLength = null
                    )
                    val vs = VideoStreams(
                        videoId = vid,
                        tracks = listOf(track),
                        headers = com.codetrio.spatialflow.data.innertube.InnerTubeXResolver.headersFor(result.data.streamUrl)
                            ?: emptyMap(),
                        expiresAtMs = System.currentTimeMillis() + 3600_000L,
                        durationMs = durationMs.toLong()
                    )
                    val startPos = (currentPositionProvider().toLong() + videoAudioSyncOffsetMs).coerceAtLeast(0L)
                    videoSession.load(
                        streams = vs,
                        quality = VideoQuality.AUTO,
                        autoCap = preferredHeight ?: 1080,
                        startMs = startPos
                    )
                }
                is com.codetrio.spatialflow.domain.error.Result.Error -> {
                    hasPlaybackFailed = true
                }
            }
        }
    }

    // 2. High-Precision Master Sync Loop (Smooth Playback Speed Ramping on video thread)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestIsVisible by rememberUpdatedState(isVisible)
    val latestCurrentPos by rememberUpdatedState(currentPositionProvider)

    LaunchedEffect(videoSession, song.id, videoAudioSyncOffsetMs) {
        while (isActive) {
            val targetMs = latestCurrentPos().toLong() + videoAudioSyncOffsetMs
            videoSession.sync(
                targetMs = targetMs,
                songSpeed = 1f,
                playing = latestIsPlaying && latestIsVisible
            )
            delay(150L)
        }
    }

    // Update quality on session
    LaunchedEffect(preferredHeight) {
        if (preferredHeight != null) {
            videoSession.setQuality(VideoQuality.AUTO, preferredHeight ?: 1080)
        }
    }

    // Poster fallback URL
    val posterUrl = remember(song.id, song.videoId, song.thumbnailUrl, hasPlaybackFailed) {
        val thumb = song.thumbnailUrl
        val vid = song.videoId
        val albumArt = song.getAlbumArtUri()?.toString()
        when {
            hasPlaybackFailed && !albumArt.isNullOrBlank() -> albumArt
            !thumb.isNullOrBlank() -> SongItem.enhanceThumbnailUrl(thumb)
            !vid.isNullOrBlank() -> "https://img.youtube.com/vi/$vid/hqdefault.jpg"
            else -> albumArt
        }
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (isVideoReady && isVideoAvailable) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "videoFadeIn"
    )

    // --- INLINE CARD STAGE (Unified floating card across all artwork styles) ---
    val cardCornerRadius = 24.dp
    val stageModifier = modifier
        .aspectRatio(animatedAspectRatio)
        .shadow(
            elevation = 8.dp,
            shape = RoundedCornerShape(cardCornerRadius),
            clip = false
        )
        .clip(RoundedCornerShape(cardCornerRadius))
        .background(
            if (playerTheme == "fluid") Color.Black.copy(alpha = 0.55f)
            else Color(0xFF000000)
        )
        .border(
            width = 1.dp,
            color = Color.White.copy(alpha = 0.12f),
            shape = RoundedCornerShape(cardCornerRadius)
        )
        .clickable(
            enabled = isVideoAvailable,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { isFullscreen = true }
        )

    Box(
        modifier = stageModifier,
        contentAlignment = Alignment.Center
    ) {
        // Persistent Video Surface at full alpha so HWUI/SurfaceTexture always renders first frame
        if (isVideoAvailable) {
            VideoSurface(
                session = videoSession,
                videoAspectRatio = animatedAspectRatio,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (isFullscreen) 0f else 1f }
            )
        }

        // Poster overlay fades out once ExoPlayer renders the first frame
        posterUrl?.let { url ->
            SpatialImage(
                model = url,
                contentDescription = song.title,
                size = ImageSemanticSize.Hero,
                contentScale = if (isVideoAvailable) ContentScale.Fit else ContentScale.Crop,
                shape = RoundedCornerShape(cardCornerRadius),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (isFullscreen) 0f else (1f - videoAlpha) }
            )
        }

        // Subtitles Overlay in Normal Player (only if external caption track selected AND lyrics are absent)
        if (isVideoAvailable && lyrics.isNullOrEmpty() && plainLyrics.isNullOrBlank() && selectedCaption != null && !currentCaptionText.isNullOrBlank()) {
            Text(
                text = currentCaptionText.orEmpty(),
                color = Color.White,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xFF000000).copy(alpha = 0.85f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Top-Right: Fullscreen Button (Simple clean icon button with >=48dp touch target)
        if (isVideoAvailable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .zIndex(10f)
            ) {
                IconButton(
                    onClick = { isFullscreen = true },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.60f), CircleShape),
                    shapes = ExpressiveButtonTokens.iconShapes()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = "Fullscreen Video",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        // Buffering Indicator
        if ((isBuffering || isResolvingUrl) && isVideoAvailable) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .size(32.dp)
                    .align(Alignment.Center)
            )
        }
    }

    // --- FULLSCREEN VIDEO PLAYER ---
    if (isFullscreen) {
        FullscreenCinemaDialog(
            song = song,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            durationMs = durationMs,
            currentPositionProvider = currentPositionProvider,
            streamInfo = streamInfo,
            preferredHeight = preferredHeight,
            onSelectPreferredHeight = { height ->
                preferredHeight = height
                QualityModeSelector.setVideoQualityPreference(context, height)
            },
            selectedCaption = selectedCaption,
            currentCaptionText = currentCaptionText,
            contentScale = contentScale,
            resizeModeIndex = resizeModeIndex,
            session = videoSession,
            videoAlpha = videoAlpha,
            posterUrl = posterUrl,
            videoAspectRatio = videoAspectRatio,
            onSelectResizeMode = { resizeModeIndex = it },
            onSeekTo = onSeekTo,
            onNext = onNext,
            onPrevious = onPrevious,
            onTogglePlay = onTogglePlay,
            onDismiss = { isFullscreen = false },
            lyrics = lyrics,
            plainLyrics = plainLyrics,
            providerResults = providerResults,
            availableLyricsProviders = availableLyricsProviders,
            selectedLyricsProvider = selectedLyricsProvider,
            onSelectLyricsProvider = onSelectLyricsProvider,
            videoAudioSyncOffsetMs = videoAudioSyncOffsetMs,
            onUpdateSyncOffset = { videoAudioSyncOffsetMs = it }
        )
    }

    // --- QUALITY SELECTION SHEET ---
    if (showQualitySheet) {
        VideoQualitySheet(
            sheetState = qualitySheetState,
            availableHeights = streamInfo?.availableHeights.orEmpty(),
            selectedHeight = preferredHeight ?: streamInfo?.selectedHeight,
            captionTracks = streamInfo?.captionTracks.orEmpty(),
            selectedCaption = selectedCaption,
            onSelectHeight = { height ->
                preferredHeight = height
                QualityModeSelector.setVideoQualityPreference(context, height)
            },
            onSelectCaption = { caption ->
                selectedCaption = caption
            },
            onDismissRequest = {
                scope.launch {
                    qualitySheetState.hide()
                    showQualitySheet = false
                }
            }
        )
    }
}

/**
 * Fullscreen Video Dialog with Gestures, Auto-hiding HUD, Apple Music-Style Centered Controls,
 * Simple IconButtons with 0 heavy laggy effects, and BetterLyrics Subtitle Sync.
 */
@Composable
private fun FullscreenCinemaDialog(
    song: SongItem,
    isPlaying: Boolean,
    isBuffering: Boolean,
    durationMs: Int,
    currentPositionProvider: () -> Int,
    streamInfo: VideoStreamInfo?,
    preferredHeight: Int?,
    onSelectPreferredHeight: (Int?) -> Unit,
    selectedCaption: VideoCaptionTrack?,
    currentCaptionText: String?,
    contentScale: ContentScale,
    resizeModeIndex: Int,
    session: YouTubeVideoSession,
    videoAlpha: Float,
    posterUrl: String?,
    videoAspectRatio: Float = 16f / 9f,
    onSelectResizeMode: (Int) -> Unit = {},
    onSeekTo: (Int) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onDismiss: () -> Unit,
    lyrics: List<LyricLine>? = null,
    plainLyrics: String? = null,
    providerResults: Map<String, LyricsResult> = emptyMap(),
    availableLyricsProviders: List<String> = emptyList(),
    selectedLyricsProvider: String? = null,
    onSelectLyricsProvider: ((String) -> Unit)? = null,
    videoAudioSyncOffsetMs: Long = 0L,
    onUpdateSyncOffset: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var controlsVisible by remember { mutableStateOf(true) }
    var isSubtitlesEnabled by remember { mutableStateOf(true) }
    var lastInteractionAtMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    // Gesture Feedback Bubbles
    var brightnessFeedback by remember { mutableStateOf<Float?>(null) }
    var volumeFeedback by remember { mutableStateOf<Int?>(null) }
    var seekRippleText by remember { mutableStateOf<String?>(null) }

    // Auto-hide HUD loop (3.5s inactivity)
    LaunchedEffect(controlsVisible, lastInteractionAtMs, isPlaying) {
        if (!controlsVisible || !isPlaying) return@LaunchedEffect
        while (isActive) {
            delay(500L)
            if (SystemClock.elapsedRealtime() - lastInteractionAtMs >= 3500L) {
                controlsVisible = false
            }
        }
    }

    fun pokeControls() {
        lastInteractionAtMs = SystemClock.elapsedRealtime()
        controlsVisible = true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler {
            if (drawerState.isOpen) {
                scope.launch { drawerState.close() }
            } else {
                onDismiss()
            }
        }

        // Automatically rotate to sensor landscape on enter, restore on exit
        DisposableEffect(activity) {
            val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                activity?.requestedOrientation = originalOrientation
            }
        }

        // Hide system bars for immersive cinema experience
        DisposableEffect(Unit) {
            val window = activity?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
                insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            onDispose {
                val win = activity?.window
                if (win != null) {
                    val insets = WindowCompat.getInsetsController(win, win.decorView)
                    insets.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
                ?: (view.context as? Activity)?.window
            window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
            window?.setDimAmount(0f)
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            view.keepScreenOn = true
            onDispose {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                view.keepScreenOn = false
            }
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = true,
                scrimColor = Color(0xFF000000).copy(alpha = 0.85f),
                drawerContent = {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        ModalDrawerSheet(
                            drawerContainerColor = Color(0xFF000000),
                            drawerShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(min = 300.dp, max = 360.dp)
                        ) {
                            // Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Video Settings",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                IconButton(onClick = { scope.launch { drawerState.close() } }, shapes = ExpressiveButtonTokens.iconShapes()) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 12.dp)
                                    .navigationBarsPadding(),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                // Aspect Ratio Section
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Aspect Ratio",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                    ExpressiveConnectedButtonGroup(
                                        items = listOf(0, 1, 2),
                                        selectedItem = resizeModeIndex,
                                        onItemSelected = { onSelectResizeMode(it) },
                                        buttonHeight = 40.dp,
                                        animatePressing = false
                                    ) { mode, checked ->
                                        Text(
                                            text = when (mode) {
                                                1 -> "Crop"
                                                2 -> "Fill"
                                                else -> "Fit"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal
                                        )
                                    }
                                }

                                // Subtitles Section
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Subtitles",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Switch(
                                            checked = isSubtitlesEnabled,
                                            onCheckedChange = { isSubtitlesEnabled = it }
                                        )
                                    }

                                    if (isSubtitlesEnabled) {
                                        val activeProvider = selectedLyricsProvider ?: providerResults.values
                                            .filter { it.confidence >= 0f && it.hasLyrics() }
                                            .maxWithOrNull(
                                                compareBy<LyricsResult> { it.isWordByWord }
                                                    .thenBy { it.isSynced }
                                                    .thenBy { it.confidence }
                                            )?.providerName

                                        val providersList = remember(providerResults, availableLyricsProviders) {
                                            val fromResults = providerResults.filter { it.value.hasLyrics() }.keys.toList()
                                            if (fromResults.isNotEmpty()) fromResults
                                            else if (providerResults.isNotEmpty()) providerResults.keys.toList()
                                            else availableLyricsProviders
                                        }

                                        if (providersList.isNotEmpty()) {
                                            Text(
                                                text = "Lyrics Provider",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )

                                            providersList.forEach { provider ->
                                                val isSelected = (activeProvider == provider)
                                                val res = providerResults[provider]
                                                val badge = when {
                                                    res?.isWordByWord == true -> "Karaoke"
                                                    res?.isSynced == true -> "Synced"
                                                    res?.hasLyrics() == true -> "Plain"
                                                    else -> null
                                                }

                                                NavigationDrawerItem(
                                                    label = {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = provider,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                                maxLines = 1
                                                            )
                                                            badge?.let {
                                                                Surface(
                                                                    shape = RoundedCornerShape(6.dp),
                                                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                                                ) {
                                                                    Text(
                                                                        text = it,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    },
                                                    selected = isSelected,
                                                    onClick = {
                                                        onSelectLyricsProvider?.invoke(provider)
                                                    },
                                                    icon = {
                                                        Icon(
                                                            imageVector = if (isSelected) Icons.Rounded.Check else Icons.Rounded.ClosedCaption,
                                                            contentDescription = null
                                                        )
                                                    },
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Stream Quality Section
                                val availableHeights = streamInfo?.availableHeights.orEmpty()
                                if (availableHeights.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "Stream Quality",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )

                                        // Auto Option
                                        val isAutoSelected = (preferredHeight == null)
                                        NavigationDrawerItem(
                                            label = {
                                                Text(
                                                    text = "Auto (${streamInfo?.selectedHeight ?: 720}p)",
                                                    fontWeight = if (isAutoSelected) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            selected = isAutoSelected,
                                            onClick = { onSelectPreferredHeight(null) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (isAutoSelected) Icons.Rounded.Check else Icons.Rounded.Settings,
                                                    contentDescription = null
                                                )
                                            },
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )

                                        // Explicit Height Ladders (sorted descending: 2160p, 1440p, 1080p, 720p, 480p, 360p)
                                        availableHeights.sortedDescending().forEach { height ->
                                            val isHeightSelected = (preferredHeight == height)
                                            val labelText = when (height) {
                                                4320 -> "8K Ultra HD (4320p)"
                                                2160 -> "4K Ultra HD (2160p)"
                                                1440 -> "2K Quad HD (1440p)"
                                                1080 -> "1080p Full HD"
                                                720 -> "720p HD"
                                                480 -> "480p SD"
                                                360 -> "360p Data Saver"
                                                else -> "${height}p"
                                            }
                                            NavigationDrawerItem(
                                                label = {
                                                    Text(
                                                        text = labelText,
                                                        fontWeight = if (isHeightSelected) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                selected = isHeightSelected,
                                                onClick = { onSelectPreferredHeight(height) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (isHeightSelected) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                                                        contentDescription = null
                                                    )
                                                },
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF000000))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            controlsVisible = !controlsVisible
                            lastInteractionAtMs = SystemClock.elapsedRealtime()
                        },
                        onDoubleTap = { offset ->
                            val isRightSide = offset.x > size.width / 2
                            val current = currentPositionProvider().toLong()
                            val durationLong = durationMs.toLong()
                            if (isRightSide) {
                                val target = (current + 10_000L).coerceAtMost(durationLong)
                                onSeekTo(target.toInt())
                                session.sync(target + videoAudioSyncOffsetMs, 1f, isPlaying)
                                seekRippleText = "+10s"
                            } else {
                                val target = (current - 10_000L).coerceAtLeast(0L)
                                onSeekTo(target.toInt())
                                session.sync(target + videoAudioSyncOffsetMs, 1f, isPlaying)
                                seekRippleText = "-10s"
                            }
                            lastInteractionAtMs = SystemClock.elapsedRealtime()
                        }
                    )
                }
                .pointerInput(Unit) {
                    var volumeDragAccumulator = 0f
                    // Vertical drag: left side = brightness, right side = volume
                    detectVerticalDragGestures(
                        onDragStart = {
                            pokeControls()
                            volumeDragAccumulator = 0f
                        },
                        onDragEnd = {
                            brightnessFeedback = null
                            volumeFeedback = null
                            volumeDragAccumulator = 0f
                        },
                        onDragCancel = {
                            brightnessFeedback = null
                            volumeFeedback = null
                            volumeDragAccumulator = 0f
                        },
                        onVerticalDrag = { change, dragAmount ->
                            pokeControls()
                            val isLeftSide = change.position.x < size.width / 2
                            if (isLeftSide) {
                                val window = activity?.window
                                if (window != null) {
                                    val currentBrightness = window.attributes.screenBrightness.let {
                                        if (it < 0f) 0.5f else it
                                    }
                                    val delta = -dragAmount / size.height.toFloat()
                                    val newBrightness = (currentBrightness + delta).coerceIn(0.01f, 1.0f)
                                    val layoutParams = window.attributes
                                    layoutParams.screenBrightness = newBrightness
                                    window.attributes = layoutParams
                                    brightnessFeedback = newBrightness
                                }
                            } else {
                                if (audioManager != null) {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    volumeDragAccumulator -= dragAmount
                                    val stepPx = (size.height.toFloat() / (maxVol * 1.5f)).coerceAtLeast(20f)
                                    if (kotlin.math.abs(volumeDragAccumulator) >= stepPx && stepPx > 0f) {
                                        val steps = (volumeDragAccumulator / stepPx).toInt()
                                        if (steps != 0) {
                                            val newVol = (currentVol + steps).coerceIn(0, maxVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                                            volumeFeedback = (newVol * 100 / maxVol)
                                            volumeDragAccumulator -= steps * stepPx
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
        ) {
            // Live Video Frame Surface Container
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val screenRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else (16f / 9f)

                // Video Frame Container (Fit sizes to video aspect ratio; Crop/Fill span full viewport)
                val videoContainerModifier = if (resizeModeIndex == 0) {
                    if (videoAspectRatio > screenRatio) {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(videoAspectRatio)
                    } else {
                        Modifier
                            .fillMaxHeight()
                            .aspectRatio(videoAspectRatio)
                    }
                } else {
                    Modifier.fillMaxSize()
                }

                Box(
                    modifier = videoContainerModifier.clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    // Poster Frame
                    posterUrl?.let { url ->
                        SpatialImage(
                            model = url,
                            contentDescription = song.title,
                            size = ImageSemanticSize.Original,
                            contentScale = contentScale,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = 1f - videoAlpha }
                        )
                    }

                    // Video Surface
                    VideoSurface(
                        session = session,
                        videoAspectRatio = videoAspectRatio,
                        contentScale = contentScale,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = videoAlpha }
                    )
                }
            }

            // Closed Captions Display (External track fallback only if no lyrics at all)
            if (isSubtitlesEnabled && lyrics.isNullOrEmpty() && plainLyrics.isNullOrBlank() && selectedCaption != null && !currentCaptionText.isNullOrBlank()) {
                Text(
                    text = currentCaptionText.orEmpty(),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (controlsVisible) 90.dp else 28.dp)
                        .background(Color(0xFF000000).copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            // Buffering Spinner
            if (isBuffering) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .align(Alignment.Center)
                )
            }

            // Gesture Seek Feedback Bubble
            seekRippleText?.let { text ->
                LaunchedEffect(text) {
                    delay(800L)
                    seekRippleText = null
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Brightness / Volume Gesture Feedback Bubbles
            brightnessFeedback?.let { b ->
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 32.dp)
                        .background(Color.Black.copy(alpha = 0.70f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.BrightnessMedium, contentDescription = null, tint = Color.White)
                        Text("${(b * 100).toInt()}%", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            volumeFeedback?.let { v ->
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 32.dp)
                        .background(Color.Black.copy(alpha = 0.70f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = Color.White)
                        Text("$v%", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            val subtitleBottomPadding by animateDpAsState(
                targetValue = if (controlsVisible) 84.dp else 24.dp,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "subtitleBottomPadding"
            )

            // BetterLyrics Subtitle-style Synchronized & Plain Lyrics Overlay
            if (isSubtitlesEnabled && (!lyrics.isNullOrEmpty() || !plainLyrics.isNullOrBlank())) {
                BetterLyricsVideoSubtitles(
                    lyrics = lyrics,
                    plainLyrics = plainLyrics,
                    currentPositionProvider = currentPositionProvider,
                    isPlaying = isPlaying,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = subtitleBottomPadding)
                        .padding(horizontal = 24.dp)
                )
            }

            // HUD OVERLAY CONTROLS (Simple, Clean IconButtons)
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(250)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    // TOP BAR
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Exit Fullscreen Button
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(44.dp)
                                .background(Color.Black.copy(alpha = 0.50f), CircleShape),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Exit Cinema",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        // Title & Artist Marquee
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.75f),
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                        }

                        // Top-Right Action Row (Simple Clean IconButtons)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Scale Mode Button
                            IconButton(
                                onClick = { onSelectResizeMode((resizeModeIndex + 1) % 3) },
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(Color.Black.copy(alpha = 0.50f), CircleShape),
                                shapes = ExpressiveButtonTokens.iconShapes()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AspectRatio,
                                    contentDescription = "Scale Mode",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // Quality & Settings Button
                            IconButton(
                                onClick = {
                                    pokeControls()
                                    scope.launch { drawerState.open() }
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(Color.Black.copy(alpha = 0.50f), CircleShape),
                                shapes = ExpressiveButtonTokens.iconShapes()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Video Settings",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // Subtitle Direct Toggle Button (Toggles immediately ON / OFF without opening drawer)
                            if (!lyrics.isNullOrEmpty() || !plainLyrics.isNullOrBlank() || availableLyricsProviders.isNotEmpty() || providerResults.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        pokeControls()
                                        isSubtitlesEnabled = !isSubtitlesEnabled
                                    },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(
                                            if (isSubtitlesEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                            else Color.Black.copy(alpha = 0.50f),
                                            CircleShape
                                        ),
                                    shapes = ExpressiveButtonTokens.iconShapes()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ClosedCaption,
                                        contentDescription = if (isSubtitlesEnabled) "Disable Subtitles" else "Enable Subtitles",
                                        tint = if (isSubtitlesEnabled) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }

                    // CENTER OF SCREEN CONTROLS (Apple Music style, exactly like Screenshot 3!)
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(36.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Previous Track Button
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        // Play / Pause Button (Large white circular button from Screenshot 3)
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable { onTogglePlay() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        // Next Track Button
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                            shapes = ExpressiveButtonTokens.iconShapes()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    // BOTTOM BAR (Scrubber & Time)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                    ) {
                        val currentPos = currentPositionProvider()
                        var scrubPos by remember { mutableFloatStateOf(-1f) }
                        val activeSliderPos = if (scrubPos >= 0f) scrubPos else currentPos.toFloat()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDuration(activeSliderPos.toLong()),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Text(
                                text = formatDuration(durationMs.toLong()),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }

                        Slider(
                            value = activeSliderPos.coerceIn(0f, durationMs.toFloat().coerceAtLeast(1f)),
                            onValueChange = {
                                scrubPos = it
                                pokeControls()
                            },
                            onValueChangeFinished = {
                                if (scrubPos >= 0f) {
                                    val scrubTarget = scrubPos.toInt()
                                    onSeekTo(scrubTarget)
                                    session.sync(scrubPos.toLong() + videoAudioSyncOffsetMs, 1f, isPlaying)
                                    scrubPos = -1f
                                }
                            },
                            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
}
}
}
