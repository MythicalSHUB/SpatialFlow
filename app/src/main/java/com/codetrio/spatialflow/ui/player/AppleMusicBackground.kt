@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.codetrio.spatialflow.ui.player

import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.components.throttledLayerBackdrop
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.player.canvas.CanvasArtwork
import com.codetrio.spatialflow.ui.player.canvas.CanvasArtworkPlayer
import com.codetrio.spatialflow.ui.theme.observeKey
import com.codetrio.spatialflow.ui.theme.spatialHazeSource
import com.shashwat.liquidass.Backdrop
import dev.chrisbanes.haze.HazeState

private const val CANVAS_BACKDROP_UPSCALE = 8f
private val CANVAS_BACKDROP_BLUR_RADIUS = 72.dp
private const val CANVAS_BACKDROP_MAX_VIDEO_EDGE_PX = 240
private const val CANVAS_COVER_BLUR_SCALE = 1.2f
private const val CANVAS_BACKDROP_TOTAL_SCALE = CANVAS_COVER_BLUR_SCALE * CANVAS_BACKDROP_UPSCALE

@Immutable
internal data class ArtworkPresentationState(
    val canvasUrl: String?,
    val hasCanvas: Boolean,
    val isAlwaysImmersive: Boolean,
    val hasImmersiveArt: Boolean,
)

internal fun resolveArtworkPresentation(
    artworkDisplayStyle: String,
    showAnimatedArt: Boolean,
    isStaticTheme: Boolean,
    isCanvasAllowed: Boolean,
    canvasArtwork: CanvasArtwork?,
    hasSong: Boolean,
    isCanvasReady: Boolean = true,
): ArtworkPresentationState {
    val canvasUrl = canvasArtwork?.preferredVerticalAnimationUrl
        ?: canvasArtwork?.preferredAnimationUrl
        ?: canvasArtwork?.videoUrlVertical
        ?: canvasArtwork?.videoUrl
        ?: canvasArtwork?.animated
    val effectiveShowAnimatedArt = showAnimatedArt && artworkDisplayStyle != "card"
    val hasCanvas = !isStaticTheme &&
        effectiveShowAnimatedArt &&
        isCanvasAllowed &&
        !canvasUrl.isNullOrBlank()
    val hasPlayableCanvas = hasCanvas && isCanvasReady
    val isAlwaysImmersive = !isStaticTheme && artworkDisplayStyle == "always_immersive" && hasSong
    val hasImmersiveArt = when (artworkDisplayStyle) {
        "always_immersive" -> isAlwaysImmersive || hasPlayableCanvas
        "canvas_only" -> hasPlayableCanvas
        else -> false
    }
    return ArtworkPresentationState(
        canvasUrl = canvasUrl,
        hasCanvas = hasCanvas,
        isAlwaysImmersive = isAlwaysImmersive,
        hasImmersiveArt = hasImmersiveArt,
    )
}

/**
 * Full-screen Now Playing background engine.
 * Supports:
 * 1. "Blurred" Mode: RenderScript hardware blurred cover artwork + KenBurns 12s pan/zoom + low-opacity palette gradient.
 * 2. "Solid" Mode: Clean high-contrast spring-animated palette gradient.
 * 3. Canvas Artwork Video layer integration.
 */
@Composable
fun AppleMusicBackground(
    song: SongItem?,
    modifier: Modifier = Modifier,
    canvasArtwork: CanvasArtwork? = null,
    isPlaying: Boolean = true,
    isLyricsModeEnabled: Boolean = false,
    isVideoModeEnabled: Boolean = false,
    isQueueExpanded: Boolean = false,
    allowCanvas: Boolean = true,
    allowImmersiveForeground: Boolean = true,
    accentColor: Color = Color(0xFF6200EE),
    backgroundColor: Color = Color.Black,
    backdrop: Backdrop? = null,
    hazeState: HazeState? = null,
    stageHeight: Dp? = null,
    onCanvasPlaybackReadyChanged: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit = {}
) {
    val context = LocalContext.current

    val prefs = remember(context) { context.getSharedPreferences("AppSettings", Context.MODE_PRIVATE) }

    // ── SharedPreferences Settings Observers ───────────────────────────────────
    val kenBurnsEnabled by prefs.observeKey("now_playing_background_effect", false)
    val showAnimatedArt by prefs.observeKey("show_animated_art", true)
    val artworkDisplayStyle by prefs.observeKey("artwork_display_style", "always_immersive")
    val playerTheme by prefs.observeKey("player_theme", "fluid")
    val isStatic = playerTheme == "static"
    val filmGrainEnabled by prefs.observeKey("lyrics_film_grain_enabled", true)

    // ── Artwork URI ───────────────────────────────────────────────────────────────
    val artworkUrl = remember(song?.id, song?.videoId, song?.thumbnailUrl) {
        val thumb = song?.thumbnailUrl
        val rawUri = song?.getAlbumArtUri()
        val videoId = song?.videoId
        when {
            !thumb.isNullOrBlank() ->
                SongItem.enhanceThumbnailUrl(thumb)
            rawUri != null && rawUri.toString().isNotEmpty() ->
                SongItem.enhanceThumbnailUrl(rawUri.toString())
            !videoId.isNullOrEmpty() ->
                "https://img.youtube.com/vi/$videoId/hqdefault.jpg"
            else -> null
        }
    }

    // ── Palette colors from global singleton with smooth 650ms animation curve ────
    val vibrant     by PlayerPaletteState.animatedVibrantColor()
    val darkVibrant by PlayerPaletteState.animatedDarkVibrantColor()
    val darkMuted   by PlayerPaletteState.animatedDarkMutedColor()

    // Refined Static Target Color Computation
    val targetStaticBase = remember(vibrant, darkVibrant, darkMuted) {
        val baseColor = when {
            vibrant != Color.Black -> vibrant
            darkVibrant != Color.Black -> darkVibrant
            darkMuted != Color.Black -> darkMuted
            else -> Color(0xFF141218)
        }
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(baseColor.toArgb(), hsl)
        hsl[1] = hsl[1].coerceIn(0.25f, 0.65f)
        hsl[2] = hsl[2].coerceIn(0.12f, 0.45f)
        Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    }
    val staticTargetColor by animateColorAsState(
        targetValue = targetStaticBase,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "appleMusicStaticBg"
    )

    // ── Canvas motion artwork ──────────────────────────────────────────────────────
    val isCanvasAllowed = remember(context) {
        com.codetrio.spatialflow.util.QualityModeSelector.isCanvasVideoAllowed(context)
    }
    val presentation = remember(
        artworkDisplayStyle,
        showAnimatedArt,
        isStatic,
        isCanvasAllowed,
        canvasArtwork,
        song,
    ) {
        resolveArtworkPresentation(
            artworkDisplayStyle = artworkDisplayStyle,
            showAnimatedArt = showAnimatedArt,
            isStaticTheme = isStatic,
            isCanvasAllowed = isCanvasAllowed,
            canvasArtwork = canvasArtwork,
            hasSong = song != null,
        )
    }
    val canvasUrl = presentation.canvasUrl
    val isAlwaysImmersive = presentation.isAlwaysImmersive
    var hasCanvasFailed by remember(canvasUrl) { mutableStateOf(false) }
    var isForegroundCanvasReady by remember(canvasUrl) { mutableStateOf(false) }
    val hasCanvas = presentation.hasCanvas && !hasCanvasFailed
    val canBlurCanvasVideo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useCanvasBackdrop = hasCanvas && !isVideoModeEnabled && canBlurCanvasVideo && allowImmersiveForeground && allowCanvas
    val canvasFrame = PlayerPaletteState.canvasFrameBitmap.value
    val backgroundArtwork = remember(artworkUrl, canvasArtwork?.static, canvasFrame, hasCanvas, isForegroundCanvasReady) {
        if (hasCanvas && isForegroundCanvasReady) {
            canvasFrame
                ?: canvasArtwork?.static?.takeIf { it.isNotBlank() }
                ?: artworkUrl
        } else {
            artworkUrl
        }
    }

    var foregroundCanvasPlayer by remember(canvasUrl) { mutableStateOf<ExoPlayer?>(null) }

    val targetGrainAlpha = if (isLyricsModeEnabled && filmGrainEnabled) 1f else 0f
    val animatedGrainAlpha by animateFloatAsState(
        targetValue = targetGrainAlpha,
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = 320f
        ),
        label = "film_grain_alpha"
    )

    // ═════════════════════════════════════════════════════════════════════════════
    //  BACKGROUND COMPOSITION
    // ═════════════════════════════════════════════════════════════════════════════
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .spatialHazeSource(hazeState)
    ) {
        // ── Visual Background & Motion Video Stage (Captured by Kyant Backdrop) ──
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .throttledLayerBackdrop(backdrop)
        ) {
            // ── 1. Ambient Background Visuals Layer ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                if (isStatic) {
                    // REFINED STATIC THEME — ELEGANT COLOR-HARMONIZED BACKGROUND
                    StaticBackground(staticTargetColor)
                } else {
                    // Persistent Compose artwork layer so Compose GraphicsLayer (Backdrop & Haze) records real artwork:
                    if (backgroundArtwork != null) {
                        SpatialImage(
                            model = backgroundArtwork,
                            contentDescription = null,
                            size = ImageSemanticSize.Cover,
                            shape = androidx.compose.ui.graphics.RectangleShape,
                            innerBorder = null,
                            showShimmer = false,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(24.dp)
                        )
                    }

                    // FLUID THEME:
                    // SpatialFloatingLight ALWAYS runs as the persistent, fluid hardware-accelerated blurred backdrop.
                    // It smoothly blurs the cover art or canvas frame without concurrent video decoder conflicts.
                    SpatialWrapper {
                        SpatialFloatingLight(
                            modifier = Modifier.fillMaxSize(),
                            album = { backgroundArtwork },
                            isPlaying = { isPlaying && !useCanvasBackdrop },
                            isLyricsPage = { isLyricsModeEnabled },
                            backgroundEffectEnabled = kenBurnsEnabled && !useCanvasBackdrop
                        )
                    }

                    // Dynamic Palette Gradient Overlay: enrich ambient contrast when motion video is not active
                    if (!hasCanvas || !allowCanvas) {
                        NonCanvasPaletteOverlay(vibrant, darkVibrant, darkMuted)
                    }
                }
            }

            // ── 1b. Real-Time Blurred Canvas Backdrop ──
            if (useCanvasBackdrop) {
                val backdropAlpha by animateFloatAsState(
                    targetValue = if (!allowCanvas) 0f else if (isLyricsModeEnabled) 0.35f else 1f,
                    animationSpec = tween(durationMillis = 350),
                    label = "canvasBackdropAlpha"
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            clip = true
                            scaleX = CANVAS_BACKDROP_TOTAL_SCALE
                            scaleY = CANVAS_BACKDROP_TOTAL_SCALE
                            alpha = backdropAlpha
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    CanvasArtworkPlayer(
                        primaryUrl = canvasUrl,
                        fallbackUrl = canvasArtwork?.videoUrl?.takeIf { it != canvasUrl } ?: canvasArtwork?.animated?.takeIf { it != canvasUrl },
                        isPlaying = isPlaying && allowCanvas,
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                        visible = allowCanvas,
                        maxVideoEdgePx = CANVAS_BACKDROP_MAX_VIDEO_EDGE_PX,
                        syncToPlayer = foregroundCanvasPlayer,
                        isSyncSlave = hasCanvas && !isLyricsModeEnabled,
                        modifier = Modifier
                            .fillMaxWidth(1f / CANVAS_BACKDROP_UPSCALE)
                            .fillMaxHeight(1f / CANVAS_BACKDROP_UPSCALE)
                            .blur(CANVAS_BACKDROP_BLUR_RADIUS / CANVAS_BACKDROP_UPSCALE),
                    )
                }
            }

            // ── 2. Immersive Artwork Overlay (Foreground Sharp Video or Living Static Art with Smooth Dissolve) ──
            val showForegroundCanvas = allowImmersiveForeground && !isQueueExpanded && hasCanvas && !canvasUrl.isNullOrBlank() && !isVideoModeEnabled
            val showForegroundStatic = allowImmersiveForeground && !isQueueExpanded && isAlwaysImmersive && !showForegroundCanvas && !artworkUrl.isNullOrBlank() && !isVideoModeEnabled
            val showForegroundImmersive = showForegroundCanvas || showForegroundStatic

            val immersiveAlpha by animateFloatAsState(
                targetValue = if (allowCanvas && !isLyricsModeEnabled && !isQueueExpanded) 1f else 0f,
                animationSpec = tween(durationMillis = 250),
                label = "immersiveOverlayAlpha"
            )

            if (showForegroundImmersive && immersiveAlpha > 0f) {
                val configuration = androidx.compose.ui.platform.LocalConfiguration.current
                val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

                // Detect and adapt dynamically to video format (vertical 9:16, square 1:1, widescreen 16:9)
                var detectedAspectRatio by remember(canvasUrl) { mutableFloatStateOf(0.5625f) }

                // Pre-cached gradient brushes to eliminate 700+ allocations/sec during 60/120 FPS draw loop
                val verticalDissolveBrush = remember {
                    Brush.verticalGradient(
                        0.00f to Color.White,
                        0.58f to Color.White,
                        0.70f to Color.White.copy(alpha = 0.90f),
                        0.80f to Color.White.copy(alpha = 0.62f),
                        0.89f to Color.White.copy(alpha = 0.28f),
                        0.96f to Color.White.copy(alpha = 0.06f),
                        1.00f to Color.Transparent
                    )
                }
                val horizontalDissolveBrush = remember {
                    Brush.horizontalGradient(
                        0.00f to Color.White,
                        0.40f to Color.White,
                        0.55f to Color.White.copy(alpha = 0.90f),
                        0.70f to Color.White.copy(alpha = 0.60f),
                        0.82f to Color.White.copy(alpha = 0.25f),
                        0.92f to Color.White.copy(alpha = 0.04f),
                        1.00f to Color.Transparent
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = immersiveAlpha }
                ) {
                    if (isLandscape) {
                        // Landscape (Phones & Tablets): Left-anchored Edge-to-Edge Filled Effect with Horizontal Dissolve
                        val landscapeWidthFraction = if (showForegroundCanvas) {
                            if (detectedAspectRatio > 1.20f) 0.65f else 0.55f
                        } else {
                            0.60f
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(landscapeWidthFraction)
                                .align(Alignment.CenterStart)
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        brush = horizontalDissolveBrush,
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                        ) {
                            ForegroundArtworkStage(
                                artworkUrl = artworkUrl,
                                canvasArtwork = canvasArtwork,
                                songTitle = song?.title,
                                canvasUrl = canvasUrl,
                                isAlwaysImmersive = isAlwaysImmersive,
                                showForegroundCanvas = showForegroundCanvas,
                                isPlaying = isPlaying && allowCanvas,
                                allowCanvas = allowCanvas,
                                onPlayerCreated = { foregroundCanvasPlayer = it },
                                onVideoAspectRatioDetected = { detectedAspectRatio = it },
                                onPlaybackReadyChanged = { ready ->
                                    isForegroundCanvasReady = ready
                                    onCanvasPlaybackReadyChanged?.invoke(ready)
                                },
                                onPlaybackError = {
                                    hasCanvasFailed = true
                                    isForegroundCanvasReady = false
                                    onCanvasPlaybackReadyChanged?.invoke(false)
                                },
                            )
                        }
                    } else {
                        val portraitModifier = if (stageHeight != null) {
                            Modifier
                                .fillMaxWidth()
                                .height(stageHeight)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.55f)
                        }

                        // Portrait (Phones & Tablets): Album art fills edge-to-edge from the top with ArchiveTune-style dissolve
                        Box(
                            modifier = portraitModifier
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        brush = verticalDissolveBrush,
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                        ) {
                            ForegroundArtworkStage(
                                artworkUrl = artworkUrl,
                                canvasArtwork = canvasArtwork,
                                songTitle = song?.title,
                                canvasUrl = canvasUrl,
                                isAlwaysImmersive = isAlwaysImmersive,
                                showForegroundCanvas = showForegroundCanvas,
                                isPlaying = isPlaying && allowCanvas,
                                allowCanvas = allowCanvas,
                                onPlayerCreated = { foregroundCanvasPlayer = it },
                                onVideoAspectRatioDetected = { detectedAspectRatio = it },
                                onPlaybackReadyChanged = { ready ->
                                    isForegroundCanvasReady = ready
                                    onCanvasPlaybackReadyChanged?.invoke(ready)
                                },
                                onPlaybackError = {
                                    hasCanvasFailed = true
                                    isForegroundCanvasReady = false
                                    onCanvasPlaybackReadyChanged?.invoke(false)
                                },
                            )
                        }
                    }
                }
            }

            // ── 3. Apple Music Tactile Film Grain Layer ─────────────────────────────────────
            if (filmGrainEnabled && animatedGrainAlpha > 0f) {
                FilmGrainLayer(
                    alphaProvider = { animatedGrainAlpha },
                    intensity = 0.055f,
                    enabled = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // ── 4. Player Content Layer (Sibling to Background Layer) ──
        content()
    }
}

@Composable
private fun ForegroundArtworkStage(
    artworkUrl: Any?,
    canvasArtwork: CanvasArtwork?,
    songTitle: String?,
    canvasUrl: String?,
    isAlwaysImmersive: Boolean,
    showForegroundCanvas: Boolean,
    isPlaying: Boolean,
    allowCanvas: Boolean,
    onPlayerCreated: (ExoPlayer?) -> Unit,
    onVideoAspectRatioDetected: (Float) -> Unit,
    onPlaybackReadyChanged: (Boolean) -> Unit,
    onPlaybackError: () -> Unit,
) {
    // Keep album art distinct from canvas video frames
    val effectiveStatic: Any? = artworkUrl ?: canvasArtwork?.static?.takeIf { it.isNotBlank() }
    if (isAlwaysImmersive && effectiveStatic != null) {
        ImmersiveStaticArtwork(
            artworkUrl = effectiveStatic,
            contentDescription = songTitle,
            modifier = Modifier.fillMaxSize()
        )
    }
    if (showForegroundCanvas) {
        CanvasArtworkPlayer(
            primaryUrl = canvasUrl,
            fallbackUrl = canvasArtwork?.videoUrl?.takeIf { it != canvasUrl } ?: canvasArtwork?.animated?.takeIf { it != canvasUrl },
            isPlaying = isPlaying,
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            visible = allowCanvas,
            onPlayerCreated = onPlayerCreated,
            onVideoAspectRatioDetected = onVideoAspectRatioDetected,
            onPlaybackReadyChanged = onPlaybackReadyChanged,
            onPlaybackError = onPlaybackError,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun StaticBackground(staticTargetColor: Color) {
    val animatedStaticBg by animateColorAsState(
        targetValue = staticTargetColor,
        animationSpec = spring(stiffness = 100f, dampingRatio = 0.8f),
        label = "static_bg_spring"
    )
    SpatialWrapper {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(animatedStaticBg)
                }
        )
    }
}

@Composable
private fun NonCanvasPaletteOverlay(
    vibrant: Color,
    darkVibrant: Color,
    darkMuted: Color
) {
    val animatedVibrant by animateColorAsState(
        targetValue = vibrant,
        animationSpec = spring(stiffness = 100f, dampingRatio = 0.8f),
        label = "vibrant_spring"
    )
    val animatedDarkVibrant by animateColorAsState(
        targetValue = darkVibrant,
        animationSpec = spring(stiffness = 100f, dampingRatio = 0.8f),
        label = "dark_vibrant_spring"
    )
    val animatedDarkMuted by animateColorAsState(
        targetValue = darkMuted,
        animationSpec = spring(stiffness = 100f, dampingRatio = 0.8f),
        label = "dark_muted_spring"
    )

    SpatialWrapper {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                animatedVibrant.copy(alpha = 0.30f),
                                animatedDarkVibrant.copy(alpha = 0.20f),
                                animatedDarkMuted.copy(alpha = 0.15f)
                            )
                        )
                    )
                }
        )
    }
}

