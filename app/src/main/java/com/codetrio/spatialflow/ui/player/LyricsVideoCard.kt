@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.player

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.ButtonDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.imageLoader
import coil.request.ImageRequest
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.model.SongItem
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import com.codetrio.spatialflow.ui.explore.SpatialImageDefaults
import com.codetrio.spatialflow.ui.explore.resizeCDN
import com.codetrio.spatialflow.ui.player.canvas.CanvasArtwork
import com.codetrio.spatialflow.ui.player.lyrics.LyricsMotionSpec
import com.codetrio.spatialflow.ui.player.lyrics.LyricsMotionTimeline
import com.codetrio.spatialflow.ui.player.lyrics.SharedShareLyricsLineRow
import com.codetrio.spatialflow.ui.player.lyrics.buildBracketVisualWords
import com.codetrio.spatialflow.ui.player.lyrics.buildMainVisualWords
import com.codetrio.spatialflow.ui.player.lyrics.getLineSweepEndTimeMs
import com.codetrio.spatialflow.ui.player.lyrics.mergeBackgroundVocalLines
import com.codetrio.spatialflow.ui.player.lyrics.parseLyricLineParts
import com.codetrio.spatialflow.ui.player.lyrics.resolveSingerAlignments
import com.codetrio.spatialflow.ui.player.share.theme.SeasonalShadersGlsl
import com.codetrio.spatialflow.ui.player.share.theme.ShareFluidEglView
import com.codetrio.spatialflow.ui.player.share.theme.ShareForegroundEglView
import com.codetrio.spatialflow.ui.player.share.theme.ShareSeasonalTheme
import com.codetrio.spatialflow.ui.player.share.theme.ShareVideoOesEglView
import com.codetrio.spatialflow.ui.player.share.theme.seasonalActiveLineFx
import android.view.Surface
import androidx.annotation.OptIn as AndroidXOptIn
import androidx.compose.runtime.DisposableEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.codetrio.spatialflow.service.video.YouTubeVideoHttp
import com.codetrio.spatialflow.ui.theme.FontManager
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsActive
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsBackground
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsSub
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import com.codetrio.spatialflow.util.computeLyricsVideoClipWindow
import android.graphics.Bitmap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import com.codetrio.spatialflow.ui.player.share.export.isLowRamOrThermallyThrottled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.sqrt

// 360 x 640 reference story grid constants
private const val REF_WIDTH_DP = 360f
private const val REF_SIDE_DP = 20f
private const val REF_TOP_DP = 64f
private const val REF_MARK_BOTTOM_DP = 36f
private const val REF_MARK_GAP_DP = 14f
private const val REF_HEADER_GAP_DP = 16f

/**
 * SpatialFlow animated lyrics video card used for both live preview and offscreen MP4 rendering.
 * Auto-sizes all selected lines to fit cleanly above the always-on SpatialFlow watermark.
 * Never displays romanized lyrics.
 */
@Composable
fun LyricsVideoCard(
    currentSong: SongItem?,
    selectedLines: List<LyricLine>,
    allLyrics: List<LyricLine>,
    options: LyricsShareImageOptions,
    modifier: Modifier = Modifier,
    canvasArtwork: CanvasArtwork? = null,
    transparentBackground: Boolean = false,
    positionMsProvider: (() -> Long)? = null,
    initialPaletteColors: ExtractedPaletteColors? = null,
    initialFluidCover: Bitmap? = null,
    renderBackgroundInGl: Boolean = (positionMsProvider != null),
    isPreviewActive: Boolean = true,
    videoStreamUrl: String? = null,
    videoStreamHeaders: Map<String, String> = emptyMap(),
    videoSyncOffsetMs: Long = 0L,
    videoAspect: Float = 16f / 9f,
    onVideoDecodeFailed: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val sortedLines = remember(selectedLines) {
        mergeBackgroundVocalLines(
            selectedLines.filter { !it.isInterlude && it.content.isNotBlank() }.sortedBy { it.startTimeMs }
        )
    }
    val lineAlignments = remember(sortedLines) {
        resolveSingerAlignments(sortedLines)
    }
    val mainFontFamily = remember(context, options.fontKey) {
        if (options.fontKey == "google_sans_flex") {
            GoogleSansFlexLyricsActive
        } else {
            FontManager.getFontFamilyForKey(context, options.fontKey)
        }
    }
    val bgFontFamily = remember(context, options.fontKey) {
        if (options.fontKey == "google_sans_flex") {
            GoogleSansFlexLyricsBackground
        } else {
            FontManager.getFontFamilyForKey(context, options.fontKey)
        }
    }
    val greetingAlign = remember(lineAlignments) {
        when {
            lineAlignments.isNotEmpty() && lineAlignments.all { it == TextAlign.Center } -> TextAlign.Center
            lineAlignments.isNotEmpty() && lineAlignments.all { it == TextAlign.End } -> TextAlign.End
            else -> TextAlign.Start
        }
    }
    val clipWindow = remember(sortedLines, allLyrics, currentSong?.duration) {
        computeLyricsVideoClipWindow(
            selectedLines = sortedLines,
            allLyrics = allLyrics,
            songDurationMs = currentSong?.duration ?: 0L
        )
    }

    // Seed immediately from pre-loaded export assets or extract once on IO (zero mid-video color pops)
    var extractedColors by remember(currentSong?.thumbnailUrl, initialPaletteColors) {
        mutableStateOf(initialPaletteColors ?: ExtractedPaletteColors.Default)
    }
    var fluidCoverBitmap by remember(currentSong?.thumbnailUrl, initialFluidCover) {
        mutableStateOf(initialFluidCover)
    }
    LaunchedEffect(currentSong?.thumbnailUrl, initialPaletteColors, initialFluidCover) {
        if (initialPaletteColors != null && initialFluidCover != null) return@LaunchedEffect
        val thumbUrl = currentSong?.thumbnailUrl
        val vId = currentSong?.videoId
        if (!thumbUrl.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                try {
                    val loader = context.imageLoader
                    val req = ImageRequest.Builder(context)
                        .data(thumbUrl.resizeCDN(140))
                        .size(140)
                        .allowHardware(false)
                        .build()
                    val drawable = loader.execute(req).drawable
                    val bitmap = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    if (bitmap != null) {
                        if (initialPaletteColors == null && vId != null) {
                            extractedColors = PlayerColorExtractor.extractFromBitmap(vId, bitmap)
                        }
                        if (initialFluidCover == null) {
                            fluidCoverBitmap = SeasonalShadersGlsl.prepareBlurredFluidCover(bitmap)
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    val useLowResEffects = remember(context) { isLowRamOrThermallyThrottled(context) }

    var loopingPosMs by remember(clipWindow) { mutableLongStateOf(clipWindow.startMs) }
    if (positionMsProvider == null) {
        LaunchedEffect(clipWindow, isPreviewActive) {
            if (!isPreviewActive) return@LaunchedEffect
            val totalDur = (clipWindow.endMs - clipWindow.startMs).coerceAtLeast(1500L)
            var startNanos = 0L
            while (isActive) {
                withFrameNanos { frameNanos ->
                    if (startNanos == 0L) startNanos = frameNanos
                    val elapsedMs = ((frameNanos - startNanos) / 1_000_000L) % totalDur
                    loopingPosMs = clipWindow.startMs + elapsedMs
                }
            }
        }
    }
    val posMsProvider = remember(positionMsProvider) {
        positionMsProvider ?: { loopingPosMs }
    }
    val clipTimeSecProvider = remember(posMsProvider, clipWindow.startMs) {
        { SeasonalShadersGlsl.clipRelativeTimeSec(posMsProvider(), clipWindow.startMs) }
    }

    // Lock fontScale = 1f inside the share card so device font settings never alter preview or export
    val baseDensity = LocalDensity.current
    val lockedDensity = remember(baseDensity.density) {
        Density(density = baseDensity.density, fontScale = 1f)
    }

    CompositionLocalProvider(LocalDensity provides lockedDensity) {
    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(LyricsShareAspectRatio.STORY_9_16.ratioAspect)
            .then(if (positionMsProvider == null) Modifier.clip(RoundedCornerShape(22.dp)) else Modifier)
            .then(
                if (transparentBackground) {
                    Modifier.background(Color.Transparent)
                } else {
                    Modifier.background(
                        if (options.theme == LyricsShareTheme.STATIC) extractedColors.darkMuted else Color.Black
                    )
                }
            )
    ) {
        val w = maxWidth.value
        val unit = w / REF_WIDTH_DP
        val sideDp = (REF_SIDE_DP * unit).dp
        val topDp = (REF_TOP_DP * unit).dp
        val markBottomDp = (REF_MARK_BOTTOM_DP * unit).dp
        val markGapDp = (REF_MARK_GAP_DP * unit).dp
        val headerGapDp = (REF_HEADER_GAP_DP * unit).dp

        val artSize = (38f * unit).dp
        val artCorner = (38f * 0.22f * unit).dp
        val headerArtGap = (11f * unit).dp
        val titleSize = (14f * unit).sp
        val artistSize = (14f * 0.78f * unit).sp
        val badgeIconSize = (16f * unit).dp
        val badgeGap = (6f * unit).dp
        val badgeFontSize = (14f * unit).sp

        // Background Layer: single shared GLSL ES 2.0 Fluid shader + optional seasonal palette/snow
        val seasonalTheme = remember(options.seasonalThemeId) {
            ShareSeasonalTheme.fromId(options.seasonalThemeId)
        }
        val fluidUniforms = remember(extractedColors, seasonalTheme) {
            seasonalTheme.resolveFluidUniforms(extractedColors)
        }
        val trimmedGreeting = remember(options.greetingText, seasonalTheme) {
            if (seasonalTheme != ShareSeasonalTheme.None) options.greetingText.trim() else ""
        }
        val greetingSize = (13.5f * unit).sp
        val greetingGapDp = (10f * unit).dp

        if (transparentBackground) {
            if (!renderBackgroundInGl) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.36f))
                            )
                        )
                )
            }
        } else if (options.theme == LyricsShareTheme.FLUID) {
            if (!renderBackgroundInGl) {
                val activeVideoUrl = videoStreamUrl?.takeIf { it.isNotBlank() }
                if (activeVideoUrl != null) {
                    SharePreviewVideoBackground(
                        context = context,
                        videoUrl = activeVideoUrl,
                        headers = videoStreamHeaders,
                        clipStartMs = (clipWindow.startMs + videoSyncOffsetMs).coerceAtLeast(0L),
                        clipEndMs = (clipWindow.endMs + videoSyncOffsetMs).coerceAtLeast(1500L),
                        videoAspect = videoAspect,
                        tintColor = seasonalTheme.videoTintColor ?: Color.Transparent,
                        tintStrength = seasonalTheme.videoTintStrength,
                        snowBackStrength = seasonalTheme.snowBackStrength,
                        seed = seasonalTheme.seed,
                        timeSecondsProvider = clipTimeSecProvider,
                        isActive = isPreviewActive,
                        onDecodeFailed = onVideoDecodeFailed,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    ShareFluidEglView(
                        uniforms = fluidUniforms,
                        coverBitmap = fluidCoverBitmap,
                        timeSecondsProvider = clipTimeSecProvider,
                        isActive = isPreviewActive,
                        useLowResEffects = useLowResEffects,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                extractedColors.dominant.copy(alpha = 0.88f),
                                extractedColors.darkMuted
                            )
                        )
                    )
                    .background(Color.Black.copy(alpha = 0.22f))
            )
        }

        // Shared native motion timeline (1:1 curves + interrupted-transition chaining for fast rap)
        val timeline = remember(sortedLines) { LyricsMotionTimeline(sortedLines) }
        val lineEndTimes = remember(sortedLines, allLyrics, clipWindow) {
            sortedLines.mapIndexed { idx, line ->
                sortedLines.getOrNull(idx + 1)?.startTimeMs
                    ?: allLyrics.firstOrNull { !it.isInterlude && it.startTimeMs > line.startTimeMs }?.startTimeMs
                    ?: clipWindow.endMs
            }
        }
        val parsedParts = remember(sortedLines, lineEndTimes) {
            sortedLines.mapIndexed { idx, line ->
                parseLyricLineParts(line, line.startTimeMs, lineEndTimes[idx])
            }
        }
        val mainWordLists = remember(parsedParts, sortedLines, lineEndTimes) {
            sortedLines.mapIndexed { idx, line ->
                buildMainVisualWords(parsedParts[idx].mainTimingWords, parsedParts[idx].mainContent, line.startTimeMs, lineEndTimes[idx])
            }
        }
        val bgWordLists = remember(parsedParts) {
            parsedParts.map { p ->
                buildBracketVisualWords(p.bracketTimingWords, p.bracketContent, p.bgStartMs, p.bgEndMs)
            }
        }
        val lineSweepEnds = remember(sortedLines, lineEndTimes) {
            LongArray(sortedLines.size) { idx ->
                getLineSweepEndTimeMs(sortedLines[idx], lineEndTimes[idx])
            }
        }

        // Pre-measure line tops deterministically with TextMeasurer so export frame 0 starts anchored
        val measurer = rememberTextMeasurer()
        val viewportDensity = LocalDensity.current
        val lyricsAreaWidthPx = with(viewportDensity) { ((w - 2f * REF_SIDE_DP * unit).coerceAtLeast(1f)).dp.roundToPx() }
        val lineTopsPx = remember(sortedLines, parsedParts, lineAlignments, mainFontFamily, bgFontFamily, unit, lyricsAreaWidthPx, viewportDensity) {
            val tops = FloatArray(sortedLines.size)
            var cursorY = 0f
            val spacerPx = with(viewportDensity) { (LyricsMotionSpec.SPACER_OTHER_DP * unit).dp.toPx() }
            val padVertPx = with(viewportDensity) { (LyricsMotionSpec.LINE_PAD_VERT_DP * unit).dp.toPx() } * 2f
            val bgGapPx = with(viewportDensity) { (4f * unit).dp.toPx() }
            for (idx in sortedLines.indices) {
                tops[idx] = cursorY
                val align = lineAlignments.getOrElse(idx) { TextAlign.Start }
                val isCenter = align == TextAlign.Center
                val sidePadDp = if (isCenter) 40f * unit else (LyricsMotionSpec.LINE_PAD_START_DP + LyricsMotionSpec.LINE_PAD_END_DP) * unit
                val textWidthPx = (lyricsAreaWidthPx - with(viewportDensity) { sidePadDp.dp.roundToPx() }).coerceAtLeast(1)
                val mainStyle = TextStyle(
                    fontFamily = mainFontFamily,
                    fontSize = (LyricsMotionSpec.MAIN_FONT_SP * unit).sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = (LyricsMotionSpec.MAIN_LINE_HEIGHT_SP * unit).sp,
                    letterSpacing = (LyricsMotionSpec.MAIN_LETTER_SPACING_SP * unit).sp,
                    textAlign = align,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                )
                val p = parsedParts[idx]
                var h = padVertPx
                if (p.mainContent.isNotEmpty()) {
                    h += measurer.measure(p.mainContent, mainStyle, constraints = Constraints(maxWidth = textWidthPx)).size.height
                }
                if (p.bracketContent != null && p.isStandaloneBackground) {
                    val bgStyle = TextStyle(
                        fontFamily = bgFontFamily,
                        fontSize = (LyricsMotionSpec.BG_FONT_SP * unit).sp,
                        fontWeight = FontWeight.Medium,
                        fontStyle = FontStyle.Italic,
                        lineHeight = (LyricsMotionSpec.BG_LINE_HEIGHT_SP * unit).sp,
                        letterSpacing = (LyricsMotionSpec.BG_LETTER_SPACING_SP * unit).sp,
                        textAlign = align,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    )
                    h += bgGapPx + measurer.measure(p.bracketContent, bgStyle, constraints = Constraints(maxWidth = textWidthPx)).size.height
                }
                cursorY += h + spacerPx
            }
            tops
        }
        val estimatedTotalContentPx = remember(lineTopsPx, unit, viewportDensity) {
            (lineTopsPx.lastOrNull() ?: 0f) + with(viewportDensity) { (140f * unit).dp.toPx() }
        }
        var lyricsViewportHeightPx by remember { mutableIntStateOf(0) }
        val anchorOffsetPx = maxOf(
            lyricsViewportHeightPx * LyricsMotionSpec.ANCHOR_OFFSET_FRACTION,
            with(viewportDensity) { (LyricsMotionSpec.ANCHOR_OFFSET_MIN_DP * unit).dp.toPx() }
        )
        val scratchStates = remember(sortedLines.size) { Array(sortedLines.size) { FloatArray(3) } }

        // SongHeader + Clipped Edge-Faded Shared Lyrics Stage + Optional Greeting + Always-On Watermark
        Layout(
            contents = listOf(
                {
                    // 1. SongHeader
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (options.showArtwork && !currentSong?.thumbnailUrl.isNullOrBlank()) {
                            SpatialImage(
                                model = currentSong.thumbnailUrl,
                                contentDescription = currentSong.title,
                                size = ImageSemanticSize.ThumbnailSmall,
                                shape = RoundedCornerShape(artCorner),
                                contentScale = ContentScale.Crop,
                                innerBorder = SpatialImageDefaults.innerBorder(color = Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier.size(artSize)
                            )
                            Spacer(Modifier.width(headerArtGap))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentSong?.title ?: "Unknown Track",
                                fontFamily = mainFontFamily,
                                color = Color.White,
                                fontSize = titleSize,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5f * unit).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentSong?.artist ?: "Unknown Artist",
                                fontFamily = bgFontFamily,
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = artistSize,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.2f * unit).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                {
                    // 2. Shared native lyrics stage (32.sp * unit, ~1.4x old size, wraps cleanly, zero romanization)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { lyricsViewportHeightPx = it.height }
                            .clipToBounds()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithCache {
                                val h = size.height
                                val fadeBrush = if (h > 0f) {
                                    val topFadePx = (36f * unit).dp.toPx().coerceAtMost(h * 0.14f)
                                    val botFadePx = (52f * unit).dp.toPx().coerceAtMost(h * 0.20f)
                                    val topRatio = (topFadePx / h).coerceIn(0f, 0.35f)
                                    val botRatio = (1f - (botFadePx / h)).coerceIn(topRatio, 1f)
                                    Brush.verticalGradient(
                                        0.0f to Color.Transparent,
                                        topRatio to Color.Black,
                                        botRatio to Color.Black,
                                        1.0f to Color.Transparent,
                                    )
                                } else null
                                onDrawWithContent {
                                    drawContent()
                                    if (fadeBrush != null) {
                                        drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
                                    }
                                }
                            }
                    ) {
                        val posSnapshot = posMsProvider()
                        val activeIdx = timeline.activeIndexAt(posSnapshot)
                        val maxScrollPx = (estimatedTotalContentPx - lyricsViewportHeightPx.toFloat()).coerceAtLeast(0f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val scrollPx = timeline.scrollOffsetPxAt(posMsProvider(), lineTopsPx, anchorOffsetPx, maxScrollPx)
                                    translationY = -scrollPx
                                },
                            verticalArrangement = Arrangement.spacedBy((LyricsMotionSpec.SPACER_OTHER_DP * unit).dp)
                        ) {
                            sortedLines.forEachIndexed { idx, line ->
                                androidx.compose.runtime.key(line.startTimeMs, idx) {
                                    val p = parsedParts[idx]
                                    val lineState = scratchStates[idx]
                                    timeline.evaluateLineStateAt(idx, posSnapshot, lineState)
                                    val isVisuallyActive = idx == activeIdx ||
                                        (lineSweepEnds[idx] > line.startTimeMs && posSnapshot in line.startTimeMs until lineSweepEnds[idx])
                                    val isBracketActive = posSnapshot in
                                        (p.bgStartMs - LyricsMotionSpec.BG_ACTIVE_LEAD_MS)..(p.bgEndMs + LyricsMotionSpec.BG_ACTIVE_TAIL_MS)
                                    val fxModifier = if (seasonalTheme.activeLineGlowColor != null || seasonalTheme.sparkleEnabled) {
                                        Modifier.seasonalActiveLineFx(
                                            glowColor = seasonalTheme.activeLineGlowColor,
                                            sparkleEnabled = seasonalTheme.sparkleEnabled,
                                            lineStartMs = line.startTimeMs,
                                            lineIndex = idx,
                                            seed = seasonalTheme.seed,
                                            activeStrengthProvider = {
                                                timeline.evaluateLineStateAt(idx, posMsProvider(), lineState)
                                                ((lineState[0] - LyricsMotionSpec.ALPHA_FUTURE_OTHER) /
                                                    (LyricsMotionSpec.ALPHA_ACTIVE - LyricsMotionSpec.ALPHA_FUTURE_OTHER)).coerceIn(0f, 1f)
                                            },
                                            positionMsProvider = posMsProvider,
                                        )
                                    } else {
                                        Modifier
                                    }

                                    SharedShareLyricsLineRow(
                                        line = line,
                                        parts = p,
                                        visualWords = mainWordLists[idx],
                                        bracketVisualWords = bgWordLists[idx],
                                        lineTextAlign = lineAlignments.getOrElse(idx) { TextAlign.Start },
                                        isKaraoke = line.isWordByWord && line.words.isNotEmpty(),
                                        isVisuallyActive = isVisuallyActive,
                                        isBracketActive = isBracketActive,
                                        bgVocalProgressProvider = {
                                            timeline.bgVocalProgressAt(posMsProvider(), p.bgStartMs, p.bgEndMs, p.isStandaloneBackground)
                                        },
                                        alphaProvider = {
                                            timeline.evaluateLineStateAt(idx, posMsProvider(), lineState)
                                            lineState[0]
                                        },
                                        scaleProvider = {
                                            timeline.evaluateLineStateAt(idx, posMsProvider(), lineState)
                                            lineState[1]
                                        },
                                        translationYProvider = {
                                            timeline.staggerLagPxAt(posMsProvider(), idx, lineTopsPx, anchorOffsetPx, maxScrollPx)
                                        },
                                        blurDp = lineState[2],
                                        mainFontFamily = mainFontFamily,
                                        bgFontFamily = bgFontFamily,
                                        unit = unit,
                                        contentColor = Color.White,
                                        density = viewportDensity,
                                        currentPositionMsProvider = posMsProvider,
                                        activeLineFx = fxModifier,
                                    )
                                }
                            }
                        }
                    }
                },
                {
                    // 3. SpatialFlowMark pinned at bottom (always on)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_applogo),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(badgeIconSize)
                        )
                        Spacer(Modifier.width(badgeGap))
                        Text(
                            text = "SpatialFlow",
                            fontFamily = mainFontFamily,
                            color = Color.White,
                            fontSize = badgeFontSize,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4f * unit).sp
                        )
                    }
                },
                {
                    // 4. Optional seasonal greeting (hidden when empty; fades in over last seconds)
                    if (trimmedGreeting.isNotEmpty()) {
                        Text(
                            text = trimmedGreeting,
                            fontFamily = mainFontFamily,
                            color = seasonalTheme.activeLineGlowColor ?: Color.White,
                            fontSize = greetingSize,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2f * unit).sp,
                            textAlign = greetingAlign,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = ShareSeasonalTheme.greetingFadeAlpha(
                                        posMs = posMsProvider(),
                                        clipEndMs = clipWindow.endMs,
                                        fadeInSec = seasonalTheme.greetingFadeInSec,
                                        greetingText = trimmedGreeting,
                                    )
                                }
                        )
                    } else {
                        Spacer(Modifier.size(0.dp))
                    }
                }
            ),
            modifier = Modifier.fillMaxSize()
        ) { (headerPart, wordsPart, markPart, greetingPart), constraints ->
            val side = sideDp.roundToPx()
            val contentW = (constraints.maxWidth - 2 * side).coerceAtLeast(1)
            val loose = Constraints(maxWidth = contentW)

            val header = headerPart.first().measure(loose)
            val mark = markPart.first().measure(loose)
            val greeting = greetingPart.first().measure(loose)

            val markTop = constraints.maxHeight - markBottomDp.roundToPx() - mark.height
            val hasGreeting = trimmedGreeting.isNotEmpty() && greeting.height > 0
            val greetingTop = if (hasGreeting) {
                markTop - greetingGapDp.roundToPx() - greeting.height
            } else {
                markTop
            }
            val gap = headerGapDp.roundToPx()
            val areaTop = topDp.roundToPx()
            val areaBottom = (greetingTop - markGapDp.roundToPx()).coerceAtLeast(areaTop + header.height + gap + 1)
            val wordsTop = areaTop + header.height + gap
            val wordsMaxH = (areaBottom - wordsTop).coerceAtLeast(1)
            val words = wordsPart.first().measure(
                Constraints(minWidth = contentW, maxWidth = contentW, minHeight = wordsMaxH, maxHeight = wordsMaxH)
            )

            layout(constraints.maxWidth, constraints.maxHeight) {
                header.place(side, areaTop)
                words.place(side, wordsTop)
                if (hasGreeting) {
                    greeting.place(side, greetingTop)
                }
                mark.place(side, markTop)
            }
        }

        // Foreground seasonal overlay (top-edge twinkling string lights + sparse faint front snow)
        if (!renderBackgroundInGl && seasonalTheme.hasForegroundEffects) {
            ShareForegroundEglView(
                lightsEnabled = seasonalTheme.stringLightsEnabled,
                snowStrength = seasonalTheme.snowFrontStrength,
                seed = seasonalTheme.seed,
                timeSecondsProvider = clipTimeSecProvider,
                isActive = isPreviewActive,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
    }
}

/**
 * Muted preview ExoPlayer wired directly into [ShareVideoOesEglView]'s external OES `Surface`
 * so YouTube video previews run through the single shared GLSL ES 2.0 video shader body.
 */
@AndroidXOptIn(UnstableApi::class)
@Composable
private fun SharePreviewVideoBackground(
    context: android.content.Context,
    videoUrl: String,
    headers: Map<String, String>,
    clipStartMs: Long,
    clipEndMs: Long,
    videoAspect: Float,
    tintColor: Color,
    tintStrength: Float,
    snowBackStrength: Float,
    seed: Float,
    timeSecondsProvider: () -> Float,
    isActive: Boolean,
    onDecodeFailed: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val player = remember(videoUrl, clipStartMs, clipEndMs) {
        ExoPlayer.Builder(context.applicationContext)
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                val factory = DefaultMediaSourceFactory(
                    OkHttpDataSource.Factory(YouTubeVideoHttp.client)
                        .setDefaultRequestProperties(headers)
                )
                val item = MediaItem.Builder()
                    .setUri(videoUrl)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clipStartMs)
                            .setEndPositionMs(clipEndMs)
                            .setRelativeToDefaultPosition(false)
                            .build()
                    )
                    .build()
                setMediaSource(factory.createMediaSource(item))
                prepare()
            }
    }

    LaunchedEffect(player, isActive) {
        player.playWhenReady = isActive
    }

    DisposableEffect(player, onDecodeFailed) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                onDecodeFailed?.invoke()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    var targetSurface by remember { mutableStateOf<Surface?>(null) }
    DisposableEffect(player, targetSurface) {
        player.setVideoSurface(targetSurface)
        onDispose {
            if (targetSurface != null) player.clearVideoSurface(targetSurface)
        }
    }

    ShareVideoOesEglView(
        videoAspect = videoAspect,
        dimFactor = 0.54f,
        tintColor = tintColor,
        tintStrength = tintStrength,
        snowBackStrength = snowBackStrength,
        seed = seed,
        timeSecondsProvider = timeSecondsProvider,
        onVideoSurfaceChanged = { targetSurface = it },
        isActive = isActive,
        modifier = modifier,
    )
}

/**
 * Material 3 Expressive Dialog shown when video export cannot obtain/decode synced audio.
 * Never allows silently exporting a silent lyrics video.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsAudioErrorDialog(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = "Audio Unavailable",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shapes = ExpressiveButtonTokens.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Close", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onRetry,
                        shapes = ExpressiveButtonTokens.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Dialog for pure MP4 lyrics video export.
 * Delegates to [ExpressiveMediaExportDialog] so video and image exports share the exact same UI.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsVideoExportDialog(
    progress: Float,
    stageText: String,
    options: LyricsShareImageOptions,
    onCancel: () -> Unit
) {
    ExpressiveMediaExportDialog(
        progress = progress,
        stageText = stageText,
        subtitle = "${options.videoQuality.label} • 9:16 • 30 fps",
        onCancel = onCancel
    )
}

/**
 * Shared Material 3 Expressive export dialog used by Lyrics Video Export,
 * Recap MP4 Export, and Recap Image Export.
 * Uses determinate CircularWavyProgressIndicator with smooth interpolated progress.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveMediaExportDialog(
    progress: Float,
    stageText: String,
    subtitle: String,
    onCancel: () -> Unit
) {
    var highWater by remember { mutableFloatStateOf(0f) }
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped > highWater) highWater = clamped
    val animatedProgress by animateFloatAsState(
        targetValue = highWater,
        animationSpec = tween(
            durationMillis = 180,
            easing = LinearOutSlowInEasing
        ),
        label = "MediaExportProgress"
    )
    val enterScale = remember { Animatable(0.88f) }
    LaunchedEffect(Unit) {
        enterScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        )
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = enterScale.value
                    scaleY = enterScale.value
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(120.dp)
                ) {
                    CircularWavyProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${(animatedProgress * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AnimatedContent(
                        targetState = stageText,
                        transitionSpec = {
                            (fadeIn(tween(200)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(150))
                        },
                        label = "ExportStageText"
                    ) { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onCancel,
                    shapes = ExpressiveButtonTokens.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
