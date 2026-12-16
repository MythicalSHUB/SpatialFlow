package com.codetrio.spatialflow.ui.player.video

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.data.lyrics.LyricLine
import com.codetrio.spatialflow.data.lyrics.LyricWord
import com.codetrio.spatialflow.ui.theme.GoogleSansFlexLyricsActive
import kotlinx.coroutines.isActive
import kotlin.math.abs

/**
 * Unified typography for subtitles matching the main player lyrics in Type.kt.
 * Uses GoogleSansFlexLyricsActive variable font metrics with platform padding removed
 * to eliminate sub-pixel rasterization ghosting and double text.
 */
private val SubtitleLyricsStyle = TextStyle(
    fontFamily = GoogleSansFlexLyricsActive,
    fontSize = 19.sp,
    fontWeight = FontWeight.SemiBold,
    lineHeight = 25.sp,
    letterSpacing = (-0.2).sp,
    textAlign = TextAlign.Center,
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

/**
 * BetterLyrics Subtitle-style synchronized lyrics overlay for video playback.
 * Matches Firefox / YouTube Music PiP subtitle pill styling (crisp, rounded, typography).
 *
 * - Word-by-word (Karaoke): Real syllable timing with GPU draw-pass masking (BlendMode.DstIn)
 * - Line-synced: Instant crisp bold illumination without artificial sweeping lag
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BetterLyricsVideoSubtitles(
    lyrics: List<LyricLine>? = null,
    plainLyrics: String? = null,
    currentPositionProvider: () -> Int,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    // ── High-precision Sub-frame Monotonic Clock ──
    var interpolatedPositionMs by remember { mutableFloatStateOf(currentPositionProvider().toFloat()) }
    val isPlayingState by rememberUpdatedState(isPlaying)

    LaunchedEffect(Unit) {
        var lastSystemNanos = System.nanoTime()
        while (isActive) {
            withFrameNanos { frameNanos ->
                val deltaNanos = frameNanos - lastSystemNanos
                lastSystemNanos = frameNanos

                val actualMs = currentPositionProvider().toFloat()
                if (isPlayingState) {
                    val deltaMs = (deltaNanos / 1_000_000f)
                    val projected = interpolatedPositionMs + deltaMs
                    val drift = actualMs - projected

                    if (abs(drift) > 800f) {
                        interpolatedPositionMs = actualMs
                    } else {
                        // Smooth monotonic forward progression with gentle 8% drift convergence
                        interpolatedPositionMs = (projected + drift * 0.08f).coerceAtLeast(interpolatedPositionMs)
                    }
                } else {
                    interpolatedPositionMs = actualMs
                }
            }
        }
    }

    val currentPositionMsProvider: () -> Long = { interpolatedPositionMs.toLong() }

    // 1. Find current active synced lyric line
    val activeLine by remember(lyrics) {
        derivedStateOf {
            if (lyrics.isNullOrEmpty()) return@derivedStateOf null
            val currentMs = interpolatedPositionMs.toLong()
            var lineIndex = -1
            for (i in lyrics.indices) {
                val line = lyrics[i]
                val nextLineStart = lyrics.subList(i + 1, lyrics.size)
                    .firstOrNull { it.startTimeMs > line.startTimeMs }?.startTimeMs
                    ?: (line.startTimeMs + 8000L)
                val maxLineDuration = if (line.words.isNotEmpty()) {
                    val lastWord = line.words.last()
                    (lastWord.absoluteStartTimeMs + lastWord.durationMs - line.startTimeMs).coerceAtLeast(1500L) + 1200L
                } else {
                    // Line-synced: stay active until next line starts, capped at 10s for long interludes
                    val gap = nextLineStart - line.startTimeMs
                    if (gap in 1L..10000L) gap else 8000L
                }
                val lineEnd = (line.startTimeMs + maxLineDuration).coerceAtMost(nextLineStart)

                if (currentMs in line.startTimeMs until lineEnd) {
                    if (line.content.isNotBlank() && !line.isInterlude) {
                        lineIndex = i
                        break
                    }
                }
            }
            if (lineIndex >= 0) lyrics[lineIndex] else null
        }
    }

    // 2. Format plain lyrics if synced lyrics unavailable
    val plainLyricsText = remember(plainLyrics, lyrics) {
        if (!lyrics.isNullOrEmpty() || plainLyrics.isNullOrBlank()) null
        else {
            val lines = plainLyrics.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) null else lines.take(3).joinToString("\n")
        }
    }

    val currentActiveLine = activeLine
    val hasContent = (currentActiveLine != null && currentActiveLine.content.isNotBlank()) || !plainLyricsText.isNullOrBlank()

    AnimatedVisibility(
        visible = hasContent,
        enter = fadeIn(animationSpec = tween(220)) +
                scaleIn(
                    initialScale = 0.90f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
        exit = fadeOut(animationSpec = tween(180)) +
                scaleOut(
                    targetScale = 0.90f,
                    animationSpec = tween(180)
                ),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .wrapContentSize()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF000000).copy(alpha = 0.85f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(horizontal = 22.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            if (currentActiveLine != null && currentActiveLine.content.isNotBlank()) {
                val line = currentActiveLine
                key(line.startTimeMs) {
                    if (line.isWordByWord && line.words.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.Center,
                            verticalArrangement = Arrangement.Center
                        ) {
                            line.words.forEach { word ->
                                key(word.absoluteStartTimeMs) {
                                    SubtitleKaraokeWord(
                                        word = word,
                                        currentPositionMsProvider = currentPositionMsProvider
                                    )
                                }
                            }
                        }
                    } else {
                        // Clean single line-synced illumination
                        SubtitleLineFallback(line = line)
                    }
                }
            } else if (!plainLyricsText.isNullOrBlank()) {
                Text(
                    text = plainLyricsText,
                    style = SubtitleLyricsStyle,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    lineHeight = 24.sp
                )
            }
        }
    }
}

/**
 * GPU-accelerated word component for word-by-word karaoke tracks.
 * Guarantees zero duplicate/ghost text by rendering at most one base text and one mask text
 * with exact matching typography metrics from Type.kt.
 */
@Composable
private fun SubtitleKaraokeWord(
    word: LyricWord,
    currentPositionMsProvider: () -> Long
) {
    val currentMs = currentPositionMsProvider()
    val wordStart = word.absoluteStartTimeMs
    val wordDuration = word.durationMs.coerceAtLeast(100L)
    val wordEnd = wordStart + wordDuration

    val rawProgress = when {
        currentMs >= wordEnd -> 1.0f
        currentMs < wordStart -> 0.0f
        else -> ((currentMs - wordStart).toFloat() / wordDuration.toFloat()).coerceIn(0f, 1f)
    }

    val isWordActive = rawProgress > 0f && rawProgress < 1f
    val isWordSung = rawProgress >= 1f

    Box(
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        when {
            isWordSung -> {
                // Fully sung: single crisp lit text. No dimmed layer underneath!
                Text(
                    text = word.text,
                    style = SubtitleLyricsStyle,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
            isWordActive -> {
                // Actively sweeping word: dimmed base layer
                Text(
                    text = word.text,
                    style = SubtitleLyricsStyle,
                    color = Color.White.copy(alpha = 0.38f),
                    textAlign = TextAlign.Center
                )
                // Lit sweep layer masked with DstIn
                Text(
                    text = word.text,
                    style = SubtitleLyricsStyle,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            if (size.width > 0f) {
                                val softEdge = 14.dp.toPx()
                                val headX = (size.width + softEdge * 2f) * rawProgress - softEdge
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black,
                                            ((headX - softEdge).coerceAtLeast(0f) / size.width).coerceIn(0f, 1f) to Color.Black,
                                            (headX.coerceAtLeast(0f) / size.width).coerceIn(0f, 1f) to Color.Black.copy(alpha = 0.6f),
                                            ((headX + softEdge).coerceAtLeast(0f) / size.width).coerceIn(0f, 1f) to Color.Transparent,
                                            1.0f to Color.Transparent
                                        )
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                )
            }
            else -> {
                // Unsung word: single dimmed text
                Text(
                    text = word.text,
                    style = SubtitleLyricsStyle,
                    color = Color.White.copy(alpha = 0.38f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Clean, solid illumination for standard line-synchronized LRC tracks.
 * Matches YouTube Music PiP: instant illumination, zero ghosting, pure crisp typography.
 */
@Composable
private fun SubtitleLineFallback(
    line: LyricLine
) {
    Text(
        text = line.content,
        style = SubtitleLyricsStyle,
        color = Color.White,
        textAlign = TextAlign.Center
    )
}
