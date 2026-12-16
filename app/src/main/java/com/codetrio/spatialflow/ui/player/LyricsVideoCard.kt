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
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsActive
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsBackground
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsSub
import com.codetrio.spatialflow.util.ComposeToImage
import com.codetrio.spatialflow.util.computeLyricsVideoClipWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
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
 * Auto-sizes all selected lines to fit cleanly above the SpatialFlow watermark with deterministic
 * per-word sweep animation and SpatialFlow typography.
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
    positionMsProvider: (() -> Long)? = null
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

    // Extract palette & pre-blurred cover once for fast zero-lag offscreen export
    var extractedColors by remember(currentSong?.thumbnailUrl) { mutableStateOf(ExtractedPaletteColors.Default) }
    var preBlurredCover by remember(currentSong?.thumbnailUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(currentSong?.thumbnailUrl) {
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
                        if (vId != null) {
                            extractedColors = PlayerColorExtractor.extractFromBitmap(vId, bitmap)
                        }
                        preBlurredCover = ComposeToImage.stackBlur(bitmap, 24).asImageBitmap()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    var loopingPosMs by remember(clipWindow) { mutableLongStateOf(clipWindow.startMs) }
    if (positionMsProvider == null) {
        LaunchedEffect(clipWindow) {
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

        // Background Layer
        val cloudPalette = remember(extractedColors) {
            listOf(
                extractedColors.vibrant,
                extractedColors.accent,
                extractedColors.dominant,
                extractedColors.darkMuted
            )
        }

        if (transparentBackground) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.36f))
                        )
                    )
            )
        } else if (options.theme == LyricsShareTheme.FLUID) {
            if (positionMsProvider != null) {
                if (preBlurredCover != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(extractedColors.darkMuted)
                    ) {
                        Image(
                            bitmap = preBlurredCover!!,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = 0.78f }
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(extractedColors.darkMuted)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val scrimBrush = Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.38f))
                            )
                            onDrawBehind {
                                val phase = ((posMsProvider() % 22_000L) / 22_000f) * (2f * PI.toFloat())
                                drawAmbientFluidClouds(cloudPalette, phase, scrimBrush)
                            }
                        }
                )
            } else {
                AppleMusicBackground(
                    song = currentSong,
                    canvasArtwork = canvasArtwork,
                    isPlaying = true,
                    isLyricsModeEnabled = true,
                    allowCanvas = true,
                    allowImmersiveForeground = false,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.32f))
                            )
                        )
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
                                if (sweepLine != null) {
                                    VideoLyricSweepText(
                                        line = sweepLine,
                                        unlitText = unlit,
                                        litText = lit,
                                        style = lineStyle,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Text(
                                        text = text,
                                        style = lineStyle,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (!line.romanizedContent.isNullOrBlank()) {
                                    Text(
                                        text = line.romanizedContent.trim(),
                                        style = readingStyle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (sweepLine != null) {
                                                    Modifier.graphicsLayer { alpha = 0.6f + 0.4f * sweepLine.activeZoom.floatValue }
                                                } else Modifier
                                            )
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
                    // 3. SpatialFlowMark pinned at bottom
                    if (options.showWatermark) {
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
                    } else {
                        Spacer(Modifier.size(0.dp))
                    }
                }
            ),
            modifier = Modifier.fillMaxSize()
        ) { (headerPart, wordsPart, markPart), constraints ->
            val side = sideDp.roundToPx()
            val contentW = (constraints.maxWidth - 2 * side).coerceAtLeast(1)
            val loose = Constraints(maxWidth = contentW)

            val header = headerPart.first().measure(loose)
            val words = wordsPart.first().measure(loose)
            val mark = markPart.first().measure(loose)

            val markTop = constraints.maxHeight - markBottomDp.roundToPx() - mark.height
            val gap = headerGapDp.roundToPx()
            val areaTop = topDp.roundToPx()
            val areaBottom = markTop - markGapDp.roundToPx()
            val block = header.height + gap + words.height
            val top = areaTop + ((areaBottom - areaTop - block) / 2).coerceAtLeast(0)

            layout(constraints.maxWidth, constraints.maxHeight) {
                header.place(side, top)
                words.place(side, top + header.height + gap)
                if (options.showWatermark) {
                    mark.place(side, markTop)
                }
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
                if (!line.romanizedContent.isNullOrBlank()) {
                    total += measurer.measure(line.romanizedContent.trim(), sub, constraints = Constraints(maxWidth = widthPx)).size.height
                }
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

private fun DrawScope.drawAmbientFluidClouds(palette: List<Color>, phase: Float, scrimBrush: Brush) {
    val count = minOf(palette.size, 5)
    val minDim = size.minDimension
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val color = palette[i]
        val angle = phase * (0.7f + i * 0.19f) + i * 1.3f
        val center = Offset(
            w * (0.3f + 0.2f * (i % 3)) + w * 0.22f * cos(angle),
            h * (0.2f + 0.16f * (i % 4)) + h * 0.12f * sin(angle)
        )
        val radius = minDim * (0.7f + 0.1f * (i % 2))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f)),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
    drawRect(scrimBrush)
}

/**
 * Material 3 Expressive Dialog for pure MP4 lyrics video export.
 * Uses determinate CircularWavyProgressIndicator with smooth spring-interpolated progress.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsVideoExportDialog(
    progress: Float,
    stageText: String,
    options: LyricsShareImageOptions,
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
        label = "VideoExportProgress"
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
                        text = "${options.videoQuality.label} • 9:16 • 30 fps",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onCancel,
                    shapes = ExpressiveButtonTokens.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
