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
import com.codetrio.spatialflow.ui.player.share.VideoLyricLineSpec
import com.codetrio.spatialflow.ui.player.share.VideoLyricSweepText
import com.codetrio.spatialflow.ui.player.share.dimmedLyricColorOf
import com.codetrio.spatialflow.ui.player.share.rememberVideoLyricSweepState
import com.codetrio.spatialflow.ui.player.share.theme.SeasonalShadersGlsl
import com.codetrio.spatialflow.ui.player.share.theme.ShareFluidEglView
import com.codetrio.spatialflow.ui.player.share.theme.ShareForegroundEglView
import com.codetrio.spatialflow.ui.player.share.theme.ShareSeasonalTheme
import com.codetrio.spatialflow.ui.player.share.theme.seasonalActiveLineFx
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsActive
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsBackground
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsSub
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
private const val REF_HEIGHT_DP = 640f
private const val REF_SIDE_DP = 34f
private const val REF_TOP_DP = 70f
private const val REF_MARK_BOTTOM_DP = 44f
private const val REF_MARK_GAP_DP = 28f
private const val REF_HEADER_GAP_DP = 22f
private const val REF_LINE_GAP_DP = 2f
private const val BASE_LYRIC_SP = 23f
private const val MIN_LYRIC_SP = 12f
private const val SUBTITLE_SCALE = 0.5f
private const val SUBTITLE_ALPHA = 0.72f
private const val REF_WORDS_ROOM_DP =
    REF_HEIGHT_DP - REF_TOP_DP - REF_MARK_BOTTOM_DP - 16f - REF_MARK_GAP_DP - 38f - REF_HEADER_GAP_DP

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
) {
    val context = LocalContext.current
    val sortedLines = remember(selectedLines) {
        selectedLines.filter { !it.isInterlude && it.content.isNotBlank() }.sortedBy { it.startTimeMs }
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

    val composeTextAlign = when (options.textAlign) {
        LyricsShareTextAlign.LEFT -> TextAlign.Left
        LyricsShareTextAlign.CENTER -> TextAlign.Center
        LyricsShareTextAlign.RIGHT -> TextAlign.Right
    }
    val horizontalAlignment = when (options.textAlign) {
        LyricsShareTextAlign.LEFT -> Alignment.Start
        LyricsShareTextAlign.CENTER -> Alignment.CenterHorizontally
        LyricsShareTextAlign.RIGHT -> Alignment.End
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
        val lineGapDp = (REF_LINE_GAP_DP * unit).dp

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
                ShareFluidEglView(
                    uniforms = fluidUniforms,
                    coverBitmap = fluidCoverBitmap,
                    timeSecondsProvider = clipTimeSecProvider,
                    isActive = isPreviewActive,
                    useLowResEffects = useLowResEffects,
                    modifier = Modifier.fillMaxSize()
                )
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

        // Auto-fit text size across all picked lines (BASE_LYRIC_SP -> MIN_LYRIC_SP)
        val baseSp = rememberFittedLyricSize(
            lines = sortedLines,
            unit = unit,
            textAlign = composeTextAlign
        )
        val mainStyle = remember(baseSp, unit, composeTextAlign) {
            TextStyle(
                fontFamily = GoogleSansFlexLyricsActive,
                fontWeight = FontWeight.Bold,
                fontSize = (baseSp * unit).sp,
                lineHeight = ((baseSp * 1.24f) * unit).sp,
                letterSpacing = (-1f * unit).sp,
                color = Color.White,
                textAlign = composeTextAlign
            )
        }
        val readingStyle = remember(baseSp, unit, composeTextAlign) {
            TextStyle(
                fontFamily = GoogleSansFlexLyricsSub,
                fontWeight = FontWeight.Medium,
                fontSize = (baseSp * SUBTITLE_SCALE * unit).sp,
                lineHeight = ((baseSp * SUBTITLE_SCALE * 1.32f) * unit).sp,
                letterSpacing = (-0.3f * unit).sp,
                color = Color.White.copy(alpha = SUBTITLE_ALPHA),
                textAlign = composeTextAlign
            )
        }
        val bgStyle = remember(baseSp, unit, composeTextAlign) {
            TextStyle(
                fontFamily = GoogleSansFlexLyricsBackground,
                fontWeight = FontWeight.Medium,
                fontStyle = FontStyle.Italic,
                fontSize = (baseSp * 0.65f * unit).sp,
                lineHeight = ((baseSp * 0.65f * 1.28f) * unit).sp,
                letterSpacing = (-0.2f * unit).sp,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = composeTextAlign
            )
        }

        val specs = remember(sortedLines, allLyrics, clipWindow) {
            sortedLines.mapIndexed { idx, line ->
                val nextMs = sortedLines.getOrNull(idx + 1)?.startTimeMs
                    ?: allLyrics.firstOrNull { !it.isInterlude && it.startTimeMs > line.startTimeMs }?.startTimeMs
                    ?: clipWindow.endMs
                VideoLyricLineSpec(line.content.trim(), line, nextMs, isBackground = line.isBackground)
            }
        }
        val bgSpecIndexMap = remember(sortedLines) {
            var cursor = 0
            sortedLines.map { line ->
                if (!line.backgroundContent.isNullOrBlank()) cursor++ else -1
            }
        }
        val bgSpecs = remember(sortedLines, allLyrics, clipWindow) {
            sortedLines.mapIndexedNotNull { idx, line ->
                val bgText = line.backgroundContent?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
                val nextMs = sortedLines.getOrNull(idx + 1)?.startTimeMs
                    ?: allLyrics.firstOrNull { !it.isInterlude && it.startTimeMs > line.startTimeMs }?.startTimeMs
                    ?: clipWindow.endMs
                VideoLyricLineSpec(bgText, line, nextMs, isBackground = true)
            }
        }
        val sweepState = rememberVideoLyricSweepState(specs = specs, positionMs = posMsProvider)
        val bgSweepState = rememberVideoLyricSweepState(specs = bgSpecs, positionMs = posMsProvider)
        val ink = Color.White
        val unlitInk = dimmedLyricColorOf(ink)
        val bgInk = Color.White.copy(alpha = 0.78f)
        val bgUnlitInk = dimmedLyricColorOf(bgInk)

        // Centered SongHeader + Lyrics block inside the safe area, SpatialFlow watermark pinned at bottom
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
                                fontFamily = GoogleSansFlexLyricsActive,
                                color = Color.White,
                                fontSize = titleSize,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5f * unit).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentSong?.artist ?: "Unknown Artist",
                                fontFamily = GoogleSansFlexLyricsSub,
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
                    // 2. All picked lines together (no scrolling, auto-fit)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(lineGapDp),
                        horizontalAlignment = horizontalAlignment,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        sortedLines.forEachIndexed { idx, line ->
                            androidx.compose.runtime.key(line.startTimeMs, idx) {
                                val text = line.content.trim()
                                val sweepLine = sweepState.lines.getOrNull(idx)
                                val lineStyle = if (line.isBackground) bgStyle else mainStyle
                                val lineLitInk = if (line.isBackground) bgInk else ink
                                val lineUnlitInk = if (line.isBackground) bgUnlitInk else unlitInk
                                val unlit = remember(text, lineUnlitInk) {
                                    AnnotatedString(text, spanStyle = SpanStyle(color = lineUnlitInk))
                                }
                                val lit = remember(text, lineLitInk) {
                                    AnnotatedString(text, spanStyle = SpanStyle(color = lineLitInk))
                                }
                                val fxModifier = if (seasonalTheme.activeLineGlowColor != null || seasonalTheme.sparkleEnabled) {
                                    Modifier.seasonalActiveLineFx(
                                        glowColor = seasonalTheme.activeLineGlowColor,
                                        sparkleEnabled = seasonalTheme.sparkleEnabled,
                                        lineStartMs = line.startTimeMs,
                                        lineIndex = idx,
                                        seed = seasonalTheme.seed,
                                        activeStrengthProvider = { sweepLine?.activeZoom?.floatValue ?: 0f },
                                        positionMsProvider = posMsProvider,
                                    )
                                } else {
                                    Modifier
                                }
                                if (sweepLine != null) {
                                    VideoLyricSweepText(
                                        line = sweepLine,
                                        unlitText = unlit,
                                        litText = lit,
                                        style = lineStyle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(fxModifier)
                                    )
                                } else {
                                    Text(
                                        text = text,
                                        style = lineStyle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(fxModifier)
                                    )
                                }

                                if (!line.backgroundContent.isNullOrBlank()) {
                                    val bgText = line.backgroundContent.trim()
                                    val bgIdx = bgSpecIndexMap.getOrElse(idx) { -1 }
                                    val bgSweepLine = if (bgIdx >= 0) bgSweepState.lines.getOrNull(bgIdx) else null
                                    val bgUnlit = remember(bgText, bgUnlitInk) {
                                        AnnotatedString(bgText, spanStyle = SpanStyle(color = bgUnlitInk))
                                    }
                                    val bgLit = remember(bgText, bgInk) {
                                        AnnotatedString(bgText, spanStyle = SpanStyle(color = bgInk))
                                    }
                                    if (bgSweepLine != null) {
                                        VideoLyricSweepText(
                                            line = bgSweepLine,
                                            unlitText = bgUnlit,
                                            litText = bgLit,
                                            style = bgStyle,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        Text(
                                            text = bgText,
                                            style = bgStyle,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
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
                            fontFamily = GoogleSansFlexLyricsActive,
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
                            fontFamily = GoogleSansFlexLyricsActive,
                            color = seasonalTheme.activeLineGlowColor ?: Color.White,
                            fontSize = greetingSize,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2f * unit).sp,
                            textAlign = composeTextAlign,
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
            val words = wordsPart.first().measure(loose)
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
            val areaBottom = greetingTop - markGapDp.roundToPx()
            val block = header.height + gap + words.height
            val top = areaTop + ((areaBottom - areaTop - block) / 2).coerceAtLeast(0)

            layout(constraints.maxWidth, constraints.maxHeight) {
                header.place(side, top)
                words.place(side, top + header.height + gap)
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

@Composable
private fun rememberFittedLyricSize(
    lines: List<LyricLine>,
    unit: Float,
    textAlign: TextAlign
): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(lines, unit, textAlign, density) {
        val widthPx = with(density) { ((REF_WIDTH_DP - REF_SIDE_DP * 2f) * unit).dp.roundToPx() }.coerceAtLeast(1)
        val roomPx = with(density) { (REF_WORDS_ROOM_DP * unit).dp.toPx() }.coerceAtLeast(1f)
        val lineGapPx = with(density) { (REF_LINE_GAP_DP * unit).dp.toPx() }

        fun heightAt(spSize: Float): Float {
            val main = TextStyle(
                fontFamily = GoogleSansFlexLyricsActive,
                fontWeight = FontWeight.Bold,
                fontSize = (spSize * unit).sp,
                lineHeight = ((spSize * 1.24f) * unit).sp,
                letterSpacing = (-1f * unit).sp,
                textAlign = textAlign
            )
            val sub = TextStyle(
                fontFamily = GoogleSansFlexLyricsSub,
                fontWeight = FontWeight.Medium,
                fontSize = (spSize * SUBTITLE_SCALE * unit).sp,
                lineHeight = ((spSize * SUBTITLE_SCALE * 1.32f) * unit).sp,
                letterSpacing = (-0.3f * unit).sp,
                textAlign = textAlign
            )
            var total = 0f
            lines.forEach { line ->
                total += measurer.measure(line.content.trim(), main, constraints = Constraints(maxWidth = widthPx)).size.height
                if (!line.backgroundContent.isNullOrBlank()) {
                    total += measurer.measure(line.backgroundContent.trim(), sub, constraints = Constraints(maxWidth = widthPx)).size.height
                }
            }
            return total + lineGapPx * (lines.size - 1).coerceAtLeast(0)
        }

        val full = heightAt(BASE_LYRIC_SP)
        if (full <= roomPx) return@remember BASE_LYRIC_SP
        var size = (BASE_LYRIC_SP * sqrt(roomPx / full)).coerceAtLeast(MIN_LYRIC_SP)
        while (size > MIN_LYRIC_SP && heightAt(size) > roomPx) {
            size -= 1f
        }
        size
    }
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
